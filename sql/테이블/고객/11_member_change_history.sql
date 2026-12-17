-- 내용확인 e735005ccfbc6c5f
-- member_change_history 회원정보변경이력 (파생 · 이력)
--   이름·휴대전화·이메일·생년월일·성별·비밀번호가 언제, 무엇에서 무엇으로 바뀌었는지 항목마다 1줄.
--   값은 암호화하고 비밀번호는 바뀐 사실만 남긴다.
--   생김: 이 항목들이 바뀔 때마다.
--   탈퇴하면 이전·이후 값을 비우고 바뀐 사실만 남긴다.
--   점 이력(D75)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, member
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] changed_item_code: code 테이블 해당 그룹에 등록된 값만 허용(애플리케이션에서 검증)
--   [규칙] 탈퇴: 탈퇴하면 이전값·이후값을 비우고 변경 사실만 남김(D75)
--   [삭제] member_id: 회원 행을 삭제하지 않으므로 변경 사실은 유지(RESTRICT)

CREATE TABLE member_change_history (
  member_change_history_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '회원변경번호: 회원 정보 변경 이력을 식별하는 일련번호',
  member_id BIGINT NOT NULL COMMENT '회원번호: 정보가 변경된 회원의 번호',
  changed_item_code VARCHAR(30) NOT NULL COMMENT '변경항목코드: 변경한 항목. NAME 이름, MOBILE 휴대전화, EMAIL 이메일, BIRTH 생년월일, GENDER 성별, PASSWORD 비밀번호 중 하나',
  previous_value VARCHAR(500) NULL COMMENT '이전값: 변경 전 값. 암호화해 저장한다. 값이 없었거나 비밀번호이거나 탈퇴하면 비어 있다',
  changed_value VARCHAR(500) NULL COMMENT '이후값: 변경 후 값. 암호화해 저장한다. 값을 지웠거나 비밀번호이거나 탈퇴하면 비어 있다',
  changed_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '변경일시: 정보가 변경된 일시',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (member_change_history_id),
  KEY idx_member_change_member (member_id, changed_at),
  CONSTRAINT fk_member_change_history_member_id FOREIGN KEY (member_id) REFERENCES member (member_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_member_change_history_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_member_change_history_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_member_change_history_password CHECK (changed_item_code <> 'PASSWORD' OR (previous_value IS NULL AND changed_value IS NULL)) /* 조건 previous_value, changed_value */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='회원정보변경이력: 이름·연락처 같은 회원 정보가 언제 어떻게 바뀌었는지 저장한다';
