package com.shoppingmall.member.domain;

import java.io.Serializable;
import java.time.LocalDateTime;

import com.shoppingmall.common.BaseTimeEntity;

import jakarta.persistence.*;

import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 회원 등급 이력(member_grade_history). 키 = 회원번호 + 등급시작일시. 끝나지 않은 행이 현재 등급 */
@Entity
@Table(name = "member_grade_history")
@IdClass(MemberGradeHistory.Key.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MemberGradeHistory extends BaseTimeEntity {

    public static final String JOIN = "JOIN";

    @Id
    @Column(name = "member_id")
    private Long memberId;
    @Id
    @Column(name = "grade_start_at", columnDefinition = "datetime(6)")
    private LocalDateTime gradeStartAt;
    @Column(name = "grade_end_at", columnDefinition = "datetime(6)")
    private LocalDateTime gradeEndAt;
    @Column(name = "member_grade_id", nullable = false)
    private Long memberGradeId;
    @Column(name = "grade_change_reason_code", nullable = false)
    private String gradeChangeReasonCode;

    public MemberGradeHistory(long memberId, LocalDateTime start, long gradeId, String reason) {
        this.memberId = memberId;
        this.gradeStartAt = start;
        this.memberGradeId = gradeId;
        this.gradeChangeReasonCode = reason;
    }

    @NoArgsConstructor
    @EqualsAndHashCode
    public static class Key implements Serializable {
        private Long memberId;
        private LocalDateTime gradeStartAt;
    }
}
