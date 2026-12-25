package com.shoppingmall.member.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.shoppingmall.member.domain.MemberVerification;

/** 인증 요청(member_verification) 저장·조회 */
public interface MemberVerificationRepository extends JpaRepository<MemberVerification, Long> {
}
