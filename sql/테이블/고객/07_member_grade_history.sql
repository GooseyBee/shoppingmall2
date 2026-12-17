-- 내용확인 8a09f80d4f3d4397
-- member_grade_history 회원등급이력 (파생 · 이력)
--   회원에게 어느 등급이 언제부터 언제까지 적용됐는지, 왜 바뀌었는지.
--   종료 일시가 빈 줄이 현재 등급이며 회원마다 1줄이고 회원의 등급과 같아야 한다.
--   같은 회원의 기간은 겹칠 수 없다.
--   생김: 가입, 정기 산정, 관리자 조정 때마다.
--   회원 줄을 지우지 않으므로 탈퇴해도 남는다.
--   선분 이력(D77, D80)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, member, member_grade
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] member_id, 기간: 같은 회원의 기간은 겹칠 수 없음. MySQL에는 배제 제약이 없어 트리거나 애플리케이션에서 검증(D80)
--   [규칙] 현재 등급: 현재 행의 등급은 member.member_grade_id와 일치. 한 트랜잭션에서 함께 변경
--   [규칙] grade_change_reason_code: code 테이블 해당 그룹에 등록된 값만 허용(애플리케이션에서 검증)
--   [삭제] member_id: 회원 행을 삭제하지 않으므로 이력도 유지(RESTRICT)

CREATE TABLE member_grade_history (
  member_id BIGINT NOT NULL COMMENT '회원번호: 등급이 적용된 회원의 번호',
  grade_start_at DATETIME(6) NOT NULL COMMENT '등급시작일시: 등급 적용을 시작한 일시',
  grade_end_at DATETIME(6) NULL COMMENT '등급종료일시: 등급 적용이 끝난 일시(이 시각 전까지 적용). 현재 등급이면 비어 있다',
  member_grade_id BIGINT NOT NULL COMMENT '회원등급번호: 해당 기간에 적용된 등급',
  grade_change_reason_code VARCHAR(30) NOT NULL COMMENT '등급변경사유코드: 변경 사유. JOIN 가입, REGULAR 정기 산정, MANUAL 관리자 조정 중 하나. 조정한 관리자는 created_by에 남는다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (member_id, grade_start_at),
  UNIQUE KEY uk_member_grade_current ((CASE WHEN grade_end_at IS NULL THEN member_id END)),
  KEY idx_member_grade_history_grade (member_grade_id),
  CONSTRAINT fk_member_grade_history_member_id FOREIGN KEY (member_id) REFERENCES member (member_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_member_grade_history_member_grade_id FOREIGN KEY (member_grade_id) REFERENCES member_grade (member_grade_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_member_grade_history_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_member_grade_history_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_member_grade_history_period CHECK ((grade_end_at IS NULL OR grade_end_at > grade_start_at)) /* 조건 grade_end_at */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='회원등급이력: 회원이 어느 등급을 언제부터 언제까지 가졌는지 저장한다';
