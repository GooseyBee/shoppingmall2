package com.shoppingmall.member.domain;

import java.time.LocalDateTime;

import com.shoppingmall.common.BaseTimeEntity;
import com.shoppingmall.common.crypto.Encrypted;

import jakarta.persistence.*;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 회원 정보 변경 이력(member_change_history). 비밀번호는 바뀐 사실만 남기고 값은 비운다 */
@Entity
@Table(name = "member_change_history")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MemberChangeHistory extends BaseTimeEntity {

    public static final String NAME = "NAME", MOBILE = "MOBILE", EMAIL = "EMAIL", BIRTH = "BIRTH",
            GENDER = "GENDER", PASSWORD = "PASSWORD";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "member_change_history_id")
    private Long memberChangeHistoryId;
    @Column(name = "member_id", nullable = false)
    private Long memberId;
    @Column(name = "changed_item_code", nullable = false)
    private String changedItemCode;
    @Convert(converter = Encrypted.class)
    @Column(name = "previous_value")
    private String previousValue;
    @Convert(converter = Encrypted.class)
    @Column(name = "changed_value")
    private String changedValue;
    @Column(name = "changed_at", nullable = false)
    private LocalDateTime changedAt;

    /** 변경 이력 한 줄을 만든다: 회원, 바뀐 항목, 이전 값, 이후 값, 바뀐 일시 */
    public MemberChangeHistory(long memberId, String item, String before, String after, LocalDateTime at) {
        this.memberId = memberId;
        this.changedItemCode = item;
        this.previousValue = before;
        this.changedValue = after;
        this.changedAt = at;
    }

    /** 개인정보 제거 때 이전·이후 값도 비운다 */
    public void erase() {
        previousValue = null;
        changedValue = null;
    }
}
