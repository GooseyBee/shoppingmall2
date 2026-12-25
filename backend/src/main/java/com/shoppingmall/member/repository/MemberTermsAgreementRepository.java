package com.shoppingmall.member.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.shoppingmall.member.domain.MemberTermsAgreement;

/** 약관 동의 이력(member_terms_agreement) 저장·조회 */
public interface MemberTermsAgreementRepository extends JpaRepository<MemberTermsAgreement, Long> {

    /** 한 회원의 동의 이력을 최근 것부터(약관마다 맨 앞 줄이 지금 상태) */
    List<MemberTermsAgreement> findByMemberIdOrderByAgreementChangedAtDescMemberTermsAgreementIdDesc(long memberId);
}
