package com.shoppingmall.member.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.shoppingmall.member.domain.Member;

public interface MemberRepository extends JpaRepository<Member, Long> {

    boolean existsByMobilePhoneHash(String mobilePhoneHash);

    java.util.Optional<Member> findByMobilePhoneHash(String mobilePhoneHash);
}
