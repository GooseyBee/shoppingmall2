-- V24: 상품 문의(PRD-11, D19)와 상담(CSQ-01·02, D112, 1:1 문의). 리뷰·문의 영역은 설계 보류 → 구현창이 정함(◆, 2026-12-20 사용자 "Y"·"ㅇ").
-- 대조표 docs/구현/설계_구현_대조_5-24_문의.md

CREATE TABLE product_inquiry (
  product_inquiry_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '상품문의번호: 상품 문의를 식별하는 일련번호',
  product_id BIGINT NOT NULL COMMENT '상품번호: 문의한 상품(색상은 단품이라 문의는 상품에 모임, D3)',
  member_id BIGINT NOT NULL COMMENT '회원번호: 문의한 회원. 비회원은 쓸 수 없다(◆)',
  inquiry_content VARCHAR(1000) NOT NULL COMMENT '문의내용: 5~1000자(◆)',
  is_inquiry_secret BOOLEAN NOT NULL DEFAULT FALSE COMMENT '비밀문의여부: 켜면 쓴 회원과 관리자만 내용과 답변을 본다(◆)',
  inquiry_written_at DATETIME NOT NULL COMMENT '문의작성일시',
  inquiry_answer_content VARCHAR(2000) NULL COMMENT '문의답변내용: 관리자 답변. 답하기 전에는 비어 있다',
  inquiry_answered_at DATETIME NULL COMMENT '문의답변일시: 답변을 마지막으로 쓴 일시',
  answer_admin_id BIGINT NULL COMMENT '답변관리자번호: 답변을 마지막으로 쓴 관리자',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (product_inquiry_id),
  KEY idx_product_inquiry_product (product_id, inquiry_written_at),
  KEY idx_product_inquiry_member (member_id),
  KEY idx_product_inquiry_waiting (inquiry_answered_at, inquiry_written_at),
  CONSTRAINT fk_product_inquiry_product FOREIGN KEY (product_id) REFERENCES product (product_id),
  CONSTRAINT fk_product_inquiry_member FOREIGN KEY (member_id) REFERENCES member (member_id),
  CONSTRAINT fk_product_inquiry_admin FOREIGN KEY (answer_admin_id) REFERENCES admin (admin_id),
  CONSTRAINT ck_product_inquiry_answer CHECK ((inquiry_answer_content IS NULL AND inquiry_answered_at IS NULL AND answer_admin_id IS NULL)
    OR (inquiry_answer_content IS NOT NULL AND inquiry_answered_at IS NOT NULL AND answer_admin_id IS NOT NULL)),
  CONSTRAINT ck_product_inquiry_answered_at CHECK (inquiry_answered_at IS NULL OR inquiry_answered_at >= inquiry_written_at)
) ENGINE=InnoDB COMMENT='상품문의';

CREATE TABLE consultation (
  consultation_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '상담번호: 상담 한 건을 식별하는 일련번호',
  consultation_method_code VARCHAR(20) NOT NULL COMMENT '상담방법코드: PHONE 전화 / CHAT 채팅 / EMAIL 이메일 / BOARD 게시판(손님이 쓴 1:1 문의) (CSQ-01, 값은 ◆)',
  consultation_status_code VARCHAR(20) NOT NULL COMMENT '상담처리상태코드: RECEIVED 접수 / IN_PROGRESS 처리중 / DONE 완료 (CSQ-01, 값은 ◆)',
  member_id BIGINT NULL COMMENT '회원번호: 상담한 회원. 전화로 온 비회원처럼 모르면 비어 있다(◆). 게시판이면 필수',
  order_id BIGINT NULL COMMENT '주문번호: 주문에 관한 상담이면 그 주문(CSQ-02, 없어도 됨). 회원이 있으면 그 회원의 주문만',
  consultation_title VARCHAR(100) NOT NULL COMMENT '상담제목: 2~100자(◆)',
  consultation_content VARCHAR(2000) NOT NULL COMMENT '상담내용: 손님이 물은 것(전화·채팅·이메일은 상담사가 옮겨 적음). 5~2000자(◆)',
  consultation_received_at DATETIME NOT NULL COMMENT '상담접수일시: 손님이 쓰거나 상담사가 받은 일시',
  consultation_answer_content VARCHAR(2000) NULL COMMENT '상담답변내용: 상담사·관리자의 답변. 게시판이면 손님에게 보인다',
  consultation_answered_at DATETIME NULL COMMENT '상담답변일시: 답변을 마지막으로 쓴 일시',
  handler_admin_id BIGINT NULL COMMENT '담당관리자번호: 답변하거나 상태를 마지막으로 바꾼 관리자',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리나 고객 행위로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시. 등록 시에는 등록일시와 같다(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호. 시스템 자동 처리로 수정된 경우 비어 있다(D44)',
  PRIMARY KEY (consultation_id),
  KEY idx_consultation_status (consultation_status_code, consultation_received_at),
  KEY idx_consultation_member (member_id, consultation_received_at),
  KEY idx_consultation_order (order_id),
  CONSTRAINT fk_consultation_member FOREIGN KEY (member_id) REFERENCES member (member_id),
  CONSTRAINT fk_consultation_order FOREIGN KEY (order_id) REFERENCES orders (order_id),
  CONSTRAINT fk_consultation_admin FOREIGN KEY (handler_admin_id) REFERENCES admin (admin_id),
  CONSTRAINT ck_consultation_method CHECK (consultation_method_code IN ('PHONE','CHAT','EMAIL','BOARD')),
  CONSTRAINT ck_consultation_status CHECK (consultation_status_code IN ('RECEIVED','IN_PROGRESS','DONE')),
  CONSTRAINT ck_consultation_board_member CHECK (consultation_method_code <> 'BOARD' OR member_id IS NOT NULL),
  CONSTRAINT ck_consultation_answer CHECK ((consultation_answer_content IS NULL) = (consultation_answered_at IS NULL)),
  CONSTRAINT ck_consultation_done CHECK (consultation_status_code <> 'DONE' OR consultation_answer_content IS NOT NULL)
) ENGINE=InnoDB COMMENT='상담: 손님의 1:1 문의(게시판)와 상담사가 받은 전화·채팅·이메일 상담';

INSERT INTO code_group (code_group_code, code_group_name, is_used, created_at, updated_at) VALUES
('CONSULTATION_METHOD', '상담방법', 1, '2026-12-20 00:00:00', '2026-12-20 00:00:00'),
('CONSULTATION_STATUS', '상담처리상태', 1, '2026-12-20 00:00:00', '2026-12-20 00:00:00');

INSERT INTO code (code_group_code, code, code_name, sort_sequence, is_used, created_at, updated_at) VALUES
('CONSULTATION_METHOD', 'PHONE', '전화', 1, 1, '2026-12-20 00:00:00', '2026-12-20 00:00:00'),
('CONSULTATION_METHOD', 'CHAT', '채팅', 2, 1, '2026-12-20 00:00:00', '2026-12-20 00:00:00'),
('CONSULTATION_METHOD', 'EMAIL', '이메일', 3, 1, '2026-12-20 00:00:00', '2026-12-20 00:00:00'),
('CONSULTATION_METHOD', 'BOARD', '게시판(1:1 문의)', 4, 1, '2026-12-20 00:00:00', '2026-12-20 00:00:00'),
('CONSULTATION_STATUS', 'RECEIVED', '접수', 1, 1, '2026-12-20 00:00:00', '2026-12-20 00:00:00'),
('CONSULTATION_STATUS', 'IN_PROGRESS', '처리중', 2, 1, '2026-12-20 00:00:00', '2026-12-20 00:00:00'),
('CONSULTATION_STATUS', 'DONE', '완료', 3, 1, '2026-12-20 00:00:00', '2026-12-20 00:00:00');
