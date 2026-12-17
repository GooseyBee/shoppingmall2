-- 내용확인 da4e7f9722ce7bf7
-- payment_hold 결제보류 (파생 · 이력)
--   의심 결제를 관리자가 보류하고 푼 기록.
--   보류할 때마다 1줄이며 해제하면 같은 줄에 채운다.
--   풀리지 않은 보류가 있으면 그 주문을 출고하지 않는다(D138, D146)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, payment
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 출고·전액 취소: 120. 보류 중이면 출고하지 않음. 전액 취소하면 함께 해제(애플리케이션)
--   [규칙] hold_reason_content, release_reason_content: 131. 사유·실패 글은 개인정보를 파기할 때 (개인정보 파기)로 바꿈. 파기할 때 = 주문을 분리보관할 때(조건 41·129)나 끝나고 5년 뒤(주문 조건 54)(애플리케이션, D235)
--   [삭제] payment_hold: 134. 거래 기록은 삭제 거부(RESTRICT). 분리보관만 기한 뒤 삭제
--   [CHECK, 앱에서 검사] 119. 관리자가 풀었으면 해제작업자 필수(누가 풀었는지 칸이 없음)

CREATE TABLE payment_hold (
  payment_hold_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '결제보류번호: 결제 보류를 식별하는 일련번호. DB가 자동으로 부여한다(D141)',
  payment_id BIGINT NOT NULL COMMENT '결제번호: 보류한 결제의 번호',
  held_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '보류일시: 보류한 일시',
  hold_worker_id BIGINT NOT NULL COMMENT '보류작업자번호: 보류한 관리자의 번호',
  hold_reason_content TEXT NOT NULL COMMENT '보류사유내용: 보류한 이유(예: 도난 카드 의심)',
  hold_released_at DATETIME NULL COMMENT '보류해제일시: 보류를 푼 일시. 보류 중이면 비어 있다',
  release_worker_id BIGINT NULL COMMENT '해제작업자번호: 보류를 푼 관리자의 번호. 보류 중이거나 전액 취소로 시스템이 풀었으면 비어 있다(D157)',
  release_reason_content TEXT NULL COMMENT '해제사유내용: 보류를 푼 이유. 보류 중이면 비어 있다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (payment_hold_id),
  UNIQUE KEY uk_payment_hold_open ((CASE WHEN hold_released_at IS NULL THEN payment_id END)),
  KEY idx_payment_hold_payment (payment_id, held_at),
  CONSTRAINT fk_payment_hold_payment_id FOREIGN KEY (payment_id) REFERENCES payment (payment_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_payment_hold_hold_worker_id FOREIGN KEY (hold_worker_id) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_payment_hold_release_worker_id FOREIGN KEY (release_worker_id) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_payment_hold_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_payment_hold_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_payment_hold_release CHECK ((hold_released_at IS NULL) = (release_reason_content IS NULL) AND (hold_released_at IS NOT NULL OR release_worker_id IS NULL) AND (hold_released_at IS NULL OR hold_released_at >= held_at)) /* 조건 119 */,
  CONSTRAINT ck_payment_hold_text CHECK ((hold_reason_content IS NULL OR hold_reason_content REGEXP '[^[:space:]]') AND (release_reason_content IS NULL OR release_reason_content REGEXP '[^[:space:]]')) /* 조건 130 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='결제보류: 의심 결제를 보류하고 푼 기록을 저장한다';
