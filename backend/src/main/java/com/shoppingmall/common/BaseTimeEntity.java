package com.shoppingmall.common;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;

import lombok.Getter;

/** 모든 테이블 끝의 시스템 칸 4개(D153). 고객이 한 일은 등록·수정 사용자번호를 비워 둔다(관리자 번호만 넣음) */
@Getter
@MappedSuperclass
public abstract class BaseTimeEntity {

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
    @Column(name = "created_by", updatable = false)
    private Long createdBy;
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
    @Column(name = "updated_by")
    private Long updatedBy;

    /** 처음 저장할 때 JPA가 부른다: 등록 시각과 수정 시각을 지금(초 아래 버림)으로 넣는다 */
    @PrePersist
    void onCreate() {
        createdAt = LocalDateTime.now().withNano(0);
        updatedAt = createdAt;
    }

    /** 고쳐 저장할 때 JPA가 부른다: 수정 시각을 지금으로 바꾼다 */
    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now().withNano(0);
    }
}
