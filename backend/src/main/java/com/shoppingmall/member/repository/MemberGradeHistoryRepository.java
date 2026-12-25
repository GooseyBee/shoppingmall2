package com.shoppingmall.member.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.shoppingmall.member.domain.MemberGradeHistory;

/** 회원 등급 이력(member_grade_history) 저장·조회. 키는 회원번호 + 등급시작일시 */
public interface MemberGradeHistoryRepository extends JpaRepository<MemberGradeHistory, MemberGradeHistory.Key> {
}
