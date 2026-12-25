package com.shoppingmall.search;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

/**
 * FAQ 벡터를 메모리에 올려 두고 묻는 말과 가장 비슷한 것을 고름(◆).
 * 방법: 모든 FAQ와 코사인 유사도를 하나씩 계산(전수 비교, 정확한 최근접 이웃). FAQ는 수십 줄이라 1ms도 안 걸림.
 * 줄이 수십만 개로 늘면 HNSW 같은 근사 최근접 이웃 색인(pgvector·전용 벡터 DB)으로 바꿀 자리.
 *
 * 점수 두 가지(유사검색_실험기록.md 3차, 확인용 세트 맞힘 20→23/24, 거름 4→5/6):
 * - 순위(rank): FAQ 대표 벡터들의 평균(가운데)을 묻는 말·FAQ 양쪽에서 빼고 코사인. 작은 모델은 모든 벡터가 한쪽으로 몰려 점수가 0.82~0.94에
 *   뭉치는데, 가운데를 빼면 FAQ끼리 다른 부분만 남아 1위를 더 잘 가림. FAQ가 3개 미만이면 가운데가 의미 없어 그냥 코사인
 * - 통과(accept): 1~k위로 고른 FAQ를 내보낼지는 빼지 않은 코사인(답 글까지 넣은 벡터)으로 점수 기준과 비교. 가운데를 뺀 점수는
 *   FAQ 구성에 따라 크기가 흔들려 기준으로 쓰기 어려움
 */
@Component
public class FaqVectorIndex {

    /** 검색 결과 한 줄(FAQ 번호, 점수). */
    public record Hit(long faqId, double score) {
    }

    /** 색인에 든 FAQ 하나의 벡터 두 개(순위용 rank, 통과 판정용 accept). */
    private record Entry(float[] rank, float[] accept) {
    }

    static final int CENTER_MIN = 3;

    private final Map<Long, Entry> vectors = new ConcurrentHashMap<>();
    /** 가운데 벡터(색인이 바뀌면 다시 계산) */
    private volatile float[] mid;

    /** 순위·통과에 같은 벡터를 씀 */
    public void put(long faqId, float[] v) {
        put(faqId, v, v);
    }

    /** FAQ 하나의 순위용·통과용 벡터를 따로 넣는다(이미 있으면 바꿈). 가운데 벡터는 다시 계산하게 비운다. */
    public void put(long faqId, float[] rank, float[] accept) {
        vectors.put(faqId, new Entry(rank, accept));
        mid = null;
    }

    /** FAQ 하나를 색인에서 뺀다. 가운데 벡터는 다시 계산하게 비운다. */
    public void remove(long faqId) {
        vectors.remove(faqId);
        mid = null;
    }

    /** 색인에 든 FAQ 번호(복사본) */
    public Set<Long> ids() {
        return new HashSet<>(vectors.keySet());
    }

    /** 색인에 든 FAQ 개수를 돌려준다. */
    public int size() {
        return vectors.size();
    }

    /** 가운데 빼기를 쓰는 순위(3차 방법) */
    public List<Hit> nearest(float[] q, int k, double minScore) {
        return nearest(q, k, minScore, true);
    }

    /**
     * 순위로 높은 순 k개를 고르고, 그중 통과 점수가 minScore 이상인 것만(점수는 통과 점수).
     * center=false면 가운데를 빼지 않은 코사인으로 순위를 매김(9차: FAQ 180개에서는 빼지 않는 편이 조정용 세트에서 나음)
     */
    public List<Hit> nearest(float[] q, int k, double minScore, boolean center) {
        Map<Long, Entry> snap = new HashMap<>(vectors);
        float[] m = center && snap.size() >= CENTER_MIN ? center(snap) : null;
        float[] qc = m == null ? q : Vectors.subtractNormalize(q, m);
        List<Map.Entry<Long, Double>> ranked = new ArrayList<>();
        snap.forEach((id, e) -> ranked.add(Map.entry(id, Vectors.cosine(qc, m == null ? e.rank() : Vectors.subtractNormalize(e.rank(), m)))));
        ranked.sort(Map.Entry.<Long, Double>comparingByValue().reversed());
        List<Hit> out = new ArrayList<>();
        for (var r : ranked.subList(0, Math.min(k, ranked.size()))) {
            double s = Vectors.cosine(q, snap.get(r.getKey()).accept());
            if (s >= minScore) out.add(new Hit(r.getKey(), s));
        }
        return out;
    }

    /** FAQ 순위용 벡터들의 평균(가운데 벡터)을 돌려준다. 계산해 둔 것이 없을 때만 새로 계산해 저장한다. */
    private float[] center(Map<Long, Entry> snap) {
        float[] m = mid;
        if (m == null) {
            m = Vectors.mean(snap.values().stream().map(Entry::rank).toList());
            mid = m;
        }
        return m;
    }
}
