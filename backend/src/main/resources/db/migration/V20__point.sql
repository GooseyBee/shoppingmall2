-- V20: 적립금(포인트 영역은 설계 보류 D181 → 구현창이 정함 ◆, 2026-12-20 사용자 "Y"로 시작). 대조표 docs/구현/설계_구현_대조_5-22_적립금.md
-- 구조는 재고와 같음: 지금 값(회원.적립금잔액) + 바뀐 까닭(적립금변동이력). 되짚기 4번 사용자 답 "현재 재고를 빠르게 조회하면서도, 재고가 변경된 이유와 과정을 확인하기 위해서"를 따름

ALTER TABLE member
  ADD COLUMN point_balance_amount INT NOT NULL DEFAULT 0 COMMENT '적립금잔액: 지금 쓸 수 있는 적립금(원). 적립금변동이력의 합과 같아야 한다(◆)' AFTER member_grade_id,
  ADD CONSTRAINT ck_member_point_balance CHECK (point_balance_amount >= 0);

CREATE TABLE point_history (
  point_history_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '적립금변동번호: 적립금 변동 이력을 식별하는 일련번호',
  member_id BIGINT NOT NULL COMMENT '회원번호: 적립금이 바뀐 회원의 번호',
  point_change_type_code VARCHAR(30) NOT NULL COMMENT '적립금변동유형코드: EARN 구매확정적립, USE 주문사용, USE_CNCL 사용취소(주문 취소·반품으로 돌려줌), ADJ 관리자조정 중 하나(◆)',
  point_change_amount INT NOT NULL COMMENT '적립금변동금액: 늘면 +, 줄면 −(원). 0은 남기지 않는다',
  point_balance_after_amount INT NOT NULL COMMENT '변동후적립금잔액: 이 변동 뒤의 회원 적립금잔액(원). 이력만으로 그때의 잔액을 알 수 있게 함(◆)',
  point_changed_at DATETIME NOT NULL COMMENT '적립금변동일시: 적립금이 바뀐 일시',
  order_id BIGINT NULL COMMENT '주문번호: 관련 주문. 적립·사용·사용취소면 필수, 관리자조정은 비어 있을 수 있다',
  order_item_id BIGINT NULL COMMENT '주문상품번호: 구매확정으로 적립한 주문상품. 적립이면 필수이고 주문상품마다 한 번만 적립한다',
  point_change_reason_content VARCHAR(500) NULL COMMENT '적립금변동사유내용: 관리자조정의 까닭(필수). 다른 유형은 비어 있을 수 있다',
  worker_id BIGINT NULL COMMENT '작업자번호: 관리자조정을 한 관리자의 번호. 시스템·고객 행위면 비어 있다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (point_history_id),
  UNIQUE KEY uk_point_history_earn (order_item_id, point_change_type_code),
  KEY idx_point_history_member (member_id, point_changed_at),
  KEY idx_point_history_order (order_id),
  CONSTRAINT fk_point_history_member FOREIGN KEY (member_id) REFERENCES member (member_id),
  CONSTRAINT fk_point_history_order FOREIGN KEY (order_id) REFERENCES orders (order_id),
  CONSTRAINT fk_point_history_order_item FOREIGN KEY (order_item_id) REFERENCES order_item (order_item_id),
  CONSTRAINT fk_point_history_worker FOREIGN KEY (worker_id) REFERENCES admin (admin_id),
  CONSTRAINT ck_point_history_type CHECK (point_change_type_code IN ('EARN','USE','USE_CNCL','ADJ')),
  CONSTRAINT ck_point_history_sign CHECK (point_change_amount <> 0
    AND (point_change_type_code NOT IN ('EARN','USE_CNCL') OR point_change_amount > 0)
    AND (point_change_type_code <> 'USE' OR point_change_amount < 0)),
  CONSTRAINT ck_point_history_balance CHECK (point_balance_after_amount >= 0),
  CONSTRAINT ck_point_history_order CHECK (point_change_type_code = 'ADJ' OR order_id IS NOT NULL),
  CONSTRAINT ck_point_history_earn_item CHECK ((point_change_type_code = 'EARN') = (order_item_id IS NOT NULL)),
  CONSTRAINT ck_point_history_adj_reason CHECK (point_change_type_code <> 'ADJ' OR (point_change_reason_content IS NOT NULL AND worker_id IS NOT NULL))
) ENGINE=InnoDB COMMENT='적립금변동이력: 추가만 하고 고치거나 지우지 않는다(◆)';

INSERT INTO code_group (code_group_code, code_group_name, is_used, created_at, updated_at)
VALUES ('POINT_CHANGE_TYPE', '적립금변동유형', 1, '2026-12-20 00:00:00', '2026-12-20 00:00:00');

INSERT INTO code (code_group_code, code, code_name, sort_sequence, is_used, created_at, updated_at) VALUES
('POINT_CHANGE_TYPE', 'EARN', '구매확정 적립', 1, 1, '2026-12-20 00:00:00', '2026-12-20 00:00:00'),
('POINT_CHANGE_TYPE', 'USE', '주문에 사용', 2, 1, '2026-12-20 00:00:00', '2026-12-20 00:00:00'),
('POINT_CHANGE_TYPE', 'USE_CNCL', '사용 취소', 3, 1, '2026-12-20 00:00:00', '2026-12-20 00:00:00'),
('POINT_CHANGE_TYPE', 'ADJ', '관리자 조정', 4, 1, '2026-12-20 00:00:00', '2026-12-20 00:00:00');
