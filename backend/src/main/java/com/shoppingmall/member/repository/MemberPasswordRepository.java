package com.shoppingmall.member.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.shoppingmall.member.domain.MemberPassword;

public interface MemberPasswordRepository extends JpaRepository<MemberPassword, Long> {
}
