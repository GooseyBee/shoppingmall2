-- V58: FAQ 임베딩(뜻이 비슷한 질문 찾기, ◆ 2026-12-24 사용자 "유사성검사 할수있는 기능 vector search, embedding"). 대조표 docs/구현/설계_구현_대조_FAQ_유사검색.md
-- 임베딩 = 글을 숫자 384개(벡터)로 바꾼 것. 뜻이 비슷한 글은 벡터 방향이 비슷하다(코사인 유사도). MySQL 8.4에는 벡터 타입이 없어 BLOB(float32 묶음)로 둔다

CREATE TABLE faq_embedding (
  faq_id BIGINT NOT NULL COMMENT 'FAQ번호: 임베딩을 만든 FAQ(FAQ 하나에 임베딩 하나)',
  embedding_model_name VARCHAR(100) NOT NULL COMMENT '임베딩모델이름: 벡터를 만든 모델(예: multilingual-e5-small). 모델이 바뀌면 다시 만든다',
  embedding_dimension SMALLINT NOT NULL COMMENT '임베딩차원수: 벡터 숫자 개수(e5-small은 384)',
  embedding_vector BLOB NOT NULL COMMENT '임베딩벡터: float32 숫자를 차례로 이은 바이트(리틀 엔디언). 길이 = 차원수 × 4',
  embedding_source_hash CHAR(64) NOT NULL COMMENT '임베딩원문해시: 벡터를 만든 질문+답 글의 SHA-256. 글이 바뀌면 해시가 달라져 다시 만든다',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 시스템이 자동으로 만들어 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 시스템이 자동으로 고쳐 비어 있다(D44)',
  PRIMARY KEY (faq_id),
  CONSTRAINT fk_faq_embedding_faq FOREIGN KEY (faq_id) REFERENCES faq (faq_id) ON DELETE CASCADE,
  CONSTRAINT ck_faq_embedding_length CHECK (LENGTH(embedding_vector) = embedding_dimension * 4)
) ENGINE=InnoDB COMMENT='FAQ임베딩';
