package com.shoppingmall.member.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.shoppingmall.member.domain.MemberChangeHistory;

public interface MemberChangeHistoryRepository extends JpaRepository<MemberChangeHistory, Long> {

    List<MemberChangeHistory> findByMemberId(long memberId);
}
