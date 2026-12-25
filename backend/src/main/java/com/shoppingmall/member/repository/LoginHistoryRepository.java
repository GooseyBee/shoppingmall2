package com.shoppingmall.member.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.shoppingmall.member.domain.LoginHistory;

/** 로그인 이력(login_history) 저장·조회 */
public interface LoginHistoryRepository extends JpaRepository<LoginHistory, Long> {
}
