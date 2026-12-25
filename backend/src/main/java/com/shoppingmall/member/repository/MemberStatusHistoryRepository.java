package com.shoppingmall.member.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.shoppingmall.member.domain.MemberStatusHistory;

/** 회원 상태 이력(member_status_history) 저장·조회. 키는 회원번호 + 상태변경일시 */
public interface MemberStatusHistoryRepository extends JpaRepository<MemberStatusHistory, MemberStatusHistory.Key> {
}
