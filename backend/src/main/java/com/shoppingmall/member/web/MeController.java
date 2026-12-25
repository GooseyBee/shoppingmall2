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

    /** 휴대전화 변경 요청: 새 번호와 인증 요청 번호 */
    public record PhoneChange(String mobilePhone, Long verificationId) {
    }

    /** 비밀번호 변경 요청: 지금 비밀번호와 새 비밀번호 */
    public record PasswordChange(String currentPassword, String newPassword) {
    }

    /** 문자·이메일 수신 동의 변경 요청. 비어 있는 것은 바꾸지 않는다 */
    public record MarketingChange(Boolean sms, Boolean email) {
    }

    /** 탈퇴 요청: 비밀번호 확인용 */
    public record WithdrawRequest(String password) {
    }

    /** 화면에 돌려주는 배송지 한 건 */
    public record AddressView(long addressId, String addressName, String recipientName, String recipientMobilePhone,
                              String recipientPhone, String postalCode, String baseAddress, String detailAddress,
                              boolean isDefault, boolean fixed) {
        /** 배송지 엔티티(MemberAddress)를 화면용 AddressView로 바꾼다 */
        static AddressView of(MemberAddress a) {
            return new AddressView(a.getMemberAddressId(), a.getAddressName(), a.getRecipientName(),
                    a.getRecipientMobilePhoneNumber(), a.getRecipientPhoneNumber(), a.getPostalCode(),
                    a.getBaseAddress(), a.getDetailAddress(), a.getDefaultAddress(), a.getFixed());
        }
    }

    /** GET /api/members/me: 내 정보 보기 */
    @GetMapping
    public MemberService.MyInfo me(HttpServletRequest req) {
        return members.me(LoginSession.requireMemberId(req));
    }

    /** PATCH /api/members/me: 내 정보(이름·이메일·생년월일·성별) 고치고, 고친 내 정보를 돌려준다 */
    @PatchMapping
    public MemberService.MyInfo update(@RequestBody MemberService.ProfileChange c, HttpServletRequest req) {
        long id = LoginSession.requireMemberId(req);
        members.updateProfile(id, c);
        return members.me(id);
    }

    /** PUT /api/members/me/mobile-phone: 인증을 마친 새 휴대전화 번호로 바꾼다. 인증 번호가 없으면 400 */
    @PutMapping("/mobile-phone")
    public MemberService.MyInfo changePhone(@RequestBody PhoneChange c, HttpServletRequest req) {
        long id = LoginSession.requireMemberId(req);
        if (c.verificationId() == null)
            throw com.shoppingmall.common.web.ApiException.badRequest("NOT_VERIFIED", "휴대전화 인증을 먼저 해 주세요");
        members.changePhone(id, c.mobilePhone(), c.verificationId());
        return members.me(id);
    }

    /** PUT /api/members/me/password: 비밀번호 변경 */
    @PutMapping("/password")
    public Map<String, Object> changePassword(@RequestBody PasswordChange c, HttpServletRequest req) {
        members.changePassword(LoginSession.requireMemberId(req), c.currentPassword(), c.newPassword());
        return Map.of("changed", true);
    }

    /** PUT /api/members/me/marketing: 문자·이메일 수신 동의를 바꾸고 내 정보를 돌려준다 */
    @PutMapping("/marketing")
    public MemberService.MyInfo marketing(@RequestBody MarketingChange c, HttpServletRequest req) {
        long id = LoginSession.requireMemberId(req);
        members.changeMarketing(id, c.sms(), c.email());
        return members.me(id);
    }

    /** POST /api/members/me/withdraw: 탈퇴하고 로그아웃한다 */
    @PostMapping("/withdraw")
    public Map<String, Object> withdraw(@RequestBody WithdrawRequest r, HttpServletRequest req) {
        members.withdraw(LoginSession.requireMemberId(req), r.password());
        LoginSession.logout(req);
        return Map.of("withdrawn", true);
    }

    /** GET /api/members/me/addresses: 내 배송지 목록(기본 배송지 먼저) */
    @GetMapping("/addresses")
    public List<AddressView> addresses(HttpServletRequest req) {
        return addresses.list(LoginSession.requireMemberId(req)).stream().map(AddressView::of).toList();
    }

    /** POST /api/members/me/addresses: 배송지 추가(201). 정상 회원인지 먼저 확인 */
    @PostMapping("/addresses")
    @ResponseStatus(HttpStatus.CREATED)
    public AddressView addAddress(@RequestBody AddressService.AddressInput in, HttpServletRequest req) {
        long id = LoginSession.requireMemberId(req);
        members.active(id);
        return AddressView.of(addresses.add(id, in));
    }

    /** PUT /api/members/me/addresses/{addressId}: 내 배송지 고치기 */
    @PutMapping("/addresses/{addressId}")
    public AddressView updateAddress(@PathVariable long addressId, @RequestBody AddressService.AddressInput in,
                                     HttpServletRequest req) {
        long id = LoginSession.requireMemberId(req);
        members.active(id);
        return AddressView.of(addresses.update(id, addressId, in));
    }

    /** POST /api/members/me/addresses/{addressId}/default: 이 배송지를 기본 배송지로 */
    @PostMapping("/addresses/{addressId}/default")
    public Map<String, Object> setDefault(@PathVariable long addressId, HttpServletRequest req) {
        addresses.setDefault(LoginSession.requireMemberId(req), addressId);
        return Map.of("defaultAddressId", addressId);
    }

    /** DELETE /api/members/me/addresses/{addressId}: 내 배송지 지우기 */
    @DeleteMapping("/addresses/{addressId}")
    public Map<String, Object> deleteAddress(@PathVariable long addressId, HttpServletRequest req) {
        addresses.delete(LoginSession.requireMemberId(req), addressId);
        return Map.of("deleted", true);
    }
}
