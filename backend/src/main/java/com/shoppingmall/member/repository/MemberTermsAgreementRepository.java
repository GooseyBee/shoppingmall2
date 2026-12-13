package com.shoppingmall.member.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.shoppingmall.member.domain.MemberTermsAgreement;

public interface MemberTermsAgreementRepository extends JpaRepository<MemberTermsAgreement, Long> {

    List<MemberTermsAgreement> findByMemberIdOrderByAgreementChangedAtDescMemberTermsAgreementIdDesc(long memberId);
}
