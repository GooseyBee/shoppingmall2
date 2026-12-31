package com.shoppingmall.search;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.shoppingmall.faq.FaqService.Faq;

/**
 * 진짜 임베딩 모델로 하는 시험(모델 폴더 EMBEDDING_MODEL_DIR이 있을 때만 돎. 모델 파일은 저장소에 없음).
 * 시험 세트 src/test/resources/search/faq-eval.tsv(상관있는 말 + 상관없는 말, dev/test 반씩. 줄 수는 파일 참고)를 실제 검색 경로로 돌림.
 * 성공 = 상관있는 말은 1위가 맞는 FAQ, 상관없는 말은 결과 없음. 수치는 docs/implementation/AI에이전트/유사검색_실험기록.md
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "EMBEDDING_MODEL_DIR", matches = ".+")
class FaqEmbeddingModelTest {

    @Autowired FaqSearchService search;
    @Autowired EmbeddingService embeddings;

    /** 시험 세트 전체를 실제 검색 경로로 돌려 dev·test 각각 70% 이상 맞히는지 검사하고, 결과를 정확도 기록에 더한다. */
    @Test
    void 시험_세트_전체() throws IOException {
        assertThat(embeddings.on()).isTrue();
        search.syncAll();
        int[] ok = new int[4], all = new int[4];   // [dev 상관있음, dev 상관없음, test 상관있음, test 상관없음]
        int[] top3 = new int[2];                    // 화면은 3개를 보여 주므로 정답이 3위 안에 든 수 [dev, test] (상관있는 말만)
        try (var r = new BufferedReader(new InputStreamReader(getClass().getResourceAsStream("/search/faq-eval.tsv"), StandardCharsets.UTF_8))) {
            for (String l; (l = r.readLine()) != null; ) {
                if (l.isBlank() || l.startsWith("#")) continue;
                String[] p = l.split("\t");
                Set<String> expect = p[1].equals("-") ? Set.of() : Set.of(p[1].split("\\|"));
                int slot = (p[0].equals("dev") ? 0 : 2) + (expect.isEmpty() ? 1 : 0);
                var hits = search.search(p[2], 3).hits();   // 1위는 k=1일 때와 같음(순위를 매긴 뒤 자름)
                String got = hits.isEmpty() ? null : ((Faq) hits.get(0).get("faq")).question();
                all[slot]++;
                if (!expect.isEmpty() && hits.stream().anyMatch(h -> expect.contains(((Faq) h.get("faq")).question()))) top3[slot / 2]++;
                if (expect.isEmpty() ? got == null : got != null && expect.contains(got)) ok[slot]++;
                else System.out.printf("[유사검색] 틀림 %s %-24s 기대 %s, 나옴 %s %s%n", p[0], p[2], expect.isEmpty() ? "(없음)" : String.join(" 또는 ", expect), got == null ? "(없음)" : got, hits.isEmpty() ? "" : hits.get(0).get("score"));
            }
        }
        System.out.printf("[유사검색] dev 맞힘 %d/%d 거름 %d/%d | test 맞힘 %d/%d 거름 %d/%d | 3위 안 dev %d/%d test %d/%d%n", ok[0], all[0], ok[1], all[1], ok[2], all[2], ok[3], all[3], top3[0], all[0], top3[1], all[2]);
        int lines = all[0] + all[1] + all[2] + all[3];
        AccuracyLog.record(lines + "줄(조정" + (all[0] + all[1]) + "/확인" + (all[2] + all[3]) + ")", search.method(), search.minScore(),
                new int[]{ok[0], all[0], ok[1], all[1], ok[2], all[2], ok[3], all[3]}, "3위 안 확인 " + top3[1] + "/" + all[2] + " 조정 " + top3[0] + "/" + all[0] + ". " + System.getenv().getOrDefault("ACCURACY_MEMO", "시험 실행"));
        // 바닥선(◆): 확인용·조정용 각각 70% 이상(438줄 세트 실측 확인용 79%, 2026-12-24 10차)(지금 실측은 docs/implementation/AI에이전트/유사검색_정리.md 그래프). 정확도를 떨어뜨리는 바꿈을 막는 선
        assertThat(ok[2] + ok[3]).isGreaterThanOrEqualTo((int) Math.ceil((all[2] + all[3]) * 0.7));
        assertThat(ok[0] + ok[1]).isGreaterThanOrEqualTo((int) Math.ceil((all[0] + all[1]) * 0.7));
    }

    /** 낱말 하나("언제")는 벡터 검색이 못 찾으면 낱말 검색으로 대신하고, 문장은 벡터 검색 그대로인지 검사한다. */
    @Test
    void 낱말_하나는_벡터가_못_찾으면_낱말_검색으로_대신함() {
        // 사용자 "언제라고 쳐도 아무것도안나옴"(2026-12-24)
        var r = search.search("언제", 3);
        assertThat(r.mode()).isEqualTo("KEYWORD");
        assertThat(r.hits()).isNotEmpty().allSatisfy(h -> assertThat(((Faq) h.get("faq")).question()).contains("언제"));
        // 문장은 그대로 "답 없음"이 될 수 있음(상관없는 말 거르기)
        assertThat(search.search("노래 한 곡 불러 줘", 3).mode()).isEqualTo("VECTOR");
    }
}
