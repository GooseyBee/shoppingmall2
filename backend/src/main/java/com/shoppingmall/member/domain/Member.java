package com.shoppingmall.member.domain;

import java.time.LocalDate;
import java.time.LocalDateTime;

import com.shoppingmall.common.BaseTimeEntity;
import com.shoppingmall.common.crypto.Encrypted;

import jakarta.persistence.*;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 회원(member). 이름·휴대전화·이메일은 암호화해 저장하고, 찾을 때는 해시 칸을 쓴다 */
@Entity
@org.hibernate.annotations.DynamicUpdate   // 바뀐 칸만 저장: 다른 처리가 같은 때 바꾼 칸(적립금 잔액 등)을 옛 값으로 덮지 않게
@Table(name = "member")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Member extends BaseTimeEntity {

    public static final String ACTIVE = "ACTIVE", SUSPENDED = "SUSPENDED", WITHDRAWN = "WITHDRAWN";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "member_id")
    private Long memberId;

    @Convert(converter = Encrypted.class)
    @Column(name = "member_name")
    private String memberName;
    @Convert(converter = Encrypted.class)
    @Column(name = "mobile_phone_number")
    private String mobilePhoneNumber;
    @Column(name = "mobile_phone_hash")
    private String mobilePhoneHash;
    @Column(name = "mobile_phone_verified_at")
    private LocalDateTime mobilePhoneVerifiedAt;
    @Convert(converter = Encrypted.class)
    @Column(name = "email")
    private String email;
    @Column(name = "email_hash")
    private String emailHash;
    @Column(name = "birth_date")
    private LocalDate birthDate;
    @Column(name = "gender_code")
    private String genderCode;
    @Column(name = "member_status_code", nullable = false)
    private String memberStatusCode;
    @Column(name = "member_grade_id", nullable = false)
    private Long memberGradeId;
    @Column(name = "joined_at", nullable = false)
    private LocalDateTime joinedAt;
    @Column(name = "last_login_at")
    private LocalDateTime lastLoginAt;
    @Column(name = "withdrawn_at")
    private LocalDateTime withdrawnAt;
    @Column(name = "withdrawn_phone_hash")
    private String withdrawnPhoneHash;
    @Column(name = "personal_data_removed_at")
    private LocalDateTime personalDataRemovedAt;

    /** 새 회원을 만든다(가입). 상태는 ACTIVE, 가입일시는 now */
    public static Member join(String name, String phone, String phoneHash, LocalDateTime phoneVerifiedAt,
                              String email, String emailHash, LocalDate birthDate, String genderCode,
                              long gradeId, LocalDateTime now) {
        Member m = new Member();
        m.memberName = name;
        m.mobilePhoneNumber = phone;
        m.mobilePhoneHash = phoneHash;
        m.mobilePhoneVerifiedAt = phoneVerifiedAt;
        m.email = email;
        m.emailHash = emailHash;
        m.birthDate = birthDate;
        m.genderCode = genderCode;
        m.memberStatusCode = ACTIVE;
        m.memberGradeId = gradeId;
        m.joinedAt = now;
        return m;
    }

    /** 정상(ACTIVE) 회원인지 */
    public boolean isActive() {
        return ACTIVE.equals(memberStatusCode);
    }

    /** 마지막 로그인 일시를 적는다 */
    public void loggedIn(LocalDateTime now) {
        lastLoginAt = now;
    }

    /** 이름을 바꾼다 */
    public void changeName(String v) { memberName = v; }

    /** 이메일과 이메일 해시를 바꾼다 */
    public void changeEmail(String v, String hash) { email = v; emailHash = hash; }

    /** 생년월일을 바꾼다 */
    public void changeBirthDate(LocalDate v) { birthDate = v; }

    /** 성별 코드를 바꾼다 */
    public void changeGender(String v) { genderCode = v; }

    /** 휴대전화 번호·해시·인증 일시를 바꾼다 */
    public void changePhone(String v, String hash, LocalDateTime verifiedAt) {
        mobilePhoneNumber = v;
        mobilePhoneHash = hash;
        mobilePhoneVerifiedAt = verifiedAt;
    }

    /** 탈퇴: 상태를 바꾸고 재가입 확인용 해시를 저장(D75). 휴대전화 해시는 개인정보를 비울 때까지 남겨 재가입을 막음(D231) */
    public void withdraw(LocalDateTime now) {
        memberStatusCode = WITHDRAWN;
        withdrawnAt = now;
        withdrawnPhoneHash = mobilePhoneHash;
    }

    /** 개인정보 제거: 회원번호만 남기고 비운다(D75, D102) */
    public void removePersonalData(LocalDateTime now) {
        memberName = null;
        mobilePhoneNumber = null;
        mobilePhoneHash = null;
        mobilePhoneVerifiedAt = null;
        email = null;
        emailHash = null;
        birthDate = null;
        genderCode = null;
        personalDataRemovedAt = now;
    }
}
