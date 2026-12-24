-- V66: 헷갈리는 FAQ를 가르는 "같은 뜻 다른 말" 더하기(2026-12-24 사용자 "ㅇ" → 정확도 올리기 ②, ◆ Claude 초안)
-- 시험 세트의 조정용(dev)에서 틀린 줄만 보고, 정답 FAQ에 다른 FAQ와 갈리는 말을 2~3개씩. 시험 문장은 그대로 베끼지 않음(확인용은 보지 않음)
-- 기록: docs/구현/AI에이전트/유사검색_실험기록.md 10차

INSERT IGNORE INTO faq_similar_question (faq_id, similar_question_text)
SELECT f.faq_id, s.t FROM faq f JOIN (
SELECT '무통장(가상계좌) 입금 기한이 있나요?' AS q, '가상계좌 입금은 언제까지 해야 돼요' AS t
UNION ALL SELECT '무통장(가상계좌) 입금 기한이 있나요?' AS q, '입금 마감 시간' AS t
UNION ALL SELECT '결제 기한이 지나면 주문은 어떻게 되나요?' AS q, '결제를 미루면 주문이 취소되나요' AS t
UNION ALL SELECT '결제 기한이 지나면 주문은 어떻게 되나요?' AS q, '입금 기한을 놓쳤어요' AS t
UNION ALL SELECT '주문을 취소하고 싶어요.' AS q, '실수로 주문했어요' AS t
UNION ALL SELECT '주문을 취소하고 싶어요.' AS q, '주문 철회하고 싶어요' AS t
UNION ALL SELECT '입금 전 주문은 어떻게 취소하나요?' AS q, '결제 전 주문 지우기' AS t
UNION ALL SELECT '입금 전 주문은 어떻게 취소하나요?' AS q, '입금 안 한 상태에서 주문 취소' AS t
UNION ALL SELECT '불량이나 다른 상품이 왔어요.' AS q, '색상이 다른 상품을 받았어요' AS t
UNION ALL SELECT '불량이나 다른 상품이 왔어요.' AS q, '옷에 하자가 있어요' AS t
UNION ALL SELECT '불량이나 다른 상품이 왔어요.' AS q, '상품이 손상돼서 왔어요' AS t
UNION ALL SELECT '일부 상품이 빠진 채로 왔어요.' AS q, '상자에 한 개가 비어요' AS t
UNION ALL SELECT '일부 상품이 빠진 채로 왔어요.' AS q, '주문 수량이 다 안 왔어요' AS t
UNION ALL SELECT '적립금은 얼마나 쌓이나요?' AS q, '적립금 몇 퍼센트 쌓여요' AS t
UNION ALL SELECT '적립금은 얼마나 쌓이나요?' AS q, '구매 금액의 몇 %가 포인트예요' AS t
UNION ALL SELECT '사이즈를 바꾸고 싶어요(교환).' AS q, '사이즈 교환 신청' AS t
UNION ALL SELECT '사이즈를 바꾸고 싶어요(교환).' AS q, '다른 사이즈로 받고 싶어요' AS t
UNION ALL SELECT '아이디나 비밀번호를 잊어버렸어요.' AS q, '비밀번호 생각 안 나요' AS t
UNION ALL SELECT '아이디나 비밀번호를 잊어버렸어요.' AS q, '비번 찾기' AS t
UNION ALL SELECT '품절된 상품은 다시 들어오나요?' AS q, '품절 상품 재입고 예정' AS t
UNION ALL SELECT '품절된 상품은 다시 들어오나요?' AS q, '다시 판매하나요' AS t
UNION ALL SELECT '어떤 결제 수단을 쓸 수 있나요?' AS q, '간편결제 종류' AS t
UNION ALL SELECT '어떤 결제 수단을 쓸 수 있나요?' AS q, '결제 방법 뭐 있어요' AS t
UNION ALL SELECT '비회원도 주문할 수 있나요?' AS q, '회원이 아니어도 살 수 있어요' AS t
UNION ALL SELECT '비회원도 주문할 수 있나요?' AS q, '로그인 안 하고 결제' AS t
UNION ALL SELECT '회원 등급에 따라 적립금이 더 쌓이나요?' AS q, '등급 혜택이 뭐예요' AS t
UNION ALL SELECT '회원 등급에 따라 적립금이 더 쌓이나요?' AS q, '높은 등급은 적립률이 더 높아요?' AS t
UNION ALL SELECT '비밀번호를 여러 번 틀려서 로그인이 안 돼요.' AS q, '로그인 잠금 풀기' AS t
UNION ALL SELECT '비밀번호를 여러 번 틀려서 로그인이 안 돼요.' AS q, '계정이 잠겼어요' AS t
UNION ALL SELECT '사이즈는 어떻게 확인하나요?' AS q, '가슴단면 길이 알고 싶어요' AS t
UNION ALL SELECT '사이즈는 어떻게 확인하나요?' AS q, '상품 치수 정보' AS t
UNION ALL SELECT '마음에 드는 상품을 모아 둘 수 있나요?' AS q, '위시리스트 보는 곳' AS t
UNION ALL SELECT '마음에 드는 상품을 모아 둘 수 있나요?' AS q, '찜 목록' AS t
UNION ALL SELECT '주문 상태는 무슨 뜻인가요?' AS q, '주문 상태 설명' AS t
UNION ALL SELECT '주문 상태는 무슨 뜻인가요?' AS q, '배송준비중 재고대기 차이' AS t
UNION ALL SELECT '결제하다가 창을 닫았어요. 다시 결제할 수 있나요?' AS q, '결제 도중에 끊겼어요' AS t
UNION ALL SELECT '결제하다가 창을 닫았어요. 다시 결제할 수 있나요?' AS q, '결제를 끝내지 못했어요' AS t
UNION ALL SELECT '가상계좌로 낸 돈은 어떻게 돌려받나요?' AS q, '무통장 결제 환불 방법' AS t
UNION ALL SELECT '가상계좌로 낸 돈은 어떻게 돌려받나요?' AS q, '계좌로 환불받으려면' AS t
UNION ALL SELECT '비회원 주문의 개인정보 동의를 철회할 수 있나요?' AS q, '비회원 개인정보 삭제 요청' AS t
UNION ALL SELECT '비회원 주문의 개인정보 동의를 철회할 수 있나요?' AS q, '비회원 주문 정보 삭제' AS t
UNION ALL SELECT '배송이 늦어요.' AS q, '아직도 배송 전이에요' AS t
UNION ALL SELECT '배송이 늦어요.' AS q, '언제 도착하는지 모르겠어요' AS t
UNION ALL SELECT '택배 기사님께 요청사항을 남길 수 있나요?' AS q, '문 앞 배송 요청' AS t
UNION ALL SELECT '택배 기사님께 요청사항을 남길 수 있나요?' AS q, '부재 시 맡길 곳 적기' AS t
UNION ALL SELECT '반품 신청한 상품을 구매 확정할 수 있나요?' AS q, '반품 중인 상품 확정' AS t
UNION ALL SELECT '반품 신청한 상품을 구매 확정할 수 있나요?' AS q, '반품 접수 후 구매확정 버튼' AS t
UNION ALL SELECT '내 등급은 어디서 보나요?' AS q, '지금 내 등급 확인' AS t
UNION ALL SELECT '내 등급은 어디서 보나요?' AS q, '나의 회원 등급' AS t
UNION ALL SELECT '인증번호 입력 시간이 지났어요.' AS q, '인증번호 입력 시간이 끝났어요' AS t
UNION ALL SELECT '인증번호 입력 시간이 지났어요.' AS q, '인증 제한 시간' AS t
UNION ALL SELECT '아이디를 잊어버렸어요.' AS q, '아이디 찾는 방법' AS t
UNION ALL SELECT '아이디를 잊어버렸어요.' AS q, '아이디 조회' AS t
UNION ALL SELECT '이름이나 이메일, 생년월일을 바꿀 수 있나요?' AS q, '이메일 변경' AS t
UNION ALL SELECT '이름이나 이메일, 생년월일을 바꿀 수 있나요?' AS q, '회원 정보 수정' AS t
) s ON s.q = f.faq_question AND f.created_by IS NULL;
