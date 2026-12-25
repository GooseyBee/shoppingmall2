"""결제 화면과 컬럼 위치 PDF. 실행: python3 docs/generator/payment_screen_pdf.py 결과.pdf
캡처는 주문서의 결제수단까지만 있음. 결제창·주문완료·주문 상세·관리자 화면은 캡처가 없어 그리지 않음.
예시 값은 주문 예시(example_data)의 주문에 맞춰 지어낸 값."""
import os, sys
sys.path.insert(0, os.path.dirname(__file__))
import payment_tables as M
from screen_pdf import Doc, sec, shop
D = Doc("결제 화면과 컬럼 위치", M.T, """
#payment_collection|주문 1번, 받을 돈|2026-11-25 10:00>2026-11-25 10:05|NULL
payment_collection_id|N|21|DB가 자동으로 붙임
order_id|N|1|orders에서
collection_reason_code|N|ORDER|주문 결제(교환 배송비면 EXCHANGE_DELIVERY)
collection_amount|N|397,600|결제할 금액 = 주문의 결제예정금액
return_request_id|N|NULL|교환 배송비일 때만
collection_status_code|N|PAID|결제가 완료되면 완료
collection_due_at|N|NULL|추가 결제만(주문 결제는 주문의 결제기한)
collection_completed_at|N|NULL|결제가 승인(가상계좌는 입금)되면(D238)
collection_canceled_at|N|NULL|입금 전 주문 취소·교환 철회 때(D238)
worker_id|N|NULL|관리자가 추가 수납을 만들 때만
#payment|주문 1번, 카드|2026-11-25 10:00>2026-11-25 18:00|NULL
payment_id|N|19|DB가 자동으로 붙임
payment_collection_id|N|21|결제할 받을 돈(결제수납)의 번호. 주문 1번은 결제수납을 거쳐 찾음(D219)
payment_request_key|N|pr12|결제하기를 누를 때마다 만드는 무작위 키
payment_provider_merchant_id|N|10|결제를 맡긴 대행사 상점(그때 쓰던 MID, D244)
provider_payment_key|N|pk12|대행사가 준 결제 번호
payment_method_code|S|CARD|고른 결제수단
payment_status_code|N|PARTIAL_CANCELED|상품 하나를 취소해 일부취소
is_escrow|C|false|에스크로 계좌이체·가상계좌를 고르면 true
provider_escrow_key|N|NULL|에스크로일 때 대행사가 준 번호
escrow_status_code|N|NULL|에스크로일 때 대행사가 알려 준 상태
escrow_confirmed_at|N|NULL|고객이 대행사에서 구매확정한 일시
requested_payment_amount|S|397,600|최종 결제 금액. 주문의 결제예정금액과 같음
approved_payment_amount|N|397,600|대행사가 승인한 금액
instant_discount_amount|N|0|카드사·은행이 깎은 금액
canceled_total_amount|N|111,200|완료한 취소의 합
is_partial_cancelable|N|true|일부 취소가 되는지(대행사가 알려 줌)
payment_bank_code|N|NULL|계좌이체일 때만
payment_requested_at|C|2026-11-25 10:00|결제하기를 누른 일시
payment_approved_at|N|2026-11-25 10:05|대행사가 승인한 일시
payment_failed_at|N|NULL|실패했을 때만
payment_expired_at|N|NULL|기한이 지났을 때만
payment_failure_code|N|NULL|실패했을 때만
payment_failure_content|N|NULL|실패했을 때만
sales_slip_url|N|https://pay.example.com/s/12|대행사가 준 매출전표 주소
payment_ip_address|N|203.0.113.25|결제한 고객의 IP. 90일 뒤 비움
#payment_policy|카드|2019-12-20 10:00|3
payment_policy_id|N|1|DB가 자동으로 붙임
payment_method_code|N|CARD|이 기한을 쓰는 결제수단
policy_start_at|N|2020-01-01 00:00|이때부터 적용
payment_limit_minute_count|N|30|결제하거나 발급할 때까지 30분
deposit_limit_minute_count|N|NULL|가상계좌만(2026-11-20부터 1440 = 24시간)
#payment_card|결제 19번|2026-11-25 10:05|NULL
payment_id|N|19|payment에서
card_company_code|N|41|대행사가 알려 준 카드사(41 신한카드)
card_type_code|N|CREDIT|신용·체크·기프트
card_paid_amount|N|397,600|카드로 낸 금액
masked_card_number|N|1234-****-****-5678|가린 번호만. 전체 번호는 저장 안 함
installment_month_count|N|3|할부 개월. 일시불은 0
is_interest_free|N|true|무이자 할부인지
card_approval_number|N|00001234|카드 승인번호
#payment_virtual_account|주문 5번, 입금 전|2026-11-25 11:30|NULL
payment_id|N|23|payment에서
virtual_account_bank_code|N|88|계좌를 발급한 은행(88 신한은행)
virtual_account_number|N|00000000000005|발급된 계좌번호. 암호화해 저장
depositor_name|N|NULL|입금하면 채움. 암호화해 저장
deposit_expires_at|N|2026-11-26 11:30|발급 + 24시간
deposited_at|N|NULL|입금하면 채움
#payment_easy|주문 11번, 토스페이|2026-11-25 13:25|NULL
payment_id|N|30|payment에서
easy_payment_paid_amount|N|60,200|간편결제 머니로 낸 금액
easy_payment_discount_amount|N|3,000|간편결제사가 깎은 금액
#refund|주문 1번, 데님 팬츠|2026-11-25 18:00|2026-11-25 18:00
refund_id|N|6|DB가 자동으로 붙임
order_id|N|1|orders에서
return_request_id|N|NULL|반품으로 돌려줄 때만(출고 전 취소라 없음)
refund_reason_code|N|CUSTOMER|고객 변심
refund_item_total_amount|N|111,200|refund_item 금액의 합
delivery_fee_refund_amount|N|0|함께 돌려주는 배송비
return_delivery_fee_deduction_amount|N|0|변심 반품이면 반품 배송비
initial_delivery_fee_deduction_amount|N|0|무료 배송 기준이 깨지면 처음 배송비
delay_compensation_amount|N|0|기한을 넘기면 연 15%
refund_amount|N|111,200|111,200 + 0 − 0 − 0 + 0
refund_due_at|N|2026-11-30 18:00|3영업일 뒤
refund_status_code|N|DONE|요청·처리중·완료·실패
refund_bank_code|N|NULL|가상계좌 결제일 때만
refund_account_number|N|NULL|가상계좌 결제일 때만. 암호화
refund_account_holder_name|N|NULL|가상계좌 결제일 때만. 암호화
refund_requested_at|N|2026-11-25 18:00|환불을 만든 일시
refund_completed_at|N|2026-11-25 18:00|돈을 모두 돌려준 일시
worker_id|N|NULL|관리자가 만들었을 때만
#refund_item|환불 6번의 상품|2026-11-25 18:00|NULL
refund_id|N|6|refund에서
order_item_id|N|3|데님 팬츠(order_item)
refund_quantity|N|1|돌려주는 수량
refund_item_amount|N|111,200|이 상품의 결제 몫
#payment_cancel|결제 19번, 데님 팬츠|2026-11-25 18:00|NULL
payment_cancel_id|N|7|DB가 자동으로 붙임
payment_id|N|19|취소하는 결제
refund_id|N|6|이 취소가 돌려주는 환불
cancel_request_key|N|cr04|우리가 만드는 무작위 키
provider_cancel_key|N|ck04|대행사가 준 취소 번호
cancel_amount|N|111,200|취소한 금액
remaining_amount|N|286,400|397,600 − 111,200
canceled_instant_discount_amount|N|0|함께 취소된 카드사·은행 할인
canceled_easy_payment_discount_amount|N|0|함께 취소된 간편결제 할인
cancel_status_code|N|DONE|요청·완료·실패
virtual_account_refund_status_code|N|NULL|가상계좌 입금 뒤 취소일 때만
cancel_reason_code|N|CUSTOMER|고객 취소
cancel_reason_content|N|NULL|자세한 설명이 있을 때만
cancel_actor_code|N|CUSTOMER|취소한 쪽
worker_id|N|NULL|관리자가 취소했을 때만
cancel_requested_at|N|2026-11-25 18:00|취소를 요청한 일시
cancel_completed_at|N|2026-11-25 18:00|대행사가 마친 일시
cancel_attempt_count|N|1|다시 시도하면 늘어남
cancel_failure_code|N|NULL|실패했을 때만
cancel_failure_content|N|NULL|실패했을 때만
#payment_hold|주문 12번, 해제함|2026-11-25 14:00>2026-11-25 15:00|3
payment_hold_id|N|9|DB가 자동으로 붙임
payment_id|N|31|보류한 결제
held_at|N|2026-11-25 14:00|관리자가 보류한 일시
hold_worker_id|N|3|보류한 관리자
hold_reason_content|N|도난 카드 의심|보류한 이유
hold_released_at|N|2026-11-25 15:00|푼 일시. 그 전에는 출고하지 않음
release_worker_id|N|3|푼 관리자
release_reason_content|N|본인 사용 확인|푼 이유
#payment_provider_notification|결제 19번|2026-11-25 10:05|NULL
payment_provider_notification_id|N|3|DB가 자동으로 붙임
payment_id|N|19|통지와 맞는 결제. 못 찾으면 NULL
payment_provider_merchant_id|N|10|통지를 보낸 대행사 상점
notification_key|N|nk03|통지 번호. 없으면 원문의 해시
notification_type_code|N|PAYMENT|결제·입금·취소·기타
notification_raw_text|N|(암호문)|받은 글 전체. 암호화해 저장
notification_received_at|N|2026-11-25 10:05|처음 받은 일시
notification_received_count|N|1|또 오면 줄 대신 이 수가 늘어남
notification_status_code|N|DONE|처리를 마침
notification_processed_at|N|2026-11-25 10:05|처리를 마친 일시
process_failure_content|N|NULL|처리에 실패했을 때만
raw_text_destroy_due_at|N|2027-02-23 10:05|받은 일시 + 90일
#payment_provider_merchant|토스 상점 10번(지금 쓰는 상점)|2026-11-01 00:00|NULL
payment_provider_merchant_id|N|10|DB가 자동으로 붙임
payment_provider_code|N|TOSS_PAYMENTS|상점을 연 대행사
provider_merchant_code|N|shopmid10|대행사가 준 상점아이디(MID)
merchant_start_at|N|2026-11-01 00:00|새 결제를 받기 시작한 일시
merchant_end_at|N|NULL|지금 쓰는 상점이라 비어 있음
#payment_provider_request|결제 13번, 응답을 못 받음|2026-11-10 10:00|NULL
payment_provider_request_id|N|4|DB가 자동으로 붙임
payment_id|N|13|요청한 결제
payment_cancel_id|N|NULL|취소 요청일 때만
provider_request_type_code|N|APPROVE|승인·취소·재조회·가상계좌 발급
provider_request_raw_text|N|(암호문)|보낸 글 전체. 암호화해 저장
provider_response_raw_text|N|NULL|응답을 못 받아 비어 있음
provider_response_code|N|NULL|실패했을 때 대행사 코드
provider_request_result_code|N|NO_RESPONSE|응답 없음 → 재조회 줄(5번)로 확정
provider_requested_at|N|2026-11-10 10:00|요청을 보낸 일시
provider_responded_at|N|NULL|응답을 받은 일시
raw_text_destroy_due_at|N|2027-02-08 10:00|요청 일시 + 90일
#cash_receipt|주문 9번, 계좌이체|2020-11-10 15:05|NULL
cash_receipt_id|N|1|DB가 자동으로 붙임
payment_id|N|1|영수증을 발급한 결제
payment_cancel_id|N|NULL|결제 취소 때문에 취소한 줄일 때만
origin_cash_receipt_id|N|NULL|취소 줄일 때만 원래 영수증
cash_receipt_request_key|N|cq01|우리가 만드는 무작위 키
cash_receipt_purpose_code|N|INCOME|소득공제·지출증빙
cash_receipt_issue_type_code|N|ISSUE|발급·취소
masked_issue_number|N|010-****-0099|가린 번호만
cash_receipt_amount|N|79,000|발급한 금액
cash_receipt_status_code|N|DONE|요청·완료·실패
provider_receipt_key|N|rk01|대행사가 준 영수증 번호
tax_approval_number|N|ta01|국세청 승인번호
cash_receipt_url|N|https://pay.example.com/r/1|영수증을 보는 주소
issue_requested_at|N|2020-11-10 15:05|발급을 요청한 일시
issue_completed_at|N|2020-11-10 15:05|발급이 끝난 일시
issue_failure_code|N|NULL|실패했을 때만
issue_failure_content|N|NULL|실패했을 때만
#payment_archive|주문 8번, 가상계좌|2026-11-10 21:00|NULL
payment_id|N|11|payment에서
archive_reason_code|N|WITHDRAWN|회원이 탈퇴
archived_at|N|2026-11-10 21:00|탈퇴해 옮긴 일시
retention_until_date|N|2031-10-20|주문분리보관과 같은 날
virtual_account_number|N|00000000000008|옮긴 계좌번호. 암호화해 저장
depositor_name|N|송여섯|옮긴 입금자명. 암호화해 저장
""")
h = D.hot
def pay(p):
    """주문서의 결제 예정 금액·결제수단 화면(와이어프레임) HTML을 만들고, 각 칸에 결제 테이블 컬럼 핀을 단다."""
    ms = ("카드 결제", "에스크로(계좌이체)", "에스크로(가상계좌)", "카카오페이", "토스페이", "페이코", "네이버페이")
    r = ""
    for n, x in enumerate(ms):
        refs = ["payment.payment_method_code"] if n == 0 else ["payment.is_escrow"] if n in (1, 2) else []
        r += f'<div class="row2" style="font-size:11pt;margin:2.6mm 0"><span class="ro{" on" if n == 0 else ""}"></span>{h(p, x, *refs)}</div>'
    s = '<div class="ln"><span>총 주문 금액</span><span class="v">497,000원</span></div><div class="ln"><span>할인 금액</span><span class="v">− 99,400원</span></div><div class="ln tot"><span>결제예정금액</span><span class="v">397,600원</span></div>'
    f = f'<div class="row2" style="justify-content:space-between;font-size:11pt"><span>카드 결제 최종 결제 금액</span><span>{h(p, "<b class=big2>397,600원</b>", "payment.requested_payment_amount")}</span></div><div class="row2">{h(p, "결제하기", "payment.payment_requested_at", cls="go blk2")}</div>'
    e = '<div class="note" style="margin-top:3mm">결제하기를 누르면 <b>payment 1행</b>이 생기고, 실패해 다시 누르면 1행이 더 생김(성공은 주문마다 하나). 앞의 금액은 orders의 값. 적립금으로 전액 내면 payment가 생기지 않음.<br>핀이 없는 컬럼은 결제창에서 정해지거나 대행사 응답으로 채워짐. <b>결제창·주문완료·주문 상세 화면은 캡처가 없어 그리지 않음.</b></div>'
    return shop("주문서 · 결제", "order/orderform", f'<div class="pad">{sec("결제 예정 금액", s)}{sec("결제수단", r)}{f}{e}</div>')
if __name__ == "__main__":
    D.save(sys.argv[1], [(["payment_collection", "payment"], pay), (["payment_policy", "payment_card", "payment_virtual_account", "payment_easy"], None),
        (["refund", "refund_item", "payment_cancel"], None), (["payment_hold"], None), (["payment_provider_merchant", "payment_provider_notification", "payment_provider_request"], None), (["payment_archive", "cash_receipt"], None)],
        '캡처한 화면에 없는 테이블. 결제창·대행사 응답·통지로 채워지거나 시스템·관리자가 남긴다. <b>결제창·주문 상세·관리자 화면은 캡처가 없어 그리지 않음</b>. 카드사·은행 코드는 토스 기관 코드. 개인정보 예시는 암호화하기 전 값',
        ' &nbsp;·&nbsp; 카드사·은행 코드는 토스 기관 코드')
