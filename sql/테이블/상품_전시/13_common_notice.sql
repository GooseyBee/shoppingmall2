-- 내용확인 68de7b692df50e69
-- common_notice 공통고시 (핵심 · 업무규칙)
--   모든 상품에 똑같이 보여 주는 상품정보고시 항목.
--   품질보증기준과 A/S 책임자·전화번호를 담는다.
--   쇼핑몰에 1줄만 있고 번호는 항상 1이다.
--   내용이 바뀌면 이 줄을 고친다(D38)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin

CREATE TABLE common_notice (
  common_notice_id BIGINT NOT NULL DEFAULT 1 COMMENT '공통고시번호: 공통 고시 정보 번호. 한 행만 존재하므로 항상 1이다(D38)',
  quality_warranty_standard_content TEXT NOT NULL COMMENT '품질보증기준내용: 상품정보고시 항목인 품질보증기준. 모든 상품에 공통으로 표시한다(D38)',
  as_manager_name VARCHAR(100) NOT NULL COMMENT 'AS담당자명: 상품정보고시 항목인 A/S 책임자(담당 부서 또는 담당자명)',
  as_phone_number VARCHAR(20) NOT NULL COMMENT 'AS전화번호: 상품정보고시 항목인 A/S 책임자 전화번호',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (common_notice_id),
  CONSTRAINT fk_common_notice_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_common_notice_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_common_notice_one_row CHECK (common_notice_id = 1) /* 조건 common_notice_id */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='공통고시: 모든 상품에 똑같이 보여 주는 품질보증기준과 A/S 정보를 저장한다';
