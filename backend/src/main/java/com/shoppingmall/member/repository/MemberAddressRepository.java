package com.shoppingmall.member.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.shoppingmall.member.domain.MemberAddress;

public interface MemberAddressRepository extends JpaRepository<MemberAddress, Long> {

    List<MemberAddress> findByMemberIdOrderByDefaultAddressDescMemberAddressIdDesc(long memberId);

    long countByMemberId(long memberId);

    Optional<MemberAddress> findByMemberAddressIdAndMemberId(long id, long memberId);

    Optional<MemberAddress> findByMemberIdAndDefaultAddressTrue(long memberId);
}
