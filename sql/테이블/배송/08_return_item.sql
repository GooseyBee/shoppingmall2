-- 내용확인 c6e006b1d9ced37b
-- return_item 반품상품 (파생 · 상세)
--   반품요청에 담은 주문상품·수량, 교환이면 바꿀 단품, 검수 결과(RFD-06, D194)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, order_item, product_variant, return_request
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 재고: 245. 검수 합격은 묶인 개수에서 풂(RTN_OK), 불합격 반송은 창고·묶인 개수를 함께 뺌(RTN_BACK). 교환은 신청을 받아 줄 때 exchange_product_variant_id의 잡아 둔 개수를 늘리고, 없으면 RFD-13(애플리케이션, D253, D255)
--   [규칙] inspection_reject_reason_content: 228. 사람이 쓴 글은 개인정보를 파기할 때(분리보관 조건 41·183 또는 끝나고 5년 뒤 주문 조건 54) (개인정보 파기)로 바꿈. 결제 조건 131과 같음(애플리케이션, D236)
--   [규칙] 수량 합: 195. 한 주문상품의 반품 수량 합(REVOKED·REJECTED 제외) ≤ 배송완료된 수량(애플리케이션)
--   [삭제] : 배송·반품 기록은 삭제 거부(RESTRICT). 분리보관만 기한 뒤 삭제
--   [CHECK, 앱에서 검사] 194. 교환이면 교환단품 필수, 반품이면 빈칸, 같은 상품의 다른 단품(반품요청 표의 유형·단품 표를 봐야 함)

CREATE TABLE return_item (
  return_request_id BIGINT NOT NULL COMMENT '반품요청번호: 담긴 반품요청의 번호',
  order_item_id BIGINT NOT NULL COMMENT '주문상품번호: 돌려보내는 주문상품의 번호',
  return_request_quantity INT NOT NULL COMMENT '반품요청수량: 돌려보내는 개수',
  exchange_product_variant_id BIGINT NULL COMMENT '교환단품번호: 교환이면 새로 받을 단품(같은 상품의 다른 색상·사이즈). 반품이면 비어 있다',
  inspection_result_code VARCHAR(30) NULL COMMENT '검수결과코드: PASS 합격, PARTIAL 일부 합격, REJECT 불합격. 검수 전에는 비어 있다',
  inspection_pass_quantity INT NULL COMMENT '검수합격수량: 검수에 합격한 개수. 이만큼 환불·교환하고 묶인 개수에서 풀어 팔 수 있게 한다(재고변동 RTN_OK, RFD-14, D253)',
  inspection_reject_reason_content TEXT NULL COMMENT '검수불합격사유내용: 불합격 까닭(사용 흔적 등). 불합격이면 안내하고 반송한다(RFD-06)',
  inspected_at DATETIME NULL COMMENT '검수일시: 검수한 일시',
  inspection_worker_id BIGINT NULL COMMENT '검수작업자번호: 검수한 관리자의 번호',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (return_request_id, order_item_id),
  KEY idx_return_item_order_item (order_item_id),
  CONSTRAINT fk_return_item_return_request_id FOREIGN KEY (return_request_id) REFERENCES return_request (return_request_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_return_item_order_item_id FOREIGN KEY (order_item_id) REFERENCES order_item (order_item_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_return_item_exchange_product_variant_id FOREIGN KEY (exchange_product_variant_id) REFERENCES product_variant (product_variant_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_return_item_inspection_worker_id FOREIGN KEY (inspection_worker_id) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_return_item_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_return_item_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_return_item_inspection CHECK (return_request_quantity >= 1 AND (inspection_pass_quantity IS NULL OR inspection_pass_quantity BETWEEN 0 AND return_request_quantity) AND (COALESCE(inspection_result_code, '') <> 'PASS' OR COALESCE(inspection_pass_quantity, -1) = return_request_quantity) AND (COALESCE(inspection_result_code, '') <> 'REJECT' OR COALESCE(inspection_pass_quantity, -1) = 0) AND (inspection_result_code IS NULL) = (inspected_at IS NULL) AND (inspection_result_code IS NULL) = (inspection_worker_id IS NULL)) /* 조건 193 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='반품상품: 반품 신청한 상품·수량·교환 단품·검수 결과를 저장한다';
