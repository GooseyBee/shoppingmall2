-- 내용확인 fee4278252e01453
-- member_grade 회원등급 (핵심 · 유형·분류)
--   회원 등급의 이름, 최소 구매 금액, 합산 개월 수, 추가 적립률.
--   최소 구매 금액이 0인 기본 등급이 1개 있어야 한다.
--   실제 등급과 기준 금액은 운영자가 정한다(미정).
--   생김: 관리자가 등급을 등록할 때.
--   쓰지 않으면 지우지 않고 사용여부를 끄며, 회원이나 이력이 가리키면 삭제 거부(D77)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 기본 등급: 사용 중인 등급 중 최소 구매 금액이 0인 등급이 하나 있어야 함(애플리케이션)
--   [규칙] 등급 종류: 키르시 캡처에는 한 등급(추가 적립 1%)만 보임. 실제 등급과 기준 금액은 운영자가 정한다(미정)
--   [삭제] member_grade: 회원이나 이력이 참조하면 삭제 거부(RESTRICT)

CREATE TABLE member_grade (
  member_grade_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '회원등급번호: 회원 등급을 식별하는 일련번호',
  member_grade_name VARCHAR(100) NOT NULL COMMENT '회원등급명: 화면에 표시되는 등급 이름(예: 일반, VIP)',
  minimum_purchase_amount INT NOT NULL DEFAULT 0 COMMENT '최소구매금액: 이 등급이 되기 위한 최소 구매 금액(원). 기본 등급은 0',
  calculation_month_count INT NULL COMMENT '산정개월수: 구매 금액을 합산하는 최근 개월 수(예: 6). 비어 있으면 전체 기간을 합산한다',
  extra_point_rate DECIMAL(4,1) NOT NULL DEFAULT 0 COMMENT '추가적립률: 구매 금액에 추가로 적립하는 비율(%, 예: 1.0). 쿠폰 등 다른 혜택은 혜택 영역에서 정한다',
  sort_sequence SMALLINT NOT NULL DEFAULT 0 COMMENT '정렬순번: 등급의 높낮이 순서. 숫자가 클수록 높은 등급',
  is_used BOOLEAN NOT NULL DEFAULT true COMMENT '사용여부: 등급 사용 여부. 쓰지 않는 등급은 삭제하지 않고 false로 변경한다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (member_grade_id),
  UNIQUE KEY uk_member_grade_name (member_grade_name),
  CONSTRAINT fk_member_grade_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_member_grade_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_member_grade_minimum CHECK (minimum_purchase_amount >= 0) /* 조건 minimum_purchase_amount */,
  CONSTRAINT ck_member_grade_months CHECK (calculation_month_count IS NULL OR calculation_month_count >= 1) /* 조건 calculation_month_count */,
  CONSTRAINT ck_member_grade_rate CHECK (extra_point_rate BETWEEN 0 AND 100) /* 조건 extra_point_rate */,
  CONSTRAINT ck_member_grade_name_text CHECK ((member_grade_name IS NULL OR member_grade_name REGEXP '[^[:space:]]')) /* 조건 member_grade_name */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='회원등급: 회원 등급의 이름, 되는 기준, 추가 적립률을 저장한다';
