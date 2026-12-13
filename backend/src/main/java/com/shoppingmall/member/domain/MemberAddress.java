package com.shoppingmall.member.domain;

import com.shoppingmall.common.BaseTimeEntity;
import com.shoppingmall.common.crypto.Encrypted;

import jakarta.persistence.*;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 배송지(member_address). 회원마다 10개까지, 기본 배송지는 1개(D77) */
@Entity
@Table(name = "member_address")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MemberAddress extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "member_address_id")
    private Long memberAddressId;
    @Column(name = "member_id", nullable = false)
    private Long memberId;
    @Column(name = "address_name", nullable = false)
    private String addressName;
    @Convert(converter = Encrypted.class)
    @Column(name = "recipient_name", nullable = false)
    private String recipientName;
    @Convert(converter = Encrypted.class)
    @Column(name = "recipient_mobile_phone_number", nullable = false)
    private String recipientMobilePhoneNumber;
    @Convert(converter = Encrypted.class)
    @Column(name = "recipient_phone_number")
    private String recipientPhoneNumber;
    @Column(name = "postal_code", nullable = false, columnDefinition = "char(5)")
    private String postalCode;
    @Convert(converter = Encrypted.class)
    @Column(name = "base_address", nullable = false)
    private String baseAddress;
    @Convert(converter = Encrypted.class)
    @Column(name = "detail_address")
    private String detailAddress;
    @Column(name = "is_default", nullable = false)
    private Boolean defaultAddress;
    @Column(name = "is_fixed", nullable = false)
    private Boolean fixed;

    public MemberAddress(long memberId, boolean isDefault) {
        this.memberId = memberId;
        this.defaultAddress = isDefault;
        this.fixed = false;
    }

    public void fill(String addressName, String recipientName, String mobile, String phone, String postalCode,
                     String baseAddress, String detailAddress, boolean fixed) {
        this.addressName = addressName;
        this.recipientName = recipientName;
        this.recipientMobilePhoneNumber = mobile;
        this.recipientPhoneNumber = phone;
        this.postalCode = postalCode;
        this.baseAddress = baseAddress;
        this.detailAddress = detailAddress;
        this.fixed = fixed;
    }

    public void setDefault(boolean v) { defaultAddress = v; }
}
