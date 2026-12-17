-- 내용확인 06c87a7dec85ba15
-- member_status_history 회원상태이력 (파생 · 이력)
--   회원 상태(정상·정지·탈퇴)가 언제, 무엇에서 무엇으로, 왜 바뀌었는지 바뀔 때마다 1줄.
--   정지하면 사유가 필수이고 개인정보는 적지 않는다.
--   탈퇴는 되돌릴 수 없다.
--   현재 상태는 회원에 있다.
--   생김: 가입하거나 상태가 바뀔 때.
--   회원 줄을 지우지 않으므로 탈퇴해도 남는다.
--   점 이력(D75)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, member
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 코드 컬럼: MEMBER_STATUS. code 테이블 해당 그룹에 등록된 값만 허용(애플리케이션에서 검증)
--   [삭제] member_id: 회원 행을 삭제하지 않으므로 이력도 유지(RESTRICT)

CREATE TABLE member_status_history (
  member_id BIGINT NOT NULL COMMENT '회원번호: 상태가 변경된 회원의 번호',
  status_changed_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '상태변경일시: 상태가 변경된 일시',
  previous_status_code VARCHAR(30) NULL COMMENT '이전상태코드: 변경 전 회원 상태. 처음 가입한 경우 비어 있다',
  changed_status_code VARCHAR(30) NOT NULL COMMENT '이후상태코드: 변경 후 회원 상태',
  status_change_reason TEXT NULL COMMENT '상태변경사유: 변경 사유(예: 부정 구매로 정지). 정지할 때는 필수이며 개인정보를 적지 않는다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (member_id, status_changed_at),
  CONSTRAINT fk_member_status_history_member_id FOREIGN KEY (member_id) REFERENCES member (member_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_member_status_history_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_member_status_history_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_member_status_history_status CHECK (previous_status_code IS NULL OR previous_status_code <> changed_status_code) /* 조건 changed_status_code */,
  CONSTRAINT ck_member_status_history_reason CHECK ((changed_status_code <> 'SUSPENDED' OR status_change_reason IS NOT NULL) AND (status_change_reason IS NULL OR status_change_reason REGEXP '[^[:space:]]')) /* 조건 status_change_reason */,
  CONSTRAINT ck_member_status_history_no_return CHECK (previous_status_code IS NULL OR previous_status_code <> 'WITHDRAWN') /* 조건 previous_status_code */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='회원상태이력: 회원 상태(정상·정지·탈퇴)가 언제, 왜 바뀌었는지 저장한다';
