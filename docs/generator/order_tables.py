"""7. 물리 모델링 — 주문 테이블을 Numbers로 만듦.
실행: python3 docs/generator/order_tables.py  → 테이블/주문_테이블.numbers
근거: docs/설계_기록.md (D81~D110). 조건 번호(1~43)는 승인받은 무결성 목록의 번호
"""
from table_builder import SYS, build

# 컬럼: (논리, 물리, 키, 필수, 도메인, 기본값, 참조, 설명)
T = []
def table(name, kor, ent, desc, cols, checks, idx):
    T.append(dict(name=name, kor=kor, ent=ent, desc=desc, cols=cols + SYS, checks=checks, idx=idx))

AUTO = "자동(AUTO_INCREMENT)"
OID = "orders.order_id"
def pk(kor, col, what): return (kor, col, "PK", "Y", "번호", AUTO, "", f"{what} 식별하는 일련번호. DB가 자동으로 부여한다(D104)")
KEEP = "거래 기록이므로 삭제 금지(RESTRICT, 조건 42)"
CODE = "code 테이블 해당 그룹에 등록된 값만 허용(애플리케이션에서 검증, 조건 43)"

table("cart", "장바구니", "장바구니", "핵심. 사려고 담아 둔 곳. 회원은 1명에 하나, 비회원은 브라우저마다 하나(D85, D96)", [
    pk("장바구니번호", "cart_id", "장바구니를"),
    ("회원번호", "member_id", "FK,UK", "", "번호", "", "member.member_id", "장바구니 주인인 회원의 번호. 비회원 장바구니이면 비어 있다"),
    ("비회원식별해시", "guest_token_hash", "UK", "", "해시값", "", "", "비회원 브라우저 쿠키 값을 해시한 값. 회원 장바구니이면 비어 있다"),
    ("만료일시", "expires_at", "", "", "일시", "", "", "비회원 장바구니를 삭제할 일시. 마지막으로 담거나 변경한 뒤 주문정책의 보관 일수를 더한다. 회원 장바구니이면 비어 있다"),
], [("CHECK", "member_id, guest_token_hash", "1. 둘 중 하나만 값이 있어야 함"),
    ("UK", "member_id / guest_token_hash", "2. 회원 한 명에 하나, 비회원 해시도 중복 금지"),
    ("CHECK", "expires_at", "3. 비회원은 NOT NULL, 회원은 NULL"),
    ("CHECK", "guest_token_hash", "44. NULL이 아니면 빈 글자·공백 금지(D115)"),
    ("CHECK", "expires_at", "45. NULL이거나 created_at보다 이후(D115)"),
    ("규칙", "로그인", "9. 로그인하면 비회원 장바구니를 회원 것과 합치고 비회원 것은 삭제. 한 트랜잭션으로 처리하며, 합친 수량이 재고나 최대 구매 수량을 넘으면 수량은 두고 주문할 때 막음(애플리케이션, D118)"),
    ("삭제", "cart", "11. 회원이 탈퇴하거나 비회원 장바구니가 만료되면 담은 상품과 함께 삭제")],
  [("uk_cart_member", "member_id", "회원의 장바구니 조회"), ("uk_cart_guest", "guest_token_hash", "비회원의 장바구니 조회"),
   ("idx_cart_expiry", "expires_at", "만료된 비회원 장바구니 정리")])

table("cart_item", "장바구니상품", "장바구니상품", "파생(교차). 장바구니에 담은 단품과 수량(D85)", [
    pk("장바구니상품번호", "cart_item_id", "장바구니에 담은 상품을"),
    ("장바구니번호", "cart_id", "FK", "Y", "번호", "", "cart.cart_id", "상품을 담은 장바구니의 번호"),
    ("단품번호", "product_variant_id", "FK", "Y", "번호", "", "product_variant.product_variant_id", "담은 단품(색상×사이즈)의 번호. 옵션을 변경하면 다른 단품의 번호로 바뀐다"),
    ("장바구니수량", "cart_quantity", "", "Y", "수량", "", "", "담은 수량. 가격·할인·합계는 저장하지 않고 조회할 때 계산한다"),
], [("UK", "cart_id, product_variant_id", "4. 한 장바구니에 같은 단품은 한 줄. 다시 담으면 수량을 더함"),
    ("CHECK", "cart_quantity", "5. 1 이상"),
    ("규칙", "옵션 변경", "6. 이미 담긴 단품으로 변경하면 한 줄로 합침(애플리케이션)"),
    ("규칙", "구매 제한", "7. 재고와 최대 구매 수량을 담을 때와 주문할 때 모두 검사. 최대 구매 수량은 같은 상품의 줄을 더해서 검사(애플리케이션, D60, D118)"),
    ("규칙", "구매 불가 상품", "8. 지금 살 수 없는 상품(품절·판매종료·일시중지·판매 시작 전)도 줄은 남겨 두되 주문할 수 없음(애플리케이션, D65, D118)"),
    ("규칙", "주문 완료", "10. 결제를 마치거나 가상계좌가 발급된 뒤 주문한 줄만 삭제. 바로구매는 삭제하지 않음(애플리케이션, D113)"),
    ("삭제", "cart_id", "장바구니를 삭제하면 함께 삭제(CASCADE, 조건 11)"),
    ("삭제", "product_variant_id", "46. 담긴 단품은 삭제 거부(RESTRICT, D48, D118)")],
  [("uk_cart_item_variant", "cart_id, product_variant_id", "장바구니의 상품 조회와 중복 방지"),
   ("idx_cart_item_variant", "product_variant_id", "단품을 담은 장바구니 조회")])

table("orders", "주문", "주문", "핵심. 결제하기를 눌러 생긴 구매 건. 취소해도 남음(D96). order는 예약어라 orders", [
    pk("주문번호", "order_id", "주문을"),
    ("고객용주문번호", "order_number", "UK", "Y", "코드", "", "", "고객 화면에 표시하는 주문번호. 날짜+무작위 문자(예: 20261125-7K3F9Q)이며 하루 주문 수를 알 수 없다(D88)"),
    ("주문요청키", "order_request_key", "UK", "Y", "식별키", "", "", "주문서 화면마다 만드는 무작위 키. 결제하기를 두 번 눌러도 한 번만 주문되게 한다(ORD-13)"),
    ("회원번호", "member_id", "FK", "", "번호", "", "member.member_id", "주문한 회원의 번호. 비회원 주문이면 비어 있다. 가입 후에도 예전 비회원 주문과 연결하지 않는다(D105)"),
    ("주문자명", "orderer_name", "", "", "암호문", "", "", "주문한 사람의 이름(주문 당시 값, 암호화). 주문할 때 필수이며 분리보관·파기하면 비운다"),
    ("주문자휴대전화번호", "orderer_mobile_phone_number", "", "", "암호문", "", "", "주문한 사람의 휴대전화 번호(암호화). 주문할 때 필수이며 분리보관·파기하면 비운다"),
    ("주문자휴대전화해시", "orderer_mobile_phone_hash", "", "", "해시값", "", "", "주문자 휴대전화 번호를 비밀 키로 해시한 값. 관리자가 연락처로 검색할 때 사용한다. 분리보관·파기하면 비운다(D99)"),
    ("주문자이메일", "orderer_email", "", "", "암호문", "", "", "주문 처리 과정을 안내할 이메일(암호화). 주문할 때 필수이며 분리보관·파기하면 비운다"),
    ("조회비밀번호해시", "guest_password_hash", "", "", "해시값", "", "", "비회원 주문 조회 비밀번호를 해시한 값. 회원 주문이거나 정보를 제거하면 비어 있다(D86)"),
    ("조회실패횟수", "guest_lookup_failure_count", "", "Y", "수량", "0", "", "비회원 조회 비밀번호를 연속으로 틀린 횟수. 조회에 성공하면 0으로 되돌린다"),
    ("조회잠금종료일시", "guest_lookup_locked_until_at", "", "", "일시", "", "", "비회원 주문 조회 잠금이 풀리는 일시. 잠기지 않았으면 비어 있다"),
    ("주문일시", "ordered_at", "", "Y", "일시", "now()", "", "결제하기를 누른 일시"),
    ("주문경로코드", "order_channel_code", "", "Y", "코드", "", "code(ORDER_CHANNEL)", "주문한 경로. PC, MOBILE 모바일 웹, APP 앱 중 하나. 저장하지 않으면 지난 주문은 알 수 없어 주문할 때 남긴다(D122)"),
    ("결제기한일시", "payment_expires_at", "", "", "일시", "", "", "결제를 마쳐야 하는 일시. 기한은 결제수단마다 다르며 결제 영역에서 정한다. 적립금으로 전액 결제하면 비어 있다(D96)"),
    ("개인정보제거일시", "personal_data_removed_at", "", "", "일시", "", "", "주문자 정보를 분리보관으로 옮기거나 파기하여 이 행에서 비운 일시. 비우지 않았으면 비어 있다(D108)"),
    ("정상가합계금액", "normal_total_amount", "", "Y", "금액", "", "", "할인 전 정상가의 합계(원). 예: 497000"),
    ("상품할인합계금액", "product_discount_total_amount", "", "Y", "금액", "0", "", "상품 할인 금액의 합계(원). 예: 99400"),
    ("쿠폰할인합계금액", "coupon_discount_total_amount", "", "Y", "금액", "0", "", "쿠폰 할인 금액의 합계(원). 비회원은 0"),
    ("배송비금액", "delivery_fee_amount", "", "Y", "금액", "0", "", "주문 당시 배송비(원). 무료이면 0. 규칙은 배송 영역에서 정한다"),
    ("사용적립금액", "used_point_amount", "", "Y", "금액", "0", "", "사용한 적립금(원). 상품 금액에만 사용하고 배송비에는 사용하지 않는다. 비회원은 0(D105)"),
    ("결제예정금액", "expected_payment_amount", "", "Y", "금액", "", "", "실제로 결제할 금액(원). 예: 497000-99400=397600. 일부 취소해도 주문 당시 값을 유지한다"),
], [("UK", "order_number", "12. 중복 금지"), ("UK", "order_request_key", "13. 중복 금지"),
    ("CHECK", "guest_password_hash", "14. 회원 주문이면 NULL"),
    ("CHECK", "guest_password_hash", "15. 비회원 주문이고 정보를 제거하지 않았으면 NOT NULL"),
    ("CHECK", "주문자 정보", "16. 제거 전에는 이름·휴대전화·해시·이메일 NOT NULL, 제거 뒤에는 조회 비밀번호까지 모두 NULL"),
    ("CHECK", "금액, 조회실패횟수", "17. 0 이상"),
    ("CHECK", "expected_payment_amount", "18. 정상가합계 - 상품할인 - 쿠폰할인 - 사용적립금 + 배송비"),
    ("CHECK", "payment_expires_at", "19. NULL이거나 ordered_at보다 이후"),
    ("CHECK", "order_number, order_request_key", "27. 빈 문자열과 공백만 있는 값을 허용하지 않음(D67)"),
    ("CHECK", "payment_expires_at", "48. expected_payment_amount가 0보다 크면 NOT NULL, 0이면 NULL(D120)"),
    ("CHECK", "personal_data_removed_at", "49. NULL이거나 ordered_at보다 이후(D120)"),
    ("CHECK", "guest_password_hash, 주문자 정보", "50. NULL이 아니면 빈 글자·공백 금지(D120)"),
    ("CHECK", "guest_lookup_failure_count, guest_lookup_locked_until_at", "51. 회원 주문이면 0과 NULL(D120)"),
    ("CHECK", "used_point_amount, coupon_discount_total_amount", "52. 적립금 ≤ 정상가합계 - 상품할인 - 쿠폰할인. 비회원이면 적립금·쿠폰할인 0(D120)"),
    ("규칙", "주문자 복사", "47. 비회원은 받는 분의 이름·휴대전화를, 이름이 없는 회원은 받는 분의 이름을 주문자로 복사(애플리케이션, D120, D122)"),
    ("규칙", "주문 구성", "28. 주문상품 1개 이상, 주문배송지 1개. 개인정보를 제거한 주문은 주문배송지 0개(애플리케이션, D125)"),
    ("규칙", "합계", "29. 주문의 합계는 주문상품 금액의 합과 같음. 나눌 때 남는 1원은 마지막 상품에 둠"),
    ("규칙", "적립금·쿠폰", "30. 적립금은 상품 금액에만 사용. 비회원은 쿠폰·적립금·적립예정 0"),
    ("규칙", "비회원 동의", "31. 이용약관·비회원 개인정보·14세 이상 확인 동의 필수"),
    ("규칙", "주문 직전", "32. 가격·판매 기간·품절·최대 구매 수량 다시 확인(D60, D65)"),
    ("규칙", "재고", "33. 확인과 차감을 한 번에 처리해 동시에 주문해도 0 미만이 되지 않음(D84)"),
    ("규칙", "결제 기한", "38. 지나면 자동 취소하고 재고를 되돌림"),
    ("규칙", "고객 목록", "결제를 마쳤거나 가상계좌가 발급된 주문만 보임(D107)"),
    ("규칙", "비회원 조회", "40. 여러 번 틀리면 잠금. 횟수·시간은 미정"),
    ("규칙", "탈퇴·파기", "41. 끝난 주문만 분리보관하고 기한이 지나면 파기(D102)"),
    ("규칙", "미결제 주문 파기", "53. 결제 없이 자동 취소된 주문은 30일 뒤 개인정보를 비움(법 확인 필요, D121)"),
    ("규칙", "회원 주문 파기", "54. 탈퇴하지 않은 회원도 주문이 끝나고 5년 뒤 개인정보를 비움. 주문 내역과 금액은 유지(D121)"),
    ("규칙", "order_channel_code", CODE),
    ("삭제", "orders", KEEP),
    ("삭제", "member_id", "60. 주문한 회원은 삭제 거부(RESTRICT, D48, D123)")],
  [("uk_orders_number", "order_number", "주문번호로 조회"), ("uk_orders_request", "order_request_key", "중복 주문 방지"),
   ("idx_orders_member", "member_id, ordered_at", "내 주문 목록"), ("idx_orders_ordered", "ordered_at", "관리자 기간 검색"),
   ("idx_orders_expiry", "payment_expires_at", "미결제 자동 취소"), ("idx_orders_mobile", "orderer_mobile_phone_hash", "관리자 연락처 검색")])

table("order_item", "주문상품", "주문상품", "파생(상세). 주문한 단품, 수량, 당시 가격, 현재 상태(D81, D83)", [
    pk("주문상품번호", "order_item_id", "주문상품을"),
    ("주문번호", "order_id", "FK", "Y", "번호", "", OID, "이 상품이 속한 주문의 번호"),
    ("단품번호", "product_variant_id", "FK", "Y", "번호", "", "product_variant.product_variant_id", "주문한 단품(색상×사이즈)의 번호"),
    ("원주문상품번호", "origin_order_item_id", "FK", "", "번호", "", "order_item.order_item_id", "일부 수량을 취소해 나눈 줄이면 원래 줄의 번호. 나눈 줄이 아니면 비어 있다(D89)"),
    ("상품명", "product_name", "", "Y", "명", "", "", "주문 당시 상품명. 상품명을 변경해도 바뀌지 않는다(D88)"),
    ("색상명", "color_name", "", "Y", "명", "", "", "주문 당시 색상 이름(예: 블랙)"),
    ("사이즈명", "size_name", "", "Y", "명", "", "", "주문 당시 사이즈 이름(예: M)"),
    ("단품코드", "product_variant_code", "", "Y", "코드", "", "", "주문 당시 단품 품번. 출고와 바코드 확인에 사용한다"),
    ("주문수량", "order_quantity", "", "Y", "수량", "", "", "주문한 수량. 일부 취소로 줄을 나누면 나눈 만큼 줄어든다"),
    ("정상단가", "normal_unit_price", "", "Y", "금액", "", "", "주문 당시 1개의 정상가(원). 예: 79000"),
    ("판매단가", "sale_unit_price", "", "Y", "금액", "", "", "주문 당시 1개의 할인 판매가(원). 예: 63200"),
    ("상품할인금액", "product_discount_amount", "", "Y", "금액", "0", "", "(정상단가-판매단가)×수량(원). 예: 15800"),
    ("쿠폰할인금액", "coupon_discount_amount", "", "Y", "금액", "0", "", "이 상품에 나눈 쿠폰 할인(원)"),
    ("적립금사용금액", "point_discount_amount", "", "Y", "금액", "0", "", "이 상품에 나눈 적립금 사용액(원)"),
    ("주문상품결제금액", "order_item_payment_amount", "", "Y", "금액", "", "", "이 상품에 실제로 내는 금액(원). 환불 금액의 기준이 된다"),
    ("상품적립예정금액", "expected_product_point_amount", "", "Y", "금액", "0", "", "상품마다 정한 기준으로 구매확정 때 적립할 금액(원). 계산 규칙은 포인트 영역에서 정한다(D123)"),
    ("회원적립예정금액", "expected_member_point_amount", "", "Y", "금액", "0", "", "회원 등급에 따라 구매확정 때 적립할 금액(원). 비회원은 0. 계산 규칙은 포인트 영역에서 정한다(D123)"),
    ("쿠폰적립예정금액", "expected_coupon_point_amount", "", "Y", "금액", "0", "", "적립 쿠폰으로 구매확정 때 적립할 금액(원). 비회원은 0. 쿠폰이 없으면 0(D123)"),
    ("주문상품상태코드", "order_item_status_code", "", "Y", "코드", "'PENDING'", "code(ORDER_ITEM_STATUS)", "현재 상태. PENDING 입금전, PREPARING 배송준비중, SHIPPING 배송중, DELIVERED 배송완료, CONFIRMED 구매확정, CANCELED 취소, EXCHANGED 교환, RETURNED 반품 중 하나(D83, D106)"),
], [("CHECK", "order_quantity, 금액", "20. 수량 1 이상, 단가·금액 0 이상"),
    ("UK", "order_id, product_variant_id", "56. 나눈 줄이 아니면 한 주문에 같은 단품은 한 줄(함수 인덱스, D123)"),
    ("CHECK", "sale_unit_price", "21. 정상단가 이하"),
    ("CHECK", "product_discount_amount", "22. (정상단가 - 판매단가) × 수량"),
    ("CHECK", "order_item_payment_amount", "23. 판매단가 × 수량 - 쿠폰할인 - 적립금사용"),
    ("CHECK", "주문 당시 글자", "27. 상품명·색상명·사이즈명·단품코드에 빈 글자 금지(D67)"),
    ("규칙", "상태 순서", "34. PENDING → PREPARING → SHIPPING → DELIVERED → CONFIRMED. 변경할 때마다 이력 추가. 교환·반품 순서는 환불 영역에서 정함"),
    ("규칙", "취소", "35. PENDING·PREPARING에서만 CANCELED로 변경. 이후는 반품"),
    ("규칙", "줄 나누기", "37. 같은 주문·같은 단품만. 나누기 전후 수량과 금액 합이 같고 남는 금액은 원래 줄에 둠(D89, D100)"),
    ("규칙", "origin_order_item_id", "59. 나눈 줄은 다시 나누지 않음. 원주문상품은 나눈 줄이 아닌 줄만(애플리케이션, D123)"),
    ("규칙", "상태와 이력", "57. 현재 상태는 마지막 상태이력의 이후 상태와 같음. 한 트랜잭션으로 변경(애플리케이션, D123)"),
    ("규칙", "취소와 재고", "58. 취소하면 이유와 상관없이 그 수량만큼 재고를 한 번만 되돌리고 재고변동이력 CNCL을 남김(애플리케이션, D123)"),
    ("규칙", "구매확정", "39. 배송완료 뒤 정책 일수(7일)가 지나면 자동. 교환·반품 처리 중이면 제외"),
    ("규칙", "order_item_status_code", CODE), ("삭제", "order_item", KEEP),
    ("삭제", "product_variant_id", "60. 주문된 단품은 삭제 거부(RESTRICT, D48, D123)")],
  [("uk_order_item_variant", "order_id, (나눈 줄이 아니면 product_variant_id)", "같은 단품 중복 방지(조건 56)"),
   ("idx_order_item_order", "order_id", "주문 상세"), ("idx_order_item_variant", "product_variant_id", "인기 상품, 최대 구매 수량"),
   ("idx_order_item_origin", "origin_order_item_id", "나눈 줄 조회"), ("idx_order_item_status", "order_item_status_code", "관리자 상태별 목록")])

table("order_item_status_history", "주문상품상태이력", "주문상품상태이력", "파생(이력). 상태가 언제, 누가, 왜 바뀌었나. 점 이력, 최종 포함(D97)", [
    pk("상태이력번호", "order_item_status_history_id", "상태 이력을"),
    ("주문상품번호", "order_item_id", "FK", "Y", "번호", "", "order_item.order_item_id", "상태가 바뀐 주문상품의 번호"),
    ("이전상태코드", "previous_status_code", "", "", "코드", "", "code(ORDER_ITEM_STATUS)", "변경 전 상태. 줄이 처음 생겼을 때의 첫 이력이면 비어 있다"),
    ("이후상태코드", "changed_status_code", "", "Y", "코드", "", "code(ORDER_ITEM_STATUS)", "변경 후 상태"),
    ("상태변경일시", "status_changed_at", "", "Y", "정밀일시", "now(6)", "", "상태가 변경된 일시. 같은 초의 순서도 구분하기 위해 100만분의 1초까지 저장한다(D110)"),
    ("변경주체코드", "change_actor_code", "", "Y", "코드", "", "code(CHANGE_ACTOR)", "상태를 바꾼 쪽. CUSTOMER 고객, ADMIN 관리자, SYSTEM 시스템 중 하나. 관리자이면 작업자번호를 함께 남긴다(D100, D124)"),
    ("작업자번호", "worker_id", "", "", "번호", "", "관리자 영역", "상태를 바꾼 관리자(작업자)의 번호. 관리자가 바꾼 이력에만 있고 고객·시스템이면 비어 있다(D124)"),
    ("변경사유코드", "change_reason_code", "", "", "코드", "", "code(ORDER_CHG_RSN)", "변경 사유. CHANGE_OF_MIND 단순변심, OUT_OF_STOCK 품절, PAYMENT_EXPIRED 결제기한 지남, ETC 기타 중 하나. 정상 진행이면 비어 있다"),
    ("변경사유내용", "change_reason_content", "", "", "내용", "", "", "사유의 자세한 설명. 입력하지 않아도 된다"),
], [("CHECK", "previous_status_code", "24. changed_status_code와 달라야 함"),
    ("CHECK", "change_reason_content", "27. NULL이 아니면 빈 글자 금지(D67)"),
    ("CHECK", "worker_id", "61. 변경주체가 ADMIN이면 NOT NULL, 아니면 NULL(D124)"),
    ("CHECK", "change_reason_code", "62. 이후 상태가 CANCELED이면 NOT NULL(D124)"),
    ("CHECK", "change_reason_content", "63. 변경사유코드가 ETC이면 NOT NULL(D124)"),
    ("규칙", "나눈 줄", "원래 상태로 첫 이력을 만든 뒤 변경 이력을 추가(D100)"),
    ("규칙", "이력 잇기", "64. 이전 상태는 바로 앞 이력의 이후 상태와 같음. 첫 줄만 이전 상태가 비어 있음(애플리케이션, D124)"),
    ("규칙", "추가만", "65. 이력은 수정·삭제하지 않고 추가만 함(애플리케이션, D124)"),
    ("규칙", "코드 컬럼", CODE), ("삭제", "order_item_id", KEEP)],
  [("idx_order_item_status_history", "order_item_id, status_changed_at", "주문상품의 상태 변화를 일시순으로 조회")])

def person(prefix_desc):
    return [("수령인명", "recipient_name", "", "Y", "암호문", "", "", f"받는 사람 이름(암호화). {prefix_desc}"),
    ("수령인휴대전화번호", "recipient_mobile_phone_number", "", "Y", "암호문", "", "", "받는 사람 휴대전화 번호(암호화). 필수(D91)"),
    ("수령인전화번호", "recipient_phone_number", "", "", "암호문", "", "", "받는 사람 일반전화 번호(암호화). 선택 입력이며 입력하지 않으면 비어 있다(D91)"),
    ("우편번호", "postal_code", "", "Y", "우편번호", "", "", "다섯 자리 우편번호(예: 06236)"),
    ("기본주소", "base_address", "", "Y", "암호문", "", "", "우편번호 검색으로 채워지는 주소(암호화)"),
    ("나머지주소", "detail_address", "", "", "암호문", "", "", "동·호수 등 나머지 주소(암호화). 선택 입력이며 입력하지 않으면 비어 있다")]

table("order_address", "주문배송지", "주문배송지", "파생(상세). 주문할 때 복사한 받는 사람과 주소(D87)", [
    ("주문번호", "order_id", "PK,FK", "Y", "번호", "", OID, "배송지가 속한 주문의 번호(1:1)"),
] + person("주문자와 다를 수 있다") + [
    ("배송메시지", "delivery_message", "", "", "암호문", "", "", "배송 요청 사항(암호화). 입력은 100자까지이며 입력하지 않으면 비어 있다(D104)"),
], [("CHECK", "postal_code", "26. 숫자 5자리"),
    ("CHECK", "이름·전화·주소·메시지", "66. NULL이 아니면 빈 글자·공백 금지(D125)"),
    ("규칙", "변경", "36. 취소를 제외한 모든 상품이 출고 전일 때만 변경 가능(D92)"),
    ("규칙", "복사", "회원의 배송지를 변경해도 이 값은 바뀌지 않음(D87)"),
    ("규칙", "개인정보 제거", "67. orders의 개인정보제거일시 기록과 이 행의 삭제를 한 트랜잭션으로 처리(애플리케이션, D125)"),
    ("규칙", "입력 형식", "68. 암호화하기 전에 휴대전화 형식과 배송메시지 100자를 검사(애플리케이션, D104, D125)"),
    ("삭제", "order_id", "41. 분리보관하거나 보존 기한이 지나 파기할 때 행을 삭제(D101)")], [])

table("order_terms_agreement", "주문약관동의", "주문약관동의", "파생(교차). 비회원이 주문할 때 동의한 약관. 행이 있으면 동의(D94)", [
    ("주문번호", "order_id", "PK,FK", "Y", "번호", "", OID, "동의한 비회원 주문의 번호"),
    ("약관번호", "terms_id", "PK,FK", "Y", "번호", "", "terms.terms_id", "동의한 약관 버전의 번호(이용약관, 비회원 개인정보, 14세 이상 확인)"),
    ("동의일시", "agreed_at", "", "Y", "일시", "now()", "", "약관에 동의한 일시"),
], [("규칙", "대상", "31. 비회원 주문은 USE·GUEST_PRIVACY·AGE14 동의 필수. 회원 주문은 member_terms_agreement를 사용"),
    ("삭제", "order_id, terms_id", KEEP)],
  [("idx_order_terms_agreement_terms", "terms_id", "약관별 동의 조회")])

table("order_memo", "주문메모", "주문메모", "파생(상세). 상담사 또는 관리자가 주문에 남긴 메모(ORD-15)", [
    pk("주문메모번호", "order_memo_id", "주문 메모를"),
    ("주문번호", "order_id", "FK", "Y", "번호", "", OID, "메모를 남긴 주문의 번호"),
    ("메모작성자번호", "memo_writer_id", "", "Y", "번호", "", "관리자 영역", "메모를 남긴 사람(상담사 또는 관리자)의 번호. 상담사인지 관리자인지는 관리자 영역의 역할로 구분한다(D111)"),
    ("메모내용", "memo_content", "", "Y", "내용", "", "", "상담사 또는 관리자가 남긴 메모. 고객에게 보이지 않는다. 쓴 일시는 created_at을 사용한다"),
], [("CHECK", "memo_content", "27. 빈 글자 금지(D67)"),
    ("규칙", "파기", "41. 보존 기한이 지나면 메모 속 개인정보도 파기"),
    ("삭제", "order_id", KEEP)], [("idx_order_memo_order", "order_id", "주문의 메모 조회")])

table("order_archive", "주문분리보관", "주문분리보관", "파생(상세). 탈퇴한 회원의 주문자·받는 사람 정보를 따로 보존(전자상거래법 시행령 제6조, D97)", [
    ("주문번호", "order_id", "PK,FK", "Y", "번호", "", OID, "정보를 분리한 주문의 번호(1:1)"),
    ("보관사유코드", "archive_reason_code", "", "Y", "코드", "", "code(ARCHIVE_RSN)", "분리보관 사유. WITHDRAWN 탈퇴, CONSENT_REVOKED 동의철회 중 하나"),
    ("보관일시", "archived_at", "", "Y", "일시", "now()", "", "주문에서 이곳으로 옮긴 일시. 진행 중이던 주문은 끝난 뒤에 옮긴다(D102)"),
    ("보존기한일자", "retention_until_date", "", "Y", "일자", "", "", "파기할 날짜. 주문이 끝난 날 + 5년(시작일은 법 확인 필요)"),
    ("주문자명", "orderer_name", "", "Y", "암호문", "", "", "주문자의 이름(암호화)"),
    ("주문자휴대전화번호", "orderer_mobile_phone_number", "", "Y", "암호문", "", "", "주문자의 휴대전화 번호(암호화)"),
    ("주문자이메일", "orderer_email", "", "", "암호문", "", "", "주문자의 이메일(암호화). 없으면 비어 있다"),
] + person("주문배송지에서 옮긴 값") , [
    ("CHECK", "postal_code", "26. 숫자 5자리"),
    ("규칙", "옮기기", "41. 이곳에 저장, 주문에서 비우기, 주문배송지 삭제를 한 트랜잭션에서 처리. 배송메시지는 옮기지 않음"),
    ("규칙", "접근", "분쟁·법정 확인 때만 조회하도록 권한을 따로 줌"),
    ("규칙", "archive_reason_code", CODE),
    ("삭제", "order_archive", "보존기한일자가 지나면 행을 삭제(파기)")],
  [("idx_order_archive_retention", "retention_until_date", "기한이 지난 행 파기")])

table("order_policy", "주문정책", "주문정책", "핵심(업무규칙). 주문에 적용하는 기준 값. 바꿀 때 새 행을 추가(D96)", [
    pk("주문정책번호", "order_policy_id", "주문 정책을"),
    ("정책시작일시", "policy_start_at", "UK", "Y", "일시", "", "", "이 기준을 적용하기 시작한 일시. 주문일시 이전의 가장 늦은 행이 그 주문의 정책이다"),
    ("자동구매확정일수", "auto_confirm_day_count", "", "Y", "수량", "", "", "배송완료 뒤 자동으로 구매확정하는 일수(처음 값 7)(D103)"),
    ("비회원장바구니보관일수", "guest_cart_keep_day_count", "", "Y", "수량", "", "", "비회원 장바구니를 보관하는 일수(처음 값 30)(D103)"),
], [("CHECK", "일수", "25. 1 이상"), ("UK", "policy_start_at", "25. 중복 금지"),
    ("규칙", "수정", "적용을 시작한 행은 수정하지 않고 새 행을 추가"),
    ("삭제", "order_policy", "적용한 정책은 삭제하지 않음")],
  [("uk_order_policy_start", "policy_start_at", "주문 시점의 정책 조회")])

if __name__ == "__main__":
    build(T, "주문_테이블")
