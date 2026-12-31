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
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.shoppingmall.faq.FaqService;
import com.shoppingmall.faq.FaqService.Faq;

import lombok.RequiredArgsConstructor;

/**
 * FAQ 유사 검색(◆ 2026-12-24 사용자 "유사성검사 할수있는 기능 vector search, embedding").
 * 흐름: FAQ 질문 + 같은 뜻 다른 말(V61) + 답 → 글마다 임베딩 → faq_embedding 표에 저장 + 메모리 색인(FAQ마다 순위용·통과용 평균 벡터, FaqVectorIndex).
 *       묻는 말 → 임베딩 → FAQ 평균 벡터와 코사인으로 순위 → 점수가 기준(minScore, 모델마다 다름) 넘는 것만. 근거는 docs/implementation/AI에이전트/유사검색_실험기록.md
 * 다시 만들기: 글의 SHA-256 해시가 바뀌었거나 모델이 바뀐 FAQ만(서버 켤 때 + FAQ를 고친 직후). 숨긴 FAQ는 색인에서 뺌.
 * 모델이 꺼져 있으면 FaqService의 낱말 검색으로 대신함 → 화면은 같은 API를 씀.
 */
@Service
@RequiredArgsConstructor
public class FaqSearchService {

    private static final Logger log = LoggerFactory.getLogger(FaqSearchService.class);

    /** 검색 결과: 쓴 방법(VECTOR 또는 KEYWORD)과 찾은 FAQ 목록(FAQ, 점수). */
    public record Result(String mode, List<Map<String, Object>> hits) {
    }

    private final FaqService faqs;
    private final EmbeddingService embeddings;
    private final FaqVectorIndex index;
    private final JdbcTemplate jdbc;

    /**
     * 이 점수 아래면 "비슷한 답 없음"(◆). 비워 두면 모델마다 시험 세트 조정용(dev)으로 고른 값을 씀(유사검색_실험기록.md 9차).
     * 모델이 다르면 점수 크기도 달라 기준을 따로 둠
     */
    @Value("${search.faq.min-score:}")
    private String minScoreSetting;
    static final Map<String, Double> MIN_SCORE_BY_MODEL = Map.of("multilingual-e5-small", 0.904, "multilingual-e5-base", 0.896);

    /** 지금 검색 방법(9차, 정확도 기록표에 적힘). 방법을 바꾸면 이것도 바꿈 */
    static final String METHOD = "평균(질문+다른 말)";

    /** "비슷한 답 없음" 기준 점수를 돌려준다. 설정 값이 있으면 그것을, 없으면 모델별 값(모르는 모델은 0.9)을 쓴다. */
    public double minScore() {
        if (minScoreSetting != null && !minScoreSetting.isBlank()) return Double.parseDouble(minScoreSetting.strip());
        return MIN_SCORE_BY_MODEL.getOrDefault(embeddings.modelName(), 0.9);
    }

    /** 정확도 기록표에 적는 이름: 모델 + 방법 */
    public String method() {
        return embeddings.modelName().replace("multilingual-", "") + " / " + METHOD;
    }

    /** 묻는 말 q로 비슷한 FAQ를 k개까지 찾는다. 임베딩이 꺼져 있거나, 낱말 하나로 물어 벡터로 못 찾으면 낱말 검색으로 대신한다. */
    public Result search(String q, int k) {
        String t = q == null ? "" : q.strip();
        if (t.isEmpty()) return new Result(mode(), List.of());
        if (t.length() > 200) t = t.substring(0, 200);
        if (!embeddings.on()) {
            return new Result("KEYWORD", faqs.keywordSearch(t, k).stream().map(f -> hit(f, null)).toList());
        }
        List<Map<String, Object>> hits = new ArrayList<>();
        for (var h : index.nearest(embeddings.query(t), k, minScore(), false)) {
            Faq f = faqs.shownOne(h.faqId());
            if (f != null) hits.add(hit(f, Math.round(h.score() * 1000) / 1000.0));
        }
        // 낱말 하나("언제", "환불")는 벡터가 흐려 모든 FAQ가 기준 아래로 나옴 → 낱말 검색으로 대신(◆ 2026-12-24 사용자 "언제라고 쳐도 아무것도안나옴").
        // 문장은 그대로 "답 없음"(상관없는 말을 거르는 몫을 지키려고)
        if (hits.isEmpty() && !t.contains(" "))
            return new Result("KEYWORD", faqs.keywordSearch(t, k).stream().map(f -> hit(f, null)).toList());
        return new Result("VECTOR", hits);
    }

    /** 지금 검색 방법을 돌려준다(임베딩이 켜져 있으면 VECTOR, 아니면 KEYWORD). */
    public String mode() {
        return embeddings.on() ? "VECTOR" : "KEYWORD";
    }

    /** FAQ와 점수를 화면에 보낼 한 줄(faq, score)로 묶는다. */
    private static Map<String, Object> hit(Faq f, Double score) {
        var m = new LinkedHashMap<String, Object>();
        m.put("faq", f);
        m.put("score", score);
        return m;
    }

    // ───────── 색인 맞추기 ─────────

    /** 서버가 켜지면 보이는 FAQ 전부의 색인을 맞추고, 숨겼거나 없어진 FAQ는 색인에서 뺀다. 지금 "바뀜 표시"도 기억해 둔다. */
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
        lastSignature = signature();
        log.info("FAQ 색인: {}개(새로 만든 임베딩 {}개, {}ms)", index.size(), made, System.currentTimeMillis() - t);
    }

    /** 마지막으로 색인을 맞출 때의 "바뀜 표시"(정책 값 + FAQ·다른 말 표의 줄 수·마지막 수정 시각) */
    private volatile String lastSignature;

    /**
     * 정책 값(배송비 등, 답 글에 채워 넣음)과 FAQ·같은 뜻 다른 말 표가 바뀌었는지 알아보는 값.
     * 화면에서 고치면 이벤트로 바로 맞추지만, 다른 서버·시험·SQL로 DB가 바뀐 경우는 이벤트가 없어 이 값으로 잡음
     */
    String signature() {
        var t = jdbc.queryForMap("SELECT (SELECT CONCAT(COUNT(*), '/', IFNULL(MAX(updated_at), ''), '/', IFNULL(SUM(faq_id), 0)) FROM faq) f, "
                + "(SELECT CONCAT(COUNT(*), '/', IFNULL(MAX(updated_at), ''), '/', IFNULL(SUM(faq_similar_question_id), 0)) FROM faq_similar_question) s");
        return faqs.policyValues() + "|" + t.get("f") + "|" + t.get("s");
    }

    /**
     * 정책 값이나 FAQ 표가 바뀌었으면 색인을 다시 맞춤(1분마다 ◆).
     * - 정책은 "언제부터" 줄을 미리 넣어 두는 방식이라 저장할 때가 아니라 시작 시각이 지나는 순간 바뀜 → 시간으로 확인
     * - FAQ·다른 말이 화면 밖(다른 서버, 시험, SQL)에서 바뀐 경우(2026-12-24 화면에서 옛 색인으로 틀린 답이 나온 일)
     * 안 바뀌었으면 작은 조회 6개뿐. 바뀐 글만 다시 임베딩함(해시)
     */
    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    public void syncIfChanged() {
        if (!embeddings.on() || lastSignature == null) return;
        if (!signature().equals(lastSignature)) {
            log.info("정책 값이나 FAQ가 바뀌어 FAQ 색인을 다시 맞춤");
            syncAll();
        }
    }

    /** FAQ를 고친 뒤(커밋된 다음) 그 FAQ만 다시 맞춤 */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onChanged(FaqService.FaqChanged e) {
        if (!embeddings.on()) return;
        Faq f = faqs.shownOne(e.faqId());
        if (f == null) index.remove(e.faqId());
        else sync(f);
    }

    /**
     * FAQ 하나의 글(질문 + 같은 뜻 다른 말)마다 벡터 한 줄. 저장된 줄의 해시·모델이 맞으면 그대로 쓰고, 없는 글만 새로 임베딩,
     * 더는 안 쓰는 글의 줄은 지움. 새로 만든 게 있으면 true
     */
    boolean sync(Faq f) {
        // 질문·같은 뜻 다른 말은 "query: "(질문끼리 대칭 비교), 답은 "passage: 질문+답"(문서). 실험기록 1~3차
        List<String[]> texts = new ArrayList<>();   // {앞말, 글}
        texts.add(new String[]{"query", f.question()});
        for (String t : f.similarQuestions()) if (!t.equals(f.question())) texts.add(new String[]{"query", t});
        texts.add(new String[]{"passage", f.question() + "\n" + f.answer()});
        Map<String, float[]> saved = new HashMap<>();
        for (var r : jdbc.queryForList("SELECT embedding_model_name, embedding_source_hash, embedding_vector FROM faq_embedding WHERE faq_id = ?", f.faqId()))
            if (embeddings.modelName().equals(r.get("embedding_model_name"))) saved.put((String) r.get("embedding_source_hash"), Vectors.fromBytes((byte[]) r.get("embedding_vector")));
        List<float[]> questions = new ArrayList<>();
        float[] answer = null;
        Set<String> keep = new HashSet<>();
        boolean made = false;
        LocalDateTime now = LocalDateTime.now().withNano(0);
        for (String[] t : texts) {
            String hash = sha256(t[0] + ":" + t[1]);
            if (!keep.add(hash)) continue;
            float[] v = saved.get(hash);
            if (v == null) {
                v = t[0].equals("query") ? embeddings.query(t[1]) : embeddings.passage(t[1]);
                String src = t[1].length() > 200 ? t[1].substring(0, 200) : t[1];
                jdbc.update("INSERT INTO faq_embedding (faq_id, embedding_model_name, embedding_dimension, embedding_vector, embedding_source_hash, embedding_source_text, created_at, updated_at) "
                                + "VALUES (?,?,?,?,?,?,?,?) ON DUPLICATE KEY UPDATE embedding_model_name = VALUES(embedding_model_name), embedding_dimension = VALUES(embedding_dimension), "
                                + "embedding_vector = VALUES(embedding_vector), updated_at = VALUES(updated_at)",
                        f.faqId(), embeddings.modelName(), v.length, Vectors.toBytes(v), hash, src, now, now);
                made = true;
            }
            if (t[0].equals("query")) questions.add(v);
            else answer = v;
        }
        for (var r : jdbc.queryForList("SELECT faq_embedding_id, embedding_source_hash, embedding_model_name FROM faq_embedding WHERE faq_id = ?", f.faqId()))
            if (!keep.contains((String) r.get("embedding_source_hash")) || !embeddings.modelName().equals(r.get("embedding_model_name")))
                jdbc.update("DELETE FROM faq_embedding WHERE faq_embedding_id = ?", r.get("faq_embedding_id"));
        // 순위·통과 모두 질문·다른 말 벡터의 평균(9차: FAQ 180개에서 조정용 세트로 고른 방법 B. 답 벡터는 저장만 하고 점수에는 안 씀,
        // 예전 방법(가운데 빼기 + 답 포함 통과)으로 돌아갈 때 다시 쓸 수 있게 둠)
        index.put(f.faqId(), Vectors.mean(questions));
        return made;
    }

    /** 글을 SHA-256 해시(16진수 글)로 바꿔 돌려준다. 글이 바뀌었는지 알아보는 데 쓴다. */
    static String sha256(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(d);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
