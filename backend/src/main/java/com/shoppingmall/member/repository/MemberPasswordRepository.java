package com.shoppingmall.member.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.shoppingmall.member.domain.MemberPassword;

public interface MemberPasswordRepository extends JpaRepository<MemberPassword, Long> {

    /** 줄을 잠그고 읽음(같은 회원이 동시에 로그인할 때 차례로) */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    java.util.Optional<MemberPassword> findWithLockByMemberId(Long memberId);
}
