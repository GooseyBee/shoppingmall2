-- 내용확인 9d9e066a5b4c2713
-- admin_permission 관리자권한 (핵심 · 업무규칙)
--   관리자가 할 수 있는 일 하나 = 메뉴 × 작업(D277). 작업은 VIEW 보기, EDIT 등록수정, DELETE 삭제, DOWNLOAD 내려받기.
--   내려받기를 따로 두는 것은 개인정보 다운로드를 점검해야 해서다(고시 제8조 2항).
--   생김: 개발자가 메뉴를 만들 때 넣는다. 관리자 화면에서 만들지 않는다
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 코드 컬럼: 265. admin_menu_code·admin_task_code는 code 테이블 ADMIN_MENU·ADMIN_TASK 값만(애플리케이션에서 검증)
--   [삭제] admin_permission: 역할권한·권한변경이력이 가리키면 삭제 거부(RESTRICT)

CREATE TABLE admin_permission (
  admin_permission_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '관리자권한번호: 권한 하나를 식별하는 일련번호. DB가 자동으로 부여한다',
  admin_permission_name VARCHAR(100) NOT NULL COMMENT '관리자권한명: 화면에 보이는 권한 이름(예: 회원 보기, 주문 내려받기)',
  admin_menu_code VARCHAR(30) NOT NULL COMMENT '관리자메뉴코드: 권한이 적용되는 관리자 메뉴. PRODUCT 상품, DISPLAY 전시, STOCK 재고, ORDER 주문, PAYMENT 결제, DELIVERY 배송, RETURN 반품, MEMBER 회원, INQUIRY 상담, ADMIN 관리자',
  admin_task_code VARCHAR(30) NOT NULL COMMENT '관리자작업코드: 그 메뉴에서 하는 일. VIEW 보기, EDIT 등록수정, DELETE 삭제, DOWNLOAD 내려받기만(로그인 등은 접속기록에만)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (admin_permission_id),
  UNIQUE KEY uk_admin_permission_menu_task (admin_menu_code, admin_task_code),
  CONSTRAINT fk_admin_permission_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_admin_permission_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_admin_permission_task CHECK (admin_task_code IN ('VIEW','EDIT','DELETE','DOWNLOAD')) /* 조건 256 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='관리자권한: 관리자가 할 수 있는 일(메뉴 × 작업)을 저장한다';
