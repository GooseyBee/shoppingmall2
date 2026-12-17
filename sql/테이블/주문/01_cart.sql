-- 내용확인 e0ae85fa26ddb21d
-- cart 장바구니 (핵심 · 대상)
--   고객이 사려고 상품을 담아 두는 바구니.
--   회원은 1명에 1개, 비회원은 브라우저마다 1개이며 로그인하면 회원 것과 합친다.
--   생김: 처음 담을 때.
--   지움: 탈퇴하거나, 비회원은 정책 일수(처음 30일) 동안 담거나 바꾸지 않으면(D85, D103)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, member
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 로그인: 9. 로그인하면 비회원 장바구니를 회원 것과 합치고 비회원 것은 삭제. 한 트랜잭션으로 처리하며, 합친 수량이 재고나 최대 구매 수량을 넘으면 수량은 두고 주문할 때 막음(애플리케이션, D118)
--   [삭제] cart: 11. 회원이 탈퇴하거나 비회원 장바구니가 만료되면 담은 상품과 함께 삭제

CREATE TABLE cart (
  cart_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '장바구니번호: 장바구니를 식별하는 일련번호. DB가 자동으로 부여한다(D104)',
  member_id BIGINT NULL COMMENT '회원번호: 장바구니 주인인 회원의 번호. 비회원 장바구니이면 비어 있다',
  guest_token_hash VARCHAR(255) NULL COMMENT '비회원식별해시: 비회원 브라우저 쿠키 값을 해시한 값. 회원 장바구니이면 비어 있다',
  expires_at DATETIME NULL COMMENT '만료일시: 비회원 장바구니를 삭제할 일시. 마지막으로 담거나 변경한 뒤 주문정책의 보관 일수를 더한다. 회원 장바구니이면 비어 있다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (cart_id),
  UNIQUE KEY uk_cart_member (member_id),
  UNIQUE KEY uk_cart_guest (guest_token_hash),
  KEY idx_cart_expiry (expires_at),
  CONSTRAINT fk_cart_member_id FOREIGN KEY (member_id) REFERENCES member (member_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_cart_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_cart_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_cart_owner CHECK ((member_id IS NULL) <> (guest_token_hash IS NULL)) /* 조건 1 */,
  CONSTRAINT ck_cart_guest_expires CHECK ((member_id IS NULL) = (expires_at IS NOT NULL)) /* 조건 3 */,
  CONSTRAINT ck_cart_token_text CHECK ((guest_token_hash IS NULL OR guest_token_hash REGEXP '[^[:space:]]')) /* 조건 44 */,
  CONSTRAINT ck_cart_expires CHECK (expires_at IS NULL OR expires_at > created_at) /* 조건 45 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='장바구니: 장바구니의 주인(회원 또는 비회원 브라우저)을 저장한다';
