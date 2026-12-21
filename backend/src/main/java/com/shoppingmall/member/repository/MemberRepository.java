package com.shoppingmall.member.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.shoppingmall.member.domain.Member;

public interface MemberRepository extends JpaRepository<Member, Long> {

    boolean existsByMobilePhoneHash(String mobilePhoneHash);

    java.util.Optional<Member> findByMobilePhoneHash(String mobilePhoneHash);

    /** 줄을 잠그고 읽음(같은 회원이 동시에 로그인할 때 차례로) */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    java.util.Optional<Member> findWithLockByMemberId(Long memberId);
}
