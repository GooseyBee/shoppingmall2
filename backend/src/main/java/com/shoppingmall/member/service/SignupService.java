package com.shoppingmall.member.service;

import com.shoppingmall.common.code.CodeService;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.common.crypto.CryptoService;
import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.member.domain.*;
import com.shoppingmall.member.repository.*;

import lombok.RequiredArgsConstructor;

/** 회원가입: 한 트랜잭션에서 회원·로그인수단·비밀번호·등급이력·상태이력·약관동의(+배송지)를 함께 만든다 */
@Service
@RequiredArgsConstructor
public class SignupService {

    /** 가입 화면에 보이는 약관 유형. GUEST_PRIVACY는 비회원 주문용이라 빠짐 */
    public static final List<String> JOIN_TERMS = List.of(Terms.USE, Terms.PRIVACY, Terms.AGE14, Terms.SMS, Terms.EMAIL);

    private final MemberRepository members;
    private final MemberLoginRepository logins;
    private final MemberPasswordRepository passwords;
    private final MemberGradeRepository grades;
    private final MemberGradeHistoryRepository gradeHistories;
    private final MemberStatusHistoryRepository statusHistories;
    private final TermsRepository terms;
    private final MemberTermsAgreementRepository agreements;
    private final VerificationService verification;
    private final AddressService addresses;
    private final CryptoService crypto;
    private final PasswordEncoder encoder;
    private final CodeService codes;

    /** 회원가입 요청: 아이디·비밀번호·이름·휴대전화·인증 요청 번호·이메일·생년월일·성별·동의한 약관 번호들·(선택) 배송지 */
    public record SignupCommand(String loginId, String password, String name, String mobilePhone,
                                Long verificationId, String email, LocalDate birthDate, String gender,
                                Set<Long> agreedTermsIds, AddressService.AddressInput address) {
    }

    /** 가입 화면에 보여 줄 지금 약관 목록(JOIN_TERMS 유형) */
    public List<Terms> joinTerms() {
        return terms.findCurrent(JOIN_TERMS, LocalDateTime.now());
    }

    /** 아이디를 쓸 수 있는지: 형식(영문 소문자·숫자 4~16자)이 맞고 아직 아무도 안 쓰면 true */
    public boolean loginIdAvailable(String loginId) {
        return loginId != null && Rules.LOGIN_ID.matcher(loginId).matches()
                && !logins.existsByLoginMethodCodeAndLoginIdentifier(MemberLogin.ID, loginId);
    }

    /** 회원가입: 입력·약관·중복·휴대전화 인증을 확인한 뒤 회원과 관련 줄을 모두 저장하고 새 회원번호를 돌려준다 */
    @Transactional
    public long signup(SignupCommand c) {
        LocalDateTime now = LocalDateTime.now().withNano(0);
        // 1) 입력 확인
        Rules.check(c.loginId() != null && Rules.LOGIN_ID.matcher(c.loginId()).matches(), "INVALID_LOGIN_ID",
                "아이디는 영문 소문자와 숫자 4~16자입니다");
        Rules.password(c.password());
        // 아이디 가입은 회원명·이메일·생년월일 필수(member 무결성 '필수 입력')
        String name = Rules.requiredEncrypted(c.name(), "INVALID_NAME", "이름");
        Rules.mobile(c.mobilePhone());
        String email = Rules.email(c.email());
        Rules.birthDate(c.birthDate(), now.toLocalDate());
        codes.require("GENDER", c.gender(), "성별");
        Rules.check(c.verificationId() != null, "NOT_VERIFIED", "휴대전화 인증을 먼저 해 주세요");

        // 2) 약관: 가입 화면의 현재 약관 중 필수는 모두 동의해야 함
        Map<Long, Terms> current = joinTerms().stream().collect(Collectors.toMap(Terms::getTermsId, Function.identity()));
        Set<Long> agreed = c.agreedTermsIds() == null ? Set.of() : c.agreedTermsIds();
        Rules.check(current.keySet().containsAll(agreed), "INVALID_TERMS", "지금 약관이 아닌 약관이 있습니다. 새로고침해 주세요");
        boolean requiredOk = current.values().stream().filter(Terms::getRequired).allMatch(t -> agreed.contains(t.getTermsId()));
        Rules.check(requiredOk, "REQUIRED_TERMS", "필수 약관에 모두 동의해 주세요");

        // 3) 중복: 아이디, 휴대전화(한 번호 한 계정, D76)
        if (logins.existsByLoginMethodCodeAndLoginIdentifier(MemberLogin.ID, c.loginId()))
            throw ApiException.conflict("DUPLICATE_LOGIN_ID", "이미 쓰는 아이디입니다");
        String phoneHash = crypto.phoneHash(c.mobilePhone());
        if (members.existsByMobilePhoneHash(phoneHash))
            throw ApiException.conflict("DUPLICATE_MOBILE", "이 휴대전화 번호로 가입한 계정이 있습니다. 아이디 찾기를 이용해 주세요");
        MemberVerification v = verification.requireVerified(c.verificationId(), VerificationService.JOIN, c.mobilePhone(), null);

        // 4) 저장
        MemberGrade grade = grades.findFirstByUsedTrueAndMinimumPurchaseAmountOrderByMemberGradeIdAsc(0)
                .orElseThrow(() -> new IllegalStateException("기본 등급(최소구매금액 0)이 없습니다"));
        Member m = members.save(Member.join(name, c.mobilePhone(), phoneHash, v.getVerifiedAt(), email,
                crypto.emailHash(email), c.birthDate(), c.gender(), grade.getMemberGradeId(), now));
        long id = m.getMemberId();
        v.usedBy(id);   // 같은 인증으로 두 번 가입 못 하게
        logins.save(new MemberLogin(id, MemberLogin.ID, c.loginId(), now));
        passwords.save(new MemberPassword(id, encoder.encode(c.password()), now));
        gradeHistories.save(new MemberGradeHistory(id, now, grade.getMemberGradeId(), MemberGradeHistory.JOIN));
        statusHistories.save(new MemberStatusHistory(id, now, null, Member.ACTIVE, null));
        LocalDateTime agreedAt = LocalDateTime.now().truncatedTo(ChronoUnit.MICROS);   // 동의변경일시는 정밀일시(D270)
        for (Terms t : current.values()) {   // 선택 약관도 동의 안 함(false)으로 남긴다
            agreements.save(new MemberTermsAgreement(id, t.getTermsId(), agreed.contains(t.getTermsId()), agreedAt));
        }
        if (c.address() != null) addresses.add(id, c.address().withName("기본 배송지"));
        return id;
    }
}
