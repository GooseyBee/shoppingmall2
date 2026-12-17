-- 내용확인 0e7eefcb18acde94
-- escrow_delivery 에스크로배송 (파생 · 상세)
--   에스크로 결제의 상품을 보낼 때 토스에 배송을 등록한 결과. 배송상품과 1:1.
--   토스는 상품 하나에 배송 하나만 받는다(D190, 토스 에스크로 가이드)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, delivery_item
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] request_failure_content: 228. 사람이 쓴 글은 개인정보를 파기할 때(분리보관 조건 41·183 또는 끝나고 5년 뒤 주문 조건 54) (개인정보 파기)로 바꿈. 결제 조건 131과 같음(애플리케이션, D236)
--   [규칙] provider_escrow_product_key: 178. 같은 토스 상품은 성공한 등록 하나. 다시 보내면 토스 배송 수정(송장 정정)으로 바꿈(애플리케이션, 토스 에스크로 가이드)
--   [삭제] : 배송·반품 기록은 삭제 거부(RESTRICT). 분리보관만 기한 뒤 삭제

CREATE TABLE escrow_delivery (
  delivery_id BIGINT NOT NULL COMMENT '배송번호: 등록한 배송상품의 송장 번호',
  order_item_id BIGINT NOT NULL COMMENT '주문상품번호: 등록한 배송상품의 주문상품 번호',
  provider_escrow_product_key VARCHAR(200) NOT NULL COMMENT '대행사에스크로상품키: 토스 에스크로 거래 조회의 products[].id. 배송 등록의 targetId로 보낸다',
  provider_delivery_key VARCHAR(200) NULL COMMENT '대행사배송키: 토스가 준 배송 ID. 등록에 성공하면 채운다',
  escrow_delivery_method_code VARCHAR(30) NOT NULL DEFAULT 'SHIPMENT' COMMENT '에스크로배송방법코드: SHIPMENT 택배, DIRECT 직접 전달(등록 즉시 완료)',
  escrow_delivery_status_code VARCHAR(30) NULL COMMENT '에스크로배송상태코드: 토스가 알려 준 배송 상태. IN_TRANSIT 배송중, COMPLETED 배송완료. 등록 전에는 비어 있다',
  escrow_delivery_request_status_code VARCHAR(30) NOT NULL DEFAULT 'REQUESTED' COMMENT '에스크로배송요청상태코드: 등록 요청 결과. REQUESTED 요청, DONE 완료, FAILED 실패(DLV-14)',
  request_attempt_count INT NOT NULL DEFAULT 1 COMMENT '요청시도횟수: 등록을 요청한 횟수. 실패해 다시 시도하면 1씩 늘린다',
  request_failure_code VARCHAR(200) NULL COMMENT '요청실패코드: 토스가 준 실패 코드. 실패했을 때만',
  request_failure_content TEXT NULL COMMENT '요청실패내용: 토스가 준 실패 메시지. 실패했을 때만',
  escrow_delivery_requested_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '에스크로배송요청일시: 마지막으로 등록을 요청한 일시',
  escrow_delivery_request_completed_at DATETIME NULL COMMENT '에스크로배송요청완료일시: 등록에 성공한 일시',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (delivery_id, order_item_id),
  KEY idx_escrow_delivery_request (escrow_delivery_request_status_code, escrow_delivery_requested_at),
  CONSTRAINT fk_escrow_delivery_delivery_id FOREIGN KEY (delivery_id, order_item_id) REFERENCES delivery_item (delivery_id, order_item_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_escrow_delivery_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_escrow_delivery_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_escrow_delivery_request CHECK ((escrow_delivery_request_status_code <> 'DONE' OR (provider_delivery_key IS NOT NULL AND escrow_delivery_request_completed_at IS NOT NULL)) AND (escrow_delivery_request_status_code <> 'FAILED' OR request_failure_code IS NOT NULL) AND request_attempt_count >= 1) /* 조건 177 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='에스크로배송: 에스크로 결제의 상품마다 토스에 배송을 등록한 결과를 저장한다';
