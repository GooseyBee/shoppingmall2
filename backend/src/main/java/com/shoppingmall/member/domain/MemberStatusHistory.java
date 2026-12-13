package com.shoppingmall.member.domain;

import java.io.Serializable;
import java.time.LocalDateTime;

import com.shoppingmall.common.BaseTimeEntity;

import jakarta.persistence.*;

import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 회원 상태 이력(member_status_history). 가입(빈칸→ACTIVE), 탈퇴(ACTIVE→WITHDRAWN) 때 한 줄씩 */
@Entity
@Table(name = "member_status_history")
@IdClass(MemberStatusHistory.Key.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MemberStatusHistory extends BaseTimeEntity {

    @Id
    @Column(name = "member_id")
    private Long memberId;
    @Id
    @Column(name = "status_changed_at", columnDefinition = "datetime(6)")
    private LocalDateTime statusChangedAt;
    @Column(name = "previous_status_code")
    private String previousStatusCode;
    @Column(name = "changed_status_code", nullable = false)
    private String changedStatusCode;
    @Column(name = "status_change_reason", columnDefinition = "text")
    private String statusChangeReason;

    public MemberStatusHistory(long memberId, LocalDateTime at, String before, String after, String reason) {
        this.memberId = memberId;
        this.statusChangedAt = at;
        this.previousStatusCode = before;
        this.changedStatusCode = after;
        this.statusChangeReason = reason;
    }

    @NoArgsConstructor
    @EqualsAndHashCode
    public static class Key implements Serializable {
        private Long memberId;
        private LocalDateTime statusChangedAt;
    }
}
