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

    /** 상태 이력 한 줄을 만든다: 회원, 바뀐 일시, 이전 상태, 바뀐 상태, 사유 */
    public MemberStatusHistory(long memberId, LocalDateTime at, String before, String after, String reason) {
        this.memberId = memberId;
        this.statusChangedAt = at;
        this.previousStatusCode = before;
        this.changedStatusCode = after;
        this.statusChangeReason = reason;
    }

    /** 상태 이력의 키(회원번호 + 상태변경일시)를 담는 클래스(JPA 복합키용) */
    @NoArgsConstructor
    @EqualsAndHashCode
    public static class Key implements Serializable {
        private Long memberId;
        private LocalDateTime statusChangedAt;
    }
}
