package com.shoppingmall.member.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.shoppingmall.member.domain.MemberLogin;

public interface MemberLoginRepository extends JpaRepository<MemberLogin, Long> {

    Optional<MemberLogin> findByLoginMethodCodeAndLoginIdentifier(String method, String identifier);

    boolean existsByLoginMethodCodeAndLoginIdentifier(String method, String identifier);

    List<MemberLogin> findByMemberId(long memberId);
}
