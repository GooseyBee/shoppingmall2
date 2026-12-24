package com.shoppingmall.search;

import java.util.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.shoppingmall.faq.FaqService;

/** 임베딩 방법 비교 실험(EMBED_EXPERIMENT=1 + 모델 폴더가 있을 때만). 결과는 docs/구현/기술정리_FAQ_유사검색.md "실험" 표 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "EMBED_EXPERIMENT", matches = "1")
class EmbeddingExperimentTest {
    @Autowired EmbeddingService e;
    @Autowired FaqService faqs;

    static double margin(float[] q, List<float[][]> vecs) {
        double top = -9, sum = 0;
        for (var v : vecs) { double s = Math.max(Vectors.cosine(q, v[0]), Vectors.cosine(q, v[1])); top = Math.max(top, s); sum += s; }
        return top - sum / vecs.size();
    }

    @Test
    void run() {
        var list = faqs.shown(null);
        Map<String, String> cases = new LinkedHashMap<>();
        cases.put("택배 언제 보내 줘요", "주문하면"); cases.put("배달비 얼마예요", "배송비는"); cases.put("주소 잘못 적었는데 수정 돼요?", "배송지를");
        cases.put("계좌이체 언제까지 넣어야 해요", "무통장"); cases.put("마음이 바뀌었어요 돌려보내도 되나요", "단순 변심"); cases.put("한 치수 큰 걸로 바꾸고 싶어요", "사이즈를");
        cases.put("옷에 구멍이 나 있어요", "불량이나"); cases.put("포인트 얼마나 쌓여요", "적립금은"); cases.put("비번 까먹었어요", "아이디나"); cases.put("품절인데 언제 다시 들어와요", "품절된");
        List<String> junk = List.of("오늘 날씨 어때", "파이썬 리스트 정렬하는 법", "점심 메뉴 추천해줘");
        String[] modes = {"P:q+a", "Q:q", "P:q", "MAX(Q:q,P:q+a)"};
        for (String mode : modes) {
            List<float[][]> vecs = new ArrayList<>();
            for (var f : list) {
                float[] a = switch (mode) { case "P:q+a", "MAX(Q:q,P:q+a)" -> e.passage(f.question() + "\n" + f.answer()); case "Q:q" -> e.query(f.question()); default -> e.passage(f.question()); };
                float[] b = mode.startsWith("MAX") ? e.query(f.question()) : a;
                vecs.add(new float[][]{a, b});
            }
            int ok = 0; double minRight = 9, maxJunk = -9, maxWrongTop = -9;
            for (var c : cases.entrySet()) {
                float[] q = e.query(c.getKey());
                int best = -1; double bs = -9;
                for (int i = 0; i < list.size(); i++) { double s = Math.max(Vectors.cosine(q, vecs.get(i)[0]), Vectors.cosine(q, vecs.get(i)[1])); if (s > bs) { bs = s; best = i; } }
                boolean right = list.get(best).question().startsWith(c.getValue());
                if (right) { ok++; minRight = Math.min(minRight, bs); } else maxWrongTop = Math.max(maxWrongTop, bs);
            }
            for (String j : junk) { float[] q = e.query(j); for (var v : vecs) maxJunk = Math.max(maxJunk, Math.max(Vectors.cosine(q, v[0]), Vectors.cosine(q, v[1]))); }
            // 상대 점수: 1위 - 평균
            StringBuilder rel = new StringBuilder();
            for (var c : cases.entrySet()) rel.append(String.format("%.3f ", margin(e.query(c.getKey()), vecs)));
            rel.append("| 상관없음 ");
            for (String j : junk) rel.append(String.format("%.3f ", margin(e.query(j), vecs)));
            System.out.println("[실험]   1위-평균: " + rel);
            System.out.printf("[실험] %-16s 맞힘 %d/10, 맞힌 것 최저 %.3f, 틀린 1위 최고 %.3f, 상관없는 말 최고 %.3f%n", mode, ok, minRight, maxWrongTop, maxJunk);
        }
    }
}
