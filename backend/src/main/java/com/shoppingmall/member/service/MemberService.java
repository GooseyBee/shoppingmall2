package com.shoppingmall.member.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.common.crypto.CryptoService;
import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.member.domain.*;
import com.shoppingmall.member.repository.*;

import lombok.RequiredArgsConstructor;

/** 내 정보: 보기, 고치기(변경 이력), 휴대전화 변경(인증), 비밀번호 변경, 수신 동의, 탈퇴 */
@Service
@RequiredArgsConstructor
public class MemberService {

    private final MemberRepository members;
    private final MemberLoginRepository logins;
    private final MemberPasswordRepository passwords;
    private final MemberGradeRepository grades;
    private final MemberStatusHistoryRepository statusHistories;
    private final MemberChangeHistoryRepository changes;
    private final MemberTermsAgreementRepository agreements;
    private final TermsRepository terms;
    private final VerificationService verification;
    private final AddressService addresses;
    private final CryptoService crypto;
    private final PasswordEncoder encoder;
    private final JdbcTemplate jdbc;

    public record MyInfo(long memberId, String loginId, List<String> loginMethods, String name, String mobilePhone,
                         String email, LocalDate birthDate, String gender, String gradeName, LocalDateTime joinedAt,
                         LocalDateTime lastLoginAt, boolean smsAgreed, boolean emailAgreed) {
    }

    public record ProfileChange(String name, String email, LocalDate birthDate, String gender) {
    }

    /** 로그인한 회원. 그사이 정지·탈퇴했으면 다시 로그인하게 한다 */
    public Member active(long memberId) {
        Member m = members.findById(memberId).orElseThrow(() -> loginAgain());
        if (!m.isActive()) throw loginAgain();
        return m;
    }

    private static ApiException loginAgain() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "LOGIN_REQUIRED", "다시 로그인해 주세요");
    }

    public MyInfo me(long memberId) {
        Member m = active(memberId);
        List<MemberLogin> ls = logins.findByMemberId(memberId);
        String loginId = ls.stream().filter(l -> l.getLoginMethodCode().equals(MemberLogin.ID))
                .map(MemberLogin::getLoginIdentifier).findFirst().orElse(null);
        Map<String, Boolean> consent = consent(memberId);
        return new MyInfo(memberId, loginId, ls.stream().map(MemberLogin::getLoginMethodCode).toList(),
                m.getMemberName(), m.getMobilePhoneNumber(), m.getEmail(), m.getBirthDate(), m.getGenderCode(),
                grades.findById(m.getMemberGradeId()).map(MemberGrade::getMemberGradeName).orElse(null),
                m.getJoinedAt(), m.getLastLoginAt(),
                consent.getOrDefault(Terms.SMS, false), consent.getOrDefault(Terms.EMAIL, false));
    }

    /** 유형별 가장 최근 동의 줄 = 지금 상태 */
    private Map<String, Boolean> consent(long memberId) {
        Map<Long, String> typeOf = new LinkedHashMap<>();
        terms.findAll().forEach(t -> typeOf.put(t.getTermsId(), t.getTermsTypeCode()));
        Map<String, Boolean> out = new LinkedHashMap<>();
        for (MemberTermsAgreement a : agreements.findByMemberIdOrderByAgreementChangedAtDescMemberTermsAgreementIdDesc(memberId)) {
            out.putIfAbsent(typeOf.get(a.getTermsId()), a.getAgreed());
        }
        return out;
    }

    @Transactional
    public void updateProfile(long memberId, ProfileChange c) {
        Member m = active(memberId);
        LocalDateTime now = LocalDateTime.now().withNano(0);
        if (c.name() != null) {
            String name = Rules.trimToNull(c.name());
            Rules.check(name != null && name.length() <= 30, "INVALID_NAME", "이름을 30자 안으로 입력해 주세요");
            if (!name.equals(m.getMemberName())) {
                log(memberId, MemberChangeHistory.NAME, m.getMemberName(), name, now);
                m.changeName(name);
            }
        }
        if (c.email() != null) {
            String email = Rules.trimToNull(c.email());
            Rules.check(email != null && email.length() <= 100 && email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$"),
                    "INVALID_EMAIL", "이메일을 확인해 주세요");
            if (!email.equals(m.getEmail())) {
                log(memberId, MemberChangeHistory.EMAIL, m.getEmail(), email, now);
                m.changeEmail(email, crypto.emailHash(email));
            }
        }
        if (c.birthDate() != null && !c.birthDate().equals(m.getBirthDate())) {
            Rules.birthDate(c.birthDate(), now.toLocalDate());
            log(memberId, MemberChangeHistory.BIRTH, str(m.getBirthDate()), c.birthDate().toString(), now);
            m.changeBirthDate(c.birthDate());
        }
        if (c.gender() != null && !c.gender().equals(m.getGenderCode())) {
            Rules.gender(c.gender());
            log(memberId, MemberChangeHistory.GENDER, m.getGenderCode(), c.gender(), now);
            m.changeGender(c.gender());
        }
    }

    @Transactional
    public void changePhone(long memberId, String phone, long verificationId) {
        Member m = active(memberId);
        Rules.mobile(phone);
        if (phone.equals(m.getMobilePhoneNumber())) return;
        String hash = crypto.phoneHash(phone);
        if (members.existsByMobilePhoneHash(hash))
            throw ApiException.conflict("DUPLICATE_MOBILE", "다른 계정에서 쓰는 번호입니다");
        MemberVerification v = verification.requireVerified(verificationId, VerificationService.CHANGE_CONTACT, phone, memberId);
        LocalDateTime now = LocalDateTime.now().withNano(0);
        log(memberId, MemberChangeHistory.MOBILE, m.getMobilePhoneNumber(), phone, now);
        m.changePhone(phone, hash, v.getVerifiedAt());
    }

    @Transactional
    public void changePassword(long memberId, String current, String next) {
        active(memberId);
        MemberPassword pw = passwords.findById(memberId)
                .orElseThrow(() -> ApiException.badRequest("NO_PASSWORD", "소셜 로그인 회원은 비밀번호가 없습니다"));
        if (current == null || !encoder.matches(current, pw.getPasswordHash()))
            throw ApiException.badRequest("WRONG_PASSWORD", "지금 비밀번호가 맞지 않습니다");
        Rules.password(next);
        Rules.check(!encoder.matches(next, pw.getPasswordHash()), "SAME_PASSWORD", "지금과 다른 비밀번호를 입력해 주세요");
        LocalDateTime now = LocalDateTime.now().withNano(0);
        pw.change(encoder.encode(next), now);
        log(memberId, MemberChangeHistory.PASSWORD, null, null, now);   // 비밀번호는 바뀐 사실만
    }

    /** 문자·이메일 수신 동의를 바꾼다. 바뀐 것만 현재 약관 버전으로 한 줄씩 더한다 */
    @Transactional
    public void changeMarketing(long memberId, Boolean sms, Boolean email) {
        active(memberId);
        Map<String, Boolean> now = consent(memberId);
        LocalDateTime at = LocalDateTime.now().withNano(0);
        // DB는 (회원, 약관, 변경일시) 중복을 막는데 일시가 초 단위라, 같은 초에 두 번 바꾸면 부딪힌다
        boolean sameSecond = agreements.findByMemberIdOrderByAgreementChangedAtDescMemberTermsAgreementIdDesc(memberId)
                .stream().findFirst().map(a -> a.getAgreementChangedAt().equals(at)).orElse(false);
        if (sameSecond) throw ApiException.conflict("TOO_FAST", "방금 바꿨습니다. 잠시 뒤 다시 시도해 주세요");
        for (Terms t : terms.findCurrent(List.of(Terms.SMS, Terms.EMAIL), at)) {
            Boolean want = t.getTermsTypeCode().equals(Terms.SMS) ? sms : email;
            if (want != null && !want.equals(now.getOrDefault(t.getTermsTypeCode(), false))) {
                agreements.save(new MemberTermsAgreement(memberId, t.getTermsId(), want, at));
            }
        }
    }

    /**
     * 탈퇴(D75, D102): 상태를 바꾸고 로그인 수단·비밀번호·배송지를 지운다.
     * 주문이 없으면 개인정보를 바로 비운다. 주문이 있으면 주문자 정보를 주문분리보관에 옮긴 뒤 비워야 하므로
     * 주문 기능(5-3)에서 처리한다. 그때까지 개인정보제거일시는 비어 있다.
     */
    @Transactional
    public void withdraw(long memberId, String password) {
        Member m = active(memberId);
        passwords.findById(memberId).ifPresent(pw -> {
            if (password == null || !encoder.matches(password, pw.getPasswordHash()))
                throw ApiException.badRequest("WRONG_PASSWORD", "비밀번호가 맞지 않습니다");
            passwords.delete(pw);
        });
        LocalDateTime now = LocalDateTime.now().withNano(0);
        logins.deleteAll(logins.findByMemberId(memberId));
        addresses.deleteAll(memberId);
        statusHistories.save(new MemberStatusHistory(memberId, LocalDateTime.now(), m.getMemberStatusCode(),
                Member.WITHDRAWN, "회원 탈퇴"));
        m.withdraw(now);
        Integer orders = jdbc.queryForObject("SELECT COUNT(*) FROM orders WHERE member_id = ?", Integer.class, memberId);
        if (orders == null || orders == 0) {
            m.removePersonalData(now);
            changes.findByMemberId(memberId).forEach(MemberChangeHistory::erase);
        }
    }

    private void log(long memberId, String item, String before, String after, LocalDateTime at) {
        changes.save(new MemberChangeHistory(memberId, item, before, after, at));
    }

    private static String str(Object o) {
        return o == null ? null : o.toString();
    }
}
