-- 내용확인 9750a8533f9fb771
-- orders 주문 (핵심 · 대상)
--   결제하기를 누르면 생기는 구매 1건.
--   누가, 언제, 어디서(PC·모바일·앱) 주문했고 얼마를 낼지 담는다.
--   회원·비회원 주문을 함께 저장하며 상태는 주문상품에 둔다.
--   취소해도 지우지 않고 기한이 지나면 개인정보만 비운다.
--   order는 예약어라 orders(D81, D88, D96)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: member
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 비회원 주문 이어붙이기: 222. 가입한 손님이 '내 주문 가져오기'에서 고름. 후보는 가입 때 인증한 휴대전화 해시와 주문자휴대전화해시가 같은 비회원 주문이며, 그 주문의 조회 비밀번호까지 맞혀야 붙임(틀린 횟수는 조회실패횟수에 더하고 잠금도 같음, D226). 붙일 때 회원번호·회원연결일시를 채우고 조회비밀번호해시·조회잠금종료일시는 비우고 조회실패횟수는 0(조건 14·51). 적립금·쿠폰은 소급하지 않고, 붙인 주문도 최대 구매 수량 누적에 넣음(D60). 붙인 뒤 회원번호·회원연결일시는 바꾸지 않음(애플리케이션, D224, D225, D226)
--   [규칙] 주문자 복사: 47. 비회원은 받는 분의 이름·휴대전화를, 이름이 없는 회원은 받는 분의 이름을 주문자로 복사(애플리케이션, D120, D122)
--   [규칙] 주문 구성: 28. 주문상품 1개 이상, 주문배송지 1개. 개인정보를 제거한 주문은 주문배송지 0개(애플리케이션, D125)
--   [규칙] 합계: 29. 주문의 합계는 주문상품 금액의 합과 같음. 나눌 때 남는 1원은 마지막 상품에 둠
--   [규칙] 적립금·쿠폰: 30. 적립금은 상품 금액에만 사용. 비회원은 쿠폰·적립금·적립예정 0
--   [규칙] 비회원 동의: 31. 이용약관·비회원 개인정보·14세 이상 확인 동의 필수
--   [규칙] 주문 직전: 32. 가격·판매 기간·품절·최대 구매 수량 다시 확인(D60, D65)
--   [규칙] 재고: 33. 확인과 차감을 한 번에 처리해 동시에 주문해도 0 미만이 되지 않음(D84)
--   [규칙] 결제 기한: 38. 지나면 자동 취소하고 재고를 되돌림
--   [규칙] 고객 목록: 결제를 마쳤거나 가상계좌가 발급된 주문만 보임(D107)
--   [규칙] 비회원 조회: 40. 여러 번 틀리면 잠금. 횟수·시간은 미정
--   [규칙] 탈퇴·파기: 41. 끝난 주문만 분리보관하고 기한이 지나면 파기(D102)
--   [규칙] 미결제 주문 파기: 53. 결제 없이 자동 취소된 주문은 정책 일수(처음 30일) 뒤 개인정보를 비움(법 확인 필요, D121, D130)
--   [규칙] 회원 주문 파기: 54. 탈퇴하지 않은 회원도 주문이 끝나고 5년 뒤 개인정보를 비움. 주문 내역과 금액은 유지(D121)
--   [규칙] order_channel_code: code 테이블 해당 그룹에 등록된 값만 허용(애플리케이션에서 검증, 조건 43)
--   [삭제] orders: 거래 기록이므로 삭제 금지(RESTRICT, 조건 42)
--   [삭제] member_id: 60. 주문한 회원은 삭제 거부(RESTRICT, D48, D123)

CREATE TABLE orders (
  order_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '주문번호: 주문을 식별하는 일련번호. DB가 자동으로 부여한다(D104)',
  order_number VARCHAR(30) NOT NULL COMMENT '고객용주문번호: 고객 화면에 표시하는 주문번호. 날짜+무작위 문자(예: 20261125-7K3F9Q)이며 하루 주문 수를 알 수 없다(D88)',
  order_request_key VARCHAR(64) NOT NULL COMMENT '주문요청키: 주문서 화면마다 만드는 무작위 키. 결제하기를 두 번 눌러도 한 번만 주문되게 한다(ORD-13)',
  ordered_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '주문일시: 결제하기를 누른 일시',
  order_channel_code VARCHAR(30) NOT NULL COMMENT '주문경로코드: 주문한 경로. PC, MOBILE 모바일 웹, APP 앱 중 하나. 저장하지 않으면 지난 주문은 알 수 없어 주문할 때 남긴다(D122)',
  payment_expires_at DATETIME NULL COMMENT '결제기한일시: 결제를 마쳐야 하는 일시. 주문할 때 고른 결제수단의 결제기한분수로 정하고 다른 수단으로 다시 시도해도 그대로 두며, 가상계좌를 발급하면 입금 기한으로 바꾼다(D142, D166). 적립금으로 전액 결제하면 비어 있다(D96)',
  member_id BIGINT NULL COMMENT '회원번호: 주문한 회원의 번호. 비회원 주문이면 비어 있다. 가입한 손님이 고르면 예전 비회원 주문에 채운다(D224)',
  member_linked_at DATETIME NULL COMMENT '회원연결일시: 비회원으로 한 주문을 가입한 손님이 골라 회원에 이어붙인 일시. 처음부터 회원 주문이거나 아직 비회원 주문이면 비어 있다. 붙인 뒤에는 바꾸지 않는다(D224, D225)',
  orderer_name VARCHAR(500) NULL COMMENT '주문자명: 주문한 사람의 이름(주문 당시 값, 암호화). 주문할 때 필수이며 분리보관·파기하면 비운다',
  orderer_mobile_phone_number VARCHAR(500) NULL COMMENT '주문자휴대전화번호: 주문한 사람의 휴대전화 번호(암호화). 주문할 때 필수이며 분리보관·파기하면 비운다',
  orderer_mobile_phone_hash VARCHAR(255) NULL COMMENT '주문자휴대전화해시: 주문자 휴대전화 번호를 비밀 키로 해시한 값. 관리자가 연락처로 검색할 때 사용한다. 분리보관·파기하면 비운다(D99)',
  orderer_email VARCHAR(500) NULL COMMENT '주문자이메일: 주문 처리 과정을 안내할 이메일(암호화). 주문할 때 필수이며 분리보관·파기하면 비운다',
  guest_password_hash VARCHAR(255) NULL COMMENT '조회비밀번호해시: 비회원 주문 조회 비밀번호를 해시한 값. 회원 주문이거나 정보를 제거하면 비어 있다(D86)',
  guest_lookup_failure_count INT NOT NULL DEFAULT 0 COMMENT '조회실패횟수: 비회원 조회 비밀번호를 연속으로 틀린 횟수. 조회에 성공하면 0으로 되돌린다',
  guest_lookup_locked_until_at DATETIME NULL COMMENT '조회잠금종료일시: 비회원 주문 조회 잠금이 풀리는 일시. 잠기지 않았으면 비어 있다',
  personal_data_removed_at DATETIME NULL COMMENT '개인정보제거일시: 주문자 정보를 분리보관으로 옮기거나 파기하여 이 행에서 비운 일시. 비우지 않았으면 비어 있다(D108)',
  normal_total_amount INT NOT NULL COMMENT '정상가합계금액: 할인 전 정상가의 합계(원). 예: 497000',
  product_discount_total_amount INT NOT NULL DEFAULT 0 COMMENT '상품할인합계금액: 상품 할인 금액의 합계(원). 예: 99400',
  coupon_discount_total_amount INT NOT NULL DEFAULT 0 COMMENT '쿠폰할인합계금액: 쿠폰 할인 금액의 합계(원). 비회원은 0',
  delivery_fee_amount INT NOT NULL DEFAULT 0 COMMENT '배송비금액: 주문 당시 기본 배송비(원). 배송비정책으로 정하며 무료이면 0',
  extra_delivery_fee_amount INT NOT NULL DEFAULT 0 COMMENT '추가배송비금액: 산간·도서 지역이라 더 받은 배송비(원). 추가배송비지역으로 정하며 무료 배송이어도 받는다. 없으면 0(DLV-12, D200)',
  used_point_amount INT NOT NULL DEFAULT 0 COMMENT '사용적립금액: 사용한 적립금(원). 상품 금액에만 사용하고 배송비에는 사용하지 않는다. 비회원은 0(D105)',
  expected_payment_amount INT NOT NULL COMMENT '결제예정금액: 실제로 결제할 금액(원). 예: 497000-99400=397600. 일부 취소해도 주문 당시 값을 유지한다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (order_id),
  UNIQUE KEY uk_orders_number (order_number),
  UNIQUE KEY uk_orders_request (order_request_key),
  KEY idx_orders_member (member_id, ordered_at),
  KEY idx_orders_ordered (ordered_at),
  KEY idx_orders_expiry (payment_expires_at),
  KEY idx_orders_mobile (orderer_mobile_phone_hash),
  CONSTRAINT fk_orders_member_id FOREIGN KEY (member_id) REFERENCES member (member_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_orders_member_password CHECK (member_id IS NULL OR guest_password_hash IS NULL) /* 조건 14 */,
  CONSTRAINT ck_orders_guest_password CHECK (member_id IS NOT NULL OR personal_data_removed_at IS NOT NULL OR guest_password_hash IS NOT NULL) /* 조건 15 */,
  CONSTRAINT ck_orders_orderer CHECK ((personal_data_removed_at IS NULL AND orderer_name IS NOT NULL AND orderer_mobile_phone_number IS NOT NULL AND orderer_mobile_phone_hash IS NOT NULL AND orderer_email IS NOT NULL) OR (personal_data_removed_at IS NOT NULL AND orderer_name IS NULL AND orderer_mobile_phone_number IS NULL AND orderer_mobile_phone_hash IS NULL AND orderer_email IS NULL AND guest_password_hash IS NULL)) /* 조건 16 */,
  CONSTRAINT ck_orders_amounts CHECK (normal_total_amount >= 0 AND product_discount_total_amount >= 0 AND coupon_discount_total_amount >= 0 AND delivery_fee_amount >= 0 AND used_point_amount >= 0 AND expected_payment_amount >= 0 AND guest_lookup_failure_count >= 0 AND extra_delivery_fee_amount >= 0) /* 조건 17 */,
  CONSTRAINT ck_orders_expected_payment CHECK (expected_payment_amount = normal_total_amount - product_discount_total_amount - coupon_discount_total_amount - used_point_amount + delivery_fee_amount + extra_delivery_fee_amount) /* 조건 18 */,
  CONSTRAINT ck_orders_payment_expires CHECK (payment_expires_at IS NULL OR payment_expires_at > ordered_at) /* 조건 19 */,
  CONSTRAINT ck_orders_number_text CHECK ((order_number IS NULL OR order_number REGEXP '[^[:space:]]') AND (order_request_key IS NULL OR order_request_key REGEXP '[^[:space:]]')) /* 조건 27 */,
  CONSTRAINT ck_orders_payment_deadline CHECK ((expected_payment_amount > 0) = (payment_expires_at IS NOT NULL)) /* 조건 48 */,
  CONSTRAINT ck_orders_removed_at CHECK (personal_data_removed_at IS NULL OR personal_data_removed_at > ordered_at) /* 조건 49 */,
  CONSTRAINT ck_orders_orderer_text CHECK ((guest_password_hash IS NULL OR guest_password_hash REGEXP '[^[:space:]]') AND (orderer_name IS NULL OR orderer_name REGEXP '[^[:space:]]') AND (orderer_mobile_phone_number IS NULL OR orderer_mobile_phone_number REGEXP '[^[:space:]]') AND (orderer_mobile_phone_hash IS NULL OR orderer_mobile_phone_hash REGEXP '[^[:space:]]') AND (orderer_email IS NULL OR orderer_email REGEXP '[^[:space:]]')) /* 조건 50 */,
  CONSTRAINT ck_orders_guest_lookup CHECK (member_id IS NULL OR (guest_lookup_failure_count = 0 AND guest_lookup_locked_until_at IS NULL)) /* 조건 51 */,
  CONSTRAINT ck_orders_linked_member CHECK (member_linked_at IS NULL OR member_id IS NOT NULL) /* 조건 219 */,
  CONSTRAINT ck_orders_linked_at CHECK (member_linked_at IS NULL OR member_linked_at > ordered_at) /* 조건 220 */,
  CONSTRAINT ck_orders_linked_before_removed CHECK (member_linked_at IS NULL OR personal_data_removed_at IS NULL OR member_linked_at < personal_data_removed_at) /* 조건 221 */,
  CONSTRAINT ck_orders_point_limit CHECK (used_point_amount <= normal_total_amount - product_discount_total_amount - coupon_discount_total_amount AND (member_id IS NOT NULL OR (used_point_amount = 0 AND coupon_discount_total_amount = 0))) /* 조건 52 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='주문: 주문 1건의 주문자, 주문일시, 결제할 금액을 저장한다';
