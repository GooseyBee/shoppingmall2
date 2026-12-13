package com.shoppingmall.member.domain;

import jakarta.persistence.*;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 회원 등급(member_grade). 고객 기능에서는 읽기만 한다. 등급 관리는 관리자 기능에서 */
@Entity
@Table(name = "member_grade")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MemberGrade {

    @Id
    @Column(name = "member_grade_id")
    private Long memberGradeId;
    @Column(name = "member_grade_name", nullable = false)
    private String memberGradeName;
    @Column(name = "minimum_purchase_amount", nullable = false)
    private Integer minimumPurchaseAmount;
    @Column(name = "is_used", nullable = false)
    private Boolean used;
}
