package com.shoppingmall.search;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.*;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.shoppingmall.faq.FaqService.Faq;

/**
 * 진짜 임베딩 모델로 하는 시험(모델 폴더 EMBEDDING_MODEL_DIR이 있을 때만 돎. 모델 파일은 저장소에 없음).
 * 시험 세트 src/test/resources/search/faq-eval.tsv(60줄: 상관있는 말 48 + 상관없는 말 12, dev/test 반씩)를 실제 검색 경로로 돌림.
 * 성공 = 상관있는 말은 1위가 맞는 FAQ, 상관없는 말은 결과 없음. 수치는 docs/구현/AI에이전트/유사검색_실험기록.md
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "EMBEDDING_MODEL_DIR", matches = ".+")
class FaqEmbeddingModelTest {

    @Autowired FaqSearchService search;
    @Autowired EmbeddingService embeddings;

    @Test
    void 시험_세트_60줄() throws IOException {
        assertThat(embeddings.on()).isTrue();
        search.syncAll();
        int[] ok = new int[4], all = new int[4];   // [dev 상관있음, dev 상관없음, test 상관있음, test 상관없음]
        try (var r = new BufferedReader(new InputStreamReader(getClass().getResourceAsStream("/search/faq-eval.tsv"), StandardCharsets.UTF_8))) {
            for (String l; (l = r.readLine()) != null; ) {
                if (l.isBlank() || l.startsWith("#")) continue;
                String[] p = l.split("\t");
                long expect = Long.parseLong(p[1]);
                int slot = (p[0].equals("dev") ? 0 : 2) + (expect == 0 ? 1 : 0);
                var hits = search.search(p[2], 1).hits();
                long got = hits.isEmpty() ? 0 : ((Faq) hits.get(0).get("faq")).faqId();
                all[slot]++;
                if (got == expect) ok[slot]++;
                else System.out.printf("[유사검색] 틀림 %s %-24s 기대 %d, 나옴 %d %s%n", p[0], p[2], expect, got, hits.isEmpty() ? "" : hits.get(0).get("score"));
            }
        }
        System.out.printf("[유사검색] dev 맞힘 %d/%d 거름 %d/%d | test 맞힘 %d/%d 거름 %d/%d%n", ok[0], all[0], ok[1], all[1], ok[2], all[2], ok[3], all[3]);
        int lines = all[0] + all[1] + all[2] + all[3];
        AccuracyLog.record(lines + "줄(조정" + (all[0] + all[1]) + "/확인" + (all[2] + all[3]) + ")", FaqSearchService.METHOD, search.minScore(),
                new int[]{ok[0], all[0], ok[1], all[1], ok[2], all[2], ok[3], all[3]}, System.getenv().getOrDefault("ACCURACY_MEMO", "시험 실행"));
        // 바닥선(◆): 확인용(test) 30줄 중 25줄 이상. 지금 실측은 실험기록 참고
        assertThat(ok[2] + ok[3]).isGreaterThanOrEqualTo(25);
        assertThat(ok[0] + ok[1]).isGreaterThanOrEqualTo(25);
    }
}
