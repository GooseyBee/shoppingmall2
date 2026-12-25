package com.shoppingmall.member.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.shoppingmall.member.domain.MemberAddress;

/** 배송지(member_address) 저장·조회 */
public interface MemberAddressRepository extends JpaRepository<MemberAddress, Long> {

    /** 한 회원의 배송지 목록. 기본 배송지 먼저, 그다음 최근 등록 순 */
    List<MemberAddress> findByMemberIdOrderByDefaultAddressDescMemberAddressIdDesc(long memberId);

    /** 한 회원의 배송지 개수(10개 제한 확인용) */
    long countByMemberId(long memberId);

    /** 배송지 번호와 회원번호가 모두 맞는 배송지(남의 배송지는 안 찾힘) */
    Optional<MemberAddress> findByMemberAddressIdAndMemberId(long id, long memberId);

    /** 한 회원의 기본 배송지 */
    Optional<MemberAddress> findByMemberIdAndDefaultAddressTrue(long memberId);
}
