-- 내용확인 41b84f8008e006c7
-- return_policy 반품정책 (핵심 · 업무규칙)
--   반품·교환에 쓰는 기준 값. 바꿀 때 새 줄을 더한다(D192).
--   반품 배송비 금액은 교환·반품 안내에 미리 적는다(RFD-18)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [삭제] return_policy: 적용한 정책은 삭제하지 않음

CREATE TABLE return_policy (
  return_policy_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '반품정책번호: 반품 정책을 식별하는 일련번호. DB가 자동으로 부여한다',
  policy_start_at DATETIME NOT NULL COMMENT '정책시작일시: 이 기준을 적용하기 시작한 일시. 신청일시 이전의 가장 늦은 행이 그 신청의 정책이다',
  change_of_mind_return_day_count INT NOT NULL COMMENT '변심반품일수: 변심 반품을 받는 기간. 받은 날부터 셈(처음 값 7, 법 17조 1항)',
  return_delivery_fee_amount INT NOT NULL COMMENT '반품배송비금액: 고객 책임 반품의 편도 배송비(원)',
  exchange_round_trip_delivery_fee_amount INT NOT NULL COMMENT '교환왕복배송비금액: 고객 책임 교환의 왕복 배송비(원)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (return_policy_id),
  UNIQUE KEY uk_return_policy_start (policy_start_at),
  CONSTRAINT fk_return_policy_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_return_policy_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='반품정책: 변심 반품 일수와 반품·교환 배송비를 저장한다';
