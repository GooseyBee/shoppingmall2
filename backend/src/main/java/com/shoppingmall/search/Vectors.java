package com.shoppingmall.search;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** 벡터 계산과 저장 형식(◆). DB에는 float32를 리틀 엔디언으로 이은 바이트(BLOB)로 둠 */
public final class Vectors {

    /** 계산 도구만 모은 클래스라 객체를 만들지 못하게 막음 */
    private Vectors() {
    }

    /**
     * 코사인 유사도: 두 벡터 사이 각도의 코사인. 1 = 같은 방향(뜻이 같음), 0 = 상관없음.
     * cos = (a·b) / (|a| × |b|). 모델이 이미 길이 1로 정규화해도 저장·계산 실수를 막으려고 길이로 나눔
     */
    public static double cosine(float[] a, float[] b) {
        if (a.length != b.length) throw new IllegalArgumentException("벡터 길이가 다릅니다: " + a.length + " / " + b.length);
        double dot = 0, na = 0, nb = 0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            na += a[i] * a[i];
            nb += b[i] * b[i];
        }
        return na == 0 || nb == 0 ? 0 : dot / (Math.sqrt(na) * Math.sqrt(nb));
    }

    /** 벡터를 DB에 둘 바이트(float32 리틀 엔디언)로 바꿈 */
    public static byte[] toBytes(float[] v) {
        ByteBuffer b = ByteBuffer.allocate(v.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (float f : v) b.putFloat(f);
        return b.array();
    }

    /** DB 바이트(float32 리틀 엔디언)를 벡터로 되돌림 */
    public static float[] fromBytes(byte[] bytes) {
        ByteBuffer b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        float[] v = new float[bytes.length / 4];
        for (int i = 0; i < v.length; i++) v[i] = b.getFloat();
        return v;
    }

    /** 여러 벡터의 평균을 길이 1로 맞춤(FAQ 질문 + 같은 뜻 다른 말 → 대표 벡터 하나) */
    public static float[] mean(java.util.List<float[]> vs) {
        float[] m = new float[vs.get(0).length];
        for (float[] v : vs) for (int i = 0; i < m.length; i++) m[i] += v[i];
        double n = 0;
        for (float x : m) n += x * x;
        n = Math.sqrt(n);
        if (n > 0) for (int i = 0; i < m.length; i++) m[i] /= (float) n;
        return m;
    }

    /** a - b 를 길이 1로(가운데 빼기). 길이가 0이면 그대로 0 벡터 */
    public static float[] subtractNormalize(float[] a, float[] b) {
        float[] r = new float[a.length];
        double n = 0;
        for (int i = 0; i < a.length; i++) { r[i] = a[i] - b[i]; n += r[i] * r[i]; }
        n = Math.sqrt(n);
        if (n > 0) for (int i = 0; i < r.length; i++) r[i] /= (float) n;
        return r;
    }
}
