package com.shoppingmall.member.domain;

import java.time.LocalDateTime;

import com.shoppingmall.common.BaseTimeEntity;

import jakarta.persistence.*;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 약관 동의 이력(member_terms_agreement). 고치지 않고 줄을 더한다. 약관마다 가장 최근 줄이 현재 상태 */
@Entity
@Table(name = "member_terms_agreement")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MemberTermsAgreement extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "member_terms_agreement_id")
    private Long memberTermsAgreementId;
    @Column(name = "member_id", nullable = false)
    private Long memberId;
    @Column(name = "terms_id", nullable = false)
    private Long termsId;
    @Column(name = "is_agreed", nullable = false)
    private Boolean agreed;
    @Column(name = "agreement_changed_at", nullable = false)
    private LocalDateTime agreementChangedAt;
    @Column(name = "result_notified_at")
    private LocalDateTime resultNotifiedAt;
    @Column(name = "reconfirmed_at")
    private LocalDateTime reconfirmedAt;

    /** 약관 동의 이력 한 줄을 만든다: 회원, 약관, 동의 여부, 동의 변경 일시 */
    public MemberTermsAgreement(long memberId, long termsId, boolean agreed, LocalDateTime at) {
        this.memberId = memberId;
        this.termsId = termsId;
        this.agreed = agreed;
        this.agreementChangedAt = at;
    }
}
