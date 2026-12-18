-- 내용확인 823d47f9c0d2628f
-- holiday 휴일 (핵심 · 업무규칙, 공통)
--   공휴일·대체공휴일·회사 휴무. 토·일은 넣지 않고 계산으로 뺀다.
--   출고 3영업일(DLV-01), 환불 3영업일(RFD-08)을 셀 때 결제·주문·배송이 함께 쓴다.
--   관리자가 해마다 미리 등록한다(D193)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 채우기: 277. 관리자가 매년 12월에 다음 해 공휴일·대체공휴일·회사 휴무를 넣음. 2주 뒤의 해에 휴일이 하나도 없으면 관리자 화면에 안내(애플리케이션, D299)

CREATE TABLE holiday (
  holiday_date DATE NOT NULL COMMENT '휴일일자: 쉬는 날짜',
  holiday_name VARCHAR(100) NOT NULL COMMENT '휴일명: 쉬는 날 이름(예: 설날)',
  holiday_type_code VARCHAR(30) NOT NULL COMMENT '휴일유형코드: PUBLIC 공휴일, SUBSTITUTE 대체공휴일, COMPANY 회사 휴무',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (holiday_date),
  CONSTRAINT fk_holiday_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_holiday_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_holiday_name_text CHECK ((holiday_name IS NULL OR holiday_name REGEXP '[^[:space:]]')) /* 조건 201 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='휴일: 공휴일·회사 휴무를 저장한다(영업일 계산)';
