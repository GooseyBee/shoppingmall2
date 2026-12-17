-- 내용확인 a1dee605ff0ed071
-- sale_status_history 판매상태이력 (파생 · 이력)
--   상품의 판매 상태가 언제, 무엇에서 무엇으로, 누가 바꿨는지 바뀔 때마다 1줄.
--   예약 시각이 되어 자동으로 바뀌면 작업자가 비어 있다(D61).
--   처음 등록하면 이전 상태가 비어 있다.
--   현재 상태는 상품에 있다.
--   생김: 상품을 등록하거나 상태가 바뀔 때.
--   점 이력(D31)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, product
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [삭제] product_id: 참조하는 하위 데이터가 있으면 삭제 거부(RESTRICT)

CREATE TABLE sale_status_history (
  product_id BIGINT NOT NULL COMMENT '상품번호: 판매 상태가 변경된 상품의 번호',
  sale_status_changed_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '판매상태변경일시: 판매 상태가 변경된 일시',
  previous_sale_status_code VARCHAR(30) NULL COMMENT '이전판매상태코드: 변경 전 판매 상태. 상품을 처음 등록한 경우 비어 있다',
  changed_sale_status_code VARCHAR(30) NOT NULL COMMENT '이후판매상태코드: 변경 후 판매 상태',
  worker_id BIGINT NULL COMMENT '작업자번호: 판매 상태를 변경한 관리자의 번호. 판매 개시 일시 도래로 시스템이 자동 전환한 경우 비어 있다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (product_id, sale_status_changed_at),
  CONSTRAINT fk_sale_status_history_product_id FOREIGN KEY (product_id) REFERENCES product (product_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_sale_status_history_worker_id FOREIGN KEY (worker_id) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_sale_status_history_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_sale_status_history_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_sale_status_history_status CHECK (previous_sale_status_code IS NULL OR previous_sale_status_code <> changed_sale_status_code) /* 조건 changed_sale_status_code */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='판매상태이력: 상품의 판매 상태를 언제, 누가, 어떻게 바꿨는지 저장한다';
