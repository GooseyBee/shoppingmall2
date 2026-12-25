package com.shoppingmall.member.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.shoppingmall.member.domain.MemberGrade;

/** 회원 등급(member_grade) 저장·조회 */
public interface MemberGradeRepository extends JpaRepository<MemberGrade, Long> {

    /** 가입 때 줄 기본 등급: 쓰는 등급 중 최소구매금액이 0인 가장 낮은 등급 */
    Optional<MemberGrade> findFirstByUsedTrueAndMinimumPurchaseAmountOrderByMemberGradeIdAsc(int amount);
}
