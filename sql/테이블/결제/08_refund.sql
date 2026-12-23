-- 내용확인 11676ec3b3970bbe
-- refund 환불 (핵심 · 행위)
--   고객에게 돌려줄 돈 1건: 어느 주문의 무엇을, 얼마를 빼고 얼마를 돌려주는지.
--   실제로 돈을 돌려주는 일은 결제취소가 하고, 결제취소가 이 환불을 가리킨다.
--   반품 신청·회수·검수는 주문·배송 영역에 있다(D182, D185)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, orders, return_request
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] initial_delivery_fee_deduction_amount, delivery_fee_refund_amount: 279. 처음 배송비는 손님 사정으로 일부만 취소·반품해 남은 상품이 무료 배송 기준 아래일 때만 빼고, 같은 주문의 앞 환불(실패 제외)에서 이미 뺀 만큼은 다시 빼지 않음. 남은 주문상품이 하나도 없게 되면 앞 환불에서 뺀 합을 배송비환불금액에 더해 돌려줌. 그래서 나눠서 반품하든 한꺼번에 반품하든 돌려받는 처음 배송비가 같음. 반품 배송비는 따로 셈(애플리케이션, D177, D296, D312)
--   [규칙] refund_due_at, delay_compensation_amount: 150. 환불기한 = 돌려받은 날(보내지 않았으면 철회한 날) + 3영업일(영업일은 토·일과 휴일 표를 뺀 날, 시각은 그대로, D285). 기한을 넘겨 돌려주면 넘긴 날수 × 환불금액 × 연 15% / 365를 지연배상금으로 더함(애플리케이션, 법 제18조 2항, 시행령 제21조의3, D185)
--   [규칙] refund_account_number, refund_account_holder_name: 151. 환불 계좌는 암호화하고 환불을 마친 날 + 90일 뒤 비움. 탈퇴하면 진행 중인 환불을 마친 뒤 곧바로 비움(애플리케이션, RFD-16, 90일은 통지 원문과 같은 제안값)
--   [CHECK, 앱에서 검사] 148. 가상계좌·에스크로 경우의 계좌 필수 여부(결제 표를 봐야 함)
--   [CHECK, 앱에서 검사] 149. 완료 결제취소 금액의 합 = 환불금액(여러 줄의 합)

CREATE TABLE refund (
  refund_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '환불번호: 환불을 식별하는 일련번호. DB가 자동으로 부여한다(D141)',
  order_id BIGINT NOT NULL COMMENT '주문번호: 환불하는 주문의 번호',
  return_request_id BIGINT NULL COMMENT '반품요청번호: 반품·교환으로 돌려주는 돈이면 그 반품요청의 번호. 출고 전 취소·품절이면 비어 있다. 반품도착일시부터 환불 기한을 센다(D197)',
  refund_reason_code VARCHAR(30) NOT NULL COMMENT '환불사유코드: CUSTOMER 고객 변심, OUT_OF_STOCK 품절, RETURN 반품(불량·오배송 포함) 등. 결제취소 사유와 같은 코드',
  refund_item_total_amount INT NOT NULL COMMENT '환불상품금액: 돌려줄 주문상품 몫의 합(원). 환불상품 금액의 합과 같다(RFD-07)',
  delivery_fee_refund_amount INT NOT NULL DEFAULT 0 COMMENT '배송비환불금액: 함께 돌려주는 배송비(원). 출고 전 전체 취소·품절·광고와 다른 상품이면 낸 배송비. 결국 모두 취소·반품되면 앞 환불에서 뺀 처음 배송비도 여기에 더해 돌려준다(D312). 없으면 0(D185, 환불_설계방법.md 7번 Magento shipping_amount 등)',
  return_delivery_fee_deduction_amount INT NOT NULL DEFAULT 0 COMMENT '반품배송비차감금액: 변심 반품이면 빼는 반품 배송비(원). 광고와 다르면 0(RFD-07, RFD-18)',
  initial_delivery_fee_deduction_amount INT NOT NULL DEFAULT 0 COMMENT '처음배송비차감금액: 일부를 돌려받아 무료 배송 기준이 깨지면 빼는 처음 배송비(원). 손님 사정일 때만 뺀다: 주문 취소는 사유가 단순변심·기타, 반품은 책임코드가 CUSTOMER. 품절 등 가게 사정이나 책임이 SELLER면 0. 한 주문에서 이미 뺀 만큼은 다시 빼지 않는다(D177, RFD-07, D296, D312)',
  delay_compensation_amount INT NOT NULL DEFAULT 0 COMMENT '지연배상금액: 환불 기한을 넘긴 날수만큼 연 15%로 계산해 더 돌려주는 돈(원). 없으면 0(RFD-09)',
  refund_amount INT NOT NULL COMMENT '환불금액: 실제로 돌려줄 돈(원) = 환불상품금액 + 배송비환불 − 두 차감 + 지연배상금. 적립금 몫은 돈으로 돌려주지 않고 적립금변동이력(USE_CNCL·EARN_CNCL)으로 처리(RFD-11, D323)',
  refund_due_at DATETIME NOT NULL COMMENT '환불기한일시: 돌려받은 날(보내지 않았으면 철회한 날)부터 3영업일(RFD-08)',
  refund_status_code VARCHAR(30) NOT NULL DEFAULT 'REQUESTED' COMMENT '환불상태코드: REQUESTED 요청, IN_PROGRESS 처리중, DONE 완료, FAILED 실패 중 하나',
  refund_bank_code VARCHAR(30) NULL COMMENT '환불은행코드: 가상계좌 결제를 돌려줄 고객 계좌의 은행. 카드·간편결제는 결제취소로 바로 돌려주므로 비어 있고, 에스크로 고객 취소 요청(계좌는 토스가 받음)이거나 계좌를 비웠어도 비어 있다(RFD-01, RFD-10, 토스 refundReceiveAccount, D190)',
  refund_account_number VARCHAR(500) NULL COMMENT '환불계좌번호: 돌려줄 고객 계좌번호(암호화). 가상계좌 결제가 아니거나, 환불을 마치고 90일이 지나 비웠으면 비어 있다(RFD-01, RFD-16, 조건 151)',
  refund_account_holder_name VARCHAR(500) NULL COMMENT '환불예금주명: 돌려줄 계좌의 예금주(암호화). 가상계좌 결제가 아니거나, 환불을 마치고 90일이 지나 비웠으면 비어 있다(RFD-01, RFD-16, 조건 151)',
  refund_requested_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '환불요청일시: 환불을 만든 일시',
  refund_completed_at DATETIME NULL COMMENT '환불완료일시: 돈을 모두 돌려준 일시. 완료되기 전이면 비어 있다',
  worker_id BIGINT NULL COMMENT '작업자번호: 환불을 만든 관리자의 번호. 고객 취소나 시스템이 만들었으면 비어 있다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (refund_id),
  KEY idx_refund_order (order_id, refund_requested_at),
  KEY idx_refund_return_request (return_request_id),
  KEY idx_refund_status_due (refund_status_code, refund_due_at),
  CONSTRAINT fk_refund_order_id FOREIGN KEY (order_id) REFERENCES orders (order_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_refund_return_request_id FOREIGN KEY (return_request_id) REFERENCES return_request (return_request_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_refund_worker_id FOREIGN KEY (worker_id) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_refund_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_refund_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_refund_amounts CHECK (refund_item_total_amount >= 0 AND delivery_fee_refund_amount >= 0 AND return_delivery_fee_deduction_amount >= 0 AND initial_delivery_fee_deduction_amount >= 0 AND delay_compensation_amount >= 0 AND refund_amount >= 0 AND refund_amount = refund_item_total_amount + delivery_fee_refund_amount - return_delivery_fee_deduction_amount - initial_delivery_fee_deduction_amount + delay_compensation_amount) /* 조건 147 */,
  CONSTRAINT ck_refund_account CHECK ((refund_bank_code IS NULL) = (refund_account_number IS NULL) AND (refund_account_number IS NULL) = (refund_account_holder_name IS NULL)) /* 조건 148 */,
  CONSTRAINT ck_refund_completed CHECK ((refund_status_code = 'DONE') = (refund_completed_at IS NOT NULL) AND (refund_completed_at IS NULL OR refund_completed_at >= refund_requested_at)) /* 조건 149 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='환불: 고객에게 돌려줄 돈 1건과 차감·지연배상을 저장한다';
