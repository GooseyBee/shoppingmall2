package com.shoppingmall.search;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

/**
 * FAQ 벡터를 메모리에 올려 두고 묻는 말과 가장 비슷한 것을 고름(◆).
 * 방법: 모든 FAQ와 코사인 유사도를 하나씩 계산(전수 비교, 정확한 최근접 이웃). FAQ는 수십 줄이라 1ms도 안 걸림.
 * 줄이 수십만 개로 늘면 HNSW 같은 근사 최근접 이웃 색인(pgvector·전용 벡터 DB)으로 바꿀 자리.
 */
@Component
public class FaqVectorIndex {

    public record Hit(long faqId, double score) {
    }

    private final Map<Long, float[]> vectors = new ConcurrentHashMap<>();

    public void put(long faqId, float[] v) {
        vectors.put(faqId, v);
    }

    public void remove(long faqId) {
        vectors.remove(faqId);
    }

    /** 색인에 든 FAQ 번호(복사본) */
    public Set<Long> ids() {
        return new HashSet<>(vectors.keySet());
    }

    public int size() {
        return vectors.size();
    }

    /** 점수가 minScore 이상인 것 중 높은 순 k개 */
    public List<Hit> nearest(float[] q, int k, double minScore) {
        List<Hit> all = new ArrayList<>();
        vectors.forEach((id, v) -> {
            double s = Vectors.cosine(q, v);
            if (s >= minScore) all.add(new Hit(id, s));
        });
        all.sort(Comparator.comparingDouble(Hit::score).reversed());
        return all.size() > k ? all.subList(0, k) : all;
    }
}
