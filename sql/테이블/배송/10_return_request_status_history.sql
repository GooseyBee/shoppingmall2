-- 내용확인 579e79bb9219ff93
-- return_request_status_history 반품요청상태이력 (파생 · 이력)
--   반품요청의 상태가 언제, 무엇에서 무엇으로, 누가, 왜 바뀌었는지 바뀔 때마다 1줄.
--   주문상품상태이력과 같은 칸(RFD-15)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, return_request
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] change_reason_content: 228. 사람이 쓴 글은 개인정보를 파기할 때(분리보관 조건 41·183 또는 끝나고 5년 뒤 주문 조건 54) (개인정보 파기)로 바꿈. 결제 조건 131과 같음(애플리케이션, D236)
--   [삭제] : 배송·반품 기록은 삭제 거부(RESTRICT). 분리보관만 기한 뒤 삭제

CREATE TABLE return_request_status_history (
  return_request_status_history_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '반품요청상태이력번호: 상태 이력을 식별하는 일련번호. DB가 자동으로 부여한다',
  return_request_id BIGINT NOT NULL COMMENT '반품요청번호: 상태가 바뀐 반품요청의 번호',
  previous_status_code VARCHAR(30) NULL COMMENT '이전상태코드: 변경 전 상태. 처음 줄이면 비어 있다',
  changed_status_code VARCHAR(30) NOT NULL COMMENT '이후상태코드: 변경 후 상태',
  status_changed_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) COMMENT '상태변경일시: 상태가 바뀐 일시. 같은 초의 순서도 구분한다(D110)',
  change_actor_code VARCHAR(30) NOT NULL COMMENT '변경주체코드: CUSTOMER 고객, ADMIN 관리자, SYSTEM 시스템',
  worker_id BIGINT NULL COMMENT '작업자번호: 상태를 바꾼 관리자의 번호. 관리자가 바꾼 이력에만 있다',
  change_reason_code VARCHAR(30) NULL COMMENT '변경사유코드: OVERDUE 기한 지남, INSPECTION_REJECT 검수 불합격, CUSTOMER_REVOKE 고객 철회, ETC 기타',
  change_reason_content TEXT NULL COMMENT '변경사유내용: 사유의 자세한 설명. 입력하지 않아도 된다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (return_request_status_history_id),
  KEY idx_return_history_request (return_request_id, status_changed_at),
  CONSTRAINT fk_return_request_status_history_return_request_id FOREIGN KEY (return_request_id) REFERENCES return_request (return_request_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_return_request_status_history_worker_id FOREIGN KEY (worker_id) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_return_request_status_history_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_return_request_status_history_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_return_request_status_history_status_actor CHECK ((previous_status_code IS NULL OR previous_status_code <> changed_status_code) AND (change_actor_code = 'ADMIN') = (worker_id IS NOT NULL)) /* 조건 197 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='반품요청상태이력: 반품요청 상태를 누가·언제·왜 바꿨는지 저장한다';
