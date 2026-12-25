package com.shoppingmall.search;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import com.shoppingmall.faq.FaqService;
import com.shoppingmall.faq.FaqService.Faq;

/**
 * 진짜 모델로: FAQ를 쓰고·고치고·숨기면 검색 색인이 따라 바뀌는지, 정책 값이 바뀌면 답 벡터를 다시 만드는지.
 * FaqService가 커밋한 뒤 도는 이벤트를 그대로 타야 해서 @Transactional을 붙이지 않고, 만든 줄은 끝에 지움
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "EMBEDDING_MODEL_DIR", matches = ".+")
class FaqIndexUpdateModelTest {

    @Autowired FaqService faqs;
    @Autowired FaqSearchService search;
    @Autowired FaqVectorIndex index;
    @Autowired JdbcTemplate jdbc;

    Long faqId;
    Long policyId;

    /** 시험마다 끝나면 만든 FAQ·배송비 정책 줄을 지우고 검색 색인을 DB와 다시 맞춘다. */
    @AfterEach
    void clean() {
        if (faqId != null) jdbc.update("DELETE FROM faq WHERE faq_id = ?", faqId);   // faq_embedding·다른 말은 CASCADE
        if (policyId != null) jdbc.update("DELETE FROM delivery_fee_policy WHERE delivery_fee_policy_id = ?", policyId);
        search.syncAll();
    }

    /** 가장 앞 번호 관리자의 번호를 돌려준다(FAQ 작성자로 씀). */
    long owner() {
        return jdbc.queryForObject("SELECT admin_id FROM admin ORDER BY admin_id LIMIT 1", Long.class);
    }

    /** 손님 말로 검색해 1위 FAQ 번호를 돌려준다. 결과가 없으면 0. */
    long top(String q) {
        var hits = search.search(q, 1).hits();
        return hits.isEmpty() ? 0 : ((Faq) hits.get(0).get("faq")).faqId();
    }

    /** FAQ를 새로 쓰면 색인에 들어가 1위로 나오고, 다른 말을 고치면 임베딩 줄이 바뀌며, 숨기면 색인에서 빠지는지 검사한다. */
    @Test
    void 쓰고_고치고_숨기면_검색이_따라감() {
        search.syncAll();
        String q = "선물 포장 해 주시나요";
        long admin = owner();
        faqId = faqs.create(new FaqService.Edit("ORDER", "선물 포장이 되나요?", "선물 포장은 주문서의 요청 사항에 적어 주시면 무료로 해 드립니다.", 9, true,
                List.of("포장해서 보내 주세요", "선물용으로 받고 싶어요")), admin);
        assertThat(index.ids()).contains(faqId);
        assertThat(top(q)).as("새 FAQ가 1위").isEqualTo(faqId);

        // 다른 말을 바꾸면 그 FAQ의 임베딩 줄도 바뀜(질문 1 + 다른 말 1 + 답 1 = 3줄)
        faqs.update(faqId, new FaqService.Edit("ORDER", "선물 포장이 되나요?", "선물 포장은 주문서의 요청 사항에 적어 주시면 무료로 해 드립니다.", 9, true,
                List.of("쇼핑백 넣어 주세요")), admin);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM faq_embedding WHERE faq_id = ?", Integer.class, faqId)).isEqualTo(3);
        assertThat(jdbc.queryForList("SELECT embedding_source_text FROM faq_embedding WHERE faq_id = ?", String.class, faqId)).contains("쇼핑백 넣어 주세요");

        // 숨기면 색인에서 빠져 검색에 안 나옴
        faqs.update(faqId, new FaqService.Edit("ORDER", "선물 포장이 되나요?", "선물 포장은 주문서의 요청 사항에 적어 주시면 무료로 해 드립니다.", 9, false, null), admin);
        assertThat(index.ids()).doesNotContain(faqId);
        assertThat(top(q)).isNotEqualTo(faqId);
    }

    /** 화면을 거치지 않고 SQL로 다른 말을 넣어도, 1분마다 도는 확인(syncIfChanged)에서 색인을 맞추는지 검사한다. */
    @Test
    void 화면_밖에서_DB로_다른_말이_바뀌어도_1분_확인에서_색인을_맞춤() {
        search.syncAll();
        long admin = owner();
        faqId = faqs.create(new FaqService.Edit("ORDER", "선물 포장이 되나요?", "선물 포장은 주문서의 요청 사항에 적어 주시면 무료로 해 드립니다.", 9, true, List.of()), admin);
        int before = jdbc.queryForObject("SELECT COUNT(*) FROM faq_embedding WHERE faq_id = ?", Integer.class, faqId);
        // 이벤트 없이 SQL로 바로 넣음(시드·다른 서버처럼)
        jdbc.update("INSERT INTO faq_similar_question (faq_id, similar_question_text) VALUES (?, '쇼핑백에 담아 주세요')", faqId);
        search.syncIfChanged();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM faq_embedding WHERE faq_id = ?", Integer.class, faqId)).isEqualTo(before + 1);
    }

    /** 답에 채워 넣는 정책 값(기본 배송비)이 바뀌면 답 벡터를 다시 만드는지 검사한다. */
    @Test
    void 정책_값이_바뀌면_답_벡터를_다시_만듦() {
        search.syncAll();
        String before = jdbc.queryForObject("SELECT embedding_source_hash FROM faq_embedding e JOIN faq f USING (faq_id) WHERE f.faq_question = '배송비는 얼마인가요?' AND e.embedding_source_text LIKE '배송비는 얼마인가요?%기본 배송비%'", String.class);
        search.syncIfChanged();   // 안 바뀌었으면 그대로
        // 지금 시작하는 배송비 정책을 새로 넣음(시험용, 끝에 지움)
        var cur = jdbc.queryForMap("SELECT base_delivery_fee_amount a, free_delivery_standard_amount b FROM delivery_fee_policy WHERE policy_start_at <= NOW() ORDER BY policy_start_at DESC LIMIT 1");
        jdbc.update("INSERT INTO delivery_fee_policy (policy_start_at, base_delivery_fee_amount, free_delivery_standard_amount) VALUES (?,?,?)",
                LocalDateTime.now().minusSeconds(1).withNano(0), ((Number) cur.get("a")).intValue() + 500, cur.get("b"));
        policyId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        search.syncIfChanged();
        String after = jdbc.queryForObject("SELECT embedding_source_hash FROM faq_embedding e JOIN faq f USING (faq_id) WHERE f.faq_question = '배송비는 얼마인가요?' AND e.embedding_source_text LIKE '배송비는 얼마인가요?%기본 배송비%'", String.class);
        assertThat(after).as("답에 채워 넣는 배송비가 바뀌어 답 벡터를 새로 만듦").isNotEqualTo(before);
    }
}
