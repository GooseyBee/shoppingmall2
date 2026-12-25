package com.shoppingmall.member.domain;

import java.time.LocalDateTime;

import com.shoppingmall.common.BaseTimeEntity;

import jakarta.persistence.*;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 로그인 수단(member_login). 아이디 가입은 login_method_code = ID, login_identifier = 아이디 */
@Entity
@Table(name = "member_login")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MemberLogin extends BaseTimeEntity {

    public static final String ID = "ID";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "member_login_id")
    private Long memberLoginId;
    @Column(name = "member_id", nullable = false)
    private Long memberId;
    @Column(name = "login_method_code", nullable = false)
    private String loginMethodCode;
    @Column(name = "login_identifier", nullable = false)
    private String loginIdentifier;
    @Column(name = "linked_at", nullable = false)
    private LocalDateTime linkedAt;

    /** 회원의 로그인 수단 한 줄을 만든다(연결 일시 = now) */
    public MemberLogin(long memberId, String method, String identifier, LocalDateTime now) {
        this.memberId = memberId;
        this.loginMethodCode = method;
        this.loginIdentifier = identifier;
        this.linkedAt = now;
    }
}
