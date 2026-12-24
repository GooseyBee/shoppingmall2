-- V62: FAQ 같은 뜻 다른 말 예시(개발용, ◆ Claude 초안). 시험(FaqEmbeddingModelTest)의 손님 말과 같은 문장은 일부러 넣지 않음(시험을 쉽게 만들지 않게)
INSERT INTO faq_similar_question (faq_id, similar_question_text)
SELECT f.faq_id, s.t FROM faq f JOIN (
  SELECT '주문하면 언제 출고되나요?' q, '언제 발송돼요' t UNION ALL SELECT '주문하면 언제 출고되나요?', '배송 시작은 언제예요'
  UNION ALL SELECT '배송비는 얼마인가요?', '택배비 있나요' UNION ALL SELECT '배송비는 얼마인가요?', '무료배송 기준이 뭐예요'
  UNION ALL SELECT '배송지를 바꿀 수 있나요?', '받는 주소 변경' UNION ALL SELECT '배송지를 바꿀 수 있나요?', '주소를 다른 곳으로 하고 싶어요' UNION ALL SELECT '배송지를 바꿀 수 있나요?', '주소지 틀렸어요'
  UNION ALL SELECT '무통장(가상계좌) 입금 기한이 있나요?', '입금 언제까지 해야 해요' UNION ALL SELECT '무통장(가상계좌) 입금 기한이 있나요?', '가상계좌 기한 지나면 어떻게 돼요'
  UNION ALL SELECT '주문을 취소하고 싶어요.', '주문 취소 방법' UNION ALL SELECT '주문을 취소하고 싶어요.', '결제한 거 취소할래요'
  UNION ALL SELECT '구매 확정은 언제 되나요?', '자동 구매확정' UNION ALL SELECT '구매 확정은 언제 되나요?', '구매확정 안 누르면요'
  UNION ALL SELECT '단순 변심으로 반품할 수 있나요?', '그냥 안 입을 것 같아서 반품하고 싶어요' UNION ALL SELECT '단순 변심으로 반품할 수 있나요?', '환불 받고 싶어요' UNION ALL SELECT '단순 변심으로 반품할 수 있나요?', '생각보다 별로예요'
  UNION ALL SELECT '사이즈를 바꾸고 싶어요(교환).', '작아서 교환하고 싶어요' UNION ALL SELECT '사이즈를 바꾸고 싶어요(교환).', '색상 교환 되나요'
  UNION ALL SELECT '불량이나 다른 상품이 왔어요.', '하자가 있어요' UNION ALL SELECT '불량이나 다른 상품이 왔어요.', '주문한 거랑 다른 게 왔어요' UNION ALL SELECT '불량이나 다른 상품이 왔어요.', '실밥이 풀려 있어요'
  UNION ALL SELECT '적립금은 얼마나 쌓이나요?', '적립률이 몇 퍼센트예요' UNION ALL SELECT '적립금은 얼마나 쌓이나요?', '마일리지 유효기간'
  UNION ALL SELECT '아이디나 비밀번호를 잊어버렸어요.', '로그인이 안 돼요' UNION ALL SELECT '아이디나 비밀번호를 잊어버렸어요.', '아이디 찾기'
  UNION ALL SELECT '품절된 상품은 다시 들어오나요?', '재입고 알림' UNION ALL SELECT '품절된 상품은 다시 들어오나요?', '다 팔렸는데 또 나와요'
) s ON s.q = f.faq_question WHERE f.created_by IS NULL;
