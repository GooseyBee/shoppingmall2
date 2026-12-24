-- V61: FAQ 같은 뜻 다른 말(◆ 2026-12-24 사용자 "ㅇ" — 유사 검색 정확도 올리기 1번). 대조표 docs/구현/설계_구현_대조_FAQ_유사검색.md
-- 손님은 "주소 수정"처럼 FAQ 질문과 다른 말로 묻는다 → 관리자가 다른 말을 몇 개 더 적어 두면 그것도 임베딩해서 함께 비교한다
-- faq_embedding은 FAQ 하나에 벡터 여러 개(질문 1 + 다른 말 N)로 바뀐다: 글마다 한 줄, (FAQ번호, 원문해시)로 구별

CREATE TABLE IF NOT EXISTS faq_similar_question (
  faq_similar_question_id BIGINT NOT NULL AUTO_INCREMENT COMMENT 'FAQ비슷한질문번호: 같은 뜻 다른 말 하나를 식별하는 일련번호',
  faq_id BIGINT NOT NULL COMMENT 'FAQ번호: 이 말이 가리키는 FAQ',
  similar_question_text VARCHAR(100) NOT NULL COMMENT '비슷한질문글: 손님이 쓸 법한 다른 말. 2~100자(◆), FAQ 하나에 10개까지(◆)',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '등록일시: 행을 최초로 등록한 일시(D44)',
  created_by BIGINT NULL COMMENT '등록사용자번호: 행을 등록한 관리자의 번호. 시스템 자동 처리로 생성된 경우 비어 있다(D44)',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '수정일시: 행을 마지막으로 수정한 일시(D44)',
  updated_by BIGINT NULL COMMENT '수정사용자번호: 행을 마지막으로 수정한 관리자의 번호(D44)',
  PRIMARY KEY (faq_similar_question_id),
  UNIQUE KEY uk_faq_similar_question (faq_id, similar_question_text),
  CONSTRAINT fk_faq_similar_question_faq FOREIGN KEY (faq_id) REFERENCES faq (faq_id) ON DELETE CASCADE,
  CONSTRAINT fk_faq_similar_question_created_by FOREIGN KEY (created_by) REFERENCES admin (admin_id),
  CONSTRAINT fk_faq_similar_question_updated_by FOREIGN KEY (updated_by) REFERENCES admin (admin_id)
) ENGINE=InnoDB COMMENT='FAQ비슷한질문';

-- 임베딩: FAQ 하나에 여러 줄. 예전 줄(질문+답 해시)은 지우고 서버가 켜질 때 다시 만든다
DELETE FROM faq_embedding;
-- MySQL은 한 ALTER 안에서 같은 이름의 FK를 지우고 다시 만들지 못해 둘로 나눔
ALTER TABLE faq_embedding
  DROP FOREIGN KEY fk_faq_embedding_faq,
  DROP PRIMARY KEY,
  ADD COLUMN faq_embedding_id BIGINT NOT NULL AUTO_INCREMENT COMMENT 'FAQ임베딩번호: 임베딩 한 줄을 식별하는 일련번호' FIRST,
  ADD PRIMARY KEY (faq_embedding_id),
  ADD COLUMN embedding_source_text VARCHAR(200) NOT NULL COMMENT '임베딩원문: 벡터를 만든 글(FAQ 질문 또는 같은 뜻 다른 말). 무엇과 맞았는지 보이려고 둔다' AFTER embedding_source_hash,
  ADD UNIQUE KEY uk_faq_embedding_source (faq_id, embedding_source_hash),
  MODIFY COLUMN faq_id BIGINT NOT NULL COMMENT 'FAQ번호: 임베딩을 만든 FAQ(FAQ 하나에 질문 1줄 + 같은 뜻 다른 말 N줄)',
  MODIFY COLUMN embedding_source_hash CHAR(64) NOT NULL COMMENT '임베딩원문해시: 벡터를 만든 글의 SHA-256. 글이 바뀌면 해시가 달라져 새 줄을 만들고 안 쓰는 줄은 지운다';
ALTER TABLE faq_embedding
  ADD CONSTRAINT fk_faq_embedding_faq FOREIGN KEY (faq_id) REFERENCES faq (faq_id) ON DELETE CASCADE;
