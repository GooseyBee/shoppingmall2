package com.shoppingmall.member.domain;

import java.time.LocalDateTime;

import com.shoppingmall.common.BaseTimeEntity;

import jakarta.persistence.*;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 비밀번호와 잠금(member_password). 소셜로만 가입한 회원은 행이 없다 */
@Entity
@Table(name = "member_password")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MemberPassword extends BaseTimeEntity {

    @Id
    @Column(name = "member_id")
    private Long memberId;
    @Column(name = "password_hash", nullable = false)
    private String passwordHash;
    @Column(name = "password_changed_at", nullable = false)
    private LocalDateTime passwordChangedAt;
    @Column(name = "login_failure_count", nullable = false)
    private Integer loginFailureCount;
    @Column(name = "locked_until_at")
    private LocalDateTime lockedUntilAt;

    /** 새 비밀번호 줄을 만든다. 틀린 횟수 0으로 시작 */
    public MemberPassword(long memberId, String hash, LocalDateTime now) {
        this.memberId = memberId;
        this.passwordHash = hash;
        this.passwordChangedAt = now;
        this.loginFailureCount = 0;
    }

    /** 지금(now) 잠겨 있는지: 잠금 끝 일시가 아직 안 지났으면 true */
    public boolean isLocked(LocalDateTime now) {
        return lockedUntilAt != null && lockedUntilAt.isAfter(now);
    }

    /** 틀린 횟수가 maxFailures가 되면 lockMinutes 동안 잠근다 */
    public void failed(LocalDateTime now, int maxFailures, int lockMinutes) {
        if (lockedUntilAt != null && !lockedUntilAt.isAfter(now)) loginFailureCount = 0;   // 잠금이 끝났으면 새로 셈
        loginFailureCount++;
        lockedUntilAt = loginFailureCount >= maxFailures ? now.plusMinutes(lockMinutes) : null;
    }

    /** 로그인 성공: 틀린 횟수와 잠금을 지운다 */
    public void succeeded() {
        loginFailureCount = 0;
        lockedUntilAt = null;
    }

    /** 비밀번호를 바꾸고 변경 일시를 적는다. 틀린 횟수·잠금도 지운다 */
    public void change(String hash, LocalDateTime now) {
        passwordHash = hash;
        passwordChangedAt = now;
        succeeded();
    }
}
