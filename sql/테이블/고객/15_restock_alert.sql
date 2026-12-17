-- 내용확인 7777a52389a93ab7
-- restock_alert 재입고알림 (파생 · 교차)
--   품절된 단품이 다시 들어오면 알려 달라는 신청 1건에 1줄.
--   회원만, 재고가 0인 단품만 신청할 수 있다.
--   기다리는 신청은 회원 × 단품마다 1개이며, 알림을 받거나 취소한 뒤 다시 신청하면 새 줄이다.
--   알린 일시와 취소한 일시를 담는다.
--   생김: 품절 단품에 신청할 때.
--   지움: 탈퇴할 때(D17, D75)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, member, product_variant
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 신청 조건: 팔 수 있는 개수(창고 − 잡아 둔 − 묶인)가 0 이하인 단품만 신청 가능(애플리케이션, D256)
--   [규칙] 재신청: 알림을 받거나 취소한 뒤 다시 품절되면 새 행으로 신청
--   [삭제] member_id: 탈퇴 처리 때 함께 삭제(D75). 회원 행 자체는 삭제하지 않음(RESTRICT)
--   [삭제] product_variant_id: 단품 삭제 거부(RESTRICT)

CREATE TABLE restock_alert (
  restock_alert_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '재입고알림번호: 재입고 알림 신청을 식별하는 일련번호',
  member_id BIGINT NOT NULL COMMENT '회원번호: 알림을 신청한 회원의 번호. 회원만 신청할 수 있다(D17)',
  product_variant_id BIGINT NOT NULL COMMENT '단품번호: 재입고를 기다리는 단품(색상×사이즈)의 번호',
  requested_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '신청일시: 재입고 알림을 신청한 일시',
  notified_at DATETIME NULL COMMENT '알림일시: 재입고 알림을 보낸 일시. 아직 보내지 않았으면 비어 있다',
  canceled_at DATETIME NULL COMMENT '취소일시: 회원이 신청을 취소한 일시. 취소하지 않았으면 비어 있다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (restock_alert_id),
  UNIQUE KEY uk_restock_alert_waiting (product_variant_id, (CASE WHEN notified_at IS NULL AND canceled_at IS NULL THEN member_id END)),
  KEY idx_restock_alert_variant (product_variant_id),
  CONSTRAINT fk_restock_alert_member_id FOREIGN KEY (member_id) REFERENCES member (member_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_restock_alert_product_variant_id FOREIGN KEY (product_variant_id) REFERENCES product_variant (product_variant_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_restock_alert_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_restock_alert_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_restock_alert_end CHECK ((notified_at IS NULL OR canceled_at IS NULL) AND (notified_at IS NULL OR notified_at >= requested_at) AND (canceled_at IS NULL OR canceled_at >= requested_at)) /* 조건 notified_at, canceled_at */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='재입고알림: 품절 단품이 다시 들어오면 알려 달라는 회원의 신청을 저장한다';
