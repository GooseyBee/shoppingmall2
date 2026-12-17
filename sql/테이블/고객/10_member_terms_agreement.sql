-- 내용확인 9a8b32da03abc704
-- member_terms_agreement 약관동의이력 (파생 · 이력)
--   회원이 어느 약관 버전에 언제 동의하거나 철회했는지 의사를 표시할 때마다 1줄.
--   가장 최근 줄이 현재 상태다.
--   수신 동의는 처리 결과를 알린 일시와 2년마다 안내한 일시도 담고, 그 두 칸 말고는 고치지 않는다.
--   필수 약관의 철회는 탈퇴로 처리한다.
--   비회원의 동의는 주문약관동의에 둔다(D94).
--   생김: 가입, 동의, 철회 때마다.
--   탈퇴해도 회원번호로만 남는다.
--   보관 기간은 미정(D78)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, member, terms
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 필수 약관 철회: 필수 약관의 철회는 회원 탈퇴로 처리(애플리케이션)
--   [규칙] 수신 철회: 마지막 동의가 false면 광고를 보내지 않음(정보통신망법 제50조 제2항)
--   [규칙] 야간 광고: 오후 9시~오전 8시 광고는 별도 동의가 필요하므로 보내지 않음(정보통신망법 제50조 제3항, D78)
--   [규칙] 수정: result_notified_at·reconfirmed_at 외에는 수정하지 않음
--   [삭제] member_id: 동의 증명을 위해 탈퇴 후에도 회원번호로만 유지. 보관 기간은 미정(RESTRICT)

CREATE TABLE member_terms_agreement (
  member_terms_agreement_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '동의이력번호: 동의 이력을 식별하는 일련번호',
  member_id BIGINT NOT NULL COMMENT '회원번호: 동의하거나 철회한 회원의 번호',
  terms_id BIGINT NOT NULL COMMENT '약관번호: 동의하거나 철회한 약관 버전의 번호',
  is_agreed BOOLEAN NOT NULL COMMENT '동의여부: true 동의(유지 확인 포함), false 철회·거부. 가장 최근 행이 현재 상태다',
  agreement_changed_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '동의변경일시: 동의·철회 의사를 표시한 일시. 같은 초에 두 번 바꿔도 고유 키가 부딪히지 않게 백만분의 1초까지 저장한다(D270)',
  result_notified_at DATETIME NULL COMMENT '결과통지일시: SMS·이메일 수신 동의·철회의 처리 결과를 회원에게 알린 일시. 의사 표시일부터 14일 이내. 수신 동의가 아닌 약관은 비어 있다(정보통신망법 시행령 제62조의2, D78)',
  reconfirmed_at DATETIME NULL COMMENT '재확인일시: 수신 동의 여부를 2년마다 확인해 안내한 마지막 일시. 확인한 적이 없거나 수신 동의가 아니면 비어 있다(같은 영 제62조의3, D78)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (member_terms_agreement_id),
  UNIQUE KEY uk_member_terms_agreement (member_id, terms_id, agreement_changed_at),
  KEY idx_member_terms_agreement_terms (terms_id),
  CONSTRAINT fk_member_terms_agreement_member_id FOREIGN KEY (member_id) REFERENCES member (member_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_member_terms_agreement_terms_id FOREIGN KEY (terms_id) REFERENCES terms (terms_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_member_terms_agreement_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_member_terms_agreement_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_member_terms_agreement_dates CHECK ((result_notified_at IS NULL OR result_notified_at >= agreement_changed_at) AND (reconfirmed_at IS NULL OR reconfirmed_at >= agreement_changed_at)) /* 조건 result_notified_at, reconfirmed_at */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='약관동의이력: 회원이 어느 약관에 언제 동의하거나 철회했는지 저장한다';
