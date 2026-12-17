-- 내용확인 b0054f9d3419bbd8
-- display_group 진열묶음 (핵심 · 유형·분류)
--   상품을 모아 보여 주는 묶음.
--   카테고리와 기획전 2가지다.
--   카테고리는 3단계까지(예: MEN 아래 OUTER 아래 JACKET)이고 기간이 없다(D34, D258).
--   기획전은 노출 시작·종료 일시를 둘 수 있다.
--   생김: 관리자가 만들 때.
--   지움: 하위 묶음이나 진열한 상품이 있으면 삭제 거부(D27, D48)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] parent_display_group_id: 3단계까지만 허용(애플리케이션에서 검증, D34, D258)
--   [규칙] 하위 상품 보이기: 카테고리 목록에는 그 아래 카테고리(예: OUTER 아래 JACKET·COAT)에 진열된 상품도 함께 보임. 같은 상품은 한 번만(애플리케이션, D264)
--   [삭제] parent_display_group_id: 하위 진열 묶음이 있으면 상위 삭제 거부(RESTRICT)

CREATE TABLE display_group (
  display_group_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '진열묶음번호: 진열 묶음(카테고리·기획전)을 식별하는 일련번호',
  display_group_name VARCHAR(100) NOT NULL COMMENT '진열묶음명: 메뉴·페이지에 표시되는 진열 묶음 이름(예: OUTER, JACKET, WINTER DROP)',
  display_type_code VARCHAR(30) NOT NULL COMMENT '진열유형코드: 진열 묶음 유형. CAT 카테고리, EXH 기획전 중 하나(D27)',
  parent_display_group_id BIGINT NULL COMMENT '상위진열묶음번호: 상위 진열 묶음 번호(예: JACKET의 상위는 OUTER). 최상위면 비어 있으며 3단계까지만 허용한다(D34, D258)',
  display_start_at DATETIME NULL COMMENT '진열시작일시: 기획전 노출 시작 일시. 카테고리는 비워 둔다',
  display_end_at DATETIME NULL COMMENT '진열종료일시: 기획전 노출 종료 일시. 카테고리는 비워 둔다',
  sort_sequence SMALLINT NOT NULL DEFAULT 0 COMMENT '정렬순번: 메뉴에서 진열 묶음이 표시되는 순서',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (display_group_id),
  KEY idx_display_group_parent (parent_display_group_id),
  CONSTRAINT fk_display_group_parent_display_group_id FOREIGN KEY (parent_display_group_id) REFERENCES display_group (display_group_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_display_group_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_display_group_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_display_group_period CHECK ((display_end_at IS NULL OR display_end_at > display_start_at)) /* 조건 display_end_at */,
  CONSTRAINT ck_display_group_category_period CHECK (display_type_code <> 'CAT' OR (display_start_at IS NULL AND display_end_at IS NULL)) /* 조건 display_type_code·기간 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='진열묶음: 상품을 모아 보여 주는 카테고리와 기획전을 저장한다';
