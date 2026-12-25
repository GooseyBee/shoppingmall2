package com.shoppingmall.common.crypto;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 개인정보 암호화(AES-256-GCM)와 검색용 해시(HMAC-SHA256).
 * 키는 backend/.env의 CRYPTO_AES_KEY, CRYPTO_HMAC_KEY(각 32바이트 base64). 키는 GitHub에 올리지 않는다.
 * 암호문 형식: "v1:" + base64(IV 12바이트 + 암호문 + 태그 16바이트). 같은 글도 매번 다른 암호문이 나온다.
 */
@Component
public class CryptoService {

    static final String PREFIX = "v1:";
    private static final int IV_BYTES = 12, TAG_BITS = 128;

    private final SecretKeySpec aesKey;
    private final SecretKeySpec hmacKey;
    private final SecureRandom random = new SecureRandom();

    /** .env의 두 키(base64)를 읽어 AES 키와 HMAC 키를 만든다 */
    public CryptoService(@Value("${CRYPTO_AES_KEY}") String aesKey, @Value("${CRYPTO_HMAC_KEY}") String hmacKey) {
        this.aesKey = new SecretKeySpec(key32(aesKey, "CRYPTO_AES_KEY"), "AES");
        this.hmacKey = new SecretKeySpec(key32(hmacKey, "CRYPTO_HMAC_KEY"), "HmacSHA256");
    }

    /** base64 키 글을 32바이트로 풀고, base64가 아니거나 32바이트가 아니면 서버를 켜지 않도록 오류 */
    private static byte[] key32(String base64, String name) {
        byte[] k;
        try {
            k = Base64.getDecoder().decode(base64.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(name + "가 base64가 아닙니다. openssl rand -base64 32 로 만드세요");
        }
        if (k.length != 32) throw new IllegalStateException(name + "는 32바이트여야 합니다(지금 " + k.length + ")");
        return k;
    }

    /** 평문을 AES-GCM으로 암호화해 "v1:..." 글로 돌려준다. null이면 null */
    public String encrypt(String plain) {
        if (plain == null) return null;
        try {
            byte[] iv = new byte[IV_BYTES];
            random.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, aesKey, new GCMParameterSpec(TAG_BITS, iv));
            byte[] ct = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] out = new byte[iv.length + ct.length];
            System.arraycopy(iv, 0, out, 0, iv.length);
            System.arraycopy(ct, 0, out, iv.length, ct.length);
            return PREFIX + Base64.getEncoder().encodeToString(out);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("암호화 실패", e);
        }
    }

    /** "v1:..." 암호문을 풀어 평문으로 돌려준다. 암호화 안 된 값이거나 키가 다르면 오류 */
    public String decrypt(String stored) {
        if (stored == null) return null;
        if (!stored.startsWith(PREFIX)) throw new IllegalStateException("암호화되지 않은 값이 DB에 있습니다");
        try {
            byte[] in = Base64.getDecoder().decode(stored.substring(PREFIX.length()));
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, aesKey, new GCMParameterSpec(TAG_BITS, in, 0, IV_BYTES));
            return new String(c.doFinal(in, IV_BYTES, in.length - IV_BYTES), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("복호화 실패(키가 바뀌었을 수 있음)", e);
        }
    }

    /** 값이 "v1:"로 시작하는 암호문이면 true */
    public boolean isEncrypted(String stored) {
        return stored != null && stored.startsWith(PREFIX);
    }

    /** 같은 글이면 늘 같은 값. 암호문은 검색할 수 없어서 중복 검사·찾기에 쓴다. */
    public String hmac(String plain) {
        if (plain == null) return null;
        try {
            Mac m = Mac.getInstance("HmacSHA256");
            m.init(hmacKey);
            return HexFormat.of().formatHex(m.doFinal(plain.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("해시 실패", e);
        }
    }

    /** 전화번호 검색용 해시("tel:" + 번호) */
    public String phoneHash(String phone) {
        return phone == null ? null : hmac("tel:" + phone);
    }

    /** 이메일 검색용 해시("mail:" + 소문자 이메일) */
    public String emailHash(String email) {
        return email == null ? null : hmac("mail:" + email.toLowerCase());
    }
}
