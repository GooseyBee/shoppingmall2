package com.shoppingmall.member.service;

import com.shoppingmall.common.code.CodeService;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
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
import com.shoppingmall.privacy.OrderPrivacyService;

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
    private final CodeService codes;
    private final OrderPrivacyService privacy;
    private final com.shoppingmall.point.PointService points;

    /** 내 정보 화면에 돌려주는 값: 아이디·로그인 수단·이름·연락처·등급·가입일·수신 동의 등 */
    public record MyInfo(long memberId, String loginId, List<String> loginMethods, String name, String mobilePhone,
                         String email, LocalDate birthDate, String gender, String gradeName, LocalDateTime joinedAt,
                         LocalDateTime lastLoginAt, boolean smsAgreed, boolean emailAgreed) {
    }

    /** 내 정보 고치기 요청. 비어 있는(null) 칸은 바꾸지 않는다 */
    public record ProfileChange(String name, String email, LocalDate birthDate, String gender) {
    }

    /** 로그인한 회원. 그사이 정지·탈퇴했으면 다시 로그인하게 한다 */
    public Member active(long memberId) {
        Member m = members.findById(memberId).orElseThrow(() -> loginAgain());
        if (!m.isActive()) throw loginAgain();
        return m;
    }

    /** 로그인이 풀렸거나 쓸 수 없는 회원일 때 돌려줄 "다시 로그인해 주세요" 오류(401)를 만든다 */
    private static ApiException loginAgain() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "LOGIN_REQUIRED", "다시 로그인해 주세요");
    }

    /** 내 정보 보기: 회원·로그인 수단·등급 이름·문자/이메일 수신 동의를 모아 MyInfo로 돌려준다 */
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

    /** 내 정보 고치기: 이름·이메일·생년월일·성별 중 들어온 것만 확인하고, 실제로 바뀐 것만 변경 이력에 남긴 뒤 바꾼다 */
    @Transactional
    public void updateProfile(long memberId, ProfileChange c) {
        Member m = active(memberId);
        LocalDateTime now = LocalDateTime.now().withNano(0);
        if (c.name() != null) {
            String name = Rules.requiredEncrypted(c.name(), "INVALID_NAME", "이름");
            if (!name.equals(m.getMemberName())) {
                log(memberId, MemberChangeHistory.NAME, m.getMemberName(), name, now);
                m.changeName(name);
            }
        }
        if (c.email() != null) {
            String email = Rules.email(c.email());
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
            codes.require("GENDER", c.gender(), "성별");
            log(memberId, MemberChangeHistory.GENDER, m.getGenderCode(), c.gender(), now);
            m.changeGender(c.gender());
        }
    }

    /** 휴대전화 변경: 번호 형식·다른 계정 중복을 확인하고, 번호 변경 인증(CHANGE_CONTACT)을 마쳤으면 이력을 남기고 바꾼다 */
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

    /** 비밀번호 변경: 지금 비밀번호가 맞는지 확인하고 새 비밀번호 규칙을 따지면 바꾼다. 변경 이력에는 바뀐 사실만 남긴다 */
    @Transactional
    public void changePassword(long memberId, String current, String next) {
        active(memberId);
        MemberPassword pw = passwords.findById(memberId)
                .orElseThrow(() -> ApiException.badRequest("NO_PASSWORD", "소셜 로그인 회원은 비밀번호가 없습니다"));
        if (current == null || !encoder.matches(current, pw.getPasswordHash()))
            throw ApiException.badRequest("WRONG_PASSWORD", "지금 비밀번호가 맞지 않습니다");
        Rules.password(next);
        LocalDateTime now = LocalDateTime.now().withNano(0);
        pw.change(encoder.encode(next), now);
        log(memberId, MemberChangeHistory.PASSWORD, null, null, now);   // 비밀번호는 바뀐 사실만
    }

    /**
     * 아이디 찾기(CUS-02): 휴대전화 인증(FIND_ID)을 마친 번호의 회원 중 이름이 같은 회원. 탈퇴 회원은 찾지 않음.
     * 인증으로 본인임을 확인했으므로 아이디를 가리지 않고 보여 줌(알릴 것 65, 사용자 정함 2026-12-19). 이름이 다르거나 없으면 같은 오류(어느 쪽이 틀렸는지 알리지 않음)
     */
    @Transactional(readOnly = true)
    public Map<String, Object> findId(String name, String phone, Long verificationId) {
        Rules.mobile(phone);
        Rules.check(verificationId != null, "NOT_VERIFIED", "휴대전화 인증을 먼저 해 주세요");
        verification.requireVerified(verificationId, VerificationService.FIND_ID, phone, null);
        Member m = members.findByMobilePhoneHash(crypto.phoneHash(phone))
                .filter(x -> !Member.WITHDRAWN.equals(x.getMemberStatusCode()))
                .filter(x -> name != null && name.strip().equals(x.getMemberName()))
                .orElseThrow(() -> ApiException.notFound("MEMBER_NOT_FOUND", "이름과 휴대전화가 맞는 회원이 없습니다"));
        var ls = logins.findByMemberId(m.getMemberId());
        String loginId = ls.stream().filter(l -> MemberLogin.ID.equals(l.getLoginMethodCode())).map(MemberLogin::getLoginIdentifier).findFirst().orElse(null);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("loginId", loginId);
        out.put("loginMethods", ls.stream().map(MemberLogin::getLoginMethodCode).toList());
        out.put("joinedAt", m.getJoinedAt());
        return out;
    }

    /** 비밀번호 재설정(CUS-02, D73): 아이디의 회원 휴대전화로 인증(RESET_PASSWORD)했으면 새 비밀번호로. 잠금도 풀림(로그인 성공과 같게 ◆) */
    @Transactional
    public void resetPassword(String loginId, String phone, Long verificationId, String next) {
        Rules.mobile(phone);
        Rules.check(verificationId != null, "NOT_VERIFIED", "휴대전화 인증을 먼저 해 주세요");
        verification.requireVerified(verificationId, VerificationService.RESET_PASSWORD, phone, null);
        MemberLogin l = logins.findByLoginMethodCodeAndLoginIdentifier(MemberLogin.ID, loginId == null ? "" : loginId.strip())
                .orElseThrow(() -> ApiException.notFound("MEMBER_NOT_FOUND", "아이디와 휴대전화가 맞는 회원이 없습니다"));
        Member m = members.findById(l.getMemberId()).filter(x -> !Member.WITHDRAWN.equals(x.getMemberStatusCode()))
                .filter(x -> crypto.phoneHash(phone).equals(x.getMobilePhoneHash()))
                .orElseThrow(() -> ApiException.notFound("MEMBER_NOT_FOUND", "아이디와 휴대전화가 맞는 회원이 없습니다"));
        Rules.password(next);
        MemberPassword pw = passwords.findById(m.getMemberId())
                .orElseThrow(() -> ApiException.badRequest("NO_PASSWORD", "소셜 로그인 회원은 비밀번호가 없습니다"));
        LocalDateTime now = LocalDateTime.now().withNano(0);
        pw.change(encoder.encode(next), now);
        log(m.getMemberId(), MemberChangeHistory.PASSWORD, null, null, now);
    }

    /** 문자·이메일 수신 동의를 바꾼다. 바뀐 것만 현재 약관 버전으로 한 줄씩 더한다 */
    @Transactional
    public void changeMarketing(long memberId, Boolean sms, Boolean email) {
        active(memberId);
        Map<String, Boolean> now = consent(memberId);
        // 동의변경일시는 정밀일시(백만분의 1초, D270)라 같은 초에 두 번 바꿔도 (회원, 약관, 변경일시) 고유 키가 부딪히지 않는다
        LocalDateTime at = LocalDateTime.now().truncatedTo(ChronoUnit.MICROS);
        for (Terms t : terms.findCurrent(List.of(Terms.SMS, Terms.EMAIL), at)) {
            Boolean want = t.getTermsTypeCode().equals(Terms.SMS) ? sms : email;
            if (want != null && !want.equals(now.getOrDefault(t.getTermsTypeCode(), false))) {
                agreements.save(new MemberTermsAgreement(memberId, t.getTermsId(), want, at));
            }
        }
    }

    /**
     * 탈퇴(member 무결성 '탈퇴 처리', D75·D102·D231).
     * - 바로 WITHDRAWN(로그인 막음). 로그인수단·비밀번호·배송지·인증요청·좋아요·위시리스트·재입고알림 삭제(각 표 '삭제' 규칙)
     * - 회원정보변경이력은 이전값·이후값을 비우고 변경 사실만 남김(member_change_history '탈퇴')
     * - 결제 IP·대행사 원문은 바로 비움(결제 조건 124·238)
     * - 주문이 없거나 모두 끝났으면 바로 분리보관하고 개인정보를 비움. 끝나지 않은 주문이 있으면 마지막 주문이 끝날 때
     *   PrivacyJobs가 한다(조건 227). 그때까지 휴대전화 해시를 남겨 같은 번호로 다시 가입할 수 없게 한다(D231).
     */
    @Transactional
    public void withdraw(long memberId, String password) {
        Member m = active(memberId);
        // ★ 탈퇴 때 비밀번호 확인은 설계에 없음. 사용자 결정(2026-12-13): 지금처럼 확인함
        passwords.findById(memberId).ifPresent(pw -> {
            if (password == null || !encoder.matches(password, pw.getPasswordHash()))
                throw ApiException.badRequest("WRONG_PASSWORD", "비밀번호가 맞지 않습니다");
            passwords.delete(pw);
        });
        LocalDateTime now = LocalDateTime.now().withNano(0);
        logins.deleteAll(logins.findByMemberId(memberId));
        addresses.deleteAll(memberId);
        for (String t : new String[]{"member_verification", "product_like", "wishlist", "restock_alert"}) {
            jdbc.update("DELETE FROM " + t + " WHERE member_id = ?", memberId);
        }
        // 장바구니도 담은 상품과 함께 지움(주문 조건 11). 5-1에서 빠뜨려 5-3에서 고침
        jdbc.update("DELETE FROM cart WHERE member_id = ?", memberId);
        changes.findByMemberId(memberId).forEach(MemberChangeHistory::erase);
        points.expireAll(memberId, "회원 탈퇴로 소멸(D320)");   // 남은 적립금은 EXPIRE 한 줄로 0(조건 292)
        statusHistories.save(new MemberStatusHistory(memberId, LocalDateTime.now(), m.getMemberStatusCode(),
                Member.WITHDRAWN, "회원 탈퇴"));
        m.withdraw(now);
        members.flush();   // 아래는 SQL로 읽고 쓰므로 먼저 저장
        for (long orderId : jdbc.queryForList("SELECT order_id FROM orders WHERE member_id = ?", Long.class, memberId))
            privacy.clearPaymentTraces(orderId);
        archiveAndRemove(m);
    }

    /** 탈퇴할 때 주문이 남아 있던 회원: 이제 모두 끝났으면 분리보관하고 개인정보를 비움(D231). 비웠으면 true */
    @Transactional
    public boolean finishWithdrawal(long memberId) {
        Member m = members.findById(memberId).orElseThrow();
        if (!Member.WITHDRAWN.equals(m.getMemberStatusCode()) || m.getPersonalDataRemovedAt() != null) return false;
        return archiveAndRemove(m);
    }

    /** 주문이 하나라도 끝나지 않았으면 아무것도 옮기지 않음. 주문자는 회원 표에서 복사하므로 회원을 마지막에 비운다 */
    private boolean archiveAndRemove(Member m) {
        List<Long> orders = jdbc.queryForList("SELECT order_id FROM orders WHERE member_id = ? AND personal_data_removed_at IS NULL "
                + "ORDER BY order_id FOR UPDATE", Long.class, m.getMemberId());
        for (long id : orders) if (privacy.endedAt(id) == null) return false;
        for (long id : orders) privacy.archive(id, OrderPrivacyService.WITHDRAWN);
        m.removePersonalData(LocalDateTime.now().withNano(0));
        return true;
    }

    /** 회원 정보 변경 이력(member_change_history)에 한 줄 저장한다 */
    private void log(long memberId, String item, String before, String after, LocalDateTime at) {
        changes.save(new MemberChangeHistory(memberId, item, before, after, at));
    }

    /** 값을 글자로 바꾼다. null이면 null 그대로 */
    private static String str(Object o) {
        return o == null ? null : o.toString();
    }
}
