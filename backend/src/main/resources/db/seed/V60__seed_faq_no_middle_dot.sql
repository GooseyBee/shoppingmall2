-- V60: FAQ 예시 글의 가운뎃점(·)을 쉼표로(쇼핑몰 글꼴에서 가운뎃점이 안 보임, 2026-12-24 브라우저 확인)
UPDATE faq SET faq_answer = REPLACE(faq_answer, '·', ', '), faq_question = REPLACE(faq_question, '·', ', ') WHERE created_by IS NULL;
