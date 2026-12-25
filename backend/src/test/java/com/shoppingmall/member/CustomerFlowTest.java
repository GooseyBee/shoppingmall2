package com.shoppingmall.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.member.service.SmsSender;

/**
 * 고객 기능 흐름 시험: 인증 → 가입 → 로그인 → 내 정보 → 배송지 → 탈퇴.
 * 개발 DB(3307)에서 돌지만 @Transactional이라 끝나면 모두 되돌린다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CustomerFlowTest {

    /** 가짜 문자 대신 마지막 인증번호를 기억해 두는 시험용 문자 */
    static class CapturingSms implements SmsSender {
        String lastCode;

        /** 문자를 보내는 대신 글에서 6자리 인증번호를 뽑아 lastCode에 기억한다. */
        @Override
        public void send(String phone, String text) {
            lastCode = text.replaceAll(".*인증번호 (\\d{6}).*", "$1");
        }
    }

    /** 진짜 문자 발송 대신 시험용 문자(CapturingSms)를 쓰도록 바꿔 끼우는 시험용 설정. */
    @TestConfiguration
    static class Config {
        /** 시험용 문자 발송기를 만든다. 진짜보다 먼저 쓰이게 한다(@Primary). */
        @Bean
        @Primary
        CapturingSms capturingSms() {
            return new CapturingSms();
        }
    }

    @Autowired MockMvc mvc;
    @Autowired CapturingSms sms;
    @Autowired JdbcTemplate jdbc;
    @Autowired com.shoppingmall.member.service.ExpiredRecordCleaner cleaner;
    @Autowired jakarta.persistence.EntityManager em;   // 시험 전체가 한 트랜잭션이라, SQL로 확인하기 전에 flush

    final MockHttpSession session = new MockHttpSession();
    final String phone = "0109" + String.format("%07d", (int) (Math.random() * 10_000_000));

    /** 같은 세션으로 요청을 보낸다. json이 있으면 본문으로 붙인다. */
    ResultActions call(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder b, String json) throws Exception {
        if (json != null) b.contentType(MediaType.APPLICATION_JSON).content(json);
        return mvc.perform(b.session(session));
    }

    /** 목적과 번호로 인증번호를 받고, 기억해 둔 번호로 인증을 마친 뒤 인증 번호를 돌려준다. */
    long verify(String purpose, String p) throws Exception {
        String body = call(post("/api/verifications"), "{\"purpose\":\"" + purpose + "\",\"mobilePhone\":\"" + p + "\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long id = Long.parseLong(body.replaceAll(".*\"verificationId\":(\\d+).*", "$1"));
        call(post("/api/verifications/" + id + "/confirm"), "{\"code\":\"" + sms.lastCode + "\"}").andExpect(status().isOk());
        return id;
    }

    /** 인증 번호와 동의한 약관 목록을 넣어 회원가입 요청 JSON을 만든다. */
    String signupJson(long vid, String terms) {
        return """
                {"loginId":"flowtest1","password":"Abcd12345!","name":"시험손님","mobilePhone":"%s","verificationId":%d,
                 "email":"flow@example.com","birthDate":"2000-01-01","agreedTermsIds":%s,
                 "address":{"recipientName":"시험손님","recipientMobilePhone":"%s","postalCode":"06236","baseAddress":"서울 강남구 테헤란로 1"}}
                """.formatted(phone, vid, terms, phone);
    }

    /**
     * 가입(필수 약관 빠지면 막힘)부터 로그인·내 정보·배송지 확인, 탈퇴 뒤 로그인 막힘까지 한 흐름으로 검사한다.
     * 이름은 DB에 암호문으로 저장되는지도 본다.
     */
    @Test
    void 가입부터_탈퇴까지() throws Exception {
        long vid = verify("JOIN", phone);
        call(post("/api/members"), signupJson(vid, "[1,10]")).andExpect(jsonPath("$.code").value("REQUIRED_TERMS"));
        call(post("/api/members"), signupJson(vid, "[1,10,3]")).andExpect(status().isCreated());

        // 이름·휴대전화는 DB에 암호문으로, 해시는 64자리로 저장된다
        String stored = jdbc.queryForObject("SELECT member_name FROM member WHERE member_id = (SELECT MAX(member_id) FROM member)", String.class);
        org.assertj.core.api.Assertions.assertThat(stored).startsWith("v1:").doesNotContain("시험손님");

        call(get("/api/members/me"), null).andExpect(status().isUnauthorized());
        call(post("/api/auth/login"), "{\"loginId\":\"flowtest1\",\"password\":\"Abcd12345!\"}").andExpect(status().isOk());
        call(get("/api/members/me"), null)
                .andExpect(jsonPath("$.name").value("시험손님"))
                .andExpect(jsonPath("$.mobilePhone").value(phone))
                .andExpect(jsonPath("$.gradeName").value("일반"))
                .andExpect(jsonPath("$.smsAgreed").value(false));
        call(get("/api/members/me/addresses"), null).andExpect(jsonPath("$[0].isDefault").value(true));

        call(post("/api/members/me/withdraw"), "{\"password\":\"Abcd12345!\"}").andExpect(status().isOk());
        em.flush();
        Integer left = jdbc.queryForObject("SELECT COUNT(*) FROM member WHERE member_status_code = 'WITHDRAWN' "
                + "AND member_name IS NULL AND personal_data_removed_at IS NOT NULL AND member_id = (SELECT MAX(member_id) FROM member)", Integer.class);
        org.assertj.core.api.Assertions.assertThat(left).isEqualTo(1);
        call(post("/api/auth/login"), "{\"loginId\":\"flowtest1\",\"password\":\"Abcd12345!\"}").andExpect(status().isUnauthorized());
    }

    /**
     * 아이디는 이름과 휴대전화 인증(FIND_ID)으로 찾고, 비밀번호는 아이디와 인증(RESET_PASSWORD)으로 다시 정하는지 검사한다.
     * 목적이 다른 인증이나 남의 아이디로는 안 되는지도 본다.
     */
    @Test
    void 아이디는_이름과_휴대전화_인증으로_찾고_비밀번호는_아이디와_인증으로_다시_정함() throws Exception {
        call(post("/api/members"), signupJson(verify("JOIN", phone), "[1,10,3]")).andExpect(status().isCreated());
        // 인증 없이·다른 목적 인증으로는 안 됨(목적 일치)
        call(post("/api/members/find-id"), "{\"name\":\"시험손님\",\"mobilePhone\":\"" + phone + "\",\"verificationId\":" + verify("JOIN", phone) + "}")
                .andExpect(jsonPath("$.code").value("NOT_VERIFIED"));
        long fid = verify("FIND_ID", phone);
        call(post("/api/members/find-id"), "{\"name\":\"다른사람\",\"mobilePhone\":\"" + phone + "\",\"verificationId\":" + fid + "}")
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("MEMBER_NOT_FOUND"));
        call(post("/api/members/find-id"), "{\"name\":\"시험손님\",\"mobilePhone\":\"" + phone + "\",\"verificationId\":" + fid + "}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.loginId").value("flowtest1"));

        long rid = verify("RESET_PASSWORD", phone);
        call(post("/api/members/reset-password"), "{\"loginId\":\"user03\",\"mobilePhone\":\"" + phone + "\",\"verificationId\":" + rid + ",\"newPassword\":\"Newpass123!\"}")
                .andExpect(jsonPath("$.code").value("MEMBER_NOT_FOUND"));   // 남의 아이디 + 내 번호
        call(post("/api/members/reset-password"), "{\"loginId\":\"flowtest1\",\"mobilePhone\":\"" + phone + "\",\"verificationId\":" + rid + ",\"newPassword\":\"short\"}")
                .andExpect(status().isBadRequest());
        call(post("/api/members/reset-password"), "{\"loginId\":\"flowtest1\",\"mobilePhone\":\"" + phone + "\",\"verificationId\":" + rid + ",\"newPassword\":\"Newpass123!\"}")
                .andExpect(status().isOk());
        call(post("/api/auth/login"), "{\"loginId\":\"flowtest1\",\"password\":\"Abcd12345!\"}").andExpect(status().isUnauthorized());
        call(post("/api/auth/login"), "{\"loginId\":\"flowtest1\",\"password\":\"Newpass123!\"}").andExpect(status().isOk());
    }

    /** 비밀번호를 5번 틀리면 계정이 잠기고, 맞는 비밀번호로도 로그인되지 않는지 검사한다. */
    @Test
    void 비밀번호_5번_틀리면_잠김() throws Exception {
        for (int i = 0; i < 4; i++) {
            call(post("/api/auth/login"), "{\"loginId\":\"user03\",\"password\":\"Wrong123!\"}").andExpect(status().isUnauthorized());
        }
        call(post("/api/auth/login"), "{\"loginId\":\"user03\",\"password\":\"Wrong123!\"}").andExpect(status().isLocked());
        call(post("/api/auth/login"), "{\"loginId\":\"user03\",\"password\":\"Test12345!\"}").andExpect(status().isLocked());
    }

    /** 인증번호를 5번 틀리면 맞는 번호를 넣어도 더는 쓸 수 없는지 검사한다. */
    @Test
    void 인증번호_5번_틀리면_못씀() throws Exception {
        String body = call(post("/api/verifications"), "{\"purpose\":\"JOIN\",\"mobilePhone\":\"" + phone + "\"}")
                .andReturn().getResponse().getContentAsString();
        long id = Long.parseLong(body.replaceAll(".*\"verificationId\":(\\d+).*", "$1"));
        String wrong = sms.lastCode.equals("000000") ? "111111" : "000000";
        for (int i = 0; i < 5; i++) {
            call(post("/api/verifications/" + id + "/confirm"), "{\"code\":\"" + wrong + "\"}").andExpect(status().isBadRequest());
        }
        call(post("/api/verifications/" + id + "/confirm"), "{\"code\":\"" + sms.lastCode + "\"}").andExpect(status().isTooManyRequests());
    }

    /** 같은 번호·같은 목적은 10분에 5번까지만 인증번호를 보내고, 다른 목적·번호는 따로 세며 10분 뒤엔 다시 되는지 검사한다. */
    @Test
    void 같은_번호_같은_목적은_10분에_5번까지만_인증번호를_보냄() throws Exception {
        for (int i = 0; i < 5; i++)
            call(post("/api/verifications"), "{\"purpose\":\"JOIN\",\"mobilePhone\":\"" + phone + "\"}").andExpect(status().isCreated());
        String before = sms.lastCode;
        call(post("/api/verifications"), "{\"purpose\":\"JOIN\",\"mobilePhone\":\"" + phone + "\"}")
                .andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("TOO_MANY_SENDS"));
        assertThat(sms.lastCode).isEqualTo(before);   // 문자도 안 나감
        // 다른 목적·다른 번호는 따로 셈
        call(post("/api/verifications"), "{\"purpose\":\"FIND_ID\",\"mobilePhone\":\"" + phone + "\"}").andExpect(status().isCreated());
        call(post("/api/verifications"), "{\"purpose\":\"JOIN\",\"mobilePhone\":\"01011110009\"}").andExpect(status().isCreated());
        // 10분이 지나면 다시 보낼 수 있음(보낸 일시를 11분 전으로)
        jdbc.update("UPDATE member_verification SET created_at = NOW() - INTERVAL 11 MINUTE, expires_at = NOW() - INTERVAL 8 MINUTE WHERE verification_purpose_code = 'JOIN' AND created_at > NOW() - INTERVAL 1 MINUTE");
        call(post("/api/verifications"), "{\"purpose\":\"JOIN\",\"mobilePhone\":\"" + phone + "\"}").andExpect(status().isCreated());
    }

    /** 배송지는 10개까지만 등록되는지 검사한다. */
    @Test
    void 배송지는_10개까지() throws Exception {
        call(post("/api/auth/login"), "{\"loginId\":\"user05\",\"password\":\"Test12345!\"}").andExpect(status().isOk());
        int have = jdbc.queryForObject("SELECT COUNT(*) FROM member_address WHERE member_id = 5", Integer.class);
        String addr = "{\"addressName\":\"집%d\",\"recipientName\":\"정하람\",\"recipientMobilePhone\":\"01011110005\",\"postalCode\":\"06236\",\"baseAddress\":\"서울\"}";
        for (int i = have; i < 10; i++) call(post("/api/members/me/addresses"), addr.formatted(i)).andExpect(status().isCreated());
        call(post("/api/members/me/addresses"), addr.formatted(99)).andExpect(jsonPath("$.code").value("TOO_MANY_ADDRESSES"));
    }

    /** 문자 수신 동의를 바꾸면 약관 동의 이력에 새 줄이 쌓이는지 검사한다. */
    @Test
    void 수신동의_바꾸면_새줄이_쌓임() throws Exception {
        call(post("/api/auth/login"), "{\"loginId\":\"user02\",\"password\":\"Test12345!\"}").andExpect(status().isOk());
        int before = jdbc.queryForObject("SELECT COUNT(*) FROM member_terms_agreement WHERE member_id = 2", Integer.class);
        boolean sms = call(get("/api/members/me"), null).andReturn().getResponse().getContentAsString().contains("\"smsAgreed\":true");
        call(put("/api/members/me/marketing"), "{\"sms\":" + !sms + "}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.smsAgreed").value(!sms));
        em.flush();
        int after = jdbc.queryForObject("SELECT COUNT(*) FROM member_terms_agreement WHERE member_id = 2", Integer.class);
        org.assertj.core.api.Assertions.assertThat(after).isEqualTo(before + 1);
    }

    /** 비밀번호 규칙(10~16자, 2가지 이상 섞기)대로 틀린 것은 막고 맞는 것은 가입되는지 검사한다. */
    @Test
    void 비밀번호_규칙은_설계대로_10에서16자_2가지이상() throws Exception {
        long vid = verify("JOIN", phone);
        for (String bad : new String[]{"abc12345!", "abcdefghijk", "12345678901", "Abcdefghij1234567"}) {
            call(post("/api/members"), signupJson(vid, "[1,10,3]").replace("Abcd12345!", bad))
                    .andExpect(jsonPath("$.code").value("INVALID_PASSWORD"));
        }
        call(post("/api/members"), signupJson(vid, "[1,10,3]").replace("Abcd12345!", "abcdef1234")).andExpect(status().isCreated());
    }

    /** 기본 배송지를 지우면 다른 배송지가 기본이 되는지 검사한다. */
    @Test
    void 기본배송지를_지우면_다른_배송지가_기본() throws Exception {
        call(post("/api/auth/login"), "{\"loginId\":\"user01\",\"password\":\"Test12345!\"}").andExpect(status().isOk());
        Long def = jdbc.queryForObject("SELECT member_address_id FROM member_address WHERE member_id = 1 AND is_default", Long.class);
        call(delete("/api/members/me/addresses/" + def), null).andExpect(status().isOk());
        em.flush();
        Integer defaults = jdbc.queryForObject("SELECT COUNT(*) FROM member_address WHERE member_id = 1 AND is_default", Integer.class);
        org.assertj.core.api.Assertions.assertThat(defaults).isEqualTo(1);
    }

    /** 주문이 있는 회원이 탈퇴하면 번호 해시를 남겨 같은 번호 재가입을 막고, 로그인·배송지 등 딸린 정보는 지우는지 검사한다(D231). */
    @Test
    void 주문있는_회원_탈퇴는_번호해시를_남겨_재가입을_막음() throws Exception {
        call(post("/api/auth/login"), "{\"loginId\":\"user01\",\"password\":\"Test12345!\"}").andExpect(status().isOk());
        call(post("/api/members/me/withdraw"), "{\"password\":\"Test12345!\"}").andExpect(status().isOk());
        em.flush();
        var row = jdbc.queryForMap("SELECT member_status_code, mobile_phone_hash, withdrawn_phone_hash, personal_data_removed_at FROM member WHERE member_id = 1");
        org.assertj.core.api.Assertions.assertThat(row.get("member_status_code")).isEqualTo("WITHDRAWN");
        org.assertj.core.api.Assertions.assertThat(row.get("mobile_phone_hash")).isNotNull().isEqualTo(row.get("withdrawn_phone_hash"));
        org.assertj.core.api.Assertions.assertThat(row.get("personal_data_removed_at")).isNull();
        for (String t : new String[]{"member_login", "member_password", "member_address", "member_verification", "product_like", "wishlist", "restock_alert"}) {
            org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM " + t + " WHERE member_id = 1", Integer.class)).as(t).isZero();
        }
        Integer kept = jdbc.queryForObject("SELECT COUNT(*) FROM member_change_history WHERE member_id = 1 AND (previous_value IS NOT NULL OR changed_value IS NOT NULL)", Integer.class);
        org.assertj.core.api.Assertions.assertThat(kept).isZero();
        // 같은 번호로 가입 시도 → 막힘(D231)
        long vid = verify("JOIN", "01011110001");
        call(post("/api/members"), signupJson(vid, "[1,10,3]").replace(phone, "01011110001")).andExpect(jsonPath("$.code").value("DUPLICATE_MOBILE"));
    }

    /** 로그인 이력과 인증 요청은 3개월이 지나야 지우는지 검사한다. 탈퇴 회원·없는 아이디 줄도 같은 기준이다(D266). */
    @Test
    void 로그인이력과_인증요청은_3개월이_지나야_지움() {
        // 하루 지난 것은 지우고, 하루 남은 것은 둔다. 탈퇴 회원·없는 아이디(회원번호 없음)도 같은 기준(D266)
        for (String gap : new String[]{"- INTERVAL 1 DAY", "+ INTERVAL 1 DAY"}) {
            jdbc.update("INSERT INTO login_history (member_id, login_method_code, login_at, is_success, ip_address, user_agent) "
                    + "VALUES (1, 'ID', NOW() - INTERVAL 3 MONTH " + gap + ", TRUE, '127.0.0.1', 'cleaner-test'), "
                    + "(NULL, 'ID', NOW() - INTERVAL 3 MONTH " + gap + ", FALSE, '127.0.0.1', 'cleaner-test')");
            jdbc.update("INSERT INTO member_verification (member_id, verification_purpose_code, verification_channel_code, verification_target, "
                    + "verification_hash, expires_at, created_at) VALUES (NULL, 'JOIN', 'SMS', 'cleaner-test', 'x', "
                    + "NOW() - INTERVAL 3 MONTH " + gap + ", NOW() - INTERVAL 4 MONTH)");
        }
        cleaner.deleteLoginHistory();
        cleaner.deleteVerifications();

        String history = "SELECT COUNT(*) FROM login_history WHERE user_agent = 'cleaner-test'";
        String verification = "SELECT COUNT(*) FROM member_verification WHERE verification_target = 'cleaner-test'";
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject(history, Integer.class)).isEqualTo(2);
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject(history + " AND login_at < NOW() - INTERVAL 3 MONTH", Integer.class)).isZero();
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject(verification, Integer.class)).isEqualTo(1);
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject(verification + " AND expires_at < NOW() - INTERVAL 3 MONTH", Integer.class)).isZero();
    }
}
