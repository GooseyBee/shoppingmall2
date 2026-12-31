package com.shoppingmall.search;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.shoppingmall.faq.FaqService;
import com.shoppingmall.faq.FaqService.Faq;

/**
 * 유사 검색 방법 비교 실험(EMBED_EXPERIMENT=1 + 모델 폴더가 있을 때만). 결과는 docs/implementation/AI에이전트/유사검색_실험기록.md
 * 시험 세트 src/test/resources/search/faq-eval.tsv: dev(조정용)로 점수 기준을 고르고, test(확인용)는 그 기준으로 한 번만 잼
 * 지표: 맞힘 = 상관있는 말에서 1위가 맞고 기준 이상, 거름 = 상관없는 말이 기준 미만. 기준은 dev에서 (맞힘+거름) 최대인 값
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "EMBED_EXPERIMENT", matches = "1")
class EmbeddingExperimentTest {
    @Autowired EmbeddingService e;
    @Autowired FaqService faqs;

    /** 시험 세트의 한 줄: 나눔(dev/test), 정답 FAQ 질문들(비면 상관없는 말), 손님 말. */
    record Q(String split, Set<String> expect, String text) {
    }

    /** 방법 하나: FAQ들로 준비 → 손님 말마다 FAQ별 점수 */
    interface Method {
        /** 손님 말 하나에 대해 FAQ마다 점수를 매겨 배열로 돌려준다. */
        double[] scores(String q);
    }

    List<Faq> list;
    Map<String, float[]> cache = new HashMap<>();

    /** 손님 말(query)의 임베딩 벡터를 돌려준다. 한 번 만든 것은 저장해 두고 다시 쓴다. */
    float[] qv(String t) {
        return cache.computeIfAbsent("q:" + t, k -> e.query(t));
    }

    /** 글(passage)의 임베딩 벡터를 돌려준다. 한 번 만든 것은 저장해 두고 다시 쓴다. */
    float[] pv(String t) {
        return cache.computeIfAbsent("p:" + t, k -> e.passage(t));
    }

    /** 시험 세트를 읽고 여러 유사 검색 방법(A~Q2)을 만들어, 방법마다 dev·test 점수를 표로 출력하는 실험. */
    @Test
    void run() throws IOException {
        list = faqs.shown(null);
        List<Q> qs = new ArrayList<>();
        try (var r = new BufferedReader(new InputStreamReader(getClass().getResourceAsStream("/search/faq-eval.tsv"), StandardCharsets.UTF_8))) {
            for (String l; (l = r.readLine()) != null; ) {
                if (l.isBlank() || l.startsWith("#")) continue;
                String[] p = l.split("\t");
                qs.add(new Q(p[0], p[1].equals("-") ? Set.of() : Set.of(p[1].split("\\|")), p[2]));
            }
        }
        Map<String, Method> methods = new LinkedHashMap<>();
        methods.put("A 질문만", byVectors(f -> List.of(qv(f.question())), false));
        methods.put("B 평균(질문+다른말) [지금]", byVectors(f -> all(f), false));
        methods.put("C 평균 + 가운데 빼기", byVectors(f -> all(f), true));
        methods.put("D 평균(질문+다른말+답 passage)", byVectors(f -> { var l = new ArrayList<>(all(f)); l.add(pv(f.question() + "\n" + f.answer())); return l; }, false));
        methods.put("E 평균 + 가운데 빼기 + 답", byVectors(f -> { var l = new ArrayList<>(all(f)); l.add(pv(f.question() + "\n" + f.answer())); return l; }, true));
        Method c = methods.get("C 평균 + 가운데 빼기");
        Method b = methods.get("B 평균(질문+다른말) [지금]");
        methods.put("F B + 글자 2-gram 0.3", hybrid(b, 0.3));
        methods.put("G C + 글자 2-gram 0.3", hybrid(c, 0.3));
        methods.put("H C + 글자 2-gram 0.15", hybrid(c, 0.15));

        Method d = methods.get("D 평균(질문+다른말+답 passage)");
        methods.put("K 순위 C, 통과 B 점수", rankThenAccept(c, b));
        methods.put("L 순위 C, 통과 D 점수", rankThenAccept(c, d));
        methods.put("M 순위 C, 통과 z점수(C)", z(c));
        for (double a : new double[]{0.05, 0.1, 0.2, 0.4}) methods.put("N 순위 C, 통과 D + " + a + "×(C 1위−2위)", withMargin(c, d, a));
        // ── 5차 ──
        Method l = methods.get("L 순위 C, 통과 D 점수");
        methods.put("P1 L, 통과 = 글 하나하나 중 최고", rankThenAccept(c, maxEach()));
        List<float[]> anchors = OFF_TOPIC.stream().map(this::qv).toList();
        for (double lam : new double[]{0.5, 1, 2}) methods.put("P2 L + " + lam + "×(통과 − 딴말 최고)", offTopic(l, anchors, lam));
        methods.put("P3 L, 손님 말을 passage로", byQueryPrefix(c, d));
        for (int k : new int[]{1, 2, 3}) methods.put("P4 공통 방향 " + k + "개 빼기 순위 + 통과 D", rankThenAccept(abtt(k), d));
        // ── 6차: hub 보정(CSLS). 아무 말이나 끌어당기는 FAQ(hub)의 점수를 깎음 ──
        for (int k : new int[]{5, 10}) {
            methods.put("Q1 CSLS(가운데 뺌) k=" + k + " 순위 + 통과 D", rankThenAccept(csls(true, k), d));
            methods.put("Q2 CSLS(안 뺌) k=" + k + " 순위 + 통과 D", rankThenAccept(csls(false, k), d));
        }
        if (System.getenv("EXP_ONLY_NEW") != null) methods.keySet().removeIf(k -> !(k.startsWith("B") || k.startsWith("L") || k.startsWith("Q")));
        System.out.println("[실험] | 방법 | dev 1위 정답 | dev 맞힘+거름 | 기준 | test 1위 정답 | test 맞힘 | test 거름 |");
        for (var m : methods.entrySet()) report(m.getKey(), m.getValue(), qs);
    }

    /** FAQ의 질문과 다른 말(비슷한 질문)들의 벡터 목록을 돌려준다. */
    List<float[]> all(Faq f) {
        List<float[]> l = new ArrayList<>();
        l.add(qv(f.question()));
        for (String t : f.similarQuestions()) l.add(qv(t));
        return l;
    }

    /** FAQ마다 벡터들의 평균. center면 FAQ 대표 벡터들의 평균(가운데)을 FAQ·손님 말 양쪽에서 빼고 다시 길이 1로(점수가 한쪽에 몰리는 것을 펴는 흔한 방법) */
    Method byVectors(Function<Faq, List<float[]>> texts, boolean center) {
        List<float[]> reps = new ArrayList<>();
        for (Faq f : list) reps.add(Vectors.mean(texts.apply(f)));
        float[] mid = center ? Vectors.mean(reps) : null;
        if (center) reps = reps.stream().map(v -> sub(v, mid)).toList();
        List<float[]> fr = reps;
        return q -> {
            float[] v = center ? sub(qv(q), mid) : qv(q);
            double[] s = new double[fr.size()];
            for (int i = 0; i < s.length; i++) s[i] = Vectors.cosine(v, fr.get(i));
            return s;
        };
    }

    /** 벡터 a에서 b를 빼고 길이를 1로 맞춘 새 벡터를 돌려준다. */
    static float[] sub(float[] a, float[] b) {
        float[] r = new float[a.length];
        double n = 0;
        for (int i = 0; i < a.length; i++) { r[i] = a[i] - b[i]; n += r[i] * r[i]; }
        n = Math.sqrt(n);
        for (int i = 0; i < r.length; i++) r[i] /= (float) n;
        return r;
    }

    /** 벡터 점수 + w × 글자 2-gram 겹침(손님 말 2-gram 중 FAQ 글들에 있는 비율의 최댓값) */
    Method hybrid(Method base, double w) {
        List<List<Set<String>>> grams = new ArrayList<>();
        for (Faq f : list) {
            List<Set<String>> g = new ArrayList<>();
            g.add(bigrams(f.question()));
            for (String t : f.similarQuestions()) g.add(bigrams(t));
            grams.add(g);
        }
        return q -> {
            double[] s = base.scores(q).clone();
            Set<String> qg = bigrams(q);
            for (int i = 0; i < s.length; i++) {
                double best = 0;
                for (Set<String> g : grams.get(i)) {
                    if (qg.isEmpty()) break;
                    long hit = qg.stream().filter(g::contains).count();
                    best = Math.max(best, (double) hit / qg.size());
                }
                s[i] += w * best;
            }
            return s;
        };
    }

    /** 1위는 rank로 고르고, 그 FAQ의 accept 점수만 남김(통과 여부는 accept 점수로) */
    Method rankThenAccept(Method rank, Method accept) {
        return q -> {
            double[] r = rank.scores(q), a = accept.scores(q), out = new double[r.length];
            int bi = 0;
            for (int i = 1; i < r.length; i++) if (r[i] > r[bi]) bi = i;
            Arrays.fill(out, -9);
            out[bi] = a[bi];
            return out;
        };
    }

    /** 딴말 기준점(5차): 쇼핑과 상관없는 주제. 시험 세트의 상관없는 말과 주제가 겹치지 않게 고름(겹치면 시험을 쉽게 만듦) */
    static final List<String> OFF_TOPIC = List.of("연예인 소식 알려줘", "게임 공략 알려줘", "정치 뉴스 요약해 줘", "이 문장 영어로 번역해 줘", "재밌는 농담 해 줘",
            "시 한 편 써 줘", "오늘 운세 봐 줘", "연애 상담 하고 싶어", "자동차 엔진 소리가 이상해", "아파트 시세 알려줘", "기차 시간표 알려줘", "김치찌개 레시피 알려줘",
            "아기 이유식 언제 시작해요", "조선 시대 역사 알려줘", "블랙홀은 어떻게 생겨요", "공룡은 왜 멸종했어", "그림 그리는 법 알려줘", "피아노 독학 방법",
            "캠핑 장비 추천해 줘", "보고서 대신 써 줘");

    /**
     * CSLS(교차 영역 지역 크기 보정, 번역 임베딩의 hub 문제 해결법): 점수 = 2×cos(q,f) − r_f − r_q.
     * r_f = FAQ f가 "다른 FAQ들의 글 + 딴말 기준점" 중 가장 가까운 k개와의 평균 코사인(= f가 아무 말에나 가까운 정도).
     * r_q는 같은 손님 말 안에서는 같아 순위엔 영향 없음 → 2×cos − r_f로 순위
     */
    Method csls(boolean center, int k) {
        List<float[]> reps = new ArrayList<>();
        for (Faq f : list) reps.add(Vectors.mean(all(f)));
        float[] mid = center ? Vectors.mean(reps) : null;
        java.util.function.UnaryOperator<float[]> t = v -> center ? sub(v, mid) : v;
        List<float[]> fr = reps.stream().map(t).toList();
        double[] rf = new double[list.size()];
        for (int i = 0; i < list.size(); i++) {
            List<Double> sims = new ArrayList<>();
            for (int j = 0; j < list.size(); j++) if (j != i) for (float[] v : all(list.get(j))) sims.add(Vectors.cosine(fr.get(i), t.apply(v)));
            for (String a : OFF_TOPIC) sims.add(Vectors.cosine(fr.get(i), t.apply(qv(a))));
            sims.sort(Comparator.reverseOrder());
            rf[i] = sims.subList(0, Math.min(k, sims.size())).stream().mapToDouble(x -> x).average().orElse(0);
        }
        return q -> {
            float[] v = t.apply(qv(q));
            double[] s = new double[fr.size()];
            for (int i = 0; i < s.length; i++) s[i] = 2 * Vectors.cosine(v, fr.get(i)) - rf[i];
            return s;
        };
    }

    /** 통과 점수 = FAQ의 글 벡터(질문·다른 말·답) 하나하나와의 코사인 중 최고 */
    Method maxEach() {
        List<List<float[]>> vs = new ArrayList<>();
        for (Faq f : list) { var l = new ArrayList<>(all(f)); l.add(pv(f.question() + "\n" + f.answer())); vs.add(l); }
        return q -> {
            float[] v = qv(q);
            double[] s = new double[vs.size()];
            for (int i = 0; i < s.length; i++) { double m = -9; for (float[] x : vs.get(i)) m = Math.max(m, Vectors.cosine(v, x)); s[i] = m; }
            return s;
        };
    }

    /** base의 1위 점수에 λ×(그 점수 − 딴말 기준점과의 최고 코사인)을 더함: 딴말에 더 가까우면 깎임 */
    Method offTopic(Method base, List<float[]> anchors, double lam) {
        return q -> {
            double[] s = base.scores(q).clone();
            float[] v = qv(q);
            double am = -9;
            for (float[] a : anchors) am = Math.max(am, Vectors.cosine(v, a));
            for (int i = 0; i < s.length; i++) if (s[i] > -9) s[i] += lam * (s[i] - am);
            return s;
        };
    }

    /** L과 같되 손님 말을 "passage: "로 임베딩 */
    Method byQueryPrefix(Method rankIgnored, Method acceptIgnored) {
        List<float[]> reps = new ArrayList<>(), acc = new ArrayList<>();
        for (Faq f : list) { reps.add(Vectors.mean(all(f))); var l = new ArrayList<>(all(f)); l.add(pv(f.question() + "\n" + f.answer())); acc.add(Vectors.mean(l)); }
        float[] mid = Vectors.mean(reps);
        List<float[]> rc = reps.stream().map(v -> sub(v, mid)).toList();
        return q -> {
            float[] v = pv(q), vc = sub(v, mid);
            int bi = 0; double bs = -9;
            for (int i = 0; i < rc.size(); i++) { double sc = Vectors.cosine(vc, rc.get(i)); if (sc > bs) { bs = sc; bi = i; } }
            double[] out = new double[rc.size()];
            Arrays.fill(out, -9);
            out[bi] = Vectors.cosine(v, acc.get(bi));
            return out;
        };
    }

    /** 공통 방향 빼기(all-but-the-top): FAQ 글 벡터들의 평균을 빼고, 가장 크게 퍼진 방향 k개(주성분)도 뺀 뒤 코사인 */
    Method abtt(int k) {
        List<float[]> pool = new ArrayList<>();
        for (Faq f : list) pool.addAll(all(f));
        float[] mid = Vectors.mean(pool);
        List<float[]> centered = pool.stream().map(v -> sub(v, mid)).toList();
        List<float[]> pcs = new ArrayList<>();
        Random rnd = new Random(7);
        for (int c = 0; c < k; c++) {
            float[] u = new float[mid.length];
            for (int i = 0; i < u.length; i++) u[i] = (float) rnd.nextGaussian();
            for (int it = 0; it < 100; it++) {   // 거듭제곱법
                float[] nu = new float[u.length];
                for (float[] x : centered) { double d = dot(x, u); for (int i = 0; i < u.length; i++) nu[i] += (float) (d * x[i]); }
                for (float[] p : pcs) { double d = dot(nu, p); for (int i = 0; i < u.length; i++) nu[i] -= (float) (d * p[i]); }
                double n = Math.sqrt(dot(nu, nu));
                for (int i = 0; i < u.length; i++) u[i] = (float) (nu[i] / n);
            }
            pcs.add(u);
        }
        java.util.function.UnaryOperator<float[]> proj = v -> {
            float[] r = sub(v, mid);
            for (float[] p : pcs) { double d = dot(r, p); for (int i = 0; i < r.length; i++) r[i] -= (float) (d * p[i]); }
            double n = Math.sqrt(dot(r, r));
            for (int i = 0; i < r.length; i++) r[i] /= (float) n;
            return r;
        };
        List<float[]> reps = new ArrayList<>();
        for (Faq f : list) reps.add(proj.apply(Vectors.mean(all(f))));
        return q -> {
            float[] v = proj.apply(qv(q));
            double[] s = new double[reps.size()];
            for (int i = 0; i < s.length; i++) s[i] = Vectors.cosine(v, reps.get(i));
            return s;
        };
    }

    /** 두 벡터의 내적을 돌려준다. */
    static double dot(float[] a, float[] b) {
        double d = 0;
        for (int i = 0; i < a.length; i++) d += a[i] * b[i];
        return d;
    }

    /** L에 "순위 점수 1위와 2위의 차이"를 더함(1위가 뚜렷할수록 통과 쉬움) */
    Method withMargin(Method rank, Method accept, double a) {
        return q -> {
            double[] r = rank.scores(q), ac = accept.scores(q), out = new double[r.length];
            int bi = 0;
            for (int i = 1; i < r.length; i++) if (r[i] > r[bi]) bi = i;
            double second = -9;
            for (int i = 0; i < r.length; i++) if (i != bi) second = Math.max(second, r[i]);
            Arrays.fill(out, -9);
            out[bi] = ac[bi] + a * (r[bi] - second);
            return out;
        };
    }

    /** 1위 점수가 FAQ 전체 점수 분포에서 얼마나 튀나((1위-평균)/표준편차) */
    Method z(Method rank) {
        return q -> {
            double[] r = rank.scores(q), out = new double[r.length];
            double mean = Arrays.stream(r).average().orElse(0), sd = Math.sqrt(Arrays.stream(r).map(x -> (x - mean) * (x - mean)).average().orElse(0));
            int bi = 0;
            for (int i = 1; i < r.length; i++) if (r[i] > r[bi]) bi = i;
            Arrays.fill(out, -9);
            out[bi] = (r[bi] - mean) / sd;
            return out;
        };
    }

    /** 글에서 한글·영문·숫자만 남겨 두 글자씩 끊은 묶음(2-gram)을 돌려준다. */
    static Set<String> bigrams(String t) {
        String x = t.replaceAll("[^가-힣A-Za-z0-9]", "");
        Set<String> r = new HashSet<>();
        for (int i = 0; i + 1 < x.length(); i++) r.add(x.substring(i, i + 2));
        return r;
    }

    /** 손님 말 하나의 결과: 1위 FAQ 번호와 그 점수. */
    record Row(Q q, int best, double score) {
    }

    /** 방법 하나로 모든 손님 말을 채점하고, dev에서 고른 기준으로 test 결과와 1위 틀린 것들을 출력한다. */
    void report(String name, Method m, List<Q> qs) {
        List<Row> rows = new ArrayList<>();
        for (Q q : qs) {
            double[] s = m.scores(q.text());
            int bi = 0;
            for (int i = 1; i < s.length; i++) if (s[i] > s[bi]) bi = i;
            rows.add(new Row(q, bi, s[bi]));
        }
        // dev에서 기준 고르기
        double bestT = 0; int bestGood = -1;
        for (Row r : rows) {
            if (!r.q().split().equals("dev")) continue;
            double t = r.score() + 1e-9;
            for (double tt : new double[]{t, r.score() - 1e-9}) {
                int good = good(rows, "dev", tt);
                if (good > bestGood) { bestGood = good; bestT = tt; }
            }
        }
        long devIn = rows.stream().filter(r -> r.q().split().equals("dev") && !r.q().expect().isEmpty()).count();
        long devTop = rows.stream().filter(r -> r.q().split().equals("dev") && !r.q().expect().isEmpty() && right(r)).count();
        long devAll = rows.stream().filter(r -> r.q().split().equals("dev")).count();
        long tIn = rows.stream().filter(r -> r.q().split().equals("test") && !r.q().expect().isEmpty()).count();
        long tTop = rows.stream().filter(r -> r.q().split().equals("test") && !r.q().expect().isEmpty() && right(r)).count();
        double T = bestT;
        long tAcc = rows.stream().filter(r -> r.q().split().equals("test") && !r.q().expect().isEmpty() && right(r) && r.score() >= T).count();
        long tJunk = rows.stream().filter(r -> r.q().split().equals("test") && r.q().expect().isEmpty()).count();
        long tRej = rows.stream().filter(r -> r.q().split().equals("test") && r.q().expect().isEmpty() && r.score() < T).count();
        System.out.printf("[실험] | %s | %d/%d | %d/%d | %.3f | %d/%d | %d/%d | %d/%d |%n", name, devTop, devIn, bestGood, devAll, T, tTop, tIn, tAcc, tIn, tRej, tJunk);
        StringBuilder wrong = new StringBuilder();
        for (Row r : rows) if (!r.q().expect().isEmpty() && !right(r)) wrong.append(r.q().split()).append(":").append(r.q().text()).append("→").append(list.get(r.best()).question()).append("; ");
        System.out.println("[실험]     1위 틀림: " + wrong);
    }

    /** 1위로 고른 FAQ가 정답 목록에 있는지 돌려준다. */
    boolean right(Row r) {
        return r.q().expect().contains(list.get(r.best()).question());
    }

    /** 주어진 나눔(dev/test)에서 기준 t로 맞힘+거름이 몇 개인지 센다. */
    int good(List<Row> rows, String split, double t) {
        int g = 0;
        for (Row r : rows) {
            if (!r.q().split().equals(split)) continue;
            if (r.q().expect().isEmpty()) { if (r.score() < t) g++; }
            else if (right(r) && r.score() >= t) g++;
        }
        return g;
    }
}
