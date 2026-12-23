-- 내용확인 05ab2dd73326ecba
-- point_history 적립금변동이력 (파생 · 이력)
--   회원의 적립금이 늘거나 줄 때마다 1줄: 구매확정 적립, 주문에 사용, 사용 취소, 적립 취소(반품), 소멸, 관리자 조정.
--   변동 뒤 잔액을 함께 남겨 이력만으로 그때의 잔액을 알 수 있다.
--   고치거나 지우지 않는다.
--   비회원은 적립금이 없어 줄이 없다(D105).
--   생김: 적립금이 바뀔 때마다.
--   회원 줄을 지우지 않으므로 탈퇴해도 남는다(D319~D323)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, member, order_item, orders
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 수정: 290. 한번 남긴 줄은 고치거나 지우지 않음(애플리케이션)
--   [규칙] 잔액 맞춤: 291. 회원의 point_balance_amount는 늘 그 회원의 가장 최근 줄의 point_balance_after_amount와 같음. 둘을 한 트랜잭션에서 함께 바꿈(애플리케이션, D322)
--   [규칙] 탈퇴 소멸: 292. 탈퇴할 때 남은 잔액이 있으면 EXPIRE 한 줄로 남기고 0으로 만듦. 탈퇴 뒤 주문 취소·반품으로 + 변동(USE_CNCL 등)이 생기면 같은 트랜잭션에서 EXPIRE를 남겨 다시 0으로 만듦(애플리케이션, D320, D330)
--   [규칙] 3년 소멸: 293. 마지막 적립(EARN 또는 + 금액의 ADJ, 뒤에 후기 적립도) 뒤 적립금정책의 소멸개월수가 지나고 남은 잔액이 있으면 EXPIRE로 남김. 하루 한 번 확인. USE_CNCL은 새로 생긴 적립금이 아니라서 세지 않음(애플리케이션, D320, D331)
--   [규칙] 확정 뒤 반품: 294. EARN_CNCL은 그 주문상품의 EARN 금액만큼이되 잔액까지만. 모자란 금액은 포기하고 사유에 적음. 환불 금액은 깎지 않음(애플리케이션, D323)
--   [규칙] point_change_type_code: POINT_CHANGE_TYPE은 code 테이블 해당 그룹에 등록된 값만 허용(애플리케이션에서 검증)
--   [삭제] member_id: 회원 행은 지우지 않으므로 함께 남음(RESTRICT)
--   [삭제] order_id, order_item_id: 주문·주문상품 삭제 거부(RESTRICT)

CREATE TABLE point_history (
  point_history_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '적립금변동번호: 적립금 변동을 식별하는 일련번호',
  member_id BIGINT NOT NULL COMMENT '회원번호: 적립금이 바뀐 회원의 번호',
  point_change_type_code VARCHAR(30) NOT NULL COMMENT '적립금변동유형코드: 바뀐 까닭의 종류. EARN 구매확정 적립, USE 주문에 사용, USE_CNCL 사용 취소(주문 취소·반품으로 돌려줌), EARN_CNCL 적립 취소(확정 뒤 반품), EXPIRE 소멸(탈퇴·3년), ADJ 관리자 조정 중 하나(D320, D323)',
  point_change_amount INT NOT NULL COMMENT '적립금변동금액: 늘면 +, 줄면 −(원). 0은 남기지 않는다',
  point_balance_after_amount INT NOT NULL COMMENT '변동후적립금잔액: 이 변동 뒤의 회원 적립금잔액(원)(D322)',
  point_changed_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '적립금변동일시: 적립금이 바뀐 일시. 3년 소멸은 이 회원의 마지막 EARN 줄의 이 일시로 센다(D320)',
  order_id BIGINT NULL COMMENT '주문번호: 관련 주문. ADJ·EXPIRE 말고는 필수',
  order_item_id BIGINT NULL COMMENT '주문상품번호: 적립하거나 적립을 취소한 주문상품. EARN·EARN_CNCL에만 있고 그때는 필수',
  point_change_reason_content TEXT NULL COMMENT '적립금변동사유내용: 바뀐 까닭을 적은 글. ADJ는 필수. EARN_CNCL에서 잔액이 모자라 포기한 금액도 여기에 적는다(D323)',
  worker_id BIGINT NULL COMMENT '작업자번호: ADJ를 한 관리자의 번호. 시스템·고객 행위면 비어 있다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (point_history_id),
  UNIQUE KEY uk_point_history_earn (order_item_id, point_change_type_code),
  KEY idx_point_history_member (member_id, point_changed_at),
  KEY idx_point_history_order (order_id),
  CONSTRAINT fk_point_history_member_id FOREIGN KEY (member_id) REFERENCES member (member_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_point_history_order_id FOREIGN KEY (order_id) REFERENCES orders (order_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_point_history_order_item_id FOREIGN KEY (order_item_id) REFERENCES order_item (order_item_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_point_history_worker_id FOREIGN KEY (worker_id) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_point_history_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_point_history_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_point_history_type CHECK (point_change_type_code IN ('EARN','USE','USE_CNCL','EARN_CNCL','EXPIRE','ADJ')) /* 조건 283 */,
  CONSTRAINT ck_point_history_sign CHECK (point_change_amount <> 0 AND (point_change_type_code NOT IN ('EARN','USE_CNCL') OR point_change_amount > 0) AND (point_change_type_code NOT IN ('USE','EARN_CNCL','EXPIRE') OR point_change_amount < 0)) /* 조건 284 */,
  CONSTRAINT ck_point_history_balance CHECK (point_balance_after_amount >= 0) /* 조건 285 */,
  CONSTRAINT ck_point_history_order CHECK (point_change_type_code IN ('ADJ','EXPIRE') OR order_id IS NOT NULL) /* 조건 286 */,
  CONSTRAINT ck_point_history_item CHECK ((point_change_type_code IN ('EARN','EARN_CNCL')) = (order_item_id IS NOT NULL)) /* 조건 287 */,
  CONSTRAINT ck_point_history_adjust CHECK ((point_change_type_code <> 'ADJ' OR (point_change_reason_content IS NOT NULL AND worker_id IS NOT NULL)) AND (point_change_reason_content IS NULL OR point_change_reason_content REGEXP '[^[:space:]]')) /* 조건 289 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='적립금변동이력: 회원의 적립금이 늘거나 줄 때마다 금액·까닭·변동 뒤 잔액을 저장한다';
