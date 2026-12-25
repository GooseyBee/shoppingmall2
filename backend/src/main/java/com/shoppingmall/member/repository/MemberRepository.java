package com.shoppingmall.member.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.shoppingmall.member.domain.Member;

/** 회원(member) 저장·조회 */
public interface MemberRepository extends JpaRepository<Member, Long> {

    /** 이 휴대전화 해시로 가입한 회원이 있는지(한 번호 한 계정) */
    boolean existsByMobilePhoneHash(String mobilePhoneHash);

    /** 휴대전화 해시로 회원을 찾는다(아이디 찾기) */
    java.util.Optional<Member> findByMobilePhoneHash(String mobilePhoneHash);

    /** 줄을 잠그고 읽음(같은 회원이 동시에 로그인할 때 차례로) */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    java.util.Optional<Member> findWithLockByMemberId(Long memberId);
}
