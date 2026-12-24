package com.shoppingmall.search;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.*;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.shoppingmall.faq.FaqService;
import com.shoppingmall.faq.FaqService.Faq;

import lombok.RequiredArgsConstructor;

/**
 * FAQ 유사 검색(◆ 2026-12-24 사용자 "유사성검사 할수있는 기능 vector search, embedding").
 * 흐름: FAQ 질문 → 임베딩 → faq_embedding 표에 저장 + 메모리 색인.
 *       묻는 말 → 임베딩 → 코사인 유사도 높은 순 → 점수 기준(minScore) 넘는 것만.
 * 다시 만들기: 글의 SHA-256 해시가 바뀌었거나 모델이 바뀐 FAQ만(서버 켤 때 + FAQ를 고친 직후). 숨긴 FAQ는 색인에서 뺌.
 * 모델이 꺼져 있으면 FaqService의 낱말 검색으로 대신함 → 화면은 같은 API를 씀.
 */
@Service
@RequiredArgsConstructor
public class FaqSearchService {

    private static final Logger log = LoggerFactory.getLogger(FaqSearchService.class);

    public record Result(String mode, List<Map<String, Object>> hits) {
    }

    private final FaqService faqs;
    private final EmbeddingService embeddings;
    private final FaqVectorIndex index;
    private final JdbcTemplate jdbc;

    /** 이 점수 아래면 "비슷한 답 없음"(◆, e5-small로 우리 FAQ에 맞춰 본 값: 맞힌 것 최저 0.858. 기술정리 문서) */
    @Value("${search.faq.min-score:0.855}")
    private double minScore;

    public Result search(String q, int k) {
        String t = q == null ? "" : q.strip();
        if (t.isEmpty()) return new Result(mode(), List.of());
        if (t.length() > 200) t = t.substring(0, 200);
        if (!embeddings.on()) {
            return new Result("KEYWORD", faqs.keywordSearch(t, k).stream().map(f -> hit(f, null)).toList());
        }
        List<Map<String, Object>> hits = new ArrayList<>();
        for (var h : index.nearest(embeddings.query(t), k, minScore)) {
            Faq f = faqs.shownOne(h.faqId());
            if (f != null) hits.add(hit(f, Math.round(h.score() * 1000) / 1000.0));
        }
        return new Result("VECTOR", hits);
    }

    public String mode() {
        return embeddings.on() ? "VECTOR" : "KEYWORD";
    }

    private static Map<String, Object> hit(Faq f, Double score) {
        var m = new LinkedHashMap<String, Object>();
        m.put("faq", f);
        m.put("score", score);
        return m;
    }

    // ───────── 색인 맞추기 ─────────

    @EventListener(ApplicationReadyEvent.class)
    public void syncAll() {
        if (!embeddings.on()) return;
        long t = System.currentTimeMillis();
        int made = 0;
        Set<Long> shown = new HashSet<>();
        for (Faq f : faqs.shown(null)) {
            shown.add(f.faqId());
            if (sync(f)) made++;
        }
        for (Long id : index.ids()) if (!shown.contains(id)) index.remove(id);
        log.info("FAQ 색인: {}개(새로 만든 임베딩 {}개, {}ms)", index.size(), made, System.currentTimeMillis() - t);
    }

    /** FAQ를 고친 뒤(커밋된 다음) 그 FAQ만 다시 맞춤 */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onChanged(FaqService.FaqChanged e) {
        if (!embeddings.on()) return;
        Faq f = faqs.shownOne(e.faqId());
        if (f == null) index.remove(e.faqId());
        else sync(f);
    }

    /** 저장된 임베딩이 지금 글·모델과 맞으면 그대로 쓰고, 아니면 새로 만들어 저장. 새로 만들었으면 true */
    boolean sync(Faq f) {
        // 질문끼리 비교(e5 "query: " 대칭): 질문+답을 넣은 것보다 우리 FAQ에서 더 잘 맞음(10개 중 8 vs 7, 기술정리 문서 실험)
        String text = f.question();
        String hash = sha256("query:" + text);
        var row = jdbc.queryForList("SELECT embedding_model_name, embedding_source_hash, embedding_vector FROM faq_embedding WHERE faq_id = ?", f.faqId());
        if (!row.isEmpty() && EmbeddingService.MODEL_NAME.equals(row.get(0).get("embedding_model_name")) && hash.equals(row.get(0).get("embedding_source_hash"))) {
            index.put(f.faqId(), Vectors.fromBytes((byte[]) row.get(0).get("embedding_vector")));
            return false;
        }
        float[] v = embeddings.query(text);
        LocalDateTime now = LocalDateTime.now().withNano(0);
        jdbc.update("INSERT INTO faq_embedding (faq_id, embedding_model_name, embedding_dimension, embedding_vector, embedding_source_hash, created_at, updated_at) "
                        + "VALUES (?,?,?,?,?,?,?) ON DUPLICATE KEY UPDATE embedding_model_name = VALUES(embedding_model_name), embedding_dimension = VALUES(embedding_dimension), "
                        + "embedding_vector = VALUES(embedding_vector), embedding_source_hash = VALUES(embedding_source_hash), updated_at = VALUES(updated_at)",
                f.faqId(), EmbeddingService.MODEL_NAME, v.length, Vectors.toBytes(v), hash, now, now);
        index.put(f.faqId(), v);
        return true;
    }

    static String sha256(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(d);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
