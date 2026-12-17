-- 내용확인 e772862b0df72f1f
-- delivery_archive 배송분리보관 (파생 · 상세)
--   탈퇴하거나 동의를 철회한 사람의 송장 수령인 정보를 따로 보존하는 곳.
--   주문을 분리보관할 때 함께 옮기고 배송에서는 비운다. 보존기한이 지나면 삭제한다(DLV-15, D97, D102)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, delivery
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 옮기기: 183. 옮길 때 같은 트랜잭션에서 배송의 수령인 칸·배송메시지·수령장소(D285)와 반품요청의 회수지 칸을 비움(배송메시지는 옮기지 않음, D235). 사람이 쓴 글(조건 228)과 반품 사진(조건 229)도 같은 때 처리(D236). 보존기한일자는 같은 주문의 주문분리보관과 같고, 지나면 삭제(애플리케이션, DLV-15)

CREATE TABLE delivery_archive (
  delivery_id BIGINT NOT NULL COMMENT '배송번호: 정보를 분리한 송장의 번호(1:1)',
  archive_reason_code VARCHAR(30) NOT NULL COMMENT '보관사유코드: WITHDRAWN 탈퇴, CONSENT_REVOKED 동의철회 중 하나',
  archived_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '보관일시: 이곳으로 옮긴 일시',
  retention_until_date DATE NOT NULL COMMENT '보존기한일자: 파기할 날짜. 같은 주문의 주문분리보관과 같다',
  recipient_name VARCHAR(500) NOT NULL COMMENT '수령인명: 옮긴 송장의 받는 사람 이름(암호화해 옮김)',
  recipient_mobile_phone_number VARCHAR(500) NOT NULL COMMENT '수령인휴대전화번호: 옮긴 송장의 받는 사람 휴대전화번호(암호화해 옮김)',
  recipient_phone_number VARCHAR(500) NULL COMMENT '수령인전화번호: 옮긴 송장의 받는 사람 일반 전화번호(암호화해 옮김). 없으면 비어 있다',
  postal_code CHAR(5) NOT NULL COMMENT '우편번호: 옮긴 송장의 주소의 우편번호 다섯 자리',
  base_address VARCHAR(500) NOT NULL COMMENT '기본주소: 옮긴 송장의 도로명 주소(암호화해 옮김)',
  detail_address VARCHAR(500) NULL COMMENT '나머지주소: 옮긴 송장의 동·호수 등 나머지 주소(암호화해 옮김). 입력하지 않았으면 비어 있다(주문배송지와 같음)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (delivery_id),
  KEY idx_delivery_archive_retention (retention_until_date),
  CONSTRAINT fk_delivery_archive_delivery_id FOREIGN KEY (delivery_id) REFERENCES delivery (delivery_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_delivery_archive_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_delivery_archive_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_delivery_archive_postal_code CHECK ((postal_code IS NULL OR postal_code REGEXP '^[0-9]{5}$')) /* 조건 163 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='배송분리보관: 탈퇴한 사람의 송장 수령인 정보를 따로 저장한다';
