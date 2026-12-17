-- 내용확인 b4370c3ee1611fa8
-- carrier 택배사 (핵심 · 업무주체)
--   우리가 쓰는 택배 회사.
--   쓰지 않으면 사용여부만 끄고 지우지 않는다(DLV-13)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [삭제] carrier: 171. 송장이 있는 택배사는 삭제 거부(RESTRICT)

CREATE TABLE carrier (
  carrier_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '택배사번호: 택배사를 식별하는 일련번호. DB가 자동으로 부여한다',
  carrier_name VARCHAR(100) NOT NULL COMMENT '택배사명: 화면에 보이는 택배사 이름',
  provider_carrier_code VARCHAR(200) NOT NULL COMMENT '대행사택배사코드: 토스 기관 코드의 택배사 코드. 에스크로 배송 등록의 carrierCode로 보낸다(D190)',
  delivery_lookup_url VARCHAR(500) NULL COMMENT '배송조회주소: 고객이 배송을 조회하는 주소. 송장번호 자리는 {tracking_number}로 적는다(DLV-06)',
  is_used BOOLEAN NOT NULL DEFAULT true COMMENT '사용여부: false이면 새 송장에 고를 수 없다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (carrier_id),
  UNIQUE KEY uk_carrier_provider_code (provider_carrier_code),
  CONSTRAINT fk_carrier_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_carrier_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_carrier_text CHECK ((carrier_name IS NULL OR carrier_name REGEXP '[^[:space:]]') AND (delivery_lookup_url IS NULL OR delivery_lookup_url REGEXP '[^[:space:]]')) /* 조건 172 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='택배사: 쓰는 택배 회사와 토스 택배사 코드를 저장한다';
