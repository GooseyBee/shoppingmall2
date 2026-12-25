package com.shoppingmall.member.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.shoppingmall.member.domain.MemberChangeHistory;

/** 회원 정보 변경 이력(member_change_history) 저장·조회 */
public interface MemberChangeHistoryRepository extends JpaRepository<MemberChangeHistory, Long> {

    /** 한 회원의 변경 이력 모두(탈퇴 때 값을 비우려고 씀) */
    List<MemberChangeHistory> findByMemberId(long memberId);
}
