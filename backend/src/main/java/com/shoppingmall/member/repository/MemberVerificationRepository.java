package com.shoppingmall.member.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.shoppingmall.member.domain.MemberVerification;

public interface MemberVerificationRepository extends JpaRepository<MemberVerification, Long> {
}
