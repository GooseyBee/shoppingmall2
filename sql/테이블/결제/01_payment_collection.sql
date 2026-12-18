-- 내용확인 d206ba4bbfe3e380
-- payment_collection 결제수납 (핵심 · 행위)
--   고객에게 받을 돈 1건: 처음 주문 결제, 교환 왕복 배송비, 결제 뒤 배송지 변경에 따른 추가배송비.
--   결제는 이 수납을 가리키며, 진행 중이거나 성공한 결제는 수납마다 하나다.
--   적립금으로 전액 낸 주문에는 만들지 않는다.
--   삭제하지 않는다(PAY-16, D219~D222, Medusa PaymentCollection)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, orders, return_request
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 금액 맞춤: 213. ORDER의 수납금액 = 주문의 결제예정금액. 주문 수납이 대기일 때(결제 전) 배송지를 바꾸면 둘을 함께 고치고, 완료 뒤에는 주문 금액을 고치지 않고 EXTRA_DELIVERY 수납을 만듦. 추가배송비는 주문할 때의 배송 정책으로 다시 계산하고, 승인중·입금대기 결제가 있으면 금액이 바뀌는 변경을 막음(D285). EXCHANGE_DELIVERY의 수납금액 = 반품요청의 교환왕복배송비금액(애플리케이션, D222)
--   [규칙] 상태 순서: 215. 대기 → 완료·취소·기한만료. 결제가 완료(가상계좌는 입금)되면 같은 트랜잭션에서 완료. 주문을 입금 전에 취소하거나 교환을 철회하면 취소, 납부기한이 지나면 기한만료(애플리케이션, D222)
--   [규칙] 결제 뒤 배송지 변경: 273. 결제 뒤 배송지를 바꿔 추가배송비가 늘면 배송지 변경 화면에서 바로 차액을 EXTRA_DELIVERY 수납으로 냄(카드·간편결제만, 가상계좌 제외). 납부기한 = 결제 정책의 결제기한분수. 결제가 완료되는 같은 트랜잭션에서 주문배송지를 바꿈(주문배송지는 1줄이라 되돌릴 이전 주소가 없으므로 먼저 바꾸지 않음). 결제 전 새 주소는 서버 세션에만 둠. 결제창을 닫거나 실패하면 주소는 그대로이고 수납은 기한만료. 줄면 차액을 배송비 환불로 돌려줌(부분 취소, 조건 218). 출처 없음(Claude 생각)(애플리케이션, D289)
--   [규칙] 안 낸 추가 결제: 216. 교환 왕복 배송비 수납이 완료되기 전에는 교환품을 출고하지 않음. 기한만료이면 교환을 취소함(배송 영역 반품요청, 애플리케이션, D220)
--   [규칙] 적립금·수단: 217. 적립금으로 전액 낸 주문에는 ORDER 수납을 만들지 않음(조건 98). 추가 수납은 적립금이 아닌 결제수단으로만 냄(애플리케이션, D220)
--   [규칙] 총 결제액: 218. 화면의 총 결제액 = 주문의 결제예정금액 + 완료된 추가 수납의 금액 합. 낸 추가 배송비를 돌려줄 때는 환불의 배송비환불금액 + 그 결제의 결제취소(애플리케이션, D222)
--   [규칙] 코드 컬럼: 133. 코드 컬럼은 해당 그룹에 등록된 값만(애플리케이션)
--   [삭제] payment_collection: 134. 거래 기록은 삭제 거부(RESTRICT). 분리보관만 기한 뒤 삭제

CREATE TABLE payment_collection (
  payment_collection_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '결제수납번호: 받을 돈 1건을 식별하는 일련번호. DB가 자동으로 부여한다(D141)',
  order_id BIGINT NOT NULL COMMENT '주문번호: 받을 돈이 속한 주문의 번호',
  collection_reason_code VARCHAR(30) NOT NULL COMMENT '수납사유코드: 받는 까닭. ORDER 주문 결제, EXCHANGE_DELIVERY 교환 왕복 배송비, EXTRA_DELIVERY 결제 뒤 배송지 변경에 따른 추가배송비 중 하나. ORDER는 주문마다 하나(D220)',
  collection_amount INT NOT NULL COMMENT '수납금액: 받을 금액(원). ORDER이면 주문의 결제예정금액과 같고, EXCHANGE_DELIVERY이면 반품요청의 교환왕복배송비금액과 같다. 예: 6000(D222)',
  return_request_id BIGINT NULL COMMENT '반품요청번호: 교환 왕복 배송비를 받는 반품요청(교환)의 번호. EXCHANGE_DELIVERY가 아니면 비어 있다(D220)',
  collection_status_code VARCHAR(30) NOT NULL DEFAULT 'PENDING' COMMENT '수납상태코드: 현재 상태. PENDING 대기, PAID 완료, CANCELED 취소, EXPIRED 기한만료 중 하나. 결제가 완료(가상계좌는 입금)되면 같은 트랜잭션에서 PAID로 바꾼다. 완료 뒤 돌려주는 돈은 환불·결제취소가 맡고 상태는 PAID 그대로다(D222)',
  collection_due_at DATETIME NULL COMMENT '납부기한일시: 추가 결제(EXCHANGE_DELIVERY·EXTRA_DELIVERY)를 내야 하는 기한(제안값: 만든 일시 + 3일). ORDER이면 주문의 결제기한(orders.payment_expires_at)을 따르므로 비어 있다(D220)',
  collection_completed_at DATETIME NULL COMMENT '수납완료일시: 수납이 완료된 일시. 결제가 승인(가상계좌는 입금)된 때와 같다. 완료되지 않았으면 비어 있다(D238, Medusa PaymentCollection.completed_at)',
  collection_canceled_at DATETIME NULL COMMENT '수납취소일시: 수납을 취소한 일시(입금 전 주문 취소, 교환 철회). 취소되지 않았으면 비어 있다. 기한만료된 때는 납부기한일시·주문 결제기한으로 안다(D238)',
  worker_id BIGINT NULL COMMENT '작업자번호: 추가 수납을 만든 관리자의 번호. 고객 주문이나 시스템이 만들었으면 비어 있다(D220)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (payment_collection_id),
  UNIQUE KEY uk_payment_collection_order ((CASE WHEN collection_reason_code = 'ORDER' THEN order_id END)),
  KEY idx_payment_collection_order (order_id),
  KEY idx_payment_collection_due (collection_status_code, collection_due_at),
  KEY idx_payment_collection_return (return_request_id),
  CONSTRAINT fk_payment_collection_order_id FOREIGN KEY (order_id) REFERENCES orders (order_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_payment_collection_return_request_id FOREIGN KEY (return_request_id) REFERENCES return_request (return_request_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_payment_collection_worker_id FOREIGN KEY (worker_id) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_payment_collection_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_payment_collection_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_payment_collection_amount CHECK (collection_amount >= 1) /* 조건 211 */,
  CONSTRAINT ck_payment_collection_reason CHECK ((collection_reason_code = 'EXCHANGE_DELIVERY') = (return_request_id IS NOT NULL) AND (collection_reason_code = 'ORDER') = (collection_due_at IS NULL) AND (collection_due_at IS NULL OR collection_due_at > created_at)) /* 조건 212 */,
  CONSTRAINT ck_payment_collection_status_dates CHECK ((collection_status_code = 'PAID') = (collection_completed_at IS NOT NULL) AND (collection_status_code = 'CANCELED') = (collection_canceled_at IS NOT NULL) AND (collection_completed_at IS NULL OR collection_completed_at >= created_at) AND (collection_canceled_at IS NULL OR collection_canceled_at >= created_at)) /* 조건 230 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='결제수납: 고객에게 받을 돈 1건(주문 결제, 교환 왕복 배송비, 추가배송비)을 저장한다';
