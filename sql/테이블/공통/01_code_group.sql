-- 내용확인 96d7c38ec063bd59
-- code_group 코드그룹 (핵심 · 유형·분류)
--   코드를 종류별로 묶는 이름표(예: SALE_STAT 판매상태, COLR 색상).
--   상품·고객·주문 등 모든 영역이 함께 쓴다.
--   생김: 관리자가 미리 등록할 때.
--   쓰지 않으면 지우지 않고 사용여부를 끈다.
--   코드가 있는 그룹은 삭제 거부(D45)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin

CREATE TABLE code_group (
  code_group_code VARCHAR(30) NOT NULL COMMENT '코드그룹코드: 코드 그룹을 식별하는 코드(예: SALE_STAT, COLR, SIZE)',
  code_group_name VARCHAR(100) NOT NULL COMMENT '코드그룹명: 코드 그룹의 한글 이름(예: 판매상태, 색상, 사이즈)',
  is_used BOOLEAN NOT NULL DEFAULT true COMMENT '사용여부: 코드 그룹 사용 여부. 더 이상 쓰지 않는 그룹은 삭제하지 않고 false로 변경한다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (code_group_code),
  CONSTRAINT fk_code_group_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_code_group_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='코드그룹: 코드를 종류별로 묶는 이름을 저장한다(예: 색상, 판매상태)';
