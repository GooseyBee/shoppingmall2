package com.shoppingmall.member.domain;

import java.time.LocalDateTime;

import com.shoppingmall.common.BaseTimeEntity;
import com.shoppingmall.common.crypto.Encrypted;

import jakarta.persistence.*;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 인증 요청(member_verification). 인증번호 원문은 저장하지 않고 해시만 둔다 */
@Entity
@Table(name = "member_verification")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MemberVerification extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "member_verification_id")
    private Long memberVerificationId;
    /** 가입 인증은 처음엔 비어 있고, 가입에 쓰이면 새 회원번호를 넣는다(한 번만 쓰게) */
    @Column(name = "member_id")
    private Long memberId;
    @Column(name = "verification_purpose_code", nullable = false)
    private String verificationPurposeCode;
    @Column(name = "verification_channel_code", nullable = false)
    private String verificationChannelCode;
    @Convert(converter = Encrypted.class)
    @Column(name = "verification_target", nullable = false)
    private String verificationTarget;
    @Column(name = "verification_hash", nullable = false)
    private String verificationHash;
    @Column(name = "attempt_count", nullable = false)
    private Integer attemptCount;
    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;
    @Column(name = "verified_at")
    private LocalDateTime verifiedAt;

    /** 새 인증 요청을 만든다. 시도 횟수 0으로 시작 */
    public MemberVerification(Long memberId, String purpose, String channel, String target, String hash,
                              LocalDateTime expiresAt) {
        this.memberId = memberId;
        this.verificationPurposeCode = purpose;
        this.verificationChannelCode = channel;
        this.verificationTarget = target;
        this.verificationHash = hash;
        this.attemptCount = 0;
        this.expiresAt = expiresAt;
    }

    /** 인증번호를 틀렸을 때 시도 횟수를 1 올린다 */
    public void wrong() { attemptCount++; }

    /** 인증을 마친 일시를 적는다 */
    public void verified(LocalDateTime now) { verifiedAt = now; }

    /** 이 인증을 쓴 회원번호를 적는다(같은 인증을 두 번 못 쓰게) */
    public void usedBy(long memberId) { this.memberId = memberId; }
}
