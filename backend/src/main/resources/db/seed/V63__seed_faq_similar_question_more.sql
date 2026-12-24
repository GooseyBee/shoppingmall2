-- V63: 같은 뜻 다른 말 더하기(개발용, ◆ Claude 초안, 2026-12-24 사용자 "정확도 더 높이게 해봐")
-- 유사검색_실험기록.md 5차: 조정용(dev) 세트에서 틀린 FAQ에만 더함. 확인용(test) 세트에서 틀린 문장은 일부러 손대지 않음(확인용으로 효과를 재려고)
-- 시험 세트 문장과 같은 말은 넣지 않음
INSERT INTO faq_similar_question (faq_id, similar_question_text)
SELECT f.faq_id, s.t FROM faq f JOIN (
  SELECT '단순 변심으로 반품할 수 있나요?' q, '반품 접수하고 싶어요' t UNION ALL SELECT '단순 변심으로 반품할 수 있나요?', '변심 반품 되나요'
  UNION ALL SELECT '아이디나 비밀번호를 잊어버렸어요.', '비번 찾기' UNION ALL SELECT '아이디나 비밀번호를 잊어버렸어요.', '패스워드 분실'
  UNION ALL SELECT '주문을 취소하고 싶어요.', '구매 취소 가능한가요' UNION ALL SELECT '주문을 취소하고 싶어요.', '주문 취소 되나요'
) s ON s.q = f.faq_question WHERE f.created_by IS NULL;
