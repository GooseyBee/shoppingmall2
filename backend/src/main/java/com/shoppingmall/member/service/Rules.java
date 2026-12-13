package com.shoppingmall.member.service;

import java.time.LocalDate;
import java.time.Period;
import java.util.regex.Pattern;

import com.shoppingmall.common.web.ApiException;

/**
 * 고객 입력 규칙. 숫자 중 설계에 없는 것(비밀번호 규칙, 로그인 잠금 5회·30분, 인증번호 3분·5회)은
 * 구현에서 정한 값이라 docs/구현/설계에_알릴것.md에 적어 둔다.
 */
public final class Rules {

    private Rules() {
    }

    /** 아이디: 영문 소문자+숫자 4~16자(설계 member_login.login_identifier 설명) */
    public static final Pattern LOGIN_ID = Pattern.compile("^[a-z0-9]{4,16}$");
    /** 비밀번호: 8~20자, 영문·숫자·특수문자 모두 포함(구현에서 정함) */
    public static final Pattern PASSWORD = Pattern.compile("^(?=.*[A-Za-z])(?=.*\\d)(?=.*[^A-Za-z\\d\\s])\\S{8,20}$");
    /** 휴대전화: 하이픈 없이 01로 시작하는 10~11자리(D72) */
    public static final Pattern MOBILE = Pattern.compile("^01\\d{8,9}$");
    public static final Pattern PHONE = Pattern.compile("^0\\d{8,10}$");
    public static final Pattern POSTAL = Pattern.compile("^\\d{5}$");

    public static final int LOGIN_MAX_FAILURES = 5, LOGIN_LOCK_MINUTES = 30;
    public static final int CODE_EXPIRE_MINUTES = 3, CODE_MAX_ATTEMPTS = 5, VERIFIED_VALID_MINUTES = 30;
    public static final int MAX_ADDRESSES = 10;   // D77
    public static final int MIN_AGE = 14;         // D77 14세 미만 가입 불가

    public static void check(boolean ok, String code, String message) {
        if (!ok) throw ApiException.badRequest(code, message);
    }

    public static void password(String pw) {
        check(pw != null && PASSWORD.matcher(pw).matches(), "INVALID_PASSWORD",
                "비밀번호는 8~20자로 영문, 숫자, 특수문자를 모두 넣어 주세요");
    }

    public static void mobile(String phone) {
        check(phone != null && MOBILE.matcher(phone).matches(), "INVALID_MOBILE", "휴대전화 번호를 숫자만 정확히 입력해 주세요");
    }

    public static void birthDate(LocalDate birth, LocalDate today) {
        check(birth != null && birth.isBefore(today), "INVALID_BIRTH_DATE", "생년월일을 확인해 주세요");
        check(Period.between(birth, today).getYears() >= MIN_AGE, "UNDER_14", "만 14세 미만은 가입할 수 없습니다");
    }

    public static void gender(String g) {
        check(g == null || g.equals("F") || g.equals("M"), "INVALID_GENDER", "성별은 F 또는 M입니다");
    }

    public static String trimToNull(String s) {
        if (s == null) return null;
        s = s.trim();
        return s.isEmpty() ? null : s;
    }
}
