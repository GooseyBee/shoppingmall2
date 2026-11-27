"""배송 화면과 컬럼 위치 PDF. 실행: python3 docs/generator/delivery_screen_pdf.py 결과.pdf
배송 캡처는 없고, 마이페이지 '최근 주문 현황'(배송중·배송완료·교환·반품 개수)만 있음. 그 화면만 그리고
배송 조회·반품 신청·관리자 화면은 캡처가 없어 그리지 않음. 예시 값은 주문 예시(example_data)의 주문에 맞춰 지어낸 값."""
import os, sys
sys.path.insert(0, os.path.dirname(__file__))
import contextlib, io
with contextlib.redirect_stdout(io.StringIO()):
    import delivery_tables as M
from screen_pdf import Doc, sec, shop
D = Doc("배송 화면과 컬럼 위치", M.T, """
#delivery|주문 1번, 레이어드 후드|2026-11-26 15:00>2026-11-27 09:10|NULL
delivery_id|N|1|DB가 자동으로 붙임
order_id|N|1|보내는 주문
carrier_id|N|1|CJ대한통운(carrier)
tracking_number|N|612345678901|택배사가 준 송장번호. 숫자만
delivery_reason_code|N|FIRST|처음 보냄
origin_delivery_id|N|NULL|다시 보냄일 때만
return_request_id|N|NULL|회수·교환품·반송일 때만
recipient_name|N|김하늘|주문배송지에서 복사. 암호화
recipient_mobile_phone_number|N|01000000001|주문배송지에서 복사. 암호화
recipient_phone_number|N|NULL|없으면 비어 있음
postal_code|N|06236|주문배송지에서 복사
base_address|N|서울 강남구 예시로 1|주문배송지에서 복사. 암호화
detail_address|N|101호|주문배송지에서 복사. 암호화
delivery_message|N|문 앞에 놓아 주세요|주문배송지에서 복사. 암호화
delivery_status_code|C|IN_TRANSIT|이 값으로 '배송중' 개수를 셈
tracking_printed_at|N|2026-11-26 15:00|송장을 출력한 일시
carrier_handover_at|N|2026-11-26 18:00|택배 기사에게 넘긴 일시
delivery_completed_at|N|NULL|도착하면 채움
delivery_completed_actor_code|N|NULL|도착하면 SYSTEM(택배 조회)
receive_place|N|NULL|부재로 맡겼을 때만
delivery_canceled_at|N|NULL|송장을 취소했을 때만
worker_id|N|3|송장을 만든 관리자
#carrier|CJ대한통운|2026-01-02 09:00|1
carrier_id|N|1|DB가 자동으로 붙임
carrier_name|N|CJ대한통운|화면에 보이는 이름
provider_carrier_code|N|CJ|토스 택배사 코드(예시)
delivery_lookup_url|N|https://trace.example.com/{tracking_number}|송장번호 자리에 번호를 넣어 조회
is_used|N|true|새 송장에 고를 수 있음
#delivery_item|송장 1번의 상품|2026-11-26 15:00|NULL
delivery_id|N|1|delivery에서
order_item_id|N|1|레이어드 후드(order_item)
sent_product_variant_id|N|1|주문한 단품과 같음(교환품이면 교환단품)
delivery_quantity|N|1|이 송장에 담은 개수
#escrow_delivery|주문 6번, 에스크로 계좌이체(예시)|2026-11-26 15:01|NULL
delivery_id|N|2|에스크로 결제 주문의 송장
order_item_id|N|8|볼캡(order_item)
provider_escrow_product_key|N|ep08|토스 에스크로 상품 번호
provider_delivery_key|N|dk02|토스가 준 배송 번호
escrow_delivery_method_code|N|SHIPMENT|택배
escrow_delivery_status_code|N|IN_TRANSIT|토스가 알려 준 상태
escrow_delivery_request_status_code|N|DONE|등록 성공
request_attempt_count|N|1|다시 시도하면 늘어남
request_failure_code|N|NULL|실패했을 때만
request_failure_content|N|NULL|실패했을 때만
escrow_delivery_requested_at|N|2026-11-26 15:01|등록을 요청한 일시
escrow_delivery_request_completed_at|N|2026-11-26 15:01|등록에 성공한 일시
#delivery_issue|송장 1번, 지연|2026-11-28 10:00>2026-11-29 11:00|3
delivery_issue_id|N|1|DB가 자동으로 붙임
delivery_id|N|1|문제가 생긴 송장
return_request_id|N|NULL|받은 뒤 파손 청구일 때만
issue_type_code|N|DELAY|지연(인계 + 2일을 넘김, 택배 약관 14조)
issue_found_at|N|2026-11-28 10:00|알게 된 일시
responsibility_code|N|CARRIER|택배사
handling_method_code|N|NONE|도착을 기다림
handling_content|N|고객에게 지연 안내 문자|처리한 내용
carrier_check_content|N|터미널 적체|택배사에 물어본 결과
compensation_claimed_at|N|NULL|배상을 청구했을 때만
compensation_claim_amount|N|NULL|배상을 청구했을 때만
compensation_received_amount|N|NULL|배상을 받았을 때만
compensation_completed_at|N|NULL|배상이 끝났을 때만
issue_resolved_at|N|2026-11-29 11:00|도착해 끝남
worker_id|N|3|남긴 관리자
#delivery_archive|주문 8번의 송장, 탈퇴|2026-11-10 21:00|NULL
delivery_id|N|9|분리한 송장
archive_reason_code|N|WITHDRAWN|회원이 탈퇴
archived_at|N|2026-11-10 21:00|옮긴 일시
retention_until_date|N|2031-10-11|주문분리보관과 같은 날
recipient_name|N|송여섯|옮긴 값. 암호화
recipient_mobile_phone_number|N|01000000006|옮긴 값. 암호화
recipient_phone_number|N|NULL|없었음
postal_code|N|06236|옮긴 값
base_address|N|서울 강남구 예시로 8|옮긴 값. 암호화
detail_address|N|NULL|없었음
#return_request|주문 3번, 볼캡 1개 변심 반품(배송완료 뒤라고 가정)|2026-12-01 10:00>2026-12-03 14:00|NULL
return_request_id|N|1|DB가 자동으로 붙임
order_id|N|3|반품하는 주문
return_request_type_code|N|RETURN|마이페이지 '반품' 개수를 이 값으로 셈(EXCHANGE면 '교환', 1쪽 설명)
return_reason_code|N|CHANGE_OF_MIND|단순변심
return_reason_content|N|생각보다 커요|고객이 적은 사유
responsibility_code|N|CUSTOMER|고객 책임이라 반품 배송비를 냄
request_actor_code|N|CUSTOMER|고객이 신청
return_requested_at|N|2026-12-01 10:00|받은 날부터 7일 안
return_request_status_code|N|ARRIVED|창고에 도착
return_arrived_at|N|2026-12-03 14:00|환불 3영업일의 시작
return_request_revoked_at|N|NULL|철회했을 때만
return_completed_at|N|NULL|환불이 끝나면 채움
return_delivery_fee_amount|N|3,000|반품정책의 반품 배송비
exchange_round_trip_delivery_fee_amount|N|0|반품이라 0
pickup_recipient_name|N|박바다|주문 주소를 보여 주고 고객이 고침. 암호화
pickup_recipient_mobile_phone_number|N|01000000003|암호화
pickup_recipient_phone_number|N|NULL|없으면 비어 있음
pickup_postal_code|N|34126|회수할 곳
pickup_base_address|N|대전 유성구 예시로 3|암호화
pickup_detail_address|N|303호|암호화
#return_item|반품요청 1번의 상품|2026-12-01 10:00>2026-12-03 15:00|NULL
return_request_id|N|1|return_request에서
order_item_id|N|5|볼캡 2개 중(order_item)
return_request_quantity|N|1|돌려보내는 개수
exchange_product_variant_id|N|NULL|교환일 때만
inspection_result_code|N|PASS|합격
inspection_pass_quantity|N|1|이만큼 환불하고 재고를 되돌림
inspection_reject_reason_content|N|NULL|불합격일 때만
inspected_at|N|2026-12-03 15:00|검수한 일시
inspection_worker_id|N|3|검수한 관리자
#return_image|반품요청 2번, 불량 사진(예시)|2026-12-02 09:00|NULL
return_image_id|N|1|DB가 자동으로 붙임
return_request_id|N|2|불량으로 신청한 반품
return_image_url|N|https://img.example.com/r/2-1.jpg|사진 주소
return_image_sequence|N|1|첫 번째 사진
#return_request_status_history|반품요청 1번, 도착|2026-12-03 14:00|NULL
return_request_status_history_id|N|3|DB가 자동으로 붙임
return_request_id|N|1|상태가 바뀐 반품
previous_status_code|N|PICKING_UP|회수중에서
changed_status_code|N|ARRIVED|도착으로
status_changed_at|N|2026-12-03 14:00:00.000000|같은 초의 순서도 구분
change_actor_code|N|SYSTEM|택배 조회로 자동
worker_id|N|NULL|관리자가 바꿨을 때만
change_reason_code|N|NULL|사유가 있을 때만
change_reason_content|N|NULL|자세한 설명
#delivery_fee_policy|처음 정책|2026-01-02 09:00|1
delivery_fee_policy_id|N|1|DB가 자동으로 붙임
policy_start_at|N|2026-01-02 00:00|이때부터 적용
free_delivery_standard_amount|N|30,000|이 금액 이상이면 무료
base_delivery_fee_amount|N|3,000|무료 기준 미만이면 받음
#extra_delivery_fee_area|제주|2026-01-02 09:00|1
extra_delivery_fee_area_id|N|1|DB가 자동으로 붙임
area_name|N|제주|관리용 이름
start_postal_code|N|63000|범위의 첫 우편번호(예시)
end_postal_code|N|63644|범위의 끝 우편번호(예시)
extra_delivery_fee_amount|N|3,000|더 받는 금액(예시). 주문 4번(63122)이 해당
area_start_at|N|2026-01-02 00:00|이때부터 적용
area_end_at|N|NULL|지금도 적용
#return_policy|처음 정책|2026-01-02 09:00|1
return_policy_id|N|1|DB가 자동으로 붙임
policy_start_at|N|2026-01-02 00:00|이때부터 적용
change_of_mind_return_day_count|N|7|받은 날부터 7일(법 17조 1항)
return_delivery_fee_amount|N|3,000|고객 책임 반품의 편도 배송비(예시)
exchange_round_trip_delivery_fee_amount|N|6,000|고객 책임 교환의 왕복 배송비(예시)
""")
h = D.hot
def mypage(p):
    cells = [("입금전", "0"), ("배송준비중", "1"), ("배송중", h(p, "<b class=big2>1</b>", "delivery.delivery_status_code")), ("배송완료", "0"),
             ("취소", "0"), ("교환", "0"), ("반품", "1")]
    row = '<div class="row2" style="justify-content:space-between;text-align:center">' + "".join(f'<div style="min-width:15mm"><div class="hint">{a}</div><div style="font-size:13pt;margin-top:1.5mm">{b}</div></div>' for a, b in cells) + '</div>'
    e = ('<div class="note" style="margin-top:3mm"><b>배송중·배송완료</b>는 delivery의 상태를, <b>교환·반품</b>은 진행 중인 return_request의 종류를 세서 보여 줌. '
         '입금전·배송준비중·취소는 주문상품 상태(주문 영역). 교환·반품 개수는 return_request의 반품요청유형코드(EXCHANGE·RETURN)로 셈(4쪽 표).<br>'
         '배송 조회·반품 신청·관리자 화면은 캡처가 없어 그리지 않음.</div>')
    return shop("마이 쇼핑", "myshop/index", f'<div class="pad">{sec("최근 주문 현황", row)}{e}</div>')
if __name__ == "__main__":
    D.save(sys.argv[1], [(["delivery"], mypage), (["carrier", "delivery_item", "escrow_delivery"], None),
        (["delivery_issue", "delivery_archive"], None), (["return_request", "return_item", "return_image", "return_request_status_history"], None),
        (["delivery_fee_policy", "extra_delivery_fee_area", "return_policy"], None)],
        '캡처한 화면에 없는 테이블. 관리자·택배 조회·토스 응답으로 채워진다. <b>배송 조회·반품 신청·관리자 화면은 캡처가 없어 그리지 않음</b>. 택배사 코드·우편번호 범위·금액은 예시. 개인정보 예시는 암호화하기 전 값')
