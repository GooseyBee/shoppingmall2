package com.shoppingmall.member.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.member.domain.MemberAddress;
import com.shoppingmall.member.repository.MemberAddressRepository;

import lombok.RequiredArgsConstructor;

/** 배송지(member_address 무결성): 10개까지(D77), 배송지가 있으면 1개는 기본, 기본을 지우면 다른 배송지를 기본으로 */
@Service
@RequiredArgsConstructor
public class AddressService {

    private final MemberAddressRepository addresses;

    /** 배송지 추가·고치기 요청. fixed = 고정 배송지, makeDefault = 기본 배송지로 할지 */
    public record AddressInput(String addressName, String recipientName, String recipientMobilePhone,
                               String recipientPhone, String postalCode, String baseAddress, String detailAddress,
                               Boolean fixed, Boolean makeDefault) {
        /** 배송지 이름만 바꾸고 기본 배송지로 하는 복사본을 만든다(가입 때 "기본 배송지"로 저장할 때 씀) */
        AddressInput withName(String name) {
            return new AddressInput(name, recipientName, recipientMobilePhone, recipientPhone, postalCode,
                    baseAddress, detailAddress, fixed, true);
        }
    }

    /** 회원의 배송지 목록. 기본 배송지 먼저, 그다음 최근 등록 순 */
    public List<MemberAddress> list(long memberId) {
        return addresses.findByMemberIdOrderByDefaultAddressDescMemberAddressIdDesc(memberId);
    }

    /** 배송지 추가: 10개가 넘으면 오류. 첫 배송지이거나 기본으로 고르면 기본 배송지로 저장한다 */
    @Transactional
    public MemberAddress add(long memberId, AddressInput in) {
        long count = addresses.countByMemberId(memberId);
        if (count >= Rules.MAX_ADDRESSES)
            throw ApiException.badRequest("TOO_MANY_ADDRESSES", "배송지는 10개까지 저장할 수 있습니다");
        boolean makeDefault = count == 0 || Boolean.TRUE.equals(in.makeDefault());
        if (makeDefault) clearDefault(memberId);
        MemberAddress a = new MemberAddress(memberId, makeDefault);
        fill(a, in);
        return addresses.save(a);
    }

    /** 배송지 고치기: 내 배송지인지 확인하고 내용을 바꾼다. 기본으로 고르면 기본 배송지로 바꾼다 */
    @Transactional
    public MemberAddress update(long memberId, long addressId, AddressInput in) {
        MemberAddress a = find(memberId, addressId);
        fill(a, in);
        if (Boolean.TRUE.equals(in.makeDefault()) && !a.getDefaultAddress()) makeDefault(memberId, a);
        return a;
    }

    /** 이 배송지를 기본 배송지로 한다(이미 기본이면 그대로) */
    @Transactional
    public void setDefault(long memberId, long addressId) {
        MemberAddress a = find(memberId, addressId);
        if (!a.getDefaultAddress()) makeDefault(memberId, a);
    }

    /** 배송지 지우기: 기본 배송지를 지우면 남은 것 중 가장 최근 배송지를 기본으로 한다 */
    @Transactional
    public void delete(long memberId, long addressId) {
        MemberAddress a = find(memberId, addressId);
        boolean wasDefault = a.getDefaultAddress();
        addresses.delete(a);
        addresses.flush();
        // ★ 어느 배송지를 새 기본으로 할지는 설계에 없음. 임시로 가장 최근에 등록한 배송지
        if (wasDefault) list(memberId).stream().findFirst().ifPresent(next -> next.setDefault(true));
    }

    /** 탈퇴 때 모두 지움 */
    @Transactional
    public void deleteAll(long memberId) {
        addresses.deleteAll(list(memberId));
    }

    /** 지금 기본 배송지를 끄고 이 배송지를 기본으로 한다 */
    private void makeDefault(long memberId, MemberAddress a) {
        clearDefault(memberId);
        a.setDefault(true);
    }

    /** DB가 회원마다 기본 배송지 1개만 허용하므로(uk_member_address_default) 먼저 끄고 바로 저장한다 */
    private void clearDefault(long memberId) {
        addresses.findByMemberIdAndDefaultAddressTrue(memberId).ifPresent(old -> {
            old.setDefault(false);
            addresses.flush();
        });
    }

    /** 회원의 배송지 한 건을 찾는다. 없거나 남의 배송지면 404 */
    private MemberAddress find(long memberId, long addressId) {
        return addresses.findByMemberAddressIdAndMemberId(addressId, memberId)   // 남의 배송지는 없는 것처럼
                .orElseThrow(() -> ApiException.notFound("ADDRESS_NOT_FOUND", "배송지가 없습니다"));
    }

    /** 요청 값을 확인(이름·받는 분·연락처·우편번호·주소)하고 배송지에 채운다. 틀리면 400 */
    private static void fill(MemberAddress a, AddressInput in) {
        String name = Rules.trimToNull(in.addressName());
        String recipient = Rules.trimToNull(in.recipientName());
        String phone = Rules.trimToNull(in.recipientPhone());
        String base = Rules.trimToNull(in.baseAddress());
        String detail = Rules.trimToNull(in.detailAddress());
        Rules.check(name != null && name.length() <= 100, "INVALID_ADDRESS_NAME", "배송지 이름을 확인해 주세요");   // D67, 칸 100자
        Rules.check(recipient != null && Rules.fitsEncrypted(recipient), "INVALID_RECIPIENT", "받는 분 이름을 확인해 주세요");
        Rules.mobile(in.recipientMobilePhone());
        Rules.check(phone == null || Rules.PHONE.matcher(phone).matches(), "INVALID_PHONE", "일반전화 번호를 숫자만 입력해 주세요");
        Rules.check(in.postalCode() != null && Rules.POSTAL.matcher(in.postalCode()).matches(), "INVALID_POSTAL_CODE", "우편번호는 5자리 숫자입니다");
        Rules.check(base != null && Rules.fitsEncrypted(base), "INVALID_ADDRESS", "주소를 확인해 주세요");
        Rules.check(Rules.fitsEncrypted(detail), "INVALID_ADDRESS", "나머지 주소가 너무 깁니다");
        a.fill(name, recipient, in.recipientMobilePhone(), phone, in.postalCode(), base, detail, Boolean.TRUE.equals(in.fixed()));
    }
}
