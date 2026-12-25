package com.shoppingmall.inquiry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;
import com.shoppingmall.inquiry.InquiryService.*;

/** 문의(5-24 ◆): 상품 문의(비밀문의 가림, 답변 뒤 못 고침), 1:1 문의(내 주문만), 상담 기록·답변(완료는 답변 필요). 끝나면 되돌림 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class InquiryFlowTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired InquiryService inquiries;

    /** 주어진 세션으로 요청을 보낸다. json이 있으면 본문으로 붙인다. */
    ResultActions call(MockHttpSession s, MockHttpServletRequestBuilder b, String json) throws Exception {
        if (json != null) b.contentType(MediaType.APPLICATION_JSON).content(json);
        return mvc.perform(b.session(s));
    }

    /** 예시 회원 아이디로 로그인한 새 세션을 돌려준다. */
    MockHttpSession login(String id) throws Exception {
        var s = new MockHttpSession();
        call(s, post("/api/auth/login"), "{\"loginId\":\"" + id + "\",\"password\":\"Test12345!\"}").andExpect(status().isOk());
        return s;
    }

    /** 일을 시켜 보고 ApiException이 나면 그 오류 코드를, 아니면 null을 돌려준다. */
    static String code(Runnable r) {
        try {
            r.run();
            return null;
        } catch (com.shoppingmall.common.web.ApiException e) {
            return e.getCode();
        }
    }

    /** 상품 문의는 로그인해야 쓰고, 비밀 문의는 남에게 내용을 가리며, 답변이 달린 뒤에는 고치거나 지울 수 없는지 검사한다. */
    @Test
    void 상품문의_비밀문의는_남에게_가리고_답변뒤에는_못고침() throws Exception {
        var me = login("user01");
        call(new MockHttpSession(), post("/api/products/3/inquiries"), "{\"content\":\"로그인 없이 묻기\"}").andExpect(status().isUnauthorized());
        call(me, post("/api/products/3/inquiries"), "{\"content\":\"짧\"}").andExpect(jsonPath("$.code").value("INVALID_INQUIRY_CONTENT"));
        call(me, post("/api/products/999999/inquiries"), "{\"content\":\"없는 상품 문의\"}").andExpect(status().isNotFound());
        String w = call(me, post("/api/products/3/inquiries"), "{\"content\":\"주소를 바꿀 수 있나요\",\"secret\":true}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(w, "$.inquiryId")).longValue();

        call(new MockHttpSession(), get("/api/products/3/inquiries"), null)
                .andExpect(jsonPath("$.rows[0].inquiryId").value(id)).andExpect(jsonPath("$.rows[0].content").isEmpty())
                .andExpect(jsonPath("$.rows[0].writer").value("use***")).andExpect(jsonPath("$.rows[0].mine").value(false))
                .andExpect(jsonPath("$.rows[0].member_id").doesNotExist());
        call(me, get("/api/products/3/inquiries"), null).andExpect(jsonPath("$.rows[0].content").value("주소를 바꿀 수 있나요"))
                .andExpect(jsonPath("$.rows[0].mine").value(true));

        call(login("user05"), put("/api/members/me/inquiries/" + id), "{\"content\":\"남의 문의 고치기\"}").andExpect(status().isNotFound());
        call(me, put("/api/members/me/inquiries/" + id), "{\"content\":\"배송지를 바꿀 수 있나요\",\"secret\":false}").andExpect(status().isOk());
        assertThat(inquiries.adminInquiries("WAITING", 1).get("total")).isNotEqualTo(0);
        assertThat(code(() -> inquiries.answerInquiry(id, " ", 1))).isEqualTo("INVALID_ANSWER");
        inquiries.answerInquiry(id, "출고 전이면 바꿀 수 있습니다", 1);
        call(new MockHttpSession(), get("/api/products/3/inquiries"), null).andExpect(jsonPath("$.rows[0].answer").value("출고 전이면 바꿀 수 있습니다"));
        call(me, put("/api/members/me/inquiries/" + id), "{\"content\":\"답변 뒤에 고치기\"}").andExpect(jsonPath("$.code").value("ALREADY_ANSWERED"));
        call(me, delete("/api/members/me/inquiries/" + id), null).andExpect(jsonPath("$.code").value("ALREADY_ANSWERED"));
    }

    /** 1:1 문의는 내 주문만 이을 수 있고, 상담사가 답하면(완료는 답변 필요) 손님이 볼 수 있으며 남에게는 안 보이는지 검사한다. */
    @Test
    void 일대일문의는_내주문만_잇고_상담사가_답하면_손님이_봄() throws Exception {
        var me = login("user01");
        call(me, post("/api/members/me/consultations"), "{\"orderId\":3,\"title\":\"남의 주문\",\"content\":\"남의 주문을 골라 봄\"}").andExpect(status().isNotFound());
        call(me, post("/api/members/me/consultations"), "{\"title\":\"제\",\"content\":\"제목이 너무 짧음\"}").andExpect(jsonPath("$.code").value("INVALID_TITLE"));
        String w = call(me, post("/api/members/me/consultations"), "{\"orderId\":1,\"title\":\"배송 문의\",\"content\":\"언제 도착하나요?\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(w, "$.consultationId")).longValue();
        assertThat(jdbc.queryForMap("SELECT consultation_method_code m, consultation_status_code s FROM consultation WHERE consultation_id = ?", id))
                .isEqualTo(Map.of("m", "BOARD", "s", "RECEIVED"));

        assertThat(code(() -> inquiries.answerConsultation(id, new Answer(null, "DONE"), 5))).isEqualTo("ANSWER_REQUIRED");
        inquiries.answerConsultation(id, new Answer(null, "IN_PROGRESS"), 5);
        assertThat(inquiries.answerConsultation(id, new Answer("내일 도착합니다", "DONE"), 5)).isEqualTo(1L);
        call(me, get("/api/members/me/consultations"), null).andExpect(jsonPath("$[0].consultationId").value(id))
                .andExpect(jsonPath("$[0].status").value("DONE")).andExpect(jsonPath("$[0].answer").value("내일 도착합니다"));
        call(login("user05"), get("/api/members/me/consultations"), null).andExpect(jsonPath("$[?(@.consultationId == " + id + ")]").isEmpty());
    }

    /**
     * 상담사는 전화 상담을 기록할 수 있지만 게시판 방식으로는 못 적고, 회원 없이도 적을 수 있는지 검사한다.
     * 회원과 주문이 맞지 않으면 막는지도 본다.
     */
    @Test
    void 상담사는_전화를_적고_게시판은_못적음_회원없이도_됨() {
        assertThat(code(() -> inquiries.record(new Consult("BOARD", 1L, null, "게시판", "상담사가 게시판으로 적기"), 5))).isEqualTo("INVALID_METHOD");
        assertThat(code(() -> inquiries.record(new Consult("PHONE", 1L, 3L, "남의 주문", "회원과 주문이 맞지 않음"), 5))).isEqualTo("ORDER_NOT_FOUND");
        long id = inquiries.record(new Consult("PHONE", null, null, "비회원 전화", "매장이 어디 있나요"), 5);
        assertThat(jdbc.queryForObject("SELECT created_by FROM consultation WHERE consultation_id = ?", Long.class, id)).isEqualTo(5L);
        long phone = inquiries.record(new Consult("PHONE", 2L, 3L, "결제 문의", "결제 수단을 바꾸고 싶어요"), 5);
        assertThat(inquiries.adminConsultations("OPEN", "PHONE", 2L, null, 1).get("total")).isEqualTo(1);
        assertThat(code(() -> inquiries.adminConsultations("NOPE", null, null, null, 1))).isEqualTo("INVALID_STATUS");
        assertThat(phone).isGreaterThan(id);
    }
}
