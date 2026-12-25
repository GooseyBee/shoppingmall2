package com.shoppingmall.member.domain;

import java.time.LocalDateTime;

import com.shoppingmall.common.BaseTimeEntity;

import jakarta.persistence.*;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 로그인 이력(login_history). 성공·실패 모두 남긴다. 없는 아이디로 시도하면 회원번호는 비어 있다 */
@Entity
@Table(name = "login_history")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LoginHistory extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "login_history_id")
    private Long loginHistoryId;
    @Column(name = "member_id")
    private Long memberId;
    @Column(name = "login_method_code", nullable = false)
    private String loginMethodCode;
    @Column(name = "login_at", nullable = false)
    private LocalDateTime loginAt;
    @Column(name = "is_success", nullable = false)
    private Boolean success;
    @Column(name = "ip_address", nullable = false)
    private String ipAddress;
    @Column(name = "user_agent", columnDefinition = "text")
    private String userAgent;

    /** 로그인 이력 한 줄을 만든다: 회원(없으면 null), 로그인 수단, 일시, 성공 여부, IP, 브라우저 정보 */
    public LoginHistory(Long memberId, String method, LocalDateTime at, boolean success, String ip, String userAgent) {
        this.memberId = memberId;
        this.loginMethodCode = method;
        this.loginAt = at;
        this.success = success;
        this.ipAddress = ip;
        this.userAgent = userAgent;
    }
}
