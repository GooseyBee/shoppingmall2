package com.shoppingmall.member.web;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import com.shoppingmall.common.web.LoginSession;
import com.shoppingmall.member.domain.MemberAddress;
import com.shoppingmall.member.service.AddressService;
import com.shoppingmall.member.service.MemberService;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;

/** 내 정보와 배송지. 모두 로그인해야 쓸 수 있고, 세션의 회원번호로만 찾는다(남의 정보는 볼 수 없음) */
@RestController
@RequestMapping("/api/members/me")
@RequiredArgsConstructor
public class MeController {

    private final MemberService members;
    private final AddressService addresses;

    public record PhoneChange(String mobilePhone, Long verificationId) {
    }

    public record PasswordChange(String currentPassword, String newPassword) {
    }

    public record MarketingChange(Boolean sms, Boolean email) {
    }

    public record WithdrawRequest(String password) {
    }

    public record AddressView(long addressId, String addressName, String recipientName, String recipientMobilePhone,
                              String recipientPhone, String postalCode, String baseAddress, String detailAddress,
                              boolean isDefault, boolean fixed) {
        static AddressView of(MemberAddress a) {
            return new AddressView(a.getMemberAddressId(), a.getAddressName(), a.getRecipientName(),
                    a.getRecipientMobilePhoneNumber(), a.getRecipientPhoneNumber(), a.getPostalCode(),
                    a.getBaseAddress(), a.getDetailAddress(), a.getDefaultAddress(), a.getFixed());
        }
    }

    @GetMapping
    public MemberService.MyInfo me(HttpServletRequest req) {
        return members.me(LoginSession.requireMemberId(req));
    }

    @PatchMapping
    public MemberService.MyInfo update(@RequestBody MemberService.ProfileChange c, HttpServletRequest req) {
        long id = LoginSession.requireMemberId(req);
        members.updateProfile(id, c);
        return members.me(id);
    }

    @PutMapping("/mobile-phone")
    public MemberService.MyInfo changePhone(@RequestBody PhoneChange c, HttpServletRequest req) {
        long id = LoginSession.requireMemberId(req);
        if (c.verificationId() == null)
            throw com.shoppingmall.common.web.ApiException.badRequest("NOT_VERIFIED", "휴대전화 인증을 먼저 해 주세요");
        members.changePhone(id, c.mobilePhone(), c.verificationId());
        return members.me(id);
    }

    @PutMapping("/password")
    public Map<String, Object> changePassword(@RequestBody PasswordChange c, HttpServletRequest req) {
        members.changePassword(LoginSession.requireMemberId(req), c.currentPassword(), c.newPassword());
        return Map.of("changed", true);
    }

    @PutMapping("/marketing")
    public MemberService.MyInfo marketing(@RequestBody MarketingChange c, HttpServletRequest req) {
        long id = LoginSession.requireMemberId(req);
        members.changeMarketing(id, c.sms(), c.email());
        return members.me(id);
    }

    @PostMapping("/withdraw")
    public Map<String, Object> withdraw(@RequestBody WithdrawRequest r, HttpServletRequest req) {
        members.withdraw(LoginSession.requireMemberId(req), r.password());
        LoginSession.logout(req);
        return Map.of("withdrawn", true);
    }

    @GetMapping("/addresses")
    public List<AddressView> addresses(HttpServletRequest req) {
        return addresses.list(LoginSession.requireMemberId(req)).stream().map(AddressView::of).toList();
    }

    @PostMapping("/addresses")
    @ResponseStatus(HttpStatus.CREATED)
    public AddressView addAddress(@RequestBody AddressService.AddressInput in, HttpServletRequest req) {
        long id = LoginSession.requireMemberId(req);
        members.active(id);
        return AddressView.of(addresses.add(id, in));
    }

    @PutMapping("/addresses/{addressId}")
    public AddressView updateAddress(@PathVariable long addressId, @RequestBody AddressService.AddressInput in,
                                     HttpServletRequest req) {
        long id = LoginSession.requireMemberId(req);
        members.active(id);
        return AddressView.of(addresses.update(id, addressId, in));
    }

    @PostMapping("/addresses/{addressId}/default")
    public Map<String, Object> setDefault(@PathVariable long addressId, HttpServletRequest req) {
        addresses.setDefault(LoginSession.requireMemberId(req), addressId);
        return Map.of("defaultAddressId", addressId);
    }

    @DeleteMapping("/addresses/{addressId}")
    public Map<String, Object> deleteAddress(@PathVariable long addressId, HttpServletRequest req) {
        addresses.delete(LoginSession.requireMemberId(req), addressId);
        return Map.of("deleted", true);
    }
}
