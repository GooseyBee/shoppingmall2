-- 내용확인 2486682cd5bed8cf
-- order_item_status_history 주문상품상태이력 (파생 · 이력)
--   주문상품의 상태가 언제, 무엇에서 무엇으로, 누가(고객·관리자·시스템), 왜 바뀌었는지 바뀔 때마다 1줄.
--   주문할 때 첫 줄이 생기고 마지막 줄이 현재 상태와 같다.
--   수정·삭제하지 않고 추가만 하며, 사유 글의 개인정보만 파기할 때 바꾼다.
--   점 이력(D97, D124, D127)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, order_item
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 나눈 줄: 원래 상태로 첫 이력을 만든 뒤 변경 이력을 추가(D100)
--   [규칙] 고객 취소 사유: 고객이 직접 취소하면 CHANGE_OF_MIND 단순변심과 ETC 기타 중 고르고, 기타면 내용을 꼭 적음(조건 62·63, 애플리케이션, D265)
--   [규칙] change_reason_content: 228. 사람이 쓴 글은 개인정보를 파기할 때(분리보관 조건 41·183 또는 끝나고 5년 뒤 주문 조건 54) (개인정보 파기)로 바꿈(애플리케이션, D236)
--   [규칙] 이력 잇기: 64. 이전 상태는 바로 앞 이력의 이후 상태와 같음. 첫 줄만 이전 상태가 비어 있음(애플리케이션, D124)
--   [규칙] 추가만: 65. 이력은 수정·삭제하지 않고 추가만 함(애플리케이션, D124)
--   [규칙] 사유내용 파기: 76. 개인정보를 파기할 때만 변경사유내용을 (개인정보 파기)로 바꿈(애플리케이션, D127)
--   [규칙] 코드 컬럼: code 테이블 해당 그룹에 등록된 값만 허용(애플리케이션에서 검증, 조건 43)
--   [삭제] order_item_id: 거래 기록이므로 삭제 금지(RESTRICT, 조건 42)

CREATE TABLE order_item_status_history (
  order_item_status_history_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '상태이력번호: 상태 이력을 식별하는 일련번호. DB가 자동으로 부여한다(D104)',
  order_item_id BIGINT NOT NULL COMMENT '주문상품번호: 상태가 바뀐 주문상품의 번호',
  previous_status_code VARCHAR(30) NULL COMMENT '이전상태코드: 변경 전 상태. 줄이 처음 생겼을 때의 첫 이력이면 비어 있다',
  changed_status_code VARCHAR(30) NOT NULL COMMENT '이후상태코드: 변경 후 상태',
  status_changed_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '상태변경일시: 상태가 변경된 일시. 같은 초의 순서도 구분하기 위해 100만분의 1초까지 저장한다(D110)',
  change_actor_code VARCHAR(30) NOT NULL COMMENT '변경주체코드: 상태를 바꾼 쪽. CUSTOMER 고객, ADMIN 관리자, SYSTEM 시스템 중 하나. 관리자이면 작업자번호를 함께 남긴다(D100, D124)',
  worker_id BIGINT NULL COMMENT '작업자번호: 상태를 바꾼 관리자(작업자)의 번호. 관리자가 바꾼 이력에만 있고 고객·시스템이면 비어 있다(D124)',
  change_reason_code VARCHAR(30) NULL COMMENT '변경사유코드: 변경 사유. CHANGE_OF_MIND 단순변심, OUT_OF_STOCK 품절, PAYMENT_EXPIRED 결제기한 지남, ETC 기타 중 하나. 정상 진행이면 비어 있다',
  change_reason_content TEXT NULL COMMENT '변경사유내용: 사유의 자세한 설명. 입력하지 않아도 된다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (order_item_status_history_id),
  KEY idx_order_item_status_history (order_item_id, status_changed_at),
  CONSTRAINT fk_order_item_status_history_order_item_id FOREIGN KEY (order_item_id) REFERENCES order_item (order_item_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_order_item_status_history_worker_id FOREIGN KEY (worker_id) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_order_item_status_history_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_order_item_status_history_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_order_item_status_history_status CHECK (previous_status_code IS NULL OR previous_status_code <> changed_status_code) /* 조건 24 */,
  CONSTRAINT ck_order_item_status_history_reason_text CHECK ((change_reason_content IS NULL OR change_reason_content REGEXP '[^[:space:]]')) /* 조건 27 */,
  CONSTRAINT ck_order_item_status_history_worker CHECK ((change_actor_code = 'ADMIN') = (worker_id IS NOT NULL)) /* 조건 61 */,
  CONSTRAINT ck_order_item_status_history_cancel_reason CHECK (changed_status_code <> 'CANCELED' OR change_reason_code IS NOT NULL) /* 조건 62 */,
  CONSTRAINT ck_order_item_status_history_etc_reason CHECK (change_reason_code IS NULL OR change_reason_code <> 'ETC' OR change_reason_content IS NOT NULL) /* 조건 63 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='주문상품상태이력: 주문상품의 상태를 언제, 누가, 왜 바꿨는지 저장한다';
