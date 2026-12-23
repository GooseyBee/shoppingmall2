-- 적립금 설계 끝(설계창 ca0f840·77bc354, D319~D329, 조건 282~299)에 맞춤.
-- 1) 적립금정책 표 새로(sql/테이블/고객/17_point_policy.sql, 조건 295·296)
-- 2) 적립금변동이력: 소멸 EXPIRE 유형(조건 283·284·286), 조정 사유 빈 글 금지(조건 289), 사유 칸 TEXT(도메인 '내용')

CREATE TABLE point_policy (
  point_policy_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '적립금정책번호: 적립금 정책을 식별하는 일련번호',
  policy_start_at DATETIME NOT NULL COMMENT '정책시작일시: 이 기준을 적용하기 시작한 일시. 주문일시 이전의 가장 늦은 행이 그 주문의 정책이다',
  base_point_rate DECIMAL(4,1) NOT NULL COMMENT '기본적립률: 모든 상품에 같은 기본 적립률(%, 예: 1.0). 등급 추가적립률과 따로 셈(D328)',
  min_use_point_amount INT NOT NULL DEFAULT 0 COMMENT '최소사용적립금액: 한 번에 쓸 수 있는 가장 적은 적립금(원)(처음 값 0, D321)',
  max_use_point_rate SMALLINT NOT NULL DEFAULT 100 COMMENT '최대사용비율: 상품 금액 중 적립금으로 낼 수 있는 가장 큰 비율(%)(처음 값 100, D105, D321)',
  point_expire_month_count INT NOT NULL DEFAULT 36 COMMENT '적립금소멸개월수: 마지막 적립 뒤 이 개월 수 동안 새 적립이 없으면 소멸(처음 값 36, D320)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (point_policy_id),
  UNIQUE KEY uk_point_policy_start (policy_start_at),
  CONSTRAINT fk_point_policy_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_point_policy_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_point_policy_start CHECK (policy_start_at > created_at) /* 조건 295 */,
  CONSTRAINT ck_point_policy_values CHECK (base_point_rate BETWEEN 0 AND 100 AND max_use_point_rate BETWEEN 0 AND 100 AND min_use_point_amount >= 0 AND point_expire_month_count >= 1) /* 조건 296 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='적립금정책: 기본 적립률·사용 한도·소멸 기간처럼 적립금에 적용하는 기준 값을 저장한다';

ALTER TABLE point_history
  MODIFY point_change_type_code VARCHAR(30) NOT NULL COMMENT '적립금변동유형코드: 바뀐 까닭의 종류. EARN 구매확정 적립, USE 주문에 사용, USE_CNCL 사용 취소(주문 취소·반품으로 돌려줌), EARN_CNCL 적립 취소(확정 뒤 반품), EXPIRE 소멸(탈퇴·3년), ADJ 관리자 조정 중 하나(D320, D323)',
  MODIFY point_changed_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '적립금변동일시: 적립금이 바뀐 일시. 3년 소멸은 이 회원의 마지막 EARN 줄의 이 일시로 센다(D320)',
  MODIFY order_id BIGINT NULL COMMENT '주문번호: 관련 주문. ADJ·EXPIRE 말고는 필수',
  MODIFY point_change_reason_content TEXT NULL COMMENT '적립금변동사유내용: 바뀐 까닭을 적은 글. ADJ는 필수. EARN_CNCL에서 잔액이 모자라 포기한 금액도 여기에 적는다(D323)';

ALTER TABLE point_history DROP CHECK ck_point_history_type;
ALTER TABLE point_history ADD CONSTRAINT ck_point_history_type CHECK (point_change_type_code IN ('EARN','USE','USE_CNCL','EARN_CNCL','EXPIRE','ADJ'));
ALTER TABLE point_history DROP CHECK ck_point_history_sign;
ALTER TABLE point_history ADD CONSTRAINT ck_point_history_sign CHECK (point_change_amount <> 0
    AND (point_change_type_code NOT IN ('EARN','USE_CNCL') OR point_change_amount > 0)
    AND (point_change_type_code NOT IN ('USE','EARN_CNCL','EXPIRE') OR point_change_amount < 0));
ALTER TABLE point_history DROP CHECK ck_point_history_order;
ALTER TABLE point_history ADD CONSTRAINT ck_point_history_order CHECK (point_change_type_code IN ('ADJ','EXPIRE') OR order_id IS NOT NULL);
ALTER TABLE point_history DROP CHECK ck_point_history_adj_reason;
ALTER TABLE point_history ADD CONSTRAINT ck_point_history_adjust CHECK ((point_change_type_code <> 'ADJ' OR (point_change_reason_content IS NOT NULL AND worker_id IS NOT NULL))
    AND (point_change_reason_content IS NULL OR point_change_reason_content REGEXP '[^[:space:]]'));

INSERT INTO code (code_group_code, code, code_name, sort_sequence, is_used, created_at, updated_at) VALUES
('POINT_CHANGE_TYPE', 'EXPIRE', '소멸', 6, 1, '2026-12-23 00:00:00', '2026-12-23 00:00:00');
