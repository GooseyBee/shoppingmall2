-- 내용확인 fba47e385beba1a5
-- return_request 반품요청 (핵심 · 대상)
--   고객이 받은 뒤 반품이나 교환을 신청한 1건(D194). 화면에는 '반품 신청'으로 보인다(D202).
--   회수 → 도착 → 검수 → 환불이나 교환품 발송으로 이어진다. 철회·거절해도 남는다(RFD-05·06·13)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, orders
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 재고: 244. 회수한 물건이 창고에 도착하면(return_arrived_at) 반품상품마다 창고 개수와 묶인 개수를 함께 늘림(재고변동 RTN, 애플리케이션, D253)
--   [규칙] 신청 기한: 187. 변심(CHANGE_OF_MIND·SIZE_COLOR)은 배송완료일부터 반품정책의 일수 안, 광고와 다름(불량 포함)은 받은 날부터 3개월·안 날부터 30일 안. 변심은 구매확정 전만, 광고와 다름은 구매확정 뒤에도 받음(D315)(애플리케이션, 법 17조, RFD-02)
--   [규칙] 철회: 188. 철회는 REQUESTED일 때만(애플리케이션, RFD-04)
--   [규칙] return_request_status_code: 189. 상태 순서: REQUESTED → PICKING_UP → ARRIVED → INSPECTED → COMPLETED, REQUESTED → REVOKED·REJECTED(애플리케이션)
--   [규칙] 에스크로: 190. 에스크로 결제는 구매확정 전에는 주문 전체만 반품(애플리케이션, RFD-17)
--   [규칙] 자동 구매확정: 191. 반품이 진행 중(REQUESTED~INSPECTED)인 주문상품은 자동·손님 직접 모두 구매확정하지 않음(애플리케이션, 주문 Q37, Q125, D285)
--   [규칙] 회수지: 205. 회수지 4칸(이름·휴대전화·우편번호·기본주소)은 분리보관 전에는 필수. 처음에는 주문배송지를 보여 주고 고객이 고칠 수 있음. 회수 송장을 만들 때 배송 수령인 칸에 복사(D203). 분리보관하거나 끝나고 5년 뒤 파기할 때 비움(회수 송장의 주소는 배송분리보관에 남음)(애플리케이션, Q128, D235)
--   [규칙] return_reason_content: 228. 사람이 쓴 글은 개인정보를 파기할 때(분리보관 조건 41·183 또는 끝나고 5년 뒤 주문 조건 54) (개인정보 파기)로 바꿈. 결제 조건 131과 같음(애플리케이션, D236)
--   [규칙] 환불 기한: 192. 환불기한 = 반품도착일시 + 3영업일(휴일 표로 셈, 결제 조건 150과 함께)
--   [삭제] : 배송·반품 기록은 삭제 거부(RESTRICT). 분리보관만 기한 뒤 삭제

CREATE TABLE return_request (
  return_request_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '반품요청번호: 반품·교환 요청을 식별하는 일련번호. DB가 자동으로 부여한다',
  order_id BIGINT NOT NULL COMMENT '주문번호: 반품·교환하는 주문의 번호',
  return_request_type_code VARCHAR(30) NOT NULL COMMENT '반품요청유형코드: RETURN 반품, EXCHANGE 교환(같은 상품의 색상·사이즈만, D176)',
  return_reason_code VARCHAR(30) NOT NULL COMMENT '반품사유코드: CHANGE_OF_MIND 단순변심, SIZE_COLOR 사이즈·색상 바꿈, DEFECT 불량, WRONG_ITEM 오배송, DAMAGED 파손, NOT_AS_DESCRIBED 광고와 다름, ETC 기타',
  return_reason_content TEXT NULL COMMENT '반품사유내용: 고객이 적은 자세한 사유. 적지 않으면 비어 있다',
  responsibility_code VARCHAR(30) NOT NULL COMMENT '책임코드: SELLER 우리, CUSTOMER 고객. 신청할 때 사유로 정하고 검수 뒤 관리자가 확정한다. 반품 배송비를 누가 내는지 정한다(법 18조 9항)',
  request_actor_code VARCHAR(30) NOT NULL COMMENT '요청주체코드: 신청한 쪽. CUSTOMER 고객, ADMIN 관리자(전화로 받은 신청 등)',
  return_requested_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '반품요청일시: 신청한 일시. 변심은 받은 날부터 7일 안만 받는다(RFD-02)',
  return_request_status_code VARCHAR(30) NOT NULL DEFAULT 'REQUESTED' COMMENT '반품요청상태코드: REQUESTED 요청, PICKING_UP 회수중, ARRIVED 도착, INSPECTED 검수완료, COMPLETED 완료, REVOKED 철회, REJECTED 거절',
  return_arrived_at DATETIME NULL COMMENT '반품도착일시: 돌려받은 물건이 창고에 들어온 일시. 환불 기한 3영업일의 시작(법 18조 2항, D199)',
  return_request_revoked_at DATETIME NULL COMMENT '반품요청철회일시: 고객이 회수 전에 신청을 철회한 일시(RFD-04)',
  return_completed_at DATETIME NULL COMMENT '반품완료일시: 환불이나 교환품 발송까지 끝난 일시',
  return_delivery_fee_amount INT NOT NULL DEFAULT 0 COMMENT '반품배송비금액: 고객 책임이면 반품정책의 반품 배송비, 우리 책임이면 0(원). 실제로 빼는 일은 환불이 한다(D185)',
  exchange_round_trip_delivery_fee_amount INT NOT NULL DEFAULT 0 COMMENT '교환왕복배송비금액: 고객 책임 교환이면 반품정책의 교환 왕복 배송비, 아니면 0(원). 받는 방법은 PAY-16에서 정한다',
  pickup_recipient_name VARCHAR(500) NULL COMMENT '회수수령인명: 회수 때 물건을 내주는 사람 이름(암호화). 분리보관하거나 끝나고 5년 뒤 파기하면 비우므로 그 전에만 필수(조건 205, D235)',
  pickup_recipient_mobile_phone_number VARCHAR(500) NULL COMMENT '회수수령인휴대전화번호: 회수 때 물건을 내주는 사람 휴대전화번호(암호화). 분리보관하거나 끝나고 5년 뒤 파기하면 비우므로 그 전에만 필수(조건 205, D235)',
  pickup_recipient_phone_number VARCHAR(500) NULL COMMENT '회수수령인전화번호: 회수 때 물건을 내주는 사람 일반 전화번호(암호화). 없으면 비어 있다',
  pickup_postal_code CHAR(5) NULL COMMENT '회수우편번호: 회수할 곳의 우편번호 다섯 자리. 분리보관하거나 끝나고 5년 뒤 파기하면 비우므로 그 전에만 필수(조건 205, D235)',
  pickup_base_address VARCHAR(500) NULL COMMENT '회수기본주소: 회수할 곳의 도로명 주소(암호화). 분리보관하거나 끝나고 5년 뒤 파기하면 비우므로 그 전에만 필수(조건 205, D235)',
  pickup_detail_address VARCHAR(500) NULL COMMENT '회수나머지주소: 회수할 곳의 동·호수 등 나머지 주소(암호화). 입력하지 않았으면 비어 있다(주문배송지와 같음)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (return_request_id),
  KEY idx_return_request_order (order_id, return_requested_at),
  KEY idx_return_request_status (return_request_status_code, return_requested_at),
  CONSTRAINT fk_return_request_order_id FOREIGN KEY (order_id) REFERENCES orders (order_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_return_request_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_return_request_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_return_request_status_dates CHECK ((return_request_status_code NOT IN ('ARRIVED','INSPECTED','COMPLETED') OR return_arrived_at IS NOT NULL) AND (return_request_status_code <> 'REVOKED' OR return_request_revoked_at IS NOT NULL) AND (return_request_status_code <> 'COMPLETED' OR return_completed_at IS NOT NULL)) /* 조건 185 */,
  CONSTRAINT ck_return_request_fees CHECK (return_delivery_fee_amount >= 0 AND exchange_round_trip_delivery_fee_amount >= 0 AND (responsibility_code <> 'SELLER' OR (return_delivery_fee_amount = 0 AND exchange_round_trip_delivery_fee_amount = 0)) AND (return_request_type_code <> 'RETURN' OR exchange_round_trip_delivery_fee_amount = 0)) /* 조건 186 */,
  CONSTRAINT ck_return_request_responsibility CHECK (responsibility_code IN ('SELLER','CUSTOMER')) /* 조건 204 */,
  CONSTRAINT ck_return_request_pickup_postal_code CHECK ((pickup_postal_code IS NULL OR pickup_postal_code REGEXP '^[0-9]{5}$')) /* 조건 163 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='반품요청: 반품·교환 신청과 진행 상태를 저장한다';
