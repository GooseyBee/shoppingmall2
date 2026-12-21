-- 내용확인 aa5c8895db9c31d8
-- delivery 배송 (핵심 · 대상)
--   송장 1장 = 1줄. 처음 보냄·다시 보냄·교환품·검수 불합격 반송·반품 회수를 모두 담는다.
--   송장을 출력하면(회수는 택배사에 접수해 송장번호를 받으면) 생기고, 송장을 취소해도 남는다.
--   받는 곳은 보낸 그때의 값을 복사해 둔다(D160). 상태의 누가·언제·왜는 주문상품상태이력이 남긴다(D196).
--   삭제하지 않는다(D159, D188)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, carrier, orders, return_request
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 재고: 243. 송장을 뽑으면 보낸 단품의 잡아 둔 개수와 창고 개수를 함께 빼고(재고변동 OUT), 송장을 취소하면 되돌림(OUT_CNCL). 되돌아온 물건이 창고에 도착하면 그때 배송을 RETURNED로 바꾸고 같은 트랜잭션에서 창고 개수를 더함(DLV_BACK, 바로 팔 수 있음. 상했으면 DFCT로 묶음). 다시 보냄(RESEND)은 잡아 두지 않았으므로 팔 수 있는 개수를 확인하고 창고 개수만 뺌(OUT). 다시 보내지 않으면 배송문제의 처리방법대로 하고 물건은 창고에 남음(애플리케이션, D251, D255, D298)
--   [규칙] 수령인 5칸: 162. 수령인명·수령인휴대전화번호·우편번호·기본주소는 배송분리보관이나 5년 뒤 파기(주문 조건 54) 전에는 필수(애플리케이션, D235)
--   [규칙] delivery_status_code: 164. 상태 순서: PRINTED → IN_TRANSIT → DELIVERED·RETURNED·LOST, PRINTED → CANCELED. LOST는 택배사가 못 찾는다고 확인한 뒤 바꾸고, 그 배송에 문제유형 LOST인 배송문제가 있어야 함. 잃어버린 상자가 창고로 돌아오면 LOST → RETURNED(조건 243의 DLV_BACK과 함께). 뒤늦게 고객에게 도착했는데 회수하지 않고 주기로 하면 LOST → DELIVERED(창고 개수 그대로, 배송문제 처리방법 NONE과 처리내용). 다시 보냄(RESEND)은 원래 배송이 RETURNED·LOST이거나, DELIVERED인데 그 배송에 문제유형 LOST·처리방법 RESEND인 배송문제가 있을 때만(D309), 그 배송을 원배송번호로 가리키는 취소되지 않은 배송이 없을 때만(한 번만). 배송완료는 되돌리지 않음(누르기 전에 한 번 더 확인). 배송완료인데 고객이 못 받았고 택배사도 못 찾으면 상태는 DELIVERED 그대로 두고 배송문제에만 LOST로 적음. RETURNED는 물건이 창고에 도착했을 때 바꿈(조건 243)(애플리케이션, D297, D298, D306, D307, D308, D309)
--   [규칙] 출고 대상: 165. FIRST 송장은 결제 완료이고 결제보류가 아닌 주문상품만. 출고 기한은 대금을 모두 받은 날부터 3영업일(법 제15조 1항), 적립금으로만 낸 주문은 주문일시부터(D299). 나눠 보내는 중(SHIPPING)인 주문상품의 남은 수량도 됨(애플리케이션, DLV-01, 조건 120, D285)
--   [규칙] 한 번에 처리: 276. 관리자의 인계·배송완료는 50장까지 한 번에 처리하고 하나라도 안 되면 모두 하지 않음(한 트랜잭션). 송장 뽑기는 한 주문씩(애플리케이션, D297)
--   [규칙] 동시 처리: 166. 인계와 고객 취소가 동시에 오면 주문상품 줄을 잠가 먼저 처리된 쪽을 따름(애플리케이션, DLV-05)
--   [규칙] 받는 곳 복사: 167. FIRST·RESEND는 주문배송지에서, PICKUP은 고객이 적은 회수지에서 복사(애플리케이션, D160)
--   [규칙] 주문상품 상태: 168. 하나라도 인계되면 주문상품은 SHIPPING, 모든 수량이 도착하면 DELIVERED. 주문상품상태이력에 남김(애플리케이션, D163, D196)
--   [규칙] 에스크로 나눠 보내기: 169. 에스크로 결제는 한 주문상품을 두 송장에 나눠 보내지 않음(애플리케이션, 토스 상품 하나 = 배송 하나, Q125)
--   [규칙] 인계 뒤 취소: 170. 택배사에 넘긴 뒤에는 바로 취소할 수 없고 반품으로 처리. 송장을 뽑은 뒤·넘기기 전에는 손님 취소·배송지 변경을 막고 관리자가 송장을 취소한 뒤에만 됨(주문 조건 35, D290)(애플리케이션, DLV-05)
--   [삭제] : 배송·반품 기록은 삭제 거부(RESTRICT). 분리보관만 기한 뒤 삭제

CREATE TABLE delivery (
  delivery_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '배송번호: 송장 1장을 식별하는 일련번호. DB가 자동으로 부여한다',
  order_id BIGINT NOT NULL COMMENT '주문번호: 이 송장으로 보내는(회수는 돌려받는) 주문의 번호',
  carrier_id BIGINT NOT NULL COMMENT '택배사번호: 송장을 낸 택배사의 번호',
  tracking_number VARCHAR(200) NOT NULL COMMENT '송장번호: 택배사가 준 송장번호. 숫자만 저장한다. 입력의 하이픈·빈칸은 지우고, 다른 글자는 거절(DLV-03, D285)',
  delivery_reason_code VARCHAR(30) NOT NULL COMMENT '배송사유코드: FIRST 처음, RESEND 다시 보냄, EXCHANGE 교환품, RETURN_BACK 검수 불합격 반송, PICKUP 반품 회수(DLV-09)',
  origin_delivery_id BIGINT NULL COMMENT '원배송번호: 다시 보냄이면 되돌아오거나 잃어버린 원래 송장의 번호. 처음 보냄이면 비어 있다',
  return_request_id BIGINT NULL COMMENT '반품요청번호: 회수·교환품·반송이면 그 반품요청의 번호. 그 밖에는 비어 있다(D188)',
  recipient_name VARCHAR(500) NULL COMMENT '수령인명: 이 송장을 받는 사람 이름(암호화). 분리보관하거나 끝나고 5년 뒤 파기하면 비우므로 그 전에만 필수(조건 162, D235)',
  recipient_mobile_phone_number VARCHAR(500) NULL COMMENT '수령인휴대전화번호: 이 송장을 받는 사람 휴대전화번호(암호화). 분리보관하거나 끝나고 5년 뒤 파기하면 비우므로 그 전에만 필수(조건 162, D235)',
  recipient_phone_number VARCHAR(500) NULL COMMENT '수령인전화번호: 이 송장을 받는 사람 일반 전화번호(암호화). 없으면 비어 있다',
  postal_code CHAR(5) NULL COMMENT '우편번호: 이 송장을 주소의 우편번호 다섯 자리. 분리보관하거나 끝나고 5년 뒤 파기하면 비우므로 그 전에만 필수(조건 162, D235)',
  base_address VARCHAR(500) NULL COMMENT '기본주소: 이 송장을 도로명 주소(암호화). 분리보관하거나 끝나고 5년 뒤 파기하면 비우므로 그 전에만 필수(조건 162, D235)',
  detail_address VARCHAR(500) NULL COMMENT '나머지주소: 이 송장을 동·호수 등 나머지 주소(암호화). 입력하지 않았으면 비어 있다(주문배송지와 같음)',
  delivery_message VARCHAR(500) NULL COMMENT '배송메시지: 택배 기사에게 남기는 요청(암호화). 주문배송지에서 복사하며 없으면 비어 있다. 분리보관(조건 183)이나 끝나고 5년 뒤 파기(주문 조건 54) 때 비운다(D235)',
  delivery_status_code VARCHAR(30) NOT NULL DEFAULT 'PRINTED' COMMENT '배송상태코드: PRINTED 송장출력, IN_TRANSIT 배송중, DELIVERED 배송완료, RETURNED 되돌아옴(물건이 창고에 도착한 때, D298), LOST 분실(택배사 확인 뒤 확정, D306), CANCELED 송장취소',
  tracking_printed_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '송장출력일시: 송장을 출력한(회수는 접수해 송장번호를 받은) 일시',
  carrier_handover_at DATETIME NULL COMMENT '택배사인계일시: 택배사에 물건을 넘긴 일시. 이때부터 바로 취소할 수 없다(DLV-05)',
  delivery_completed_at DATETIME NULL COMMENT '배송완료일시: 받는 사람에게 전달된(회수는 창고에 도착한) 일시. 관리자가 실제 도착 일시를 적으며 인계일시 이후~지금이어야 한다. 자동 구매확정 일수는 이 칸이 아니라 주문상품이 DELIVERED가 된 이력 일시(처리한 때)부터 센다(DLV-07, 주문 조건 39, D297)',
  delivery_completed_actor_code VARCHAR(30) NULL COMMENT '배송완료주체코드: 배송완료를 정한 쪽. SYSTEM 택배 조회로 자동, ADMIN 관리자가 고침(DLV-07). 택배 조회 서비스를 고르기 전에는 ADMIN만(D291)',
  receive_place VARCHAR(100) NULL COMMENT '수령장소: 부재로 고객과 합의해 맡긴 곳(경비실 등). 맡기면 배송완료로 본다(DLV-19, 택배 약관 15조 2항)',
  delivery_canceled_at DATETIME NULL COMMENT '배송취소일시: 잘못 뽑은 송장을 취소한 일시(DLV-03)',
  delivery_cancel_reason_content TEXT NULL COMMENT '배송취소사유내용: 송장을 취소한 까닭(예: 주소 잘못 입력). 송장취소면 필수(DLV-07 ''왜'', D299)',
  worker_id BIGINT NULL COMMENT '작업자번호: 송장을 만들거나 마지막으로 상태를 고친 관리자의 번호. 시스템이 했으면 비어 있다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (delivery_id),
  UNIQUE KEY uk_delivery_tracking (carrier_id, tracking_number),
  KEY idx_delivery_order (order_id, tracking_printed_at),
  KEY idx_delivery_status (delivery_status_code, tracking_printed_at),
  KEY idx_delivery_origin (origin_delivery_id),
  KEY idx_delivery_return (return_request_id),
  CONSTRAINT fk_delivery_order_id FOREIGN KEY (order_id) REFERENCES orders (order_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_delivery_carrier_id FOREIGN KEY (carrier_id) REFERENCES carrier (carrier_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_delivery_origin_delivery_id FOREIGN KEY (origin_delivery_id) REFERENCES delivery (delivery_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_delivery_return_request_id FOREIGN KEY (return_request_id) REFERENCES return_request (return_request_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_delivery_worker_id FOREIGN KEY (worker_id) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_delivery_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_delivery_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_delivery_origin CHECK ((delivery_reason_code <> 'RESEND' OR origin_delivery_id IS NOT NULL) AND (delivery_reason_code <> 'FIRST' OR origin_delivery_id IS NULL)) /* 조건 158 */,
  CONSTRAINT ck_delivery_return_request CHECK ((delivery_reason_code NOT IN ('EXCHANGE','RETURN_BACK','PICKUP') OR return_request_id IS NOT NULL) AND (delivery_reason_code NOT IN ('FIRST','RESEND') OR return_request_id IS NULL)) /* 조건 159 */,
  CONSTRAINT ck_delivery_status_dates CHECK ((delivery_status_code NOT IN ('IN_TRANSIT','DELIVERED','RETURNED','LOST') OR carrier_handover_at IS NOT NULL) AND (delivery_status_code <> 'DELIVERED' OR (delivery_completed_at IS NOT NULL AND delivery_completed_actor_code IS NOT NULL)) AND (delivery_status_code <> 'CANCELED' OR (delivery_canceled_at IS NOT NULL AND carrier_handover_at IS NULL)) AND (delivery_status_code = 'CANCELED') = (delivery_cancel_reason_content IS NOT NULL) AND (delivery_cancel_reason_content IS NULL OR delivery_cancel_reason_content REGEXP '[^[:space:]]')) /* 조건 160 */,
  CONSTRAINT ck_delivery_date_order CHECK ((carrier_handover_at IS NULL OR carrier_handover_at >= tracking_printed_at) AND (delivery_completed_at IS NULL OR delivery_completed_at >= COALESCE(carrier_handover_at, tracking_printed_at))) /* 조건 161 */,
  CONSTRAINT ck_delivery_postal_text CHECK ((postal_code IS NULL OR postal_code REGEXP '^[0-9]{5}$') AND (tracking_number IS NULL OR tracking_number REGEXP '[^[:space:]]') AND (recipient_name IS NULL OR recipient_name REGEXP '[^[:space:]]') AND (recipient_mobile_phone_number IS NULL OR recipient_mobile_phone_number REGEXP '[^[:space:]]') AND (recipient_phone_number IS NULL OR recipient_phone_number REGEXP '[^[:space:]]') AND (base_address IS NULL OR base_address REGEXP '[^[:space:]]') AND (detail_address IS NULL OR detail_address REGEXP '[^[:space:]]') AND (delivery_message IS NULL OR delivery_message REGEXP '[^[:space:]]') AND (receive_place IS NULL OR receive_place REGEXP '[^[:space:]]')) /* 조건 163 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='배송: 송장 1장(처음·다시 보냄·교환품·반송·회수)과 받는 곳·상태를 저장한다';
