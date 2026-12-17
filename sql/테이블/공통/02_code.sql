-- 내용확인 28bab6c5d51e063b
-- code 코드 (핵심 · 유형·분류)
--   화면에서 고르는 값과 이름(예: ON_SALE 판매중, BK 블랙, M).
--   코드그룹 안에 1줄씩 있고 이름도 겹치지 않는다.
--   다른 테이블의 코드 컬럼은 여기 등록된 값만 쓰며 앱이 검사한다.
--   생김: 관리자가 미리 등록할 때.
--   이미 쓴 코드는 지우지 않고 사용여부를 꺼서 선택 목록에서 숨긴다(D45)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, code_group
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [삭제] code_group_code: 코드가 있는 그룹은 삭제 거부(RESTRICT)

CREATE TABLE code (
  code_group_code VARCHAR(30) NOT NULL COMMENT '코드그룹코드: 코드가 속한 코드 그룹',
  code VARCHAR(30) NOT NULL COMMENT '코드: 그룹 안에서 값을 식별하는 코드(예: ON_SALE, BK, M)',
  code_name VARCHAR(100) NOT NULL COMMENT '코드명: 화면에 표시되는 코드 이름(예: 판매중, 블랙). 그룹 안에서 중복될 수 없다',
  sort_sequence SMALLINT NOT NULL DEFAULT 0 COMMENT '정렬순번: 그룹 안에서 코드가 표시되는 순서(예: S < M < L)',
  is_used BOOLEAN NOT NULL DEFAULT true COMMENT '사용여부: 코드 사용 여부. 이미 쓰인 코드는 삭제하지 않고 false로 변경해 선택 목록에서만 숨긴다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (code_group_code, code),
  CONSTRAINT fk_code_code_group_code FOREIGN KEY (code_group_code) REFERENCES code_group (code_group_code) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_code_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_code_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='코드: 화면에서 고르는 코드 값과 이름을 저장한다(예: BK 블랙)';
