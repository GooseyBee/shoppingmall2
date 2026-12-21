-- 내용확인 1af74ab81217cdaa
-- orders 주문 (핵심 · 대상)
--   결제하기를 누르면 생기는 구매 1건.
--   누가, 언제, 어디서(PC·모바일·앱) 주문했고 얼마를 낼지 담는다.
--   회원·비회원 주문을 함께 저장하며 상태는 주문상품에 둔다.
--   주문자 개인정보는 두지 않는다: 회원은 회원 표에서 읽고, 비회원은 비회원주문에 둔다(D227).
--   취소해도 지우지 않는다.
--   order는 예약어라 orders(D81, D88, D96)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, member
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 주문 구성: 28. 주문상품 1개 이상, 주문배송지 1개. 개인정보를 제거한 주문은 주문배송지 0개(애플리케이션, D125)
--   [규칙] 합계: 29. 주문의 합계는 주문상품 금액의 합과 같음. 나눌 때 남는 1원은 마지막 상품에 둠
--   [규칙] 적립금·쿠폰: 30. 적립금은 상품 금액에만 사용. 비회원은 쿠폰·적립금·적립예정 0
--   [규칙] 비회원 동의: 31. 이용약관·비회원 개인정보·14세 이상 확인 동의 필수
--   [규칙] 주문 직전: 32. 가격·판매 기간·품절·단품 판매중지·최대 구매 수량 다시 확인(D60, D65, D293)
--   [규칙] 재고: 33. 주문할 때 팔 수 있는 개수를 확인하고 잡아 둔 개수를 한 번에 늘림(단품 조건 240, D84, D247)
--   [규칙] 결제 기한: 38. 지나면 자동 취소하고 잡아 둔 개수를 되돌림(D247)
--   [규칙] 고객 목록: 결제를 마쳤거나 가상계좌가 발급된 주문만 보임(D107)
--   [규칙] 탈퇴·파기: 41. 끝난 주문만 분리보관하고 기한이 지나면 파기(D102)
--   [규칙] 주문이 끝난 날: 227. 모든 주문상품이 구매확정·취소·반품·교환 중 하나이고, 그 주문의 반품요청이 모두 완료·철회·거절이며 결제수납 중 대기가 없고, 환불·결제취소가 모두 끝나고(가상계좌 환불 처리중 포함 처리중 없음, 결제 조건 271), 모두 취소한 주문에 받은 돈이 남지 않게 된 날(D285). 교환은 교환품 송장이 배송완료돼야 끝(교환 상태 순서는 환불 영역에서 정할 때 다시 확인). 분리보관(41)·5년 파기(54)·탈퇴 뒤 개인정보 비우기(D231)가 이 날을 기준으로 함(애플리케이션, D232)
--   [규칙] 미결제 주문 파기: 53. 결제 없이 취소된 주문(자동 취소와 손님이 직접 취소한 것 모두, D285)은 취소한 날부터 정책 일수(처음 30일) 뒤 비회원주문 줄과 주문배송지를 지움(법 확인 필요, D121, D130, D227)
--   [규칙] 기한 뒤 파기: 54. 탈퇴하지 않은 회원의 주문과, 동의를 철회하지 않은 비회원의 주문도 끝나고(조건 227) 5년 뒤 한 트랜잭션에서: 주문배송지와 비회원주문 줄을 지우고, 배송의 수령인 칸·배송메시지·수령장소와 반품요청의 회수지 칸을 비우고, 결제의 사유·실패 글(조건 131)과 가린 번호(조건 145), 주문·배송·반품의 사람이 쓴 글(조건 228)을 바꾸고, 반품 사진을 지우고(조건 229), 개인정보제거일시를 남김. 주문 내역과 금액은 유지(D121, D227, D228, D235, D236)
--   [규칙] order_channel_code: code 테이블 해당 그룹에 등록된 값만 허용(애플리케이션에서 검증, 조건 43)
--   [삭제] orders: 거래 기록이므로 삭제 금지(RESTRICT, 조건 42)
--   [삭제] member_id: 60. 주문한 회원은 삭제 거부(RESTRICT, D48, D123)

CREATE TABLE orders (
  order_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '주문번호: 주문을 식별하는 일련번호. DB가 자동으로 부여한다(D104)',
  order_number VARCHAR(30) NOT NULL COMMENT '고객용주문번호: 고객 화면에 표시하는 주문번호. 날짜+무작위 문자(예: 20261125-7K3F9Q)이며 하루 주문 수를 알 수 없다(D88)',
  order_request_key VARCHAR(64) NOT NULL COMMENT '주문요청키: 주문서 화면마다 만드는 무작위 키. 결제하기를 두 번 눌러도 한 번만 주문되게 한다(ORD-13)',
  ordered_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '주문일시: 결제하기를 누른 일시',
  order_channel_code VARCHAR(30) NOT NULL COMMENT '주문경로코드: 주문한 경로. PC, MOBILE 모바일 웹, APP 앱 중 하나. 저장하지 않으면 지난 주문은 알 수 없어 주문할 때 남긴다. 화면이 주문할 때 보내고 코드표에 있는 값인지 검사한다(D122, D265)',
  order_source_code VARCHAR(30) NOT NULL COMMENT '주문출처코드: 주문을 시작한 곳. CART 장바구니, DIRECT 바로구매 중 하나. 결제를 마치거나 가상계좌가 발급되면 CART 주문만 장바구니에서 주문한 줄을 지운다(조건 10, D260)',
  payment_expires_at DATETIME NULL COMMENT '결제기한일시: 결제를 마쳐야 하는 일시. 주문할 때 고른 결제수단의 결제기한분수로 정하고 다른 수단으로 다시 시도해도 그대로 두며, 가상계좌를 발급하면 입금 기한으로 바꾼다(D142, D166). 적립금으로 전액 결제하면 비어 있다(D96)',
  member_id BIGINT NULL COMMENT '회원번호: 주문한 회원의 번호. 비회원 주문이면 비어 있다. 가입한 손님이 고르면 예전 비회원 주문에 채운다(D224)',
  member_linked_at DATETIME NULL COMMENT '회원연결일시: 비회원으로 한 주문을 가입한 손님이 골라 회원에 이어붙인 일시. 처음부터 회원 주문이거나 아직 비회원 주문이면 비어 있다. 붙인 뒤에는 바꾸지 않는다(D224, D225)',
  personal_data_removed_at DATETIME NULL COMMENT '개인정보제거일시: 비회원주문 줄과 주문배송지를 분리보관으로 옮기거나 파기하여 지운 일시. 지우지 않았으면 비어 있다(D108, D227)',
  normal_total_amount INT NOT NULL COMMENT '정상가합계금액: 할인 전 정상가의 합계(원). 예: 497000',
  product_discount_total_amount INT NOT NULL DEFAULT 0 COMMENT '상품할인합계금액: 상품 할인 금액의 합계(원). 예: 99400',
  coupon_discount_total_amount INT NOT NULL DEFAULT 0 COMMENT '쿠폰할인합계금액: 쿠폰 할인 금액의 합계(원). 비회원은 0',
  delivery_fee_amount INT NOT NULL DEFAULT 0 COMMENT '배송비금액: 주문 당시 기본 배송비(원). 배송비정책으로 정하며 무료이면 0',
  extra_delivery_fee_amount INT NOT NULL DEFAULT 0 COMMENT '추가배송비금액: 산간·도서 지역이라 더 받은 배송비(원). 추가배송비지역으로 정하며 무료 배송이어도 받는다. 없으면 0(DLV-12, D200)',
  used_point_amount INT NOT NULL DEFAULT 0 COMMENT '사용적립금액: 사용한 적립금(원). 상품 금액에만 사용하고 배송비에는 사용하지 않는다. 비회원은 0(D105)',
  expected_payment_amount INT NOT NULL COMMENT '결제예정금액: 실제로 결제할 금액(원). 예: 497000-99400=397600. 일부 취소해도 주문 당시 값을 유지한다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (order_id),
  UNIQUE KEY uk_orders_number (order_number),
  UNIQUE KEY uk_orders_request (order_request_key),
  KEY idx_orders_member (member_id, ordered_at),
  KEY idx_orders_ordered (ordered_at),
  KEY idx_orders_expiry (payment_expires_at),
  CONSTRAINT fk_orders_member_id FOREIGN KEY (member_id) REFERENCES member (member_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_orders_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_orders_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_orders_amounts CHECK (normal_total_amount >= 0 AND product_discount_total_amount >= 0 AND coupon_discount_total_amount >= 0 AND delivery_fee_amount >= 0 AND used_point_amount >= 0 AND expected_payment_amount >= 0 AND extra_delivery_fee_amount >= 0) /* 조건 17 */,
  CONSTRAINT ck_orders_expected_payment CHECK (expected_payment_amount = normal_total_amount - product_discount_total_amount - coupon_discount_total_amount - used_point_amount + delivery_fee_amount + extra_delivery_fee_amount) /* 조건 18 */,
  CONSTRAINT ck_orders_payment_expires CHECK (payment_expires_at IS NULL OR payment_expires_at > ordered_at) /* 조건 19 */,
  CONSTRAINT ck_orders_number_text CHECK ((order_number IS NULL OR order_number REGEXP '[^[:space:]]') AND (order_request_key IS NULL OR order_request_key REGEXP '[^[:space:]]')) /* 조건 27 */,
  CONSTRAINT ck_orders_payment_deadline CHECK ((expected_payment_amount > 0) = (payment_expires_at IS NOT NULL)) /* 조건 48 */,
  CONSTRAINT ck_orders_removed_at CHECK (personal_data_removed_at IS NULL OR personal_data_removed_at > ordered_at) /* 조건 49 */,
  CONSTRAINT ck_orders_linked_member CHECK (member_linked_at IS NULL OR member_id IS NOT NULL) /* 조건 219 */,
  CONSTRAINT ck_orders_linked_at CHECK (member_linked_at IS NULL OR member_linked_at > ordered_at) /* 조건 220 */,
  CONSTRAINT ck_orders_linked_before_removed CHECK (member_linked_at IS NULL OR personal_data_removed_at IS NULL OR member_linked_at < personal_data_removed_at) /* 조건 221 */,
  CONSTRAINT ck_orders_point_limit CHECK (used_point_amount <= normal_total_amount - product_discount_total_amount - coupon_discount_total_amount AND (member_id IS NOT NULL OR (used_point_amount = 0 AND coupon_discount_total_amount = 0))) /* 조건 52 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='주문: 주문 1건의 주문자, 주문일시, 결제할 금액을 저장한다';
