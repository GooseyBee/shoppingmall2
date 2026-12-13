package com.shoppingmall.member.domain;

import java.time.LocalDateTime;

import jakarta.persistence.*;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 약관(terms). 같은 유형에서 시행일이 지난 가장 높은 버전이 현재 약관. 고객 기능은 읽기만 한다 */
@Entity
@Table(name = "terms")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Terms {

    public static final String USE = "USE", PRIVACY = "PRIVACY", AGE14 = "AGE14", SMS = "SMS", EMAIL = "EMAIL";

    @Id
    @Column(name = "terms_id")
    private Long termsId;
    @Column(name = "terms_type_code", nullable = false)
    private String termsTypeCode;
    @Column(name = "terms_version", nullable = false)
    private Integer termsVersion;
    @Column(name = "terms_title", nullable = false)
    private String termsTitle;
    @Column(name = "terms_content", nullable = false, columnDefinition = "text")
    private String termsContent;
    @Column(name = "is_required", nullable = false)
    private Boolean required;
    @Column(name = "effective_at", nullable = false)
    private LocalDateTime effectiveAt;
}
