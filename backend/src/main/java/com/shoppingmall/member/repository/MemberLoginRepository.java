package com.shoppingmall.member.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.shoppingmall.member.domain.MemberLogin;

/** 로그인 수단(member_login) 저장·조회 */
public interface MemberLoginRepository extends JpaRepository<MemberLogin, Long> {

    /** 로그인 수단과 식별값(예: ID + 아이디)으로 로그인 수단 줄을 찾는다 */
    Optional<MemberLogin> findByLoginMethodCodeAndLoginIdentifier(String method, String identifier);

    /** 이 로그인 수단·식별값(예: 아이디)을 이미 쓰는지 */
    boolean existsByLoginMethodCodeAndLoginIdentifier(String method, String identifier);

    /** 한 회원의 로그인 수단 모두 */
    List<MemberLogin> findByMemberId(long memberId);
}
