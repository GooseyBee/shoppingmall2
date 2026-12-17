-- 내용확인 be4838dddb5a451d
-- terms 약관 (핵심 · 업무규칙)
--   이용약관·개인정보·14세 이상·비회원 개인정보·문자·이메일 수신 약관의 내용을 버전마다 1줄.
--   같은 유형에서 시행일이 지난 가장 높은 버전이 현재 약관이다.
--   시행한 내용은 고치지 않고 새 버전을 등록하므로 무엇에 동의했는지 증명할 수 있다.
--   생김: 관리자가 새 버전을 등록할 때.
--   동의한 기록이 있으면 삭제 거부(D78)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] terms_type_code: code 테이블 해당 그룹에 등록된 값만 허용(애플리케이션에서 검증)
--   [삭제] terms: 동의 이력이 참조하면 삭제 거부(RESTRICT)

CREATE TABLE terms (
  terms_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '약관번호: 약관 버전을 식별하는 일련번호',
  terms_type_code VARCHAR(30) NOT NULL COMMENT '약관유형코드: 약관 유형. USE 이용약관, PRIVACY 개인정보 수집·이용, AGE14 만 14세 이상 확인, GUEST_PRIVACY 비회원 개인정보, SMS 문자 수신, EMAIL 이메일 수신 중 하나(D78)',
  terms_version INT NOT NULL COMMENT '약관버전: 유형 안에서 1부터 증가하는 버전 번호',
  terms_title VARCHAR(100) NOT NULL COMMENT '약관제목: 화면에 표시되는 약관 제목',
  terms_content TEXT NOT NULL COMMENT '약관내용: 약관 전문. 시행 후에는 수정하지 않는다',
  is_required BOOLEAN NOT NULL COMMENT '필수여부: 필수 동의인지 여부. 가입의 USE·PRIVACY·AGE14와 비회원 주문의 USE·GUEST_PRIVACY·AGE14는 true, SMS·EMAIL은 false(D132)',
  effective_at DATETIME NOT NULL COMMENT '시행일시: 이 버전을 적용하기 시작한 일시. 같은 유형에서 시행일이 지난 가장 높은 버전이 현재 약관이다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (terms_id),
  UNIQUE KEY uk_terms_version (terms_type_code, terms_version),
  CONSTRAINT fk_terms_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_terms_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_terms_version CHECK (terms_version >= 1) /* 조건 terms_version */,
  CONSTRAINT ck_terms_optional CHECK (terms_type_code NOT IN ('SMS','EMAIL') OR is_required = FALSE) /* 조건 is_required */,
  CONSTRAINT ck_terms_text CHECK ((terms_title IS NULL OR terms_title REGEXP '[^[:space:]]') AND (terms_content IS NULL OR terms_content REGEXP '[^[:space:]]')) /* 조건 terms_title, terms_content */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='약관: 이용약관·개인정보 등 약관의 내용을 버전마다 저장한다';
