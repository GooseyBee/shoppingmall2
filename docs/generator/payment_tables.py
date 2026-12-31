"""7. 물리 모델링 — 결제 테이블을 Numbers로 만듦.
실행: python3 docs/generator/payment_tables.py  → docs/design/tables/결제_테이블.numbers
근거: docs/design/설계_기록.md (D136~D153, D219~D222). 조건 번호 85~136·207~218은 승인받은 무결성 목록의 번호
"""
from table_builder import SYS, build

# 컬럼: (논리, 물리, 키, 필수, 도메인, 기본값, 참조, 설명)
T = []
def table(name, kor, desc, cols, checks=(), idx=()):
    """테이블 하나를 목록 T에 더한다. 컬럼 끝에 시스템 컬럼(SYS)을 붙이고, 무결성 조건·인덱스도 함께 담는다."""
    T.append(dict(name=name, kor=kor, ent=kor, desc=desc, cols=cols + SYS, checks=list(checks), idx=list(idx)))

AUTO = "자동(AUTO_INCREMENT)"
PID = "payment.payment_id"
# 자동 증가 일련번호 PK 컬럼 한 줄을 만든다(what: 무엇을 식별하는지 설명에 넣는 말).
def pk(kor, col, what): return (kor, col, "PK", "Y", "번호", AUTO, "", f"{what} 식별하는 일련번호. DB가 자동으로 부여한다(D141)")
# 결제(payment)를 가리키는 FK 컬럼 '결제번호' 한 줄을 만든다(what: 설명).
def pay(what): return ("결제번호", "payment_id", "FK", "Y", "번호", "", PID, what)
# 결제와 1:1인 표에서 PK이자 FK인 '결제번호' 컬럼 한 줄을 만든다.
def pk11(what): return ("결제번호", "payment_id", "PK,FK", "Y", "번호", "", PID, what + "의 번호(1:1)")
# 작업한 관리자(admin)를 가리키는 FK 컬럼 한 줄을 만든다(nn="Y"이면 필수).
def worker(kor, col, ds, nn=""): return (kor, col, "FK", nn, "번호", "", "admin.admin_id", ds)

table("payment_collection", "결제수납", "핵심(행위).\n고객에게 받을 돈 1건: 처음 주문 결제, 교환 왕복 배송비, 결제 뒤 배송지 변경에 따른 추가배송비.\n결제는 이 수납을 가리키며, 진행 중이거나 성공한 결제는 수납마다 하나다.\n적립금으로 전액 낸 주문에는 만들지 않는다.\n삭제하지 않는다(PAY-16, D219~D222, Medusa PaymentCollection)", [
    pk("결제수납번호", "payment_collection_id", "받을 돈 1건을"),
    ("주문번호", "order_id", "FK", "Y", "번호", "", "orders.order_id", "받을 돈이 속한 주문의 번호"),
    ("수납사유코드", "collection_reason_code", "", "Y", "코드", "", "code(COLLECT_REASON)", "받는 까닭. ORDER 주문 결제, EXCHANGE_DELIVERY 교환 왕복 배송비, EXTRA_DELIVERY 결제 뒤 배송지 변경에 따른 추가배송비 중 하나. ORDER는 주문마다 하나(D220)"),
    ("수납금액", "collection_amount", "", "Y", "금액", "", "", "받을 금액(원). ORDER이면 주문의 결제예정금액과 같고, EXCHANGE_DELIVERY이면 반품요청의 교환왕복배송비금액과 같다. 예: 6000(D222)"),
    ("반품요청번호", "return_request_id", "FK", "", "번호", "", "return_request.return_request_id", "교환 왕복 배송비를 받는 반품요청(교환)의 번호. EXCHANGE_DELIVERY가 아니면 비어 있다(D220)"),
    ("수납상태코드", "collection_status_code", "", "Y", "코드", "'PENDING'", "code(COLLECT_STAT)", "현재 상태. PENDING 대기, PAID 완료, CANCELED 취소, EXPIRED 기한만료 중 하나. 결제가 완료(가상계좌는 입금)되면 같은 트랜잭션에서 PAID로 바꾼다. 완료 뒤 돌려주는 돈은 환불·결제취소가 맡고 상태는 PAID 그대로다(D222)"),
    ("납부기한일시", "collection_due_at", "", "", "일시", "", "", "추가 결제(EXCHANGE_DELIVERY·EXTRA_DELIVERY)를 내야 하는 기한(제안값: 만든 일시 + 3일). ORDER이면 주문의 결제기한(orders.payment_expires_at)을 따르므로 비어 있다(D220)"),
    ("수납완료일시", "collection_completed_at", "", "", "일시", "", "", "수납이 완료된 일시. 결제가 승인(가상계좌는 입금)된 때와 같다. 완료되지 않았으면 비어 있다(D238, Medusa PaymentCollection.completed_at)"),
    ("수납취소일시", "collection_canceled_at", "", "", "일시", "", "", "수납을 취소한 일시(입금 전 주문 취소, 교환 철회). 취소되지 않았으면 비어 있다. 기한만료된 때는 납부기한일시·주문 결제기한으로 안다(D238)"),
    worker("작업자번호", "worker_id", "추가 수납을 만든 관리자의 번호. 고객 주문이나 시스템이 만들었으면 비어 있다(D220)"),
])

table("payment", "결제", "핵심(대상).\n결제하기를 누를 때마다 생기는 결제 시도 1건.\n실패하거나 취소해도 남고, 진행 중이거나 성공한 결제는 결제수납마다 하나다.\n적립금으로 전액 내면 생기지 않는다.\n삭제하지 않는다(D138, D140, D145, D219)", [
    pk("결제번호", "payment_id", "결제 시도를"),
    ("결제수납번호", "payment_collection_id", "FK", "Y", "번호", "", "payment_collection.payment_collection_id", "이 결제로 내는 받을 돈(결제수납)의 번호. 주문은 결제수납을 거쳐 찾는다. 다시 시도하면 같은 수납에 줄이 늘어난다(D219)"),
    ("결제요청키", "payment_request_key", "UK", "Y", "식별키", "", "", "시도마다 우리가 만드는 무작위 키. 대행사에 주문 식별값으로 보내고 두 번 처리되지 않게 막는다(PAY-05)"),
    ("결제대행사상점번호", "payment_provider_merchant_id", "FK", "Y", "번호", "", "payment_provider_merchant.payment_provider_merchant_id", "결제를 요청한 대행사 상점(MID). 결제 요청 일시에 쓰던 상점이며 취소·조회도 이 상점으로 한다(D244)"),
    ("대행사결제키", "provider_payment_key", "UK", "", "외부키", "", "", "대행사가 부여한 결제 번호. 대행사에 전달되기 전에는 비어 있다"),
    ("결제수단코드", "payment_method_code", "", "Y", "코드", "", "code(PAY_METHOD)", "고른 결제수단. CARD 카드, TRANSFER 계좌이체, VIRTUAL_ACCOUNT 가상계좌, KAKAOPAY, TOSSPAY, PAYCO, NAVERPAY 중 하나. 결제창에서 고객이 바꿀 수 있어 승인 응답의 실제 수단으로 고침(D285)"),
    ("결제상태코드", "payment_status_code", "", "Y", "코드", "'READY'", "code(PAY_STATUS)", "현재 상태. READY 준비, IN_PROGRESS 승인중, WAITING_DEPOSIT 입금대기, PAID 완료, PARTIAL_CANCELED 일부취소, CANCELED 전체취소, FAILED 실패, EXPIRED 기한만료, VOIDED 입금전취소 중 하나"),
    ("에스크로여부", "is_escrow", "", "Y", "여부", "false", "", "에스크로로 결제했으면 true. 계좌이체·가상계좌에서 고객이 고른다. 추가 결제(수납사유가 ORDER가 아님)는 에스크로를 쓰지 않는다(PAY-09, D222)"),
    ("대행사에스크로키", "provider_escrow_key", "", "", "외부키", "", "", "대행사가 에스크로 거래에 붙인 번호. 에스크로가 아니거나 아직 거래가 열리지 않았으면(가상계좌 입금 전) 비어 있다(D174)"),
    ("에스크로상태코드", "escrow_status_code", "", "", "코드", "", "code(ESCROW_STAT)", "대행사가 알려 준 에스크로 진행 상태. IN_PROGRESS 진행, CANCEL_REQUESTED 취소요청, CONFIRMED 구매확정, CANCELED 취소 중 하나. 에스크로키가 없으면 비어 있다(D174)"),
    ("에스크로확정일시", "escrow_confirmed_at", "", "", "일시", "", "", "고객이 대행사에서 구매를 확정한 일시. 우리 쇼핑몰의 구매확정과 따로 남긴다. 에스크로가 아니거나 확정 전이면 비어 있다(D161, D174)"),
    ("결제요청금액", "requested_payment_amount", "", "Y", "금액", "", "", "대행사에 결제를 요청한 금액(원). 결제수납의 수납금액과 같다(주문 결제이면 주문의 결제예정금액). 예: 397600(D219)"),
    ("결제승인금액", "approved_payment_amount", "", "", "금액", "", "", "대행사가 승인한 금액(원). 즉시할인을 빼기 전 금액이며 승인되지 않았으면 비어 있다(토스 문서: 카드 금액에 즉시할인 포함, Q111)"),
    ("즉시할인금액", "instant_discount_amount", "", "Y", "금액", "0", "", "카드사·은행이 바로 깎아 준 금액(원). 없으면 0(D152)"),
    ("취소합계금액", "canceled_total_amount", "", "Y", "금액", "0", "", "완료한 취소 금액의 합(원). 없으면 0(D148)"),
    ("부분취소가능여부", "is_partial_cancelable", "", "", "여부", "", "", "대행사가 알려 준 일부 취소 가능 여부. false이면 전체 취소만 된다(예: 구매확정 전 에스크로, RFD-17). 승인되지 않았으면 비어 있다(토스 isPartialCancelable, D180)"),
    ("결제은행코드", "payment_bank_code", "", "", "코드", "", "code(BANK)", "계좌이체한 은행. 계좌이체가 아니면 비어 있다(D140)"),
    ("결제요청일시", "payment_requested_at", "", "Y", "일시", "now()", "", "결제하기를 누른 일시"),
    ("결제승인일시", "payment_approved_at", "", "", "일시", "", "", "대행사가 승인한 일시. 가상계좌는 입금된 일시. 승인되지 않았으면 비어 있다"),
    ("결제실패일시", "payment_failed_at", "", "", "일시", "", "", "결제가 실패한 일시. 실패하지 않았으면 비어 있다(D172)"),
    ("결제만료일시", "payment_expired_at", "", "", "일시", "", "", "기한이 지나 기한만료로 바뀐 일시. 기한만료가 아니면 비어 있다(D172)"),
    ("결제실패코드", "payment_failure_code", "", "", "외부키", "", "", "대행사가 준 실패 코드. 실패하지 않았으면 비어 있다"),
    ("결제실패내용", "payment_failure_content", "", "", "내용", "", "", "대행사가 준 실패 이유(예: 한도 초과). 실패하지 않았으면 비어 있다"),
    ("매출전표주소", "sales_slip_url", "", "", "URL", "", "", "고객이 매출전표를 보는 주소(PAY-10). 없으면 비어 있다"),
    ("결제접속IP주소", "payment_ip_address", "", "", "IP주소", "", "", "결제하기를 누른 고객의 IP 주소(IPv4·IPv6). 의심 결제를 보류할 근거로 쓴다. 개인정보라 결제요청일시 + 90일이 지나거나 탈퇴·동의 철회하면 비운다(90일은 제안값, D245)"),
])

table("payment_policy", "결제정책", "핵심(업무규칙).\n결제수단마다 적용하는 결제 기한.\n바꿀 때 고치지 않고 적용 시작 일시를 정해 새 줄을 추가하므로 예전 기준이 남는다.\n다른 테이블과 선으로 잇지 않고 수단과 일시로 찾는다(D138, D147)", [
    pk("결제정책번호", "payment_policy_id", "결제정책을"),
    ("결제수단코드", "payment_method_code", "", "Y", "코드", "", "code(PAY_METHOD)", "이 기한을 적용하는 결제수단"),
    ("정책시작일시", "policy_start_at", "", "Y", "일시", "", "", "이 기준을 적용하기 시작하는 일시. 결제기한분수는 주문한 일시, 입금기한분수는 발급한 일시로 찾는다"),
    ("결제기한분수", "payment_limit_minute_count", "", "Y", "수량", "", "", "주문한 뒤 결제를 마치거나 가상계좌를 발급할 때까지의 시간(분). 처음 값은 30(D166)"),
    ("입금기한분수", "deposit_limit_minute_count", "", "", "수량", "", "", "가상계좌를 발급한 뒤 입금할 때까지의 시간(분). 가상계좌만 필수이고 처음 값은 1440. 그 밖의 수단은 비어 있다(D166)"),
])

table("payment_provider_merchant", "결제대행사상점", "핵심(업무주체).\n결제 대행사와 계약한 상점 1곳: 대행사와 대행사가 준 상점아이디(MID), 새 결제를 받는 기간.\n대행사나 상점아이디가 바뀌면 고치지 않고 새 줄을 더하므로, 예전 결제는 예전 상점으로 취소·조회한다.\n비밀키는 저장하지 않는다(.env, D179). 새 결제를 받는 상점은 한 번에 하나다(D244)", [
    pk("결제대행사상점번호", "payment_provider_merchant_id", "대행사 상점을"),
    ("결제대행사코드", "payment_provider_code", "", "Y", "코드", "", "code(PAY_PROVIDER)", "상점을 연 대행사. 지금은 TOSS_PAYMENTS 토스페이먼츠"),
    ("대행사상점아이디", "provider_merchant_code", "", "Y", "외부키", "", "", "대행사가 발급한 상점아이디(토스 Payment 객체의 mId)"),
    ("상점사용시작일시", "merchant_start_at", "", "Y", "일시", "", "", "이 상점으로 새 결제를 받기 시작한 일시"),
    ("상점사용종료일시", "merchant_end_at", "", "", "일시", "", "", "새 결제를 그만 받은 일시. 지금 쓰는 상점이면 비어 있다. 끝난 뒤에도 예전 결제의 취소·조회에는 쓴다"),
])

table("payment_card", "결제카드", "파생(상세).\n카드로 승인된 결제의 카드 정보.\n결제와 1:1이며 간편결제를 카드로 낸 때도 생길 수 있다.\n카드번호 전체·CVC·비밀번호는 저장하지 않는다(D137, D140)", [
    pk11("카드로 낸 결제"),
    ("카드사코드", "card_company_code", "", "Y", "코드", "", "code(CARD_COMPANY)", "카드를 발급한 회사"),
    ("카드종류코드", "card_type_code", "", "", "코드", "", "code(CARD_TYPE)", "CREDIT 신용, DEBIT 체크, GIFT 기프트 중 하나. 대행사가 알려 주지 않으면 비어 있다(D152)"),
    ("카드결제금액", "card_paid_amount", "", "Y", "금액", "", "", "카드로 낸 금액(원). 간편결제를 나눠 내면 카드 몫만(D152)"),
    ("가린카드번호", "masked_card_number", "", "Y", "가린번호", "", "", "가운데를 가린 카드번호(예: 1234-****-****-5678). 개인정보를 파기하면 숫자를 모두 *로 바꾼다(D184)"),
    ("할부개월수", "installment_month_count", "", "Y", "수량", "0", "", "할부 개월 수. 일시불은 0"),
    ("무이자할부여부", "is_interest_free", "", "Y", "여부", "false", "", "무이자 할부이면 true"),
    ("카드승인번호", "card_approval_number", "", "Y", "외부키", "", "", "카드사가 준 승인번호. 관리자가 결제를 찾을 때 사용한다(PAY-14)"),
])

table("payment_virtual_account", "결제가상계좌", "파생(상세).\n발급한 가상계좌와 입금 기한.\n결제와 1:1이며 계좌번호·입금자명은 암호화하고 분리보관·파기하면 비운다.\n기한 안에 입금하지 않으면 결제는 기한만료가 된다(D140, D142, D151)", [
    pk11("가상계좌로 낸 결제"),
    ("가상계좌은행코드", "virtual_account_bank_code", "", "Y", "코드", "", "code(BANK)", "가상계좌를 발급한 은행"),
    ("가상계좌번호", "virtual_account_number", "", "", "암호문", "", "", "발급된 계좌번호(암호화). 발급할 때 필수이며 분리보관·파기하면 비운다"),
    ("입금자명", "depositor_name", "", "", "암호문", "", "", "입금한 사람의 이름(암호화). 입금 전이거나 비웠으면 비어 있다"),
    ("입금기한일시", "deposit_expires_at", "", "Y", "일시", "", "", "입금해야 하는 일시. 발급할 때 주문의 결제기한도 이 값으로 늦춘다(D142)"),
    ("입금일시", "deposited_at", "", "", "일시", "", "", "입금된 일시. 입금 전이면 비어 있다"),
])

table("payment_easy", "결제간편", "파생(상세).\n간편결제의 금액.\n결제와 1:1이며 어느 간편결제인지는 결제의 결제수단으로 안다.\n카드로 낸 몫은 결제카드에 있다(D140, D151)", [
    pk11("간편결제로 낸 결제"),
    ("간편결제실결제금액", "easy_payment_paid_amount", "", "Y", "금액", "0", "", "간편결제사의 머니·포인트로 낸 금액(원). 카드로만 냈으면 0"),
    ("간편결제할인금액", "easy_payment_discount_amount", "", "Y", "금액", "0", "", "간편결제사가 할인한 금액(원). 없으면 0"),
])

table("refund", "환불", "핵심(행위).\n고객에게 돌려줄 돈 1건: 어느 주문의 무엇을, 얼마를 빼고 얼마를 돌려주는지.\n실제로 돈을 돌려주는 일은 결제취소가 하고, 결제취소가 이 환불을 가리킨다.\n반품 신청·회수·검수는 주문·배송 영역에 있다(D182, D185)", [
    pk("환불번호", "refund_id", "환불을"),
    ("주문번호", "order_id", "FK", "Y", "번호", "", "orders.order_id", "환불하는 주문의 번호"),
    ("반품요청번호", "return_request_id", "FK", "", "번호", "", "return_request.return_request_id", "반품·교환으로 돌려주는 돈이면 그 반품요청의 번호. 출고 전 취소·품절이면 비어 있다. 반품도착일시부터 환불 기한을 센다(D197)"),
    ("환불사유코드", "refund_reason_code", "", "Y", "코드", "", "code(PAY_CANCEL_RSN)", "CUSTOMER 고객 변심, OUT_OF_STOCK 품절, RETURN 반품(불량·오배송 포함) 등. 결제취소 사유와 같은 코드"),
    ("환불상품금액", "refund_item_total_amount", "", "Y", "금액", "", "", "돌려줄 주문상품 몫의 합(원). 환불상품 금액의 합과 같다(RFD-07)"),
    ("배송비환불금액", "delivery_fee_refund_amount", "", "Y", "금액", "0", "", "함께 돌려주는 배송비(원). 출고 전 전체 취소·품절·광고와 다른 상품이면 낸 배송비. 결국 모두 취소·반품되면 앞 환불에서 뺀 처음 배송비도 여기에 더해 돌려준다(D312). 없으면 0(D185, 환불_설계방법.md 7번 Magento shipping_amount 등)"),
    ("반품배송비차감금액", "return_delivery_fee_deduction_amount", "", "Y", "금액", "0", "", "변심 반품이면 빼는 반품 배송비(원). 광고와 다르면 0(RFD-07, RFD-18)"),
    ("처음배송비차감금액", "initial_delivery_fee_deduction_amount", "", "Y", "금액", "0", "", "일부를 돌려받아 무료 배송 기준이 깨지면 빼는 처음 배송비(원). 손님 사정일 때만 뺀다: 주문 취소는 사유가 단순변심·기타, 반품은 책임코드가 CUSTOMER. 품절 등 가게 사정이나 책임이 SELLER면 0. 한 주문에서 이미 뺀 만큼은 다시 빼지 않는다(D177, RFD-07, D296, D312)"),
    ("지연배상금액", "delay_compensation_amount", "", "Y", "금액", "0", "", "환불 기한을 넘긴 날수만큼 연 15%로 계산해 더 돌려주는 돈(원). 없으면 0(RFD-09)"),
    ("환불금액", "refund_amount", "", "Y", "금액", "", "", "실제로 돌려줄 돈(원) = 환불상품금액 + 배송비환불 − 두 차감 + 지연배상금. 적립금 몫은 돈으로 돌려주지 않고 적립금변동이력(USE_CNCL·EARN_CNCL)으로 처리(RFD-11, D323)"),
    ("환불기한일시", "refund_due_at", "", "Y", "일시", "", "", "돌려받은 날(보내지 않았으면 철회한 날)부터 3영업일(RFD-08)"),
    ("환불상태코드", "refund_status_code", "", "Y", "코드", "'REQUESTED'", "code(REFUND_STAT)", "REQUESTED 요청, IN_PROGRESS 처리중, DONE 완료, FAILED 실패 중 하나"),
    ("환불은행코드", "refund_bank_code", "", "", "코드", "", "code(BANK)", "가상계좌 결제를 돌려줄 고객 계좌의 은행. 카드·간편결제는 결제취소로 바로 돌려주므로 비어 있고, 에스크로 고객 취소 요청(계좌는 토스가 받음)이거나 계좌를 비웠어도 비어 있다(RFD-01, RFD-10, 토스 refundReceiveAccount, D190)"),
    ("환불계좌번호", "refund_account_number", "", "", "암호문", "", "", "돌려줄 고객 계좌번호(암호화). 가상계좌 결제가 아니거나, 환불을 마치고 90일이 지나 비웠으면 비어 있다(RFD-01, RFD-16, 조건 151)"),
    ("환불예금주명", "refund_account_holder_name", "", "", "암호문", "", "", "돌려줄 계좌의 예금주(암호화). 가상계좌 결제가 아니거나, 환불을 마치고 90일이 지나 비웠으면 비어 있다(RFD-01, RFD-16, 조건 151)"),
    ("환불요청일시", "refund_requested_at", "", "Y", "일시", "now()", "", "환불을 만든 일시"),
    ("환불완료일시", "refund_completed_at", "", "", "일시", "", "", "돈을 모두 돌려준 일시. 완료되기 전이면 비어 있다"),
    worker("작업자번호", "worker_id", "환불을 만든 관리자의 번호. 고객 취소나 시스템이 만들었으면 비어 있다"),
])

table("refund_item", "환불상품", "파생(상세).\n환불 1건에서 돌려주는 주문상품과 수량, 그 몫의 금액.\n쿠폰을 나눠 쓴 주문은 그 상품의 쿠폰 몫만큼 덜 돌려준다(RFD-12, D185)", [
    ("환불번호", "refund_id", "PK,FK", "Y", "번호", "", "refund.refund_id", "이 상품을 돌려주는 환불의 번호"),
    ("주문상품번호", "order_item_id", "PK,FK", "Y", "번호", "", "order_item.order_item_id", "돌려주는 주문상품의 번호"),
    ("환불수량", "refund_quantity", "", "Y", "수량", "", "", "돌려주는 수량. 주문 수량에서 이미 돌려준 수량을 뺀 것보다 많을 수 없다"),
    ("환불상품몫금액", "refund_item_amount", "", "Y", "금액", "", "", "이 상품·수량의 결제 몫(원). 쿠폰·할인을 나눠 뺀 뒤의 금액(RFD-12)"),
])

table("payment_cancel", "결제취소", "파생(상세).\n결제의 전체·일부 취소를 대행사에 요청한 기록과 결과.\n여러 번 나눠 취소하면 줄이 늘고, 실패해도 남는다.\n환불 금액 계산은 환불이 하고, 반품 절차는 주문·배송 영역에 있다(D138, D140, D146, D185)", [
    pk("결제취소번호", "payment_cancel_id", "결제 취소를"),
    pay("취소하는 결제의 번호"),
    ("환불번호", "refund_id", "FK", "", "번호", "", "refund.refund_id", "이 취소가 돌려주는 환불의 번호. 금액이 달라 바로 취소하거나 대행사가 직접 취소했으면 비어 있다(D185)"),
    ("취소요청키", "cancel_request_key", "UK", "", "식별키", "", "", "우리가 만드는 무작위 키. 같은 취소를 두 번 처리하지 않게 막는다. 대행사가 직접 취소했으면 비어 있다(D152)"),
    ("대행사취소거래키", "provider_cancel_key", "", "", "외부키", "", "", "대행사가 취소에 부여한 번호. 완료되기 전이면 비어 있다"),
    ("취소금액", "cancel_amount", "", "Y", "금액", "", "", "취소한 금액(원). 예: 79200"),
    ("취소후남은금액", "remaining_amount", "", "", "금액", "", "", "이 취소 뒤에 남은 결제 금액(원). 완료되기 전이면 비어 있다(D137, D152)"),
    ("취소즉시할인금액", "canceled_instant_discount_amount", "", "", "금액", "", "", "이 취소로 함께 취소된 카드사·은행 즉시할인 금액(원). 없으면 0, 완료되기 전이면 비어 있다(토스 cardDiscountAmount·transferDiscountAmount, D180)"),
    ("취소간편결제할인금액", "canceled_easy_payment_discount_amount", "", "", "금액", "", "", "이 취소로 함께 취소된 간편결제사 포인트·쿠폰 할인 금액(원). 없으면 0, 완료되기 전이면 비어 있다(토스 easyPayDiscountAmount, D180)"),
    ("취소상태코드", "cancel_status_code", "", "Y", "코드", "'REQUESTED'", "code(CANCEL_STATUS)", "REQUESTED 요청, DONE 완료, FAILED 실패 중 하나"),
    ("가상계좌환불상태코드", "virtual_account_refund_status_code", "", "", "코드", "", "code(VA_REFUND_STAT)", "입금된 가상계좌를 취소해 고객 계좌로 보낼 때 대행사가 알려 준 상태. PENDING 처리중, FAILED 실패, PARTIAL_FAILED 일부실패, COMPLETED 완료. 그 밖이면 비어 있다(토스 refundStatus, D185)"),
    ("취소사유코드", "cancel_reason_code", "", "Y", "코드", "", "code(PAY_CANCEL_RSN)", "CUSTOMER 고객취소, OUT_OF_STOCK 품절, LATE_PAYMENT 기한뒤입금, AMOUNT_MISMATCH 금액불일치, FRAUD 의심결제, PROVIDER 대행사취소, RETURN 반품, ETC 기타 중 하나"),
    ("취소사유내용", "cancel_reason_content", "", "", "내용", "", "", "취소 사유의 자세한 설명. 없으면 비어 있다"),
    ("취소주체코드", "cancel_actor_code", "", "Y", "코드", "", "code(CHANGE_ACTOR)", "취소한 쪽. CUSTOMER 고객, ADMIN 관리자, SYSTEM 시스템, PROVIDER 대행사 중 하나"),
    worker("작업자번호", "worker_id", "취소한 관리자의 번호. 관리자가 아니면 비어 있다"),
    ("취소요청일시", "cancel_requested_at", "", "Y", "일시", "now()", "", "취소를 요청한 일시. 환급 3영업일을 확인하는 기준은 환불 영역에서 정한다"),
    ("취소완료일시", "cancel_completed_at", "", "", "일시", "", "", "대행사가 취소를 마친 일시. 완료되기 전이면 비어 있다"),
    ("취소시도횟수", "cancel_attempt_count", "", "Y", "수량", "1", "", "대행사에 취소를 요청한 횟수. 실패해 다시 시도하면 늘어난다"),
    ("취소실패코드", "cancel_failure_code", "", "", "외부키", "", "", "마지막 실패 코드. 실패한 적이 없으면 비어 있다"),
    ("취소실패내용", "cancel_failure_content", "", "", "내용", "", "", "마지막 실패 이유. 실패한 적이 없으면 비어 있다"),
])

table("payment_hold", "결제보류", "파생(이력).\n의심 결제를 관리자가 보류하고 푼 기록.\n보류할 때마다 1줄이며 해제하면 같은 줄에 채운다.\n풀리지 않은 보류가 있으면 그 주문을 출고하지 않는다(D138, D146)", [
    pk("결제보류번호", "payment_hold_id", "결제 보류를"),
    pay("보류한 결제의 번호"),
    ("보류일시", "held_at", "", "Y", "일시", "now()", "", "보류한 일시"),
    worker("보류작업자번호", "hold_worker_id", "보류한 관리자의 번호", "Y"),
    ("보류사유내용", "hold_reason_content", "", "Y", "내용", "", "", "보류한 이유(예: 도난 카드 의심)"),
    ("보류해제일시", "hold_released_at", "", "", "일시", "", "", "보류를 푼 일시. 보류 중이면 비어 있다"),
    worker("해제작업자번호", "release_worker_id", "보류를 푼 관리자의 번호. 보류 중이거나 전액 취소로 시스템이 풀었으면 비어 있다(D157)"),
    ("해제사유내용", "release_reason_content", "", "", "내용", "", "", "보류를 푼 이유. 보류 중이면 비어 있다"),
])

table("payment_provider_notification", "결제대행사통지", "파생(상세).\n결제 대행사가 보낸 통지의 원문과 처리 결과.\n같은 통지가 또 오면 줄을 늘리지 않고 받은 횟수만 늘린다.\n맞는 결제를 못 찾아도 남기며 원문은 기한(처음 90일) 뒤 비운다(D141, D148, D150)", [
    pk("결제대행사통지번호", "payment_provider_notification_id", "통지를"),
    ("결제번호", "payment_id", "FK", "", "번호", "", PID, "통지와 맞는 결제의 번호. 찾지 못했으면 비어 있다"),
    ("결제대행사상점번호", "payment_provider_merchant_id", "FK", "Y", "번호", "", "payment_provider_merchant.payment_provider_merchant_id", "통지를 보낸 대행사 상점(통지 원문의 상점아이디로 찾음, D244)"),
    ("통지식별키", "notification_key", "", "Y", "외부키", "", "", "대행사가 준 통지 번호. 없으면 원문을 해시한 값(D152)"),
    ("통지유형코드", "notification_type_code", "", "Y", "코드", "", "code(NOTI_TYPE)", "PAYMENT 결제(토스 PAYMENT_STATUS_CHANGED, 국내 결제의 취소도 이것으로 옴), DEPOSIT 입금(DEPOSIT_CALLBACK), ESCROW 에스크로거래(escrow.changed), ESCROW_DELIVERY 에스크로배송(delivery.changed), ETC 기타 중 하나(D183)"),
    ("통지원문", "notification_raw_text", "", "", "긴암호문", "", "", "받은 글 전체(암호화). 예정일이 지나거나 탈퇴·동의 철회하면 비운다"),
    ("통지수신일시", "notification_received_at", "", "Y", "일시", "now()", "", "처음 받은 일시"),
    ("통지수신횟수", "notification_received_count", "", "Y", "수량", "1", "", "같은 통지를 받은 횟수"),
    ("통지처리상태코드", "notification_status_code", "", "Y", "코드", "'RECEIVED'", "code(NOTI_STATUS)", "RECEIVED 받음, DONE 처리, FAILED 실패, UNMATCHED 결제없음 중 하나"),
    ("통지처리일시", "notification_processed_at", "", "", "일시", "", "", "처리를 마친 일시. 처리 전이면 비어 있다"),
    ("처리실패내용", "process_failure_content", "", "", "내용", "", "", "처리하지 못한 이유. 실패하지 않았으면 비어 있다"),
    ("원문파기예정일시", "raw_text_destroy_due_at", "", "Y", "일시", "", "", "원문을 비울 일시. 받은 일시 + 90일(90일은 제안값, D148)"),
])

table("payment_provider_request", "결제대행사요청", "파생(이력).\n우리가 결제 대행사에 보낸 요청 1건과 받은 응답: 결제 승인, 결제 취소, 결과 재조회, 가상계좌 발급.\n보낼 때마다 1줄이며 응답을 못 받아도 남긴다. 응답이 없으면 재조회로 결과를 확정한다(PAY-06).\n원문은 기한(처음 90일) 뒤 비운다(D242)", [
    pk("결제대행사요청번호", "payment_provider_request_id", "대행사 요청을"),
    pay("요청한 결제의 번호"),
    ("결제취소번호", "payment_cancel_id", "FK", "", "번호", "", "payment_cancel.payment_cancel_id", "취소 요청일 때 그 결제취소의 번호. 다른 요청이면 비어 있다"),
    ("대행사요청유형코드", "provider_request_type_code", "", "Y", "코드", "", "code(PROVIDER_REQUEST_TYPE)", "APPROVE 결제 승인, CANCEL 결제 취소, VOID 입금 전 취소(가상계좌 닫기, D288), LOOKUP 결과 재조회, VIRTUAL_ACCOUNT 가상계좌 발급 중 하나(D242: 현금영수증·에스크로 배송 요청은 넣지 않음)"),
    ("대행사요청원문", "provider_request_raw_text", "", "", "긴암호문", "", "", "보낸 글 전체(암호화). 예정일이 지나거나 탈퇴·동의 철회하면 비운다"),
    ("대행사응답원문", "provider_response_raw_text", "", "", "긴암호문", "", "", "받은 글 전체(암호화). 응답을 못 받았거나 원문을 비웠으면 비어 있다"),
    ("대행사응답코드", "provider_response_code", "", "", "코드", "", "", "대행사가 준 결과 코드(대행사 값을 그대로, 코드 사전에 넣지 않음). 성공했거나 응답을 못 받았으면 비어 있다"),
    ("대행사요청결과코드", "provider_request_result_code", "", "Y", "코드", "", "code(PROVIDER_REQUEST_RESULT)", "SUCCESS 성공, FAILED 실패, NO_RESPONSE 응답 없음 중 하나"),
    ("대행사요청일시", "provider_requested_at", "", "Y", "일시", "now()", "", "요청을 보낸 일시"),
    ("대행사응답일시", "provider_responded_at", "", "", "일시", "", "", "응답을 받은 일시. 응답을 못 받았으면 비어 있다"),
    ("원문파기예정일시", "raw_text_destroy_due_at", "", "Y", "일시", "", "", "원문을 비울 일시. 요청 일시 + 90일(통지와 같음, D148)"),
])

table("cash_receipt", "현금영수증", "파생(상세).\n현금영수증 발급 1건 또는 취소 1건.\n다시 발급하거나 일부 취소하면 줄이 늘고, 취소 줄은 원래 영수증을 가리킨다.\n발급번호는 가린 값만 저장한다(D141, D147, D148)", [
    pk("현금영수증번호", "cash_receipt_id", "현금영수증을"),
    pay("영수증을 발급한 결제의 번호"),
    ("결제취소번호", "payment_cancel_id", "FK", "", "번호", "", "payment_cancel.payment_cancel_id", "결제 취소 때문에 영수증을 취소했으면 그 취소의 번호. 아니면 비어 있다"),
    ("원현금영수증번호", "origin_cash_receipt_id", "FK", "", "번호", "", "cash_receipt.cash_receipt_id", "취소 줄이면 원래 영수증의 번호. 발급 줄이면 비어 있다"),
    ("현금영수증요청키", "cash_receipt_request_key", "UK", "", "식별키", "", "", "우리가 만드는 무작위 키. 같은 발급·취소를 두 번 처리하지 않게 막는다. 대행사가 결제와 함께 처리했으면 비어 있다(D157)"),
    ("현금영수증용도코드", "cash_receipt_purpose_code", "", "Y", "코드", "", "code(RECEIPT_PURPOSE)", "INCOME 소득공제, EXPENSE 지출증빙 중 하나"),
    ("현금영수증발급구분코드", "cash_receipt_issue_type_code", "", "Y", "코드", "", "code(RECEIPT_TYPE)", "ISSUE 발급, CANCEL 취소 중 하나. 배송문제의 issue_type_code(문제유형)와 이름이 겹쳐 현금영수증 단어를 붙임(D241)"),
    ("가린발급번호", "masked_issue_number", "", "Y", "가린번호", "", "", "가운데를 가린 휴대전화·사업자번호(예: 010-****-5678). 개인정보를 파기하면 숫자를 모두 *로 바꾼다(D184)"),
    ("현금영수증금액", "cash_receipt_amount", "", "Y", "금액", "", "", "발급하거나 취소한 금액(원)"),
    ("현금영수증상태코드", "cash_receipt_status_code", "", "Y", "코드", "'REQUESTED'", "code(RECEIPT_STATUS)", "REQUESTED 요청, DONE 완료, FAILED 실패 중 하나"),
    ("대행사영수증키", "provider_receipt_key", "", "", "외부키", "", "", "대행사가 영수증에 부여한 번호. 없으면 비어 있다"),
    ("국세청승인번호", "tax_approval_number", "", "", "외부키", "", "", "발급을 확인하는 승인번호. 완료되기 전이면 비어 있다"),
    ("현금영수증주소", "cash_receipt_url", "", "", "URL", "", "", "고객이 영수증을 보는 주소. 없으면 비어 있다(D152)"),
    ("발급요청일시", "issue_requested_at", "", "Y", "일시", "now()", "", "발급이나 취소를 요청한 일시"),
    ("발급완료일시", "issue_completed_at", "", "", "일시", "", "", "발급이나 취소가 끝난 일시. 완료되기 전이면 비어 있다"),
    ("발급실패코드", "issue_failure_code", "", "", "외부키", "", "", "대행사가 준 실패 코드. 실패하지 않았으면 비어 있다(D157)"),
    ("발급실패내용", "issue_failure_content", "", "", "내용", "", "", "발급이나 취소에 실패한 이유. 실패하지 않았으면 비어 있다"),
])

table("payment_archive", "결제분리보관", "파생(상세).\n탈퇴하거나 동의를 철회한 사람의 가상계좌번호·입금자명을 따로 보존하는 곳.\n주문을 분리보관할 때 함께 옮기고 결제가상계좌에서는 비운다.\n보존기한이 지나면 삭제한다(5년, 시작일은 법 확인 필요, D146)", [
    pk11("정보를 분리한 결제"),
    ("보관사유코드", "archive_reason_code", "", "Y", "코드", "", "code(ARCHIVE_RSN)", "WITHDRAWN 탈퇴, CONSENT_REVOKED 동의철회 중 하나"),
    ("보관일시", "archived_at", "", "Y", "일시", "now()", "", "이곳으로 옮긴 일시"),
    ("보존기한일자", "retention_until_date", "", "Y", "일자", "", "", "파기할 날짜. 같은 주문의 주문분리보관과 같다"),
    ("가상계좌번호", "virtual_account_number", "", "Y", "암호문", "", "", "옮긴 계좌번호(암호화)"),
    ("입금자명", "depositor_name", "", "", "암호문", "", "", "옮긴 입금자 이름(암호화). 입금하지 않았으면 비어 있다"),
])

# 무결성(D154, 조건 85~134)과 인덱스(Q74)
CHECKS = {
    "payment_collection": [
        ('FK', 'order_id', '208. 결제수납의 주문은 주문 표에 있어야 함(D220)'),
        ('FK', 'return_request_id', '209. 반품요청 번호는 반품요청 표에 있어야 함(D220)'),
        ('UK', 'order_id', '210. 수납사유가 ORDER인 줄은 주문마다 하나(함수 인덱스, D220)'),
        ('CHECK', 'collection_amount', '211. 수납금액 1 이상'),
        ('CHECK', 'collection_reason_code, return_request_id, collection_due_at', '212. 반품요청번호는 EXCHANGE_DELIVERY일 때만 필수이고 그 밖이면 빈칸. 납부기한일시는 ORDER이면 빈칸, 그 밖이면 필수이고 등록일시보다 뒤(D220)'),
        ('규칙', '금액 맞춤', '213. ORDER의 수납금액 = 주문의 결제예정금액. 주문 수납이 대기일 때(결제 전) 배송지를 바꾸면 둘을 함께 고치고, 완료 뒤에는 주문 금액을 고치지 않고 EXTRA_DELIVERY 수납을 만듦. 추가배송비는 주문할 때의 배송 정책으로 다시 계산하고, 승인중·입금대기 결제가 있으면 금액이 바뀌는 변경을 막음(D285). EXCHANGE_DELIVERY의 수납금액 = 반품요청의 교환왕복배송비금액(애플리케이션, D222)'),
        ('CHECK', 'collection_status_code, collection_completed_at, collection_canceled_at', '230. 수납완료일시는 PAID일 때만, 수납취소일시는 CANCELED일 때만 값이 있음. 둘 다 등록일시 이후(D238)'),
        ('규칙', '상태 순서', '215. 대기 → 완료·취소·기한만료. 결제가 완료(가상계좌는 입금)되면 같은 트랜잭션에서 완료. 주문을 입금 전에 취소하거나 교환을 철회하면 취소, 납부기한이 지나면 기한만료(애플리케이션, D222)'),
        ('규칙', '결제 뒤 배송지 변경', '273. 결제 뒤 배송지를 바꿔 추가배송비가 늘면 배송지 변경 화면에서 바로 차액을 EXTRA_DELIVERY 수납으로 냄(카드·간편결제만, 가상계좌 제외). 납부기한 = 결제 정책의 결제기한분수. 결제가 완료되는 같은 트랜잭션에서 주문배송지를 바꿈(주문배송지는 1줄이라 되돌릴 이전 주소가 없으므로 먼저 바꾸지 않음). 결제 전 새 주소는 서버 세션에만 둠. 결제창을 닫거나 실패하면 주소는 그대로이고 수납은 기한만료. 줄면 차액을 배송비 환불로 돌려줌(부분 취소, 조건 218). 출처 없음(Claude 생각)(애플리케이션, D289)'),
        ('규칙', '안 낸 추가 결제', '216. 교환 왕복 배송비 수납이 완료되기 전에는 교환품을 출고하지 않음. 기한만료이면 교환을 취소함(배송 영역 반품요청, 애플리케이션, D220)'),
        ('규칙', '적립금·수단', '217. 적립금으로 전액 낸 주문에는 ORDER 수납을 만들지 않음(조건 98). 추가 수납은 적립금이 아닌 결제수단으로만 냄(애플리케이션, D220)'),
        ('규칙', '총 결제액', '218. 화면의 총 결제액 = 주문의 결제예정금액 + 완료된 추가 수납의 금액 합. 낸 추가 배송비를 돌려줄 때는 환불의 배송비환불금액 + 그 결제의 결제취소(애플리케이션, D222)'),
        ('규칙', '코드 컬럼', '133. 코드 컬럼은 해당 그룹에 등록된 값만(애플리케이션)'),
        ('삭제', 'payment_collection', '134. 거래 기록은 삭제 거부(RESTRICT). 분리보관만 기한 뒤 삭제'),
    ],
    "payment": [
        ('UK', 'payment_request_key', '85. payment_request_key 중복 금지'),
        ('UK', 'payment_provider_merchant_id, provider_payment_key', '86. 대행사상점 + 대행사결제키 중복 금지(비어 있으면 제외, D244)'),
        ('규칙', 'payment_provider_merchant_id', '236. 결제의 상점은 결제 요청 일시에 사용 기간 안인 상점(애플리케이션, D244)'),
        ('FK', 'payment_collection_id', '207. 결제의 결제수납은 결제수납 표에 있어야 함(D219)'),
        ('UK', 'payment_collection_id', '87. 진행 중이거나 성공한 결제(승인중·입금대기·완료·일부취소)는 결제수납마다 하나(함수 인덱스, D219)'),
        ('CHECK', '금액', '88. 요청금액 1 이상, 승인금액은 빈칸이거나 1 이상, 즉시할인·취소합계 0 이상, 즉시할인 ≤ 승인금액(승인금액이 빈칸이면 0)'),
        ('CHECK', 'approved_payment_amount, payment_approved_at', '89. 승인금액·승인일시는 완료·일부취소·전체취소이면 둘 다 필수, 그 밖이면 둘 다 빈칸. 이 세 상태와 입금대기·입금전취소이면 대행사결제키 필수'),
        ('CHECK', 'canceled_total_amount', '90. 승인금액이 있으면 취소합계 ≤ 승인금액, 없으면 취소합계 0'),
        ('CHECK', 'payment_status_code, canceled_total_amount', '91. 완료는 취소합계 0, 일부취소는 0보다 크고 승인금액보다 작음, 전체취소는 승인금액과 같음. 입금대기·입금전취소는 가상계좌만'),
        ('CHECK', 'payment_bank_code', '92. 결제은행코드는 계좌이체일 때만'),
        ('CHECK', 'is_escrow', '93. 에스크로는 계좌이체·가상계좌일 때만'),
        ('CHECK', 'is_partial_cancelable', '141. 부분취소가능여부는 승인금액이 있으면 필수, 없으면 빈칸. false이면 일부취소 상태가 될 수 없음(D180)'),
        ('CHECK', 'provider_escrow_key, escrow_status_code, escrow_confirmed_at', '139. 에스크로가 아니면 세 칸 모두 빈칸. 에스크로키와 상태는 둘 다 있거나 둘 다 빈칸. 확정일시는 구매확정일 때만 필수이고 승인일시 이후(D174)'),
        ('규칙', '에스크로 상태', '140. 에스크로 상태는 대행사 통지로 바꾸며, 통지가 도착한 순서가 아니라 통지 안의 상태로 판단(D174)(애플리케이션)'),
        ('CHECK', 'payment_failed_at, payment_expired_at', '138. 실패일시는 실패일 때만, 만료일시는 기한만료일 때만 필수이고 그 밖이면 빈칸. 둘 다 요청일시 이후(D172)'),
        ('CHECK', 'payment_approved_at, 실패 이유', '94. 승인일시 ≥ 요청일시. 실패 상태이면 실패코드나 실패내용 중 하나 필수, 그 밖이면 둘 다 빈칸'),
        ('규칙', '승인 전 확인', '95. 승인 전에 결제수납의 기한(주문 결제는 주문의 결제기한, 추가 결제는 납부기한)과 금액(요청금액 = 수납금액)을 확인. 승인금액이 요청금액과 다르면 바로 취소(애플리케이션, D219)'),
        ('규칙', '기한과 겹침', '96. 기한과 결제가 겹치면 주문 줄을 잠그고 먼저 처리된 쪽을 따름. 취소된 주문에 돈이 들어오면 전액 취소(애플리케이션)'),
        ('규칙', '응답 끊김', '97. 응답이 끊기면 새로 요청하지 않고 대행사에 다시 조회(애플리케이션)'),
        ('규칙', '전액 적립금', '98. 전액 적립금 주문에는 결제를 만들지 않음(애플리케이션)'),
        ('규칙', '입금 전 취소', '99. 입금 전에는 주문 전체만 취소하며 상태만 입금전취소로 바꾸고 결제취소는 만들지 않음. 다만 대행사에는 계좌 정보 없이 전체 취소(VOID 요청)를 보내 가상계좌를 닫음. 열린 채 두면 늦은 입금이 생김(토스 결제 취소 가이드: 입금 전이면 일반 결제처럼 취소, 환불 계좌 필요 없음)(D151, D157, D288)(애플리케이션)'),
        ('규칙', '상태 순서', '100. 상태 순서: 준비 → 승인중 → 완료·실패, 준비 → 실패, 준비·승인중 → 입금대기 → 완료·기한만료·입금전취소, 준비·승인중 → 기한만료, 완료 → 일부취소 → 전체취소, 완료 → 전체취소, 가상계좌의 입금 오류이면 완료 → 입금대기(토스 문서, D183). 기한만료·입금전취소 → 완료는 늦은 입금·승인일 때만이며 곧바로 전액 취소(가상계좌는 환불 계좌를 받은 뒤, 조건 272). 결제창만 열고 끝내지 않은 준비 결제는 주문이 기한만료면 기한만료, 고객 취소면 실패(실패코드 ORDER_CANCELED)(애플리케이션, D285)'),
        ('규칙', '추가 결제 에스크로', '214. 수납사유가 ORDER가 아닌 결제는 에스크로 false(토스 에스크로는 상품마다 배송을 등록해야 함, 애플리케이션, D222)'),
        ('규칙', '에스크로 취소', '137. 에스크로 결제는 구매 확정 전에는 전체만 취소하고 일부취소로 바꾸지 않음(D161)(애플리케이션)'),
        ('규칙', 'payment_ip_address', '238. 결제요청일시 + 90일이 지나거나 탈퇴·동의 철회하면 IP를 비움. 개인정보처리방침에 수집 항목·기간을 적음(애플리케이션·운영, D245)'),
        ('CHECK', 'payment_request_key, provider_payment_key, provider_escrow_key, payment_failure_code, payment_failure_content, sales_slip_url, payment_ip_address', '130. 글자 컬럼은 NULL이 아니면 빈 글자·공백 금지(D67)'),
        ('규칙', 'payment_failure_content', '131. 사유·실패 글은 개인정보를 파기할 때 (개인정보 파기)로 바꿈. 파기할 때 = 주문을 분리보관할 때(조건 41·129)나 끝나고 5년 뒤(주문 조건 54)(애플리케이션, D235)'),
        ('규칙', '코드 컬럼', '133. 코드 컬럼은 해당 그룹에 등록된 값만(애플리케이션)'),
        ('삭제', 'payment', '134. 거래 기록은 삭제 거부(RESTRICT). 분리보관만 기한 뒤 삭제'),
    ],
    "payment_policy": [
        ('UK', 'payment_method_code, policy_start_at', '101. 결제수단 + 시작일시 중복 금지'),
        ('CHECK', 'payment_limit_minute_count, policy_start_at', '102. 결제기한분수 1 이상, 시작일시는 등록일시보다 뒤. 입금기한분수는 가상계좌만 필수(1~129600)이고 그 밖은 빈칸'),
        ('규칙', '첫 정책·수정', '103. 쇼핑몰을 열기 전에 수단 7개의 첫 정책 등록. 시작한 줄은 수정하지 않고, 시작 전 줄의 시작일시도 지난 때로 바꾸지 않음(애플리케이션)'),
        ('규칙', '코드 컬럼', '133. 코드 컬럼은 해당 그룹에 등록된 값만(애플리케이션)'),
        ('삭제', 'payment_policy', '적용한 정책은 삭제하지 않음'),
    ],
    "payment_provider_merchant": [
        ('UK', 'payment_provider_code, provider_merchant_code', '234. 대행사 + 상점아이디 중복 금지'),
        ('CHECK', 'merchant_start_at, merchant_end_at', '235. 종료일시가 있으면 종료일시 > 시작일시'),
        ('규칙', '한 번에 하나', '237. 사용 기간이 겹치는 상점 금지. 새 상점을 더할 때 지금 상점의 종료일시를 새 상점의 시작일시로 같은 트랜잭션에서 채움(애플리케이션, D244)'),
        ('CHECK', 'provider_merchant_code', '130. 글자 컬럼은 NULL이 아니면 빈 글자·공백 금지(D67)'),
        ('규칙', '코드 컬럼', '133. 코드 컬럼은 해당 그룹에 등록된 값만(애플리케이션)'),
        ('삭제', 'payment_provider_merchant', '결제·통지가 가리키면 삭제 거부(RESTRICT). 그만 쓰면 종료일시를 채움'),
    ],
    "payment_card": [
        ('CHECK', '금액, 할부, 가린 번호', '104. 카드결제금액 0 이상, 할부개월수는 0이거나 2 이상, 체크·기프트이면 할부 0, 무이자이면 할부 2개월 이상, 가린 번호에 *가 있고 보이는 숫자는 12자리 이하'),
        ('규칙', '수단별 상세', '108. 수단에 맞는 상세만 두고, 카드·간편결제는 승인할 때 한 트랜잭션에서 만듦. 승인된 카드·간편결제의 금액 합 = 승인금액(대행사를 정하면 확인)(애플리케이션)'),
        ('규칙', 'masked_card_number', '145. 가린 번호는 개인정보를 파기할 때(분리보관 조건 41·129나 5년 뒤 주문 조건 54) 숫자를 모두 *로 바꿈. 빈칸으로 두지 않아 필수·* 포함 조건(104·126)을 그대로 지킴(애플리케이션, D184)'),
        ('CHECK', 'masked_card_number, card_approval_number', '130. 글자 컬럼은 NULL이 아니면 빈 글자·공백 금지(D67)'),
        ('규칙', '코드 컬럼', '133. 코드 컬럼은 해당 그룹에 등록된 값만(애플리케이션)'),
        ('삭제', 'payment_card', '134. 거래 기록은 삭제 거부(RESTRICT). 분리보관만 기한 뒤 삭제'),
    ],
    "payment_virtual_account": [
        ('CHECK', 'deposit_expires_at', '105. 입금기한은 등록일시보다 뒤'),
        ('규칙', '가상계좌 발급', '106. 발급할 때 계좌번호 필수이며 주문 결제이면 orders.payment_expires_at을 입금기한으로 함께 바꿈(한 트랜잭션, D142). 입금기한 = 발급일시 + 입금기한분수. 추가 결제이면 입금기한 ≤ 납부기한(넘으면 납부기한으로 줄임)(애플리케이션, D222)'),
        ('규칙', '수단별 상세', '108. 수단에 맞는 상세만 두고, 카드·간편결제는 승인할 때 한 트랜잭션에서 만듦. 승인된 카드·간편결제의 금액 합 = 승인금액(대행사를 정하면 확인)(애플리케이션)'),
        ('CHECK', 'virtual_account_number, depositor_name', '130. 글자 컬럼은 NULL이 아니면 빈 글자·공백 금지(D67)'),
        ('규칙', 'virtual_account_number, depositor_name', '132. 미결제 주문 파기(30일) 때 가상계좌번호·입금자명도 비움(D151)(애플리케이션)'),
        ('규칙', '코드 컬럼', '133. 코드 컬럼은 해당 그룹에 등록된 값만(애플리케이션)'),
        ('삭제', 'payment_virtual_account', '134. 거래 기록은 삭제 거부(RESTRICT). 분리보관만 기한 뒤 삭제'),
    ],
    "payment_easy": [
        ('CHECK', '금액', '107. 금액 0 이상'),
        ('규칙', '수단별 상세', '108. 수단에 맞는 상세만 두고, 카드·간편결제는 승인할 때 한 트랜잭션에서 만듦. 승인된 카드·간편결제의 금액 합 = 승인금액(대행사를 정하면 확인)(애플리케이션)'),
        ('삭제', 'payment_easy', '134. 거래 기록은 삭제 거부(RESTRICT). 분리보관만 기한 뒤 삭제'),
    ],
    "refund": [
        ('FK', 'order_id', '146. 환불의 주문은 주문 표에 있어야 함'),
        ('FK', 'return_request_id', '202. 반품요청 번호는 반품요청 표에 있어야 함(D197)'),
        ('CHECK', '금액', '147. 금액 칸은 모두 0 이상, 환불금액 = 환불상품금액 + 배송비환불금액 − 반품배송비차감 − 처음배송비차감 + 지연배상금. 0보다 작아지면 만들지 않고 관리자에게 알림(RFD-07, D185)'),
        ('CHECK', '환불 계좌', '148. 환불은행·계좌번호·예금주는 셋 다 있거나 셋 다 빈칸. 가상계좌로 입금된 결제를 우리가 결제취소로 돌려주면 파기 전까지 셋 다 필수. 에스크로 결제를 고객이 토스에서 취소 요청해 받아 준 것이면 계좌는 고객이 토스에 적고 우리에게 보이지 않아 빈칸(애플리케이션, 토스 refundReceiveAccount·에스크로 가이드, D185, D190)'),
        ('CHECK', 'refund_status_code, refund_completed_at', '149. 완료이면 완료일시 필수이고 요청일시 이후, 아니면 빈칸. 완료이면 이 환불을 가리키는 완료 결제취소 금액의 합 = 환불금액(합은 애플리케이션, D185)'),
        ('규칙', 'initial_delivery_fee_deduction_amount, delivery_fee_refund_amount', '279. 처음 배송비는 손님 사정으로 일부만 취소·반품해 남은 상품이 무료 배송 기준 아래일 때만 빼고, 같은 주문의 앞 환불(실패 제외)에서 이미 뺀 만큼은 다시 빼지 않음. 남은 주문상품이 하나도 없게 되면 앞 환불에서 뺀 합을 배송비환불금액에 더해 돌려줌. 그래서 나눠서 반품하든 한꺼번에 반품하든 돌려받는 처음 배송비가 같음. 반품 배송비는 따로 셈(애플리케이션, D177, D296, D312)'),
        ('규칙', 'refund_due_at, delay_compensation_amount', '150. 환불기한 = 돌려받은 날(보내지 않았으면 철회한 날) + 3영업일(영업일은 토·일과 휴일 표를 뺀 날, 시각은 그대로, D285). 기한을 넘겨 돌려주면 넘긴 날수 × 환불금액 × 연 15% / 365를 지연배상금으로 더함(애플리케이션, 법 제18조 2항, 시행령 제21조의3, D185)'),
        ('규칙', 'refund_account_number, refund_account_holder_name', '151. 환불 계좌는 암호화하고 환불을 마친 날 + 90일 뒤 비움. 탈퇴하면 진행 중인 환불을 마친 뒤 곧바로 비움(애플리케이션, RFD-16, 90일은 통지 원문과 같은 제안값)'),
    ],
    "refund_item": [
        ('CHECK', 'refund_quantity, refund_item_amount', '152. 환불수량 1 이상, 환불상품몫금액 0 이상'),
        ('규칙', '수량·금액 합', '153. 한 주문상품의 환불 수량 합 ≤ 주문 수량. 환불상품몫금액 합 = 환불의 환불상품금액(애플리케이션, D185)'),
    ],
    "payment_cancel": [
        ('UK', 'cancel_request_key', '111. cancel_request_key 중복 금지'),
        ('UK', 'payment_id, provider_cancel_key', '112. 결제 + 대행사취소거래키 중복 금지'),
        ('CHECK', 'cancel_amount, cancel_attempt_count', '113. 취소금액 1 이상, 시도횟수 1 이상(대행사가 직접 취소한 줄은 0)'),
        ('CHECK', 'cancel_status_code', '114. 완료이면 완료일시·남은금액·취소할인 두 칸 필수, 아니면 빈칸. 실패이면 실패코드나 실패내용 중 하나 필수'),
        ('CHECK', 'cancel_actor_code', '115. 취소주체가 대행사이면 요청키 빈칸, 아니면 필수. 관리자이면 작업자 필수·아니면 빈칸'),
        ('규칙', '늦은 입금', '272. 기한만료·입금전취소 뒤 가상계좌에 입금되면 사유 LATE_PAYMENT로 환불을 요청 상태로 만들고, 손님 주문 화면에 환불 계좌 입력 칸을 엶. 계좌를 받으면 그 계좌로 전액 취소를 요청함(토스는 입금된 가상계좌 취소에 환불 계좌가 필수). 손님에게 알리는 문자·메일이 생기기 전에는 관리자가 연락함(애플리케이션, D288)'),
        ('규칙', '가상계좌 환불 결과', '271. 취소 응답의 가상계좌환불상태가 처리중이면 환불을 완료로 하지 않고 처리중으로 둠. 토스는 국내 가상계좌 환불 결과를 웹훅으로 알리지 않으므로(웹훅 문서, CANCEL_STATUS_CHANGED는 해외 간편결제 전용) 1시간마다 결제를 재조회(LOOKUP)해 refundStatus를 맞춤: 완료면 환불 완료, 실패·일부실패면 환불 실패(관리자가 다시 처리). 환불기한이 지나도 처리중이면 관리자 확인 대상. 취소 응답에서 처음부터 완료·실패·일부실패가 오면 재조회 결과와 똑같이 처리(완료면 환불 완료, 실패·일부실패면 환불 실패, D292). 1시간은 출처 없음(Claude 생각). 주문 조건 227의 처리중에 이것도 들어감(애플리케이션, D287)'),
        ('CHECK', 'virtual_account_refund_status_code', '154. 가상계좌환불상태는 입금된 가상계좌 결제의 취소에만, 그 밖이면 빈칸. 이 취소가 가리키는 환불에는 환불 계좌가 있어야 함(애플리케이션, D185)'),
        ('CHECK', 'canceled_instant_discount_amount, canceled_easy_payment_discount_amount', '142. 취소할인 두 칸은 0 이상. 한 결제의 완료한 취소할인 합 ≤ 결제의 즉시할인금액·간편결제할인금액(합은 애플리케이션, D180)'),
        ('규칙', 'cancel_reason_content', '143. 대행사에 취소를 요청할 때 사유내용이 비어 있으면 사유코드의 이름을 보냄. 주문 취소 사유는 단순변심 → CUSTOMER, 그 밖 → ETC + 내용(D285). 토스는 취소 사유(200자)가 필수(애플리케이션, D180)'),
        ('CHECK', 'cancel_reason_content, cancel_completed_at', '116. 사유가 기타이면 사유내용 필수. 완료일시 ≥ 요청일시'),
        ('규칙', '취소 합계', '117. 결제 줄을 잠그고 완료한 취소 + 요청 중인 취소 ≤ 승인금액을 확인. 완료하면 취소합계·결제상태를 한 트랜잭션에서 바꿈(애플리케이션)'),
        ('CHECK', 'cancel_request_key, provider_cancel_key, cancel_reason_content, cancel_failure_code, cancel_failure_content', '130. 글자 컬럼은 NULL이 아니면 빈 글자·공백 금지(D67)'),
        ('규칙', 'cancel_reason_content, cancel_failure_content', '131. 사유·실패 글은 개인정보를 파기할 때 (개인정보 파기)로 바꿈. 파기할 때 = 주문을 분리보관할 때(조건 41·129)나 끝나고 5년 뒤(주문 조건 54)(애플리케이션, D235)'),
        ('규칙', '코드 컬럼', '133. 코드 컬럼은 해당 그룹에 등록된 값만(애플리케이션)'),
        ('삭제', 'payment_cancel', '134. 거래 기록은 삭제 거부(RESTRICT). 분리보관만 기한 뒤 삭제'),
    ],
    "payment_hold": [
        ('UK', 'payment_id', '118. 풀리지 않은 보류는 결제마다 하나(함수 인덱스)'),
        ('CHECK', '해제 칸', '119. 해제일시·해제사유는 함께 있거나 함께 빈칸, 해제작업자는 해제한 줄에만(관리자가 풀었으면 필수, 시스템이면 빈칸), 해제일시 ≥ 보류일시'),
        ('규칙', '출고·전액 취소', '120. 보류 중이면 출고하지 않음. 전액 취소하면 함께 해제(애플리케이션)'),
        ('CHECK', 'hold_reason_content, release_reason_content', '130. 글자 컬럼은 NULL이 아니면 빈 글자·공백 금지(D67)'),
        ('규칙', 'hold_reason_content, release_reason_content', '131. 사유·실패 글은 개인정보를 파기할 때 (개인정보 파기)로 바꿈. 파기할 때 = 주문을 분리보관할 때(조건 41·129)나 끝나고 5년 뒤(주문 조건 54)(애플리케이션, D235)'),
        ('삭제', 'payment_hold', '134. 거래 기록은 삭제 거부(RESTRICT). 분리보관만 기한 뒤 삭제'),
    ],
    "payment_provider_notification": [
        ('UK', 'payment_provider_merchant_id, notification_key', '121. 대행사상점 + 통지식별키 중복 금지(D244)'),
        ('규칙', '입금 오류', '155. 입금 오류 통지(완료 → 입금대기)를 받으면 그 결제의 현금영수증을 대행사에 다시 조회해 맞추고, 발급 완료로 남아 있으면 취소를 요청함. 토스 문서에서 영수증이 어떻게 되는지는 확인 못 함(애플리케이션, D185)'),
        ('규칙', '통지 등록', '144. 가상계좌 통지는 PAYMENT_STATUS_CHANGED와 DEPOSIT_CALLBACK 중 하나만 대행사에 등록함. 둘 다 등록하면 같은 일이 키가 다른 통지로 두 번 옴(운영, D183)'),
        ('CHECK', '처리 상태, 횟수, 파기예정', '122. 수신횟수 1 이상, 처리이면 처리일시·결제번호 필수, 실패이면 실패내용 필수, 파기예정 > 수신일시'),
        ('규칙', '통지 확인', '123. 통지를 그대로 믿지 않고 서명을 확인하고 대행사에 다시 조회한 뒤 처리(애플리케이션)'),
        ('규칙', '원문 파기', '124. 예정일이 지나거나 탈퇴·동의 철회하면 원문을 비움(애플리케이션)'),
        ('CHECK', 'notification_key, notification_raw_text, process_failure_content', '130. 글자 컬럼은 NULL이 아니면 빈 글자·공백 금지(D67)'),
        ('규칙', 'process_failure_content', '131. 사유·실패 글은 개인정보를 파기할 때 (개인정보 파기)로 바꿈. 파기할 때 = 주문을 분리보관할 때(조건 41·129)나 끝나고 5년 뒤(주문 조건 54)(애플리케이션, D235)'),
        ('규칙', '코드 컬럼', '133. 코드 컬럼은 해당 그룹에 등록된 값만(애플리케이션)'),
        ('삭제', 'payment_provider_notification', '134. 거래 기록은 삭제 거부(RESTRICT). 분리보관만 기한 뒤 삭제'),
    ],
    "payment_provider_request": [
        ('CHECK', '요청 유형, 결제취소번호', '231. 취소 요청(CANCEL)이면 결제취소번호 필수, 다른 요청이면 비어 있음'),
        ('CHECK', '결과, 응답일시, 응답코드, 파기예정', '232. 응답 없음(NO_RESPONSE)이면 응답일시·응답원문·응답코드가 비어 있고, 아니면 응답일시 필수이며 응답일시 >= 요청일시. 파기예정 > 요청일시'),
        ('규칙', '응답 없음', '233. 응답 없음이면 같은 결제를 재조회(LOOKUP)하는 줄을 새로 남겨 결과를 확정하고, 확정 전에는 다시 승인·취소를 보내지 않음. 재조회에 대행사가 "그런 결제 없음"(토스 404 NOT_FOUND_PAYMENT)으로 답하면 다시 묻지 않고 끝냄: 승인중 결제는 실패(실패코드 NOT_FOUND_PAYMENT), 요청 상태 결제취소는 실패이고 그 환불도 실패(관리자가 확인해 다시 처리). 응답 없음·5xx는 정해질 때까지 계속 재조회(애플리케이션, PAY-06, D286)'),
        ('규칙', '원문 파기', '124. 통지 원문과 같게, 예정일이 지나거나 탈퇴·동의 철회하면 두 원문을 비움(애플리케이션, D242)'),
        ('CHECK', 'provider_request_raw_text, provider_response_raw_text, provider_response_code', '130. 글자 컬럼은 NULL이 아니면 빈 글자·공백 금지(D67)'),
        ('규칙', '코드 컬럼', '133. 코드 컬럼은 해당 그룹에 등록된 값만(애플리케이션)'),
        ('삭제', 'payment_provider_request', '134. 거래 기록은 삭제 거부(RESTRICT). 분리보관만 기한 뒤 삭제'),
    ],
    "cash_receipt": [
        ('UK', 'cash_receipt_request_key', '135. cash_receipt_request_key 중복 금지(비어 있으면 제외)'),
        ('CHECK', 'cash_receipt_amount, 원번호', '125. 금액 1 이상, 취소 줄은 원현금영수증번호 필수, 발급 줄은 원번호·결제취소번호 빈칸'),
        ('CHECK', 'cash_receipt_status_code', '126. 완료이면 완료일시 필수, 실패이면 실패코드나 실패내용 중 하나 필수, 가린 번호에 * 포함'),
        ('규칙', '발급 대상·취소 합계', '127. 계좌이체·가상계좌만 발급(간편결제의 머니는 대행사를 정하면 확인). 취소 줄의 결제·원영수증의 결제가 같고 취소 합계 ≤ 발급금액(애플리케이션)'),
        ('규칙', '중복 발급', '136. 결제 줄을 잠그고 요청·완료인 발급에서 완료한 취소를 뺀 합 ≤ 결제의 남은 금액을 확인한 뒤 발급(애플리케이션)'),
        ('CHECK', 'cash_receipt_request_key, masked_issue_number, provider_receipt_key, tax_approval_number, cash_receipt_url, issue_failure_code, issue_failure_content', '130. 글자 컬럼은 NULL이 아니면 빈 글자·공백 금지(D67)'),
        ('규칙', 'masked_issue_number', '145. 가린 번호는 개인정보를 파기할 때(분리보관 조건 41·129나 5년 뒤 주문 조건 54) 숫자를 모두 *로 바꿈. 빈칸으로 두지 않아 필수·* 포함 조건(104·126)을 그대로 지킴(애플리케이션, D184)'),
        ('규칙', 'issue_failure_content', '131. 사유·실패 글은 개인정보를 파기할 때 (개인정보 파기)로 바꿈. 파기할 때 = 주문을 분리보관할 때(조건 41·129)나 끝나고 5년 뒤(주문 조건 54)(애플리케이션, D235)'),
        ('규칙', '코드 컬럼', '133. 코드 컬럼은 해당 그룹에 등록된 값만(애플리케이션)'),
        ('삭제', 'cash_receipt', '134. 거래 기록은 삭제 거부(RESTRICT). 분리보관만 기한 뒤 삭제'),
    ],
    "payment_archive": [
        ('CHECK', 'retention_until_date', '128. 보존기한 > 보관일'),
        ('규칙', '옮기기·파기', '129. 계좌번호가 남아 있으면 주문분리보관과 같은 트랜잭션에서 옮기고 결제가상계좌에서 비움. 기한이 지나면 삭제(애플리케이션)'),
        ('CHECK', 'virtual_account_number, depositor_name', '130. 글자 컬럼은 NULL이 아니면 빈 글자·공백 금지(D67)'),
        ('규칙', '코드 컬럼', '133. 코드 컬럼은 해당 그룹에 등록된 값만(애플리케이션)'),
        ('삭제', 'payment_archive', '보존기한일자가 지나면 행을 삭제(파기)'),
    ],
}
INDEXES = {
    "payment_collection": [
        ('uk_payment_collection_order', "(CASE WHEN collection_reason_code = 'ORDER' THEN order_id END)", '주문 결제 수납은 주문마다 하나(조건 210, D267)'),
        ('idx_payment_collection_order', 'order_id', '주문의 받을 돈 조회'),
        ('idx_payment_collection_due', 'collection_status_code, collection_due_at', '납부기한이 지난 대기 수납 처리'),
        ('idx_payment_collection_return', 'return_request_id', '반품요청의 교환 배송비 수납 조회'),
    ],
    "payment": [
        ('idx_payment_ip_destroy', 'payment_requested_at', 'IP 비우기(90일 지난 결제 찾기)'),
        ('uk_payment_request', 'payment_request_key', '이중 결제 방지'),
        ('uk_payment_provider_key', 'payment_provider_merchant_id, provider_payment_key', '대행사 결제키로 조회와 중복 방지'),
        ('uk_payment_active', "(CASE WHEN payment_status_code IN ('IN_PROGRESS','WAITING_DEPOSIT','PAID','PARTIAL_CANCELED') THEN payment_collection_id END)", '결제수납마다 하나(조건 87, D267)'),
        ('idx_payment_collection', 'payment_collection_id, payment_requested_at', '수납의 결제 시도 조회'),
        ('idx_payment_status', 'payment_status_code, payment_requested_at', '관리자 상태별 조회, 승인중 재조회'),
    ],
    "payment_policy": [
        ('uk_payment_policy_start', 'payment_method_code, policy_start_at', '그 시점의 기한 조회'),
    ],
    "payment_provider_merchant": [
        ('uk_payment_provider_merchant', 'payment_provider_code, provider_merchant_code', '상점아이디로 찾기와 중복 방지'),
        ('idx_payment_provider_merchant_period', 'merchant_start_at', '결제 일시의 상점 찾기'),
    ],
    "payment_card": [
        ('idx_payment_card_approval', 'card_approval_number', '승인번호로 조회(PAY-14)'),
    ],
    "payment_virtual_account": [
        ('idx_payment_va_expiry', 'deposit_expires_at', '입금 기한이 지난 결제 처리'),
    ],
    "payment_easy": [
    ],
    "refund": [
        ('idx_refund_order', 'order_id, refund_requested_at', '주문의 환불 조회'),
        ('idx_refund_return_request', 'return_request_id', '반품의 환불 조회(조건 192)'),
        ('idx_refund_status_due', 'refund_status_code, refund_due_at', '기한이 가까운 환불을 먼저 보여 줌(RFD-08)'),
    ],
    "refund_item": [
        ('idx_refund_item_order_item', 'order_item_id', '주문상품의 환불 수량 합 확인(조건 153)'),
    ],
    "payment_cancel": [
        ('idx_payment_cancel_refund', 'refund_id', '환불의 결제취소 조회(조건 149)'),
        ('uk_payment_cancel_request', 'cancel_request_key', '이중 취소 방지'),
        ('uk_payment_cancel_provider', 'payment_id, provider_cancel_key', '같은 취소 중복 방지, 결제의 취소 조회'),
        ('idx_payment_cancel_status', 'cancel_status_code, cancel_requested_at', '실패한 취소 다시 시도'),
    ],
    "payment_hold": [
        ('uk_payment_hold_open', '(CASE WHEN hold_released_at IS NULL THEN payment_id END)', '안 풀린 보류는 하나(조건 118, D267)'),
        ('idx_payment_hold_payment', 'payment_id, held_at', '결제의 보류 조회'),
    ],
    "payment_provider_notification": [
        ('uk_payment_notification', 'payment_provider_merchant_id, notification_key', '통지 중복 방지'),
        ('idx_payment_notification_payment', 'payment_id, notification_received_at', '결제의 통지 조회'),
        ('idx_payment_notification_status', 'notification_status_code, notification_received_at', '처리하지 못한 통지 다시 처리'),
        ('idx_payment_notification_destroy', 'raw_text_destroy_due_at', '원문 파기'),
    ],
    "payment_provider_request": [
        ('idx_payment_request_payment', 'payment_id, provider_requested_at', '결제의 요청 조회'),
        ('idx_payment_request_cancel', 'payment_cancel_id', '취소의 요청 조회'),
        ('idx_payment_request_result', 'provider_request_result_code, provider_requested_at', '응답 없는 요청 재조회'),
        ('idx_payment_request_destroy', 'raw_text_destroy_due_at', '원문 파기'),
    ],
    "cash_receipt": [
        ('uk_cash_receipt_request', 'cash_receipt_request_key', '이중 발급 방지'),
        ('idx_cash_receipt_payment', 'payment_id, issue_requested_at', '결제의 영수증 조회'),
        ('idx_cash_receipt_cancel', 'payment_cancel_id', '취소의 영수증 조회'),
        ('idx_cash_receipt_origin', 'origin_cash_receipt_id', '원래 영수증의 취소 조회'),
        ('idx_cash_receipt_status', 'cash_receipt_status_code, issue_requested_at', '요청 중인 영수증 다시 조회'),
    ],
    "payment_archive": [
        ('idx_payment_archive_retention', 'retention_until_date', '기한이 지난 행 파기'),
    ],
}
for t in T:
    t["checks"], t["idx"] = CHECKS[t["name"]], INDEXES[t["name"]]

if __name__ == "__main__":
    build(T, "결제_테이블")
