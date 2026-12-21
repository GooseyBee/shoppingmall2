-- 내용확인 3c34eaf929fa9d21
-- order_memo 주문메모 (파생 · 상세)
--   상담사나 관리자가 주문에 남기는 내부 메모.
--   주문 1건에 여러 줄을 쓸 수 있고 작성자를 남긴다.
--   고치지 않고 새 메모를 추가하며, 개인정보를 파기할 때만 내용을 바꾼다.
--   상담 방법은 문의 영역에 둔다(D111, D112, D127)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, orders
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 파기: 228. 메모 내용은 개인정보를 파기할 때(분리보관 조건 41·183 또는 끝나고 5년 뒤 주문 조건 54) (개인정보 파기)로 바꿈(애플리케이션, D236)
--   [규칙] 파기 방법: 73. 파기할 때 메모내용을 (개인정보 파기)로 바꿈(애플리케이션, D127)
--   [규칙] 수정: 74. 파기 말고는 수정하지 않고 새 메모를 추가(애플리케이션, D127)
--   [규칙] 개인정보: 75. 이름·연락처·주소를 적지 않도록 안내함. 파기할 때는 메모 전체를 (개인정보 파기)로 바꿈(조건 228을 따름, 업무 규칙, D127, D285)
--   [삭제] order_id: 거래 기록이므로 삭제 금지(RESTRICT, 조건 42)

CREATE TABLE order_memo (
  order_memo_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '주문메모번호: 주문 메모를 식별하는 일련번호. DB가 자동으로 부여한다(D104)',
  order_id BIGINT NOT NULL COMMENT '주문번호: 메모를 남긴 주문의 번호',
  memo_writer_id BIGINT NOT NULL COMMENT '메모작성자번호: 메모를 남긴 사람(상담사 또는 관리자)의 번호. 상담사인지 관리자인지는 admin_role(CS 등)로 구분한다(D111, D272)',
  memo_content TEXT NOT NULL COMMENT '메모내용: 상담사 또는 관리자가 남긴 메모. 고객에게 보이지 않는다. 쓴 일시는 created_at을 사용한다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (order_memo_id),
  KEY idx_order_memo_order (order_id),
  CONSTRAINT fk_order_memo_order_id FOREIGN KEY (order_id) REFERENCES orders (order_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_order_memo_memo_writer_id FOREIGN KEY (memo_writer_id) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_order_memo_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_order_memo_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_order_memo_content_text CHECK ((memo_content IS NULL OR memo_content REGEXP '[^[:space:]]')) /* 조건 27 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='주문메모: 상담사나 관리자가 주문에 남긴 내부 메모를 저장한다';
