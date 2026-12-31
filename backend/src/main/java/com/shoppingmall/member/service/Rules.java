package com.shoppingmall.member.service;

import java.time.LocalDate;
import java.time.Period;
import java.util.regex.Pattern;

import com.shoppingmall.common.web.ApiException;

/**
 * 고객 입력 규칙. 근거는 설계(고객_테이블.numbers 무결성 표, D번호, 컬럼 설명)이고,
 * 설계가 정하지 않은 값(★ 표시)은 임시값이다. 대조표: docs/implementation/checks/설계_구현_대조_5-1.md
 */
public final class Rules {

    /** 규칙만 모은 곳이라 객체를 만들지 못하게 막는다 */
    private Rules() {
    }

    /** 아이디: 영문 소문자+숫자 4~16자(설계 member_login.login_identifier 설명) */
    public static final Pattern LOGIN_ID = Pattern.compile("^[a-z0-9]{4,16}$");
    /** 휴대전화: 하이픈 없이 01로 시작하는 10~11자리(D72) */
    public static final Pattern MOBILE = Pattern.compile("^01\\d{8,9}$");
    public static final Pattern PHONE = Pattern.compile("^0\\d{8,10}$");
    public static final Pattern POSTAL = Pattern.compile("^\\d{5}$");

    /** 연속 5번 틀리면 30분 잠금(D262) */
    public static final int LOGIN_MAX_FAILURES = 5, LOGIN_LOCK_MINUTES = 30;
    /** 3분 안에 입력, 5번 틀리면 못 씀, 인증 뒤 30분 안에 사용(D263) */
    public static final int CODE_EXPIRE_MINUTES = 3, CODE_MAX_ATTEMPTS = 5, VERIFIED_VALID_MINUTES = 30;
    /** 같은 번호·같은 목적으로 인증번호를 보내는 횟수: 10분에 5번까지(사용자 결정 2026-12-23, 6단계 ★, 근거 Twilio Verify 기본 제한, 설계 알릴것 88) */
    public static final int CODE_SEND_LIMIT = 5, CODE_SEND_WINDOW_MINUTES = 10;
    /** 탈퇴휴대전화해시 보관 일수(member.withdrawn_phone_hash 설명, D75) */
    public static final int WITHDRAWN_PHONE_HASH_DAYS = 30;
    /** 보관 개월 수: 로그인이력은 로그인일시부터, 인증요청은 만료일시부터(D266) */
    public static final int LOGIN_HISTORY_MONTHS = 3, VERIFICATION_MONTHS = 3;
    /** 암호문 칸(varchar 500)에 들어갈 수 있는 평문 크기. 정책이 아니라 칸 크기에서 나온 기술 한도(AES-GCM + base64) */
    public static final int ENCRYPTED_MAX_BYTES = 340;
    public static final int MAX_ADDRESSES = 10;   // D77
    public static final int MIN_AGE = 14;         // D77 14세 미만 가입 불가

    /** ok가 false면 code·message로 400 오류를 낸다(입력 확인에 두루 씀) */
    public static void check(boolean ok, String code, String message) {
        if (!ok) throw ApiException.badRequest(code, message);
    }

    /** 설계(member_password 무결성): 영문 대소문자·숫자·특수문자 중 2가지 이상, 10~16자(현행 키르시) */
    public static void password(String pw) {
        boolean ok = pw != null && pw.length() >= 10 && pw.length() <= 16 && pw.chars().noneMatch(Character::isWhitespace);
        if (ok) {
            int kinds = (pw.matches(".*[A-Za-z].*") ? 1 : 0) + (pw.matches(".*\\d.*") ? 1 : 0)
                    + (pw.matches(".*[^A-Za-z\\d].*") ? 1 : 0);
            ok = kinds >= 2;
        }
        check(ok, "INVALID_PASSWORD", "비밀번호는 10~16자로 영문, 숫자, 특수문자 중 2가지 이상을 넣어 주세요");
    }

    /** 암호화해 저장하는 글자가 칸에 들어가는지(기술 한도) */
    public static boolean fitsEncrypted(String s) {
        return s == null || s.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= ENCRYPTED_MAX_BYTES;
    }

    /** 필수 글자: 빈 문자열·공백만 있는 값 금지(D67) + 칸에 들어가야 함 */
    public static String requiredEncrypted(String s, String code, String what) {
        String v = trimToNull(s);
        check(v != null && fitsEncrypted(v), code, what + "을(를) 확인해 주세요");
        return v;
    }

    /** 이메일: 앞뒤 공백을 지우고 비었는지·형식·칸 크기를 확인한 뒤 정리한 값을 돌려준다 */
    public static String email(String s) {
        String v = trimToNull(s);
        check(v != null && fitsEncrypted(v) && v.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$"), "INVALID_EMAIL", "이메일을 확인해 주세요");
        return v;
    }

    /** 휴대전화: 하이픈 없이 01로 시작하는 10~11자리인지 확인한다 */
    public static void mobile(String phone) {
        check(phone != null && MOBILE.matcher(phone).matches(), "INVALID_MOBILE", "휴대전화 번호를 숫자만 정확히 입력해 주세요");
    }

    /** 생년월일: 오늘 전 날짜인지, 만 14세 이상인지 확인한다 */
    public static void birthDate(LocalDate birth, LocalDate today) {
        check(birth != null && birth.isBefore(today), "INVALID_BIRTH_DATE", "생년월일을 확인해 주세요");
        check(Period.between(birth, today).getYears() >= MIN_AGE, "UNDER_14", "만 14세 미만은 가입할 수 없습니다");
    }

    /** 앞뒤 공백을 지우고, 비었으면 null을 돌려준다 */
    public static String trimToNull(String s) {
        if (s == null) return null;
        s = s.trim();
        return s.isEmpty() ? null : s;
    }
}
