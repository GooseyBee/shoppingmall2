package com.shoppingmall.faq;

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

/** FAQ(◆ 2026-12-24): 손님은 보이는 것만(정책 자리 채움), 관리자는 상담 메뉴 권한으로 쓰기·고치기·숨기기, 찾기는 모델이 없으면 낱말 검색. 끝나면 되돌림 */
@SpringBootTest(properties = "search.embedding.model-dir=")   // 모델 없이(낱말 검색) 늘 같은 결과로. 진짜 모델 시험은 search/FaqEmbeddingModelTest
@AutoConfigureMockMvc
@Transactional
class FaqFlowTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;

    MockHttpSession admin;

    /** 관리자 세션으로 요청을 보내고(JSON이 있으면 본문에 담음), 바뀐 세션을 이어서 쓰도록 기억함 */
    ResultActions adm(MockHttpServletRequestBuilder b, String json) throws Exception {
        if (json != null) b.contentType(MediaType.APPLICATION_JSON).content(json);
        var r = mvc.perform(b.session(admin));
        if (r.andReturn().getRequest().getSession(false) instanceof MockHttpSession s) admin = s;
        return r;
    }

    /** role: 2 상품, 3 상담 */
    void admin(String id, long role) throws Exception {
        jdbc.update("INSERT INTO admin (admin_login_identifier, admin_name, admin_password_hash, admin_password_changed_at, is_password_change_required) "
                + "VALUES (?, 'FAQ시험관리자', ?, NOW(), FALSE)", id, encoder.encode("Admin12345!"));
        jdbc.update("INSERT INTO admin_role_assignment (admin_id, admin_role_id) VALUES (LAST_INSERT_ID(), ?)", role);
        admin = new MockHttpSession();
        adm(post("/api/admin/auth/login"), "{\"loginId\":\"" + id + "\",\"password\":\"Admin12345!\"}").andExpect(status().isOk());
        String secret = JsonPath.read(adm(get("/api/admin/auth/two-factor/setup"), null).andReturn().getResponse().getContentAsString(), "$.secret");
        adm(post("/api/admin/auth/two-factor"), "{\"code\":\"" + Totp.code(secret, Totp.step(Instant.now().getEpochSecond())) + "\"}")
                .andExpect(jsonPath("$.next").value("DONE"));
    }

    /** 손님 FAQ 목록은 {배송비} 같은 정책 자리를 지금 값으로 채워 보여 주고, 분류로 거르며 없는 분류는 오류여야 함 */
    @Test
    void 손님_FAQ는_정책_자리를_지금_값으로_채워_보여_줌() throws Exception {
        String out = mvc.perform(get("/api/faqs")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(out).contains("배송비는 얼마인가요?").doesNotContain("{base_delivery_fee}").doesNotContain("{return_days}");
        int fee = jdbc.queryForObject("SELECT base_delivery_fee_amount FROM delivery_fee_policy WHERE policy_start_at <= NOW() ORDER BY policy_start_at DESC LIMIT 1", Integer.class);
        assertThat(out).contains(String.format("%,d원", fee));
        mvc.perform(get("/api/faqs").param("category", "POINT")).andExpect(jsonPath("$.faqs[0].categoryCode").value("POINT"));
        mvc.perform(get("/api/faqs").param("category", "NOPE")).andExpect(jsonPath("$.code").value("INVALID_FAQ_CATEGORY"));
    }

    // 질문 글은 시드 FAQ(V65 "해외로도 배송하나요?")와 겹치지 않게 남극으로 씀
    @Test
    void 상담_관리자는_쓰고_고치고_숨기며_숨긴_FAQ는_손님에게_안_보임() throws Exception {
        admin("faqcs" + System.nanoTime() % 100000, 3);
        String w = adm(post("/api/admin/faqs"), "{\"categoryCode\":\"DELIVERY\",\"question\":\"남극으로도 보내 주나요?\",\"answer\":\"지금은 국내 배송만 합니다.\",\"displayOrder\":9}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(w, "$.faqId")).longValue();
        assertThat(mvc.perform(get("/api/faqs")).andReturn().getResponse().getContentAsString()).contains("남극으로도 보내 주나요?");
        assertThat(mvc.perform(get("/api/faqs/search").param("q", "남극 배송")).andReturn().getResponse().getContentAsString()).contains("남극으로도 보내 주나요?");

        adm(put("/api/admin/faqs/" + id), "{\"categoryCode\":\"DELIVERY\",\"question\":\"남극으로도 보내 주나요?\",\"answer\":\"지금은 국내 배송만 합니다.\",\"displayed\":false}")
                .andExpect(status().isOk());
        assertThat(mvc.perform(get("/api/faqs")).andReturn().getResponse().getContentAsString()).doesNotContain("남극으로도 보내 주나요?");
        assertThat(mvc.perform(get("/api/faqs/search").param("q", "남극 배송")).andReturn().getResponse().getContentAsString()).doesNotContain("남극으로도");
        assertThat(jdbc.queryForObject("SELECT updated_by IS NOT NULL FROM faq WHERE faq_id = ?", Boolean.class, id)).isTrue();

        adm(post("/api/admin/faqs"), "{\"categoryCode\":\"DELIVERY\",\"question\":\"짧\",\"answer\":\"답\"}").andExpect(jsonPath("$.code").value("INVALID_FAQ_TEXT"));
        adm(post("/api/admin/faqs"), "{\"categoryCode\":\"ETC\",\"question\":\"분류 없음\",\"answer\":\"없는 분류로 쓰기\"}").andExpect(jsonPath("$.code").value("INVALID_FAQ_CATEGORY"));
        adm(put("/api/admin/faqs/99999999"), "{\"categoryCode\":\"ORDER\",\"question\":\"없는 FAQ\",\"answer\":\"없는 FAQ 고치기\"}").andExpect(status().isNotFound());
        adm(get("/api/admin/faqs"), null).andExpect(jsonPath("$.slots.base_delivery_fee").exists());

        // 같은 뜻 다른 말(V61): 저장·통째 바꾸기·10개 넘으면 거절, 안 보내면 그대로
        adm(put("/api/admin/faqs/" + id), "{\"categoryCode\":\"DELIVERY\",\"question\":\"남극으로도 보내 주나요?\",\"answer\":\"지금은 국내 배송만 합니다.\",\"similarQuestions\":[\"해외 배송\",\" 국제 택배 \",\"해외 배송\"]}")
                .andExpect(status().isOk());
        assertThat(jdbc.queryForList("SELECT similar_question_text FROM faq_similar_question WHERE faq_id = ? ORDER BY 1", String.class, id)).containsExactly("국제 택배", "해외 배송");
        adm(put("/api/admin/faqs/" + id), "{\"categoryCode\":\"DELIVERY\",\"question\":\"남극으로도 보내 주나요?\",\"answer\":\"지금은 국내 배송만 합니다.\"}").andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM faq_similar_question WHERE faq_id = ?", Integer.class, id)).isEqualTo(2);
        String many = String.join(",", java.util.stream.IntStream.range(0, 11).mapToObj(i -> "\"다른 말 " + i + "\"").toList());
        adm(put("/api/admin/faqs/" + id), "{\"categoryCode\":\"DELIVERY\",\"question\":\"남극으로도 보내 주나요?\",\"answer\":\"지금은 국내 배송만 합니다.\",\"similarQuestions\":[" + many + "]}")
                .andExpect(jsonPath("$.code").value("INVALID_FAQ_SIMILAR"));
    }

    /** 상담 권한이 없는 관리자(상품 역할)는 FAQ를 쓰거나 목록을 볼 수 없어야 함(403) */
    @Test
    void 상담_권한이_없으면_FAQ를_못_고침() throws Exception {
        admin("faqpd" + System.nanoTime() % 100000, 2);
        adm(post("/api/admin/faqs"), "{\"categoryCode\":\"ORDER\",\"question\":\"권한 없이 쓰기\",\"answer\":\"권한 없이 쓰는 답\"}").andExpect(status().isForbidden());
        adm(get("/api/admin/faqs"), null).andExpect(status().isForbidden());
    }

    /** 임베딩 모델이 없으면 찾기가 낱말 검색(KEYWORD)으로 대신하고, 빈 검색어면 결과가 비어야 함 */
    @Test
    void 찾기는_모델이_없으면_낱말_검색으로_대신함() throws Exception {
        mvc.perform(get("/api/faqs/search").param("q", "적립금")).andExpect(jsonPath("$.mode").value("KEYWORD"))
                .andExpect(jsonPath("$.hits[0].faq.categoryCode").value("POINT"));
        mvc.perform(get("/api/faqs/search").param("q", "")).andExpect(jsonPath("$.hits").isEmpty());
    }
}
