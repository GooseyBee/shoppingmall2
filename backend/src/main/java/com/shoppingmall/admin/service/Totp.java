package com.shoppingmall.admin.service;

import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** 일회용 비밀번호(RFC 6238, HMAC-SHA1, 30초, 6자리). 구글 OTP 같은 인증 앱과 같은 방식 */
public final class Totp {

    private static final String BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final SecureRandom RANDOM = new SecureRandom();
    static final int STEP_SECONDS = 30;

    /** 도구 모음이라 객체를 만들지 않는다 */
    private Totp() {
    }

    /** 새 비밀값 20바이트(base32 32글자) */
    public static String newSecret() {
        byte[] b = new byte[20];
        RANDOM.nextBytes(b);
        return base32(b);
    }

    /** 바이트를 base32 글자(A~Z, 2~7)로 바꾼다 */
    static String base32(byte[] b) {
        StringBuilder s = new StringBuilder();
        int buf = 0, bits = 0;
        for (byte x : b) {
            buf = buf << 8 | x & 0xff;
            for (bits += 8; bits >= 5; bits -= 5) s.append(BASE32.charAt(buf >> bits - 5 & 31));
            buf &= (1 << bits) - 1;
        }
        if (bits > 0) s.append(BASE32.charAt(buf << 5 - bits & 31));
        return s.toString();
    }

    /** base32 글자를 다시 바이트로 바꾼다 */
    private static byte[] bytes(String base32) {
        ByteBuffer out = ByteBuffer.allocate(base32.length() * 5 / 8);
        int buf = 0, bits = 0;
        for (char c : base32.toCharArray()) {
            buf = buf << 5 | BASE32.indexOf(c);
            bits += 5;
            if (bits >= 8) {
                out.put((byte) (buf >> bits - 8));
                bits -= 8;
            }
            buf &= (1 << bits) - 1;
        }
        return out.array();
    }

    /** 비밀값과 30초 칸 번호(step)로 6자리 인증번호를 만든다 */
    public static String code(String secret, long step) {
        try {
            Mac m = Mac.getInstance("HmacSHA1");
            m.init(new SecretKeySpec(bytes(secret), "HmacSHA1"));
            byte[] h = m.doFinal(ByteBuffer.allocate(8).putLong(step).array());
            int at = h[h.length - 1] & 15;
            return "%06d".formatted((ByteBuffer.wrap(h, at, 4).getInt() & 0x7fffffff) % 1_000_000);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 초 단위 시각을 30초 칸 번호로 바꾼다 */
    public static long step(long epochSecond) {
        return epochSecond / STEP_SECONDS;
    }

    /** 맞으면 그 번호의 30초 칸, 틀리면 -1. 앞뒤 한 칸(30초)까지 맞는 것으로 보고, after보다 뒤의 칸만(한 번 쓴 번호 금지, RFC 6238 5.2) */
    static long match(String secret, String code, long epochSecond, long after) {
        if (code == null || !code.matches("\\d{6}")) return -1;
        long now = step(epochSecond), found = -1;
        for (long s = now - 1; s <= now + 1; s++)
            if (s > after && java.security.MessageDigest.isEqual(code(secret, s).getBytes(), code.getBytes())) found = s;
        return found;
    }
}
