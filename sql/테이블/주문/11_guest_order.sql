-- 내용확인 c982d42e9187376a
-- guest_order 비회원주문 (파생 · 상세)
--   비회원 주문의 주문자 정보와 주문조회 비밀번호.
--   비회원 주문 1건에 1줄이며 회원 주문에는 줄이 없다. 회원 주문의 주문자는 회원 표에서 읽는다.
--   주문자 개인정보를 주문에서 떼어 이곳에만 둔다(D227).
--   생김: 비회원이 주문할 때.
--   지움: 분리보관·파기하거나 가입한 회원에 이어붙일 때(D86, D102, D224, D227)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, orders
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 대상: 225. 회원번호가 빈 주문에만 1줄. 개인정보를 지우기 전의 비회원 주문은 꼭 1줄(애플리케이션, D227)
--   [규칙] 주문자 복사: 47. 비회원은 받는 분의 이름·휴대전화를 주문자로 복사. 회원 주문은 복사하지 않고 회원 표를 읽으며, 이름이 없는 회원은 받는 분의 이름을 보여 줌(애플리케이션, D120, D122, D227)
--   [규칙] 비회원 조회: 40. 조회 비밀번호를 5번 연속 틀리면 30분 잠금. 조회·이어붙이기에 성공하면 조회실패횟수를 0으로. 잠긴 동안은 맞는 비밀번호도 거부(애플리케이션, D230)
--   [규칙] 비회원 주문 이어붙이기: 222. 가입한 손님이 '내 주문 가져오기'에서 고름. 두 길이 있음: ① 후보 목록 - 가입 때 인증한 휴대전화 해시와 주문자휴대전화해시가 같은 비회원 주문(D226) ② 주문번호 입력 - 휴대전화가 달라 후보에 없는 주문(선물로 보내 받는 분 번호가 복사된 주문 등, D229). 어느 길이든 그 주문의 조회 비밀번호를 맞혀야 붙임(틀린 횟수는 조회실패횟수에 더하고 잠금도 같음, 조건 40). 붙일 때 orders의 회원번호·회원연결일시를 채우고 이 줄을 지움. 적립금·쿠폰은 소급하지 않고, 붙인 주문도 최대 구매 수량 누적에 넣음(D60). 붙인 뒤 회원번호·회원연결일시는 바꾸지 않음(애플리케이션, D224, D225, D226, D227, D229)
--   [규칙] 기한 뒤 파기: 54. 동의를 철회하지 않은 비회원 주문도 끝나고 5년 뒤 이 줄을 지움. 같은 때 지우고 비우는 것은 주문의 조건 54(애플리케이션, D228, D235)
--   [규칙] 지우기: 226. 분리보관·파기·이어붙이기 때 줄을 지우고, 같은 트랜잭션에서 orders의 개인정보제거일시(이어붙이기는 회원연결일시)를 기록(애플리케이션, D227)
--   [삭제] order_id: 주문은 삭제하지 않으므로(조건 42) 주문 쪽에서 지워지는 일은 없음(RESTRICT)

CREATE TABLE guest_order (
  order_id BIGINT NOT NULL COMMENT '주문번호: 비회원 주문의 번호(1:1)',
  orderer_name VARCHAR(500) NOT NULL COMMENT '주문자명: 주문한 비회원의 이름(주문 당시 값, 암호화). 주문서에 주문자 칸이 없어 받는 분의 이름을 복사한다(조건 47). 주문할 때 필수',
  orderer_mobile_phone_number VARCHAR(500) NOT NULL COMMENT '주문자휴대전화번호: 주문한 비회원의 휴대전화 번호(암호화). 받는 분의 휴대전화를 복사한다(조건 47). 주문할 때 필수',
  orderer_mobile_phone_hash VARCHAR(255) NOT NULL COMMENT '주문자휴대전화해시: 주문자 휴대전화 번호를 비밀 키로 해시한 값. 관리자가 연락처로 검색할 때 사용한다(D99)',
  orderer_email VARCHAR(500) NOT NULL COMMENT '주문자이메일: 주문 처리 과정을 안내할 이메일(암호화). 주문할 때 필수',
  guest_password_hash VARCHAR(255) NOT NULL COMMENT '조회비밀번호해시: 비회원 주문 조회 비밀번호를 해시한 값. 비밀번호 규칙은 회원 비밀번호와 같음(10~16자, 2가지 이상의 글자 종류)(D86, D265)',
  guest_lookup_failure_count INT NOT NULL DEFAULT 0 COMMENT '조회실패횟수: 비회원 조회 비밀번호를 연속으로 틀린 횟수. 조회에 성공하면 0으로 되돌린다',
  guest_lookup_locked_until_at DATETIME NULL COMMENT '조회잠금종료일시: 비회원 주문 조회 잠금이 풀리는 일시. 5번 연속 틀린 때 + 30분(조건 40, D230). 잠기지 않았으면 비어 있다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (order_id),
  KEY idx_guest_order_mobile (orderer_mobile_phone_hash),
  CONSTRAINT fk_guest_order_order_id FOREIGN KEY (order_id) REFERENCES orders (order_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_guest_order_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_guest_order_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_guest_order_failure_count CHECK (guest_lookup_failure_count >= 0) /* 조건 223 */,
  CONSTRAINT ck_guest_order_text CHECK ((orderer_name IS NULL OR orderer_name REGEXP '[^[:space:]]') AND (orderer_mobile_phone_number IS NULL OR orderer_mobile_phone_number REGEXP '[^[:space:]]') AND (orderer_mobile_phone_hash IS NULL OR orderer_mobile_phone_hash REGEXP '[^[:space:]]') AND (orderer_email IS NULL OR orderer_email REGEXP '[^[:space:]]') AND (guest_password_hash IS NULL OR guest_password_hash REGEXP '[^[:space:]]')) /* 조건 224 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='비회원주문: 비회원 주문의 주문자 정보와 주문조회 비밀번호를 저장한다';
