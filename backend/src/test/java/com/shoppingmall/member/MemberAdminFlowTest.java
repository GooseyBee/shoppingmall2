package com.shoppingmall.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;
import com.shoppingmall.admin.service.Totp;

/** 관리자 회원 관리 시험(5-17): 찾기·상세, 정지(사유 필수)·로그인 막힘·로그인해 있던 세션 끊김, 해제, 등급 조정 이력. 끝나면 되돌림 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class MemberAdminFlowTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;
    @jakarta.persistence.PersistenceContext jakarta.persistence.EntityManager em;

    MockHttpSession admin;

    /** 주어진 세션으로 요청을 보내는 도우미(JSON이 있으면 본문에 담음) */
    ResultActions as(MockHttpSession s, MockHttpServletRequestBuilder b, String json) throws Exception {
        if (json != null) b.contentType(MediaType.APPLICATION_JSON).content(json);
        return mvc.perform(b.session(s));
    }

    /** 관리자 세션으로 요청을 보내고, 바뀐 세션을 이어서 쓰도록 기억함 */
    ResultActions adm(MockHttpServletRequestBuilder b, String json) throws Exception {
        var r = as(admin, b, json);
        if (r.andReturn().getRequest().getSession(false) instanceof MockHttpSession s) admin = s;
        return r;
    }

    /** 응답 본문 글을 꺼내 돌려줌 */
    static String body(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    /** 주어진 역할로 시험용 관리자를 만들어 로그인과 2단계 인증까지 마침 */
    void admin(String id, long role) throws Exception {
        jdbc.update("INSERT INTO admin (admin_login_identifier, admin_name, admin_password_hash, admin_password_changed_at, is_password_change_required) "
                + "VALUES (?, '회원시험관리자', ?, NOW(), FALSE)", id, encoder.encode("Admin12345!"));
        jdbc.update("INSERT INTO admin_role_assignment (admin_id, admin_role_id) VALUES (LAST_INSERT_ID(), ?)", role);
        admin = new MockHttpSession();
        adm(post("/api/admin/auth/login"), "{\"loginId\":\"" + id + "\",\"password\":\"Admin12345!\"}").andExpect(status().isOk());
        String secret = JsonPath.read(body(adm(get("/api/admin/auth/two-factor/setup"), null)), "$.secret");
        adm(post("/api/admin/auth/two-factor"), "{\"code\":\"" + Totp.code(secret, Totp.step(Instant.now().getEpochSecond())) + "\"}")
                .andExpect(jsonPath("$.next").value("DONE"));
    }

    /** 시험 손님 user05의 회원 번호를 DB에서 찾아 돌려줌 */
    long user05() {
        return jdbc.queryForObject("SELECT member_id FROM member_login WHERE login_method_code = 'ID' AND login_identifier = 'user05'", Long.class);
    }

    /** 회원을 찾고 상세를 보면 열람 기록이 남고, 사유 없이 정지는 거절, 정지하면 로그인이 막히고 있던 세션도 끊기며, 해제하면 다시 로그인되고 상태 이력이 2줄 남아야 함 */
    @Test
    void 정지하면_로그인이_막히고_해제하면_다시_된다() throws Exception {
        admin("memberadm01", 1);
        long id = user05();
        adm(get("/api/admin/members?loginId=user05"), null).andExpect(status().isOk()).andExpect(jsonPath("$.rows[0].member_id").value(id))
                .andExpect(jsonPath("$.rows[0].member_name").doesNotExist());
        adm(get("/api/admin/members/" + id), null).andExpect(status().isOk()).andExpect(jsonPath("$.name").isNotEmpty());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM admin_access_log WHERE data_subject_type_code = 'MEMBER' AND data_subject_id = ?", Integer.class, id)).isPositive();

        MockHttpSession customer = new MockHttpSession();
        as(customer, post("/api/auth/login"), "{\"loginId\":\"user05\",\"password\":\"Test12345!\"}").andExpect(status().isOk());
        as(customer, get("/api/members/me"), null).andExpect(status().isOk());

        adm(post("/api/admin/members/" + id + "/suspend"), "{\"reason\":\"  \"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REASON_REQUIRED"));
        adm(post("/api/admin/members/" + id + "/suspend"), "{\"reason\":\"부정 구매\"}").andExpect(status().isOk());
        adm(post("/api/admin/members/" + id + "/suspend"), "{\"reason\":\"또\"}").andExpect(status().isConflict());

        as(customer, get("/api/members/me"), null).andExpect(status().isUnauthorized());   // 로그인해 있던 세션도 끊김
        em.clear();   // 시험은 한 트랜잭션이라 JPA가 앞서 읽은 회원(정상)을 들고 있음. 실제 요청은 따로라 상관없음
        as(new MockHttpSession(), post("/api/auth/login"), "{\"loginId\":\"user05\",\"password\":\"Test12345!\"}").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MEMBER_SUSPENDED"));

        adm(post("/api/admin/members/" + id + "/reactivate"), "{}").andExpect(status().isOk());
        em.clear();
        as(new MockHttpSession(), post("/api/auth/login"), "{\"loginId\":\"user05\",\"password\":\"Test12345!\"}").andExpect(status().isOk());
        var h = jdbc.queryForList("SELECT previous_status_code, changed_status_code, status_change_reason, created_by FROM member_status_history "
                + "WHERE member_id = ? AND created_by IS NOT NULL ORDER BY status_changed_at", id);
        assertThat(h).hasSize(2);
        assertThat(h.get(0).get("changed_status_code")).isEqualTo("SUSPENDED");
        assertThat(h.get(0).get("status_change_reason")).isEqualTo("부정 구매");
        assertThat(h.get(1).get("changed_status_code")).isEqualTo("ACTIVE");
    }

    /** 지금과 같은 등급으로는 못 바꾸고, 다른 등급으로 조정하면 MANUAL 이력이 생기며 앞 이력의 끝과 새 이력의 시작이 이어져야 함 */
    @Test
    void 등급을_조정하면_이력이_선분으로_이어진다() throws Exception {
        admin("memberadm02", 1);
        long id = user05();
        long now = jdbc.queryForObject("SELECT member_grade_id FROM member WHERE member_id = ?", Long.class, id);
        Long other = jdbc.query("SELECT member_grade_id FROM member_grade WHERE is_used AND member_grade_id <> ? ORDER BY member_grade_id LIMIT 1",
                (rs, i) -> rs.getLong(1), now).stream().findFirst().orElse(null);
        if (other == null) {
            jdbc.update("INSERT INTO member_grade (member_grade_name, minimum_purchase_amount, sort_sequence) VALUES ('시험등급', 100000, 9)");
            other = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        }
        adm(put("/api/admin/members/" + id + "/grade"), "{\"gradeId\":" + now + "}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SAME_GRADE"));
        adm(put("/api/admin/members/" + id + "/grade"), "{\"gradeId\":" + other + "}").andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT member_grade_id FROM member WHERE member_id = ?", Long.class, id)).isEqualTo(other);
        var cur = jdbc.queryForMap("SELECT member_grade_id, grade_change_reason_code, grade_start_at, created_by FROM member_grade_history WHERE member_id = ? AND grade_end_at IS NULL", id);
        assertThat(cur.get("member_grade_id")).isEqualTo(other);
        assertThat(cur.get("grade_change_reason_code")).isEqualTo("MANUAL");
        assertThat(cur.get("created_by")).isNotNull();
        Integer joined = jdbc.queryForObject("SELECT COUNT(*) FROM member_grade_history WHERE member_id = ? AND grade_end_at = ?", Integer.class, id, cur.get("grade_start_at"));
        assertThat(joined).isEqualTo(1);   // 앞 줄의 끝 = 새 줄의 시작
    }

    /** 회원 메뉴 권한이 없는 관리자(상품 담당)는 회원 목록을 못 봐야 함(403) */
    @Test
    void 회원_권한이_없으면_못_본다() throws Exception {
        admin("memberadm03", 2);   // 상품 담당
        adm(get("/api/admin/members"), null).andExpect(status().isForbidden());
    }
}
