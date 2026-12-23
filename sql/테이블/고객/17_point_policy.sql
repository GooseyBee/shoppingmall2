-- 내용확인 e1c4de0a43a665ec
-- point_policy 적립금정책 (핵심 · 업무규칙)
--   적립금에 적용하는 기준 값: 기본 적립률, 최소 사용 금액, 최대 사용 비율, 소멸 개월 수.
--   바꿀 때 고치지 않고 적용 시작 일시를 정해 새 줄을 추가하므로 예전 값이 남고 예약도 된다.
--   다른 테이블과 선으로 잇지 않고 일시로 찾는다(주문정책과 같은 방식, D321, D328)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [규칙] 수정: 297. 적용을 시작한 행은 수정하지 않고 새 행을 추가. 쇼핑몰을 열기 전에 첫 정책을 등록(애플리케이션)
--   [규칙] 적립 예정 계산: 298. 주문상품의 상품적립예정금액 = 주문상품결제금액(이미 적립금사용금액을 뺀 금액, 조건 23) × 기본적립률, 회원적립예정금액 = 같은 기준 × 등급 추가적립률. 각각 원 미만 버림. 주문일시의 정책·등급을 씀(애플리케이션, D328, D329)
--   [규칙] 사용 한도: 299. 한 주문에 쓰는 적립금은 min_use_point_amount 이상(0원이면 쓰지 않음은 허용)이고 상품 금액 × max_use_point_rate 이하(애플리케이션, D105, D321)
--   [삭제] point_policy: 적용한 정책은 삭제하지 않음

CREATE TABLE point_policy (
  point_policy_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '적립금정책번호: 적립금 정책을 식별하는 일련번호',
  policy_start_at DATETIME NOT NULL COMMENT '정책시작일시: 이 기준을 적용하기 시작한 일시. 주문일시 이전의 가장 늦은 행이 그 주문의 정책이다',
  base_point_rate DECIMAL(4,1) NOT NULL COMMENT '기본적립률: 모든 상품에 같은 기본 적립률(%, 예: 1.0). 등급 추가적립률과 따로 셈(D328)',
  min_use_point_amount INT NOT NULL DEFAULT 0 COMMENT '최소사용적립금액: 한 번에 쓸 수 있는 가장 적은 적립금(원)(처음 값 0, D321)',
  max_use_point_rate SMALLINT NOT NULL DEFAULT 100 COMMENT '최대사용비율: 상품 금액 중 적립금으로 낼 수 있는 가장 큰 비율(%)(처음 값 100, D105, D321)',
  point_expire_month_count INT NOT NULL DEFAULT 36 COMMENT '적립금소멸개월수: 마지막 적립 뒤 이 개월 수 동안 새 적립이 없으면 소멸(처음 값 36, D320)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (point_policy_id),
  UNIQUE KEY uk_point_policy_start (policy_start_at),
  CONSTRAINT fk_point_policy_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_point_policy_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT ck_point_policy_start CHECK (policy_start_at > created_at) /* 조건 295 */,
  CONSTRAINT ck_point_policy_values CHECK (base_point_rate BETWEEN 0 AND 100 AND max_use_point_rate BETWEEN 0 AND 100 AND min_use_point_amount >= 0 AND point_expire_month_count >= 1) /* 조건 296 */
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='적립금정책: 기본 적립률·사용 한도·소멸 기간처럼 적립금에 적용하는 기준 값을 저장한다';
