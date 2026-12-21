-- 내용확인 3aa7d6f5663fa75a
-- delivery_issue 배송문제 (파생 · 상세)
--   보내는 중에 생긴 문제 1건과 처리, 택배사 배상.
--   받은 뒤 알게 된 오배송·불량·파손은 반품요청의 사유로 담고, 파손의 택배사 배상만 여기에 둔다(D198)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, delivery, return_request
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] box_arrived_at: 278. 배송이 DELIVERED인데 문제유형 LOST인 상자가 창고로 돌아오면 배송상태는 그대로 두고, 상자도착일시를 적으면서 같은 트랜잭션에서 창고 개수를 더함(재고변동 DLV_BACK, 상했으면 DFCT로 묶음). 상자도착일시가 비어 있을 때 한 번만. 문제해결일시가 차 있어도 적을 수 있음. 배송이 LOST이면 이 칸이 아니라 조건 164대로 RETURNED로 바꿈(애플리케이션, D307, D310)
--   [규칙] 배상 청구 기한: 180. 파손·일부 분실은 받은 날부터 14일 안에 청구하도록 관리자에게 알림(애플리케이션, 택배 약관 25조, DLV-17)
--   [규칙] handling_content, carrier_check_content: 228. 사람이 쓴 글은 개인정보를 파기할 때(분리보관 조건 41·183 또는 끝나고 5년 뒤 주문 조건 54) (개인정보 파기)로 바꿈. 결제 조건 131과 같음(애플리케이션, D236)
--   [규칙] 못 받음: 181. NOT_RECEIVED는 택배사확인내용을 채워야 해결. 못 찾으면 배송문제에 LOST로 새 줄을 만들고 배송상태는 바꾸지 않음(애플리케이션, D189, D309)
--   [규칙] 고객 부담: 182. ADDRESS_ERROR(고객이 잘못 적음)·ABSENT·REFUSED로 되돌아오면 왕복 배송비는 고객 부담(애플리케이션, D187)
--   [삭제] : 배송·반품 기록은 삭제 거부(RESTRICT). 분리보관만 기한 뒤 삭제

CREATE TABLE delivery_issue (
  delivery_issue_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '배송문제번호: 배송 문제를 식별하는 일련번호. DB가 자동으로 부여한다',
  delivery_id BIGINT NOT NULL COMMENT '배송번호: 문제가 생긴 송장의 번호',
  return_request_id BIGINT NULL COMMENT '반품요청번호: 받은 뒤 알게 된 파손·분실을 택배사에 청구할 때 그 반품요청의 번호(사진·검수를 찾음). 보내는 중의 문제면 비어 있다(Q128)',
  issue_type_code VARCHAR(30) NOT NULL COMMENT '문제유형코드: DELAY 지연, ADDRESS_ERROR 주소 오류, ABSENT 부재, REFUSED 수취 거부, LOST 분실, DAMAGED 파손, MISSING_ITEM 덜 보냄, NOT_RECEIVED 못 받음(DLV-08)',
  issue_found_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '문제발견일시: 문제를 알게 된 일시',
  responsibility_code VARCHAR(30) NULL COMMENT '책임코드: SELLER 우리, CUSTOMER 고객, CARRIER 택배사. 확인 전에는 비어 있다',
  handling_method_code VARCHAR(30) NULL COMMENT '처리방법코드: RESEND 다시 보냄, PICKUP 회수, REFUND 환불, CLAIM_ONLY 택배사 배상만, NONE 조치 없음',
  handling_content TEXT NULL COMMENT '처리내용: 처리한 내용의 설명',
  carrier_check_content TEXT NULL COMMENT '택배사확인내용: 택배사에 물어 확인한 결과(받은 사람·장소 등, DLV-18)',
  compensation_claimed_at DATETIME NULL COMMENT '배상청구일시: 택배사에 배상을 청구한 일시. 파손·일부 분실은 받은 날부터 14일 안(택배 약관 25조, DLV-17)',
  compensation_claim_amount INT NULL COMMENT '배상청구금액: 택배사에 청구한 금액(원)',
  compensation_received_amount INT NULL COMMENT '배상수령금액: 택배사에게 받은 금액(원)',
  compensation_completed_at DATETIME NULL COMMENT '배상완료일시: 배상을 받은(또는 거절이 끝난) 일시',
  issue_resolved_at DATETIME NULL COMMENT '문제해결일시: 문제가 끝난 일시. 비어 있으면 처리 중',
  box_arrived_at DATETIME NULL COMMENT '상자도착일시: 배송완료로 둔 채 분실로 적은 상자가 나중에 창고로 돌아온 일시. 적을 때 창고 개수를 한 번 더한다. 비어 있으면 돌아오지 않음(D310)',
  worker_id BIGINT NULL COMMENT '작업자번호: 문제를 남기거나 마지막으로 고친 관리자의 번호. 시스템이 남겼으면 비어 있다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (delivery_issue_id),
  KEY idx_delivery_issue_return (return_request_id),
  KEY idx_delivery_issue_delivery (delivery_id, issue_found_at),
  KEY idx_delivery_issue_open (issue_resolved_at, issue_found_at),
  CONSTRAINT fk_delivery_issue_delivery_id FOREIGN KEY (delivery_id) REFERENCES delivery (delivery_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_delivery_issue_return_request_id FOREIGN KEY (return_request_id) REFERENCES return_request (return_request_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_delivery_issue_worker_id FOREIGN KEY (worker_id) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_delivery_issue_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_delivery_issue_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_delivery_issue_amount_dates CHECK ((compensation_claim_amount IS NULL OR compensation_claim_amount >= 0) AND (compensation_received_amount IS NULL OR compensation_received_amount >= 0) AND (compensation_received_amount IS NULL OR compensation_claimed_at IS NOT NULL) AND (issue_resolved_at IS NULL OR issue_resolved_at >= issue_found_at) AND (box_arrived_at IS NULL OR box_arrived_at >= issue_found_at) AND (box_arrived_at IS NULL OR issue_type_code = 'LOST')) /* 조건 179 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='배송문제: 지연·분실 같은 배송 문제와 처리, 택배사 배상을 저장한다';
