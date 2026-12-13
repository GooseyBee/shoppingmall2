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

    public boolean isActive() {
        return ACTIVE.equals(memberStatusCode);
    }

    public void loggedIn(LocalDateTime now) {
        lastLoginAt = now;
    }

    public void changeName(String v) { memberName = v; }

    public void changeEmail(String v, String hash) { email = v; emailHash = hash; }

    public void changeBirthDate(LocalDate v) { birthDate = v; }

    public void changeGender(String v) { genderCode = v; }

    public void changePhone(String v, String hash, LocalDateTime verifiedAt) {
        mobilePhoneNumber = v;
        mobilePhoneHash = hash;
        mobilePhoneVerifiedAt = verifiedAt;
    }

    /** 탈퇴: 상태를 바꾸고 번호 해시를 재가입 확인용 칸으로 옮긴다(D75). 같은 번호로 다시 가입할 수 있게 원래 해시 칸은 비움 */
    public void withdraw(LocalDateTime now) {
        memberStatusCode = WITHDRAWN;
        withdrawnAt = now;
        withdrawnPhoneHash = mobilePhoneHash;
        mobilePhoneHash = null;
    }

    /** 개인정보 제거: 회원번호만 남기고 비운다(D75, D102) */
    public void removePersonalData(LocalDateTime now) {
        memberName = null;
        mobilePhoneNumber = null;
        mobilePhoneVerifiedAt = null;
        email = null;
        emailHash = null;
        birthDate = null;
        genderCode = null;
        personalDataRemovedAt = now;
    }
}
