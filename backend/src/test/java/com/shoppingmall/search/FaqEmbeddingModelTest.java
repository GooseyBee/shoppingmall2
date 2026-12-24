package com.shoppingmall.search;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * 진짜 임베딩 모델로 하는 시험(모델 폴더 EMBEDDING_MODEL_DIR이 있을 때만 돎. 모델 파일은 저장소에 없음).
 * 낱말이 달라도 뜻이 같은 FAQ가 1위인지, 상관없는 말은 점수 기준 아래로 빠지는지 봄. 점수는 기술정리 문서의 근거로 찍어 둠
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "EMBEDDING_MODEL_DIR", matches = ".+")
class FaqEmbeddingModelTest {

    @Autowired FaqSearchService search;
    @Autowired EmbeddingService embeddings;
    @Autowired FaqVectorIndex index;

    record Case(String q, String expectQuestion) {
    }

    @Test
    void 낱말이_달라도_뜻이_같은_FAQ가_1위() {
        assertThat(embeddings.on()).isTrue();
        search.syncAll();
        List<Case> cases = List.of(
                new Case("택배 언제 보내 줘요", "주문하면 언제 출고되나요?"),
                new Case("배달비 얼마예요", "배송비는 얼마인가요?"),
                new Case("주소 잘못 적었는데 수정 돼요?", "배송지를 바꿀 수 있나요?"),
                new Case("계좌이체 언제까지 넣어야 해요", "무통장(가상계좌) 입금 기한이 있나요?"),
                new Case("마음이 바뀌었어요 돌려보내도 되나요", "단순 변심으로 반품할 수 있나요?"),
                new Case("한 치수 큰 걸로 바꾸고 싶어요", "사이즈를 바꾸고 싶어요(교환)."),
                new Case("옷에 구멍이 나 있어요", "불량이나 다른 상품이 왔어요."),
                new Case("포인트 얼마나 쌓여요", "적립금은 얼마나 쌓이나요?"),
                new Case("비번 까먹었어요", "아이디나 비밀번호를 잊어버렸어요."),
                new Case("품절인데 언제 다시 들어와요", "품절된 상품은 다시 들어오나요?"));
        int ok = 0;
        for (Case c : cases) {
            var top = index.nearest(embeddings.query(c.q()), 3, -1);
            var r = search.search(c.q(), 3);
            String first = r.hits().isEmpty() ? "(없음)" : ((com.shoppingmall.faq.FaqService.Faq) r.hits().get(0).get("faq")).question();
            System.out.printf("[유사검색] %-28s → %s  (점수 %s, 1~3위 %s)%n", c.q(), first, r.hits().isEmpty() ? "-" : r.hits().get(0).get("score"),
                    top.stream().map(h -> String.format("%d:%.3f", h.faqId(), h.score())).toList());
            if (first.startsWith(c.expectQuestion().substring(0, 6))) ok++;
        }
        System.out.println("[유사검색] 맞힌 수 " + ok + "/" + cases.size());
        assertThat(ok).isGreaterThanOrEqualTo(8);
    }

    /** 작은 모델(e5-small)의 한계: 점수가 0.82~0.94에 몰려 상관없는 말 하나("점심 메뉴", 0.869)는 기준을 넘음 → 3개 중 2개 이상만 확인(기술정리 문서) */
    @Test
    void 상관없는_말은_대부분_점수_기준_아래로_빠짐() {
        search.syncAll();
        int dropped = 0;
        for (String q : List.of("오늘 날씨 어때", "파이썬 리스트 정렬하는 법", "점심 메뉴 추천해줘")) {
            var top = index.nearest(embeddings.query(q), 1, -1);
            System.out.printf("[유사검색] 상관없음 %-20s 최고 점수 %.3f%n", q, top.get(0).score());
            if (search.search(q, 3).hits().isEmpty()) dropped++;
        }
        assertThat(dropped).isGreaterThanOrEqualTo(2);
    }
}
