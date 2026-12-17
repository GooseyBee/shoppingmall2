-- 내용확인 cc5b3e329d49c0df
-- extra_delivery_fee_area 추가배송비지역 (핵심 · 업무규칙)
--   산간·도서 지역의 우편번호 범위와 추가금액.
--   무료 배송이어도 받는다(DLV-12, D161)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 겹침: 199. 같은 때에 우편번호 범위가 겹치지 않음(애플리케이션)

CREATE TABLE extra_delivery_fee_area (
  extra_delivery_fee_area_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '추가배송비지역번호: 추가 배송비 지역을 식별하는 일련번호. DB가 자동으로 부여한다',
  area_name VARCHAR(100) NOT NULL COMMENT '지역명: 관리용 이름(예: 제주, 울릉도)',
  start_postal_code CHAR(5) NOT NULL COMMENT '시작우편번호: 범위의 첫 우편번호',
  end_postal_code CHAR(5) NOT NULL COMMENT '종료우편번호: 범위의 끝 우편번호(포함)',
  extra_delivery_fee_amount INT NOT NULL COMMENT '추가배송비금액: 이 범위로 보낼 때 더 받는 금액(원)',
  area_start_at DATETIME NOT NULL COMMENT '지역시작일시: 이 금액을 적용하기 시작한 일시',
  area_end_at DATETIME NULL COMMENT '지역종료일시: 적용을 끝낸 일시. 비어 있으면 지금도 적용',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (extra_delivery_fee_area_id),
  KEY idx_extra_area_postal (start_postal_code, end_postal_code),
  CONSTRAINT fk_extra_delivery_fee_area_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_extra_delivery_fee_area_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_extra_delivery_fee_area_range CHECK (start_postal_code REGEXP '^[0-9]{5}$' AND end_postal_code REGEXP '^[0-9]{5}$' AND start_postal_code <= end_postal_code AND extra_delivery_fee_amount >= 1 AND (area_end_at IS NULL OR area_end_at > area_start_at)) /* 조건 199 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='추가배송비지역: 산간·도서 우편번호 범위와 추가금액을 저장한다';
