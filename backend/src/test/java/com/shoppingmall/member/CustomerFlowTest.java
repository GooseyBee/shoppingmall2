package com.shoppingmall.member;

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

        @Override
        public void send(String phone, String text) {
            lastCode = text.replaceAll(".*인증번호 (\\d{6}).*", "$1");
        }
    }

    @TestConfiguration
    static class Config {
        @Bean
        @Primary
        CapturingSms capturingSms() {
            return new CapturingSms();
        }
    }

    @Autowired MockMvc mvc;
    @Autowired CapturingSms sms;
    @Autowired JdbcTemplate jdbc;
    @Autowired jakarta.persistence.EntityManager em;   // 시험 전체가 한 트랜잭션이라, SQL로 확인하기 전에 flush

    final MockHttpSession session = new MockHttpSession();
    final String phone = "0109" + String.format("%07d", (int) (Math.random() * 10_000_000));

    ResultActions call(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder b, String json) throws Exception {
        if (json != null) b.contentType(MediaType.APPLICATION_JSON).content(json);
        return mvc.perform(b.session(session));
    }

    long verify(String purpose, String p) throws Exception {
        String body = call(post("/api/verifications"), "{\"purpose\":\"" + purpose + "\",\"mobilePhone\":\"" + p + "\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long id = Long.parseLong(body.replaceAll(".*\"verificationId\":(\\d+).*", "$1"));
        call(post("/api/verifications/" + id + "/confirm"), "{\"code\":\"" + sms.lastCode + "\"}").andExpect(status().isOk());
        return id;
    }

    String signupJson(long vid, String terms) {
        return """
                {"loginId":"flowtest1","password":"Abcd1234!","name":"시험손님","mobilePhone":"%s","verificationId":%d,
                 "email":"flow@example.com","birthDate":"2000-01-01","agreedTermsIds":%s,
                 "address":{"recipientName":"시험손님","recipientMobilePhone":"%s","postalCode":"06236","baseAddress":"서울 강남구 테헤란로 1"}}
                """.formatted(phone, vid, terms, phone);
    }

    @Test
    void 가입부터_탈퇴까지() throws Exception {
        long vid = verify("JOIN", phone);
        call(post("/api/members"), signupJson(vid, "[1,10]")).andExpect(jsonPath("$.code").value("REQUIRED_TERMS"));
        call(post("/api/members"), signupJson(vid, "[1,10,3]")).andExpect(status().isCreated());

        // 이름·휴대전화는 DB에 암호문으로, 해시는 64자리로 저장된다
        String stored = jdbc.queryForObject("SELECT member_name FROM member WHERE member_id = (SELECT MAX(member_id) FROM member)", String.class);
        org.assertj.core.api.Assertions.assertThat(stored).startsWith("v1:").doesNotContain("시험손님");

        call(get("/api/members/me"), null).andExpect(status().isUnauthorized());
        call(post("/api/auth/login"), "{\"loginId\":\"flowtest1\",\"password\":\"Abcd1234!\"}").andExpect(status().isOk());
        call(get("/api/members/me"), null)
                .andExpect(jsonPath("$.name").value("시험손님"))
                .andExpect(jsonPath("$.mobilePhone").value(phone))
                .andExpect(jsonPath("$.gradeName").value("일반"))
                .andExpect(jsonPath("$.smsAgreed").value(false));
        call(get("/api/members/me/addresses"), null).andExpect(jsonPath("$[0].isDefault").value(true));

        call(post("/api/members/me/withdraw"), "{\"password\":\"Abcd1234!\"}").andExpect(status().isOk());
        em.flush();
        Integer left = jdbc.queryForObject("SELECT COUNT(*) FROM member WHERE member_status_code = 'WITHDRAWN' "
                + "AND member_name IS NULL AND personal_data_removed_at IS NOT NULL AND member_id = (SELECT MAX(member_id) FROM member)", Integer.class);
        org.assertj.core.api.Assertions.assertThat(left).isEqualTo(1);
        call(post("/api/auth/login"), "{\"loginId\":\"flowtest1\",\"password\":\"Abcd1234!\"}").andExpect(status().isUnauthorized());
    }

    @Test
    void 비밀번호_5번_틀리면_잠김() throws Exception {
        for (int i = 0; i < 4; i++) {
            call(post("/api/auth/login"), "{\"loginId\":\"user03\",\"password\":\"Wrong123!\"}").andExpect(status().isUnauthorized());
        }
        call(post("/api/auth/login"), "{\"loginId\":\"user03\",\"password\":\"Wrong123!\"}").andExpect(status().isLocked());
        call(post("/api/auth/login"), "{\"loginId\":\"user03\",\"password\":\"Test1234!\"}").andExpect(status().isLocked());
    }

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

    @Test
    void 배송지는_10개까지() throws Exception {
        call(post("/api/auth/login"), "{\"loginId\":\"user05\",\"password\":\"Test1234!\"}").andExpect(status().isOk());
        int have = jdbc.queryForObject("SELECT COUNT(*) FROM member_address WHERE member_id = 5", Integer.class);
        String addr = "{\"addressName\":\"집%d\",\"recipientName\":\"정하람\",\"recipientMobilePhone\":\"01011110005\",\"postalCode\":\"06236\",\"baseAddress\":\"서울\"}";
        for (int i = have; i < 10; i++) call(post("/api/members/me/addresses"), addr.formatted(i)).andExpect(status().isCreated());
        call(post("/api/members/me/addresses"), addr.formatted(99)).andExpect(jsonPath("$.code").value("TOO_MANY_ADDRESSES"));
    }

    @Test
    void 수신동의_바꾸면_새줄이_쌓임() throws Exception {
        call(post("/api/auth/login"), "{\"loginId\":\"user02\",\"password\":\"Test1234!\"}").andExpect(status().isOk());
        int before = jdbc.queryForObject("SELECT COUNT(*) FROM member_terms_agreement WHERE member_id = 2", Integer.class);
        boolean sms = call(get("/api/members/me"), null).andReturn().getResponse().getContentAsString().contains("\"smsAgreed\":true");
        call(put("/api/members/me/marketing"), "{\"sms\":" + !sms + "}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.smsAgreed").value(!sms));
        em.flush();
        int after = jdbc.queryForObject("SELECT COUNT(*) FROM member_terms_agreement WHERE member_id = 2", Integer.class);
        org.assertj.core.api.Assertions.assertThat(after).isEqualTo(before + 1);
    }
}
