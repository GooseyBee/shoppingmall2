-- 내용확인 3d13d4304153aaeb
-- order_address 주문배송지 (파생 · 상세)
--   주문을 받을 사람과 주소.
--   주문할 때 복사하므로 회원이 주소록을 고쳐도 바뀌지 않는다.
--   주문 1건에 1줄이며 모든 상품이 출고 전일 때만 바꿀 수 있다(취소한 상품 제외).
--   지움: 분리보관으로 옮기거나 파기할 때(D87, D92, D101)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, orders
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 변경: 36. 취소를 제외한 모든 상품이 출고 전이고 살아 있는 송장이 없을 때만 변경 가능(조건 35, D92, D290)
--   [규칙] 복사: 회원의 배송지를 변경해도 이 값은 바뀌지 않음(D87)
--   [규칙] 개인정보 제거: 67. orders의 개인정보제거일시 기록, 비회원주문 줄 삭제, 이 행의 삭제를 한 트랜잭션으로 처리(애플리케이션, D125, D227)
--   [규칙] 입력 형식: 68. 암호화하기 전에 휴대전화 형식과 배송메시지 100자를 검사(애플리케이션, D104, D125)
--   [삭제] order_id: 41. 분리보관하거나 보존 기한이 지나 파기할 때 행을 삭제(D101)

CREATE TABLE order_address (
  order_id BIGINT NOT NULL COMMENT '주문번호: 배송지가 속한 주문의 번호(1:1)',
  recipient_name VARCHAR(500) NOT NULL COMMENT '수령인명: 받는 사람 이름(암호화). 주문자와 다를 수 있다',
  recipient_mobile_phone_number VARCHAR(500) NOT NULL COMMENT '수령인휴대전화번호: 받는 사람 휴대전화 번호(암호화). 필수(D91)',
  recipient_phone_number VARCHAR(500) NULL COMMENT '수령인전화번호: 받는 사람 일반전화 번호(암호화). 선택 입력이며 입력하지 않으면 비어 있다(D91)',
  postal_code CHAR(5) NOT NULL COMMENT '우편번호: 다섯 자리 우편번호(예: 06236)',
  base_address VARCHAR(500) NOT NULL COMMENT '기본주소: 우편번호 검색으로 채워지는 주소(암호화)',
  detail_address VARCHAR(500) NULL COMMENT '나머지주소: 동·호수 등 나머지 주소(암호화). 선택 입력이며 입력하지 않으면 비어 있다',
  delivery_message VARCHAR(500) NULL COMMENT '배송메시지: 배송 요청 사항(암호화). 입력은 100자까지이며 입력하지 않으면 비어 있다(D104)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (order_id),
  CONSTRAINT fk_order_address_order_id FOREIGN KEY (order_id) REFERENCES orders (order_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_order_address_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_order_address_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_order_address_postal_code CHECK (postal_code REGEXP '^[0-9]{5}$') /* 조건 26 */,
  CONSTRAINT ck_order_address_text CHECK ((recipient_name IS NULL OR recipient_name REGEXP '[^[:space:]]') AND (recipient_mobile_phone_number IS NULL OR recipient_mobile_phone_number REGEXP '[^[:space:]]') AND (recipient_phone_number IS NULL OR recipient_phone_number REGEXP '[^[:space:]]') AND (base_address IS NULL OR base_address REGEXP '[^[:space:]]') AND (detail_address IS NULL OR detail_address REGEXP '[^[:space:]]') AND (delivery_message IS NULL OR delivery_message REGEXP '[^[:space:]]')) /* 조건 66 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='주문배송지: 주문한 상품을 받을 사람과 주소를 저장한다';
