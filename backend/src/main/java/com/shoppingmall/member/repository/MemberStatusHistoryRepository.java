package com.shoppingmall.member.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.shoppingmall.member.domain.MemberStatusHistory;

public interface MemberStatusHistoryRepository extends JpaRepository<MemberStatusHistory, MemberStatusHistory.Key> {
}
