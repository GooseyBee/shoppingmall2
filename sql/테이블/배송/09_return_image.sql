-- 내용확인 e5376a2849180c9b
-- return_image 반품이미지 (파생 · 상세)
--   불량·오배송·파손을 보여 주는 사진. 여러 장 올릴 수 있다(RFD-03, D177)
--
-- MySQL 8.4 / 먼저 있어야 하는 테이블: admin, return_request
--
-- CHECK·중복 금지가 아닌 규칙(앱·업무 규칙, 삭제 방식):
--   [삭제] return_image: 229. 개인정보를 파기할 때(분리보관 조건 41·183 또는 끝나고 5년 뒤 주문 조건 54) 사진 파일과 이 줄을 지움(애플리케이션, D236)

CREATE TABLE return_image (
  return_image_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '반품이미지번호: 반품 사진을 식별하는 일련번호. DB가 자동으로 부여한다',
  return_request_id BIGINT NOT NULL COMMENT '반품요청번호: 사진이 붙은 반품요청의 번호',
  return_image_url VARCHAR(500) NOT NULL COMMENT '반품이미지URL: 사진 파일의 주소',
  return_image_sequence SMALLINT NOT NULL COMMENT '반품이미지순번: 보여 주는 순서(1부터)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44, D280)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44, D280)',
  PRIMARY KEY (return_image_id),
  UNIQUE KEY uk_return_image_sequence (return_request_id, return_image_sequence),
  CONSTRAINT fk_return_image_return_request_id FOREIGN KEY (return_request_id) REFERENCES return_request (return_request_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_return_image_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CONSTRAINT fk_return_image_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_as_cs COMMENT='반품이미지: 불량·오배송 사진을 저장한다';
