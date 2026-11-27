"""7. 물리 모델링 — 배송 테이블을 Numbers로 만듦.
실행: python3 docs/generator/delivery_tables.py  → docs/테이블/배송_테이블.numbers
근거: docs/설계_기록.md (D159~D164, D186~D207). 칸 이름은 D202~D204, 코드는 D205.
휴일(holiday)은 공통 영역(D193)이라 여기에 두지 않고 HOLIDAY에 따로 둔다.
"""
from table_builder import SYS, build

# 컬럼: (논리, 물리, 키, 필수, 도메인, 기본값, 참조, 설명)
T = []
def table(name, kor, desc, cols, checks=(), idx=()):
    T.append(dict(name=name, kor=kor, ent=kor, desc=desc, cols=cols + SYS, checks=list(checks), idx=list(idx)))

AUTO = "자동(AUTO_INCREMENT)"
def pk(kor, col, what): return (kor, col, "PK", "Y", "번호", AUTO, "", f"{what} 식별하는 일련번호. DB가 자동으로 부여한다")
def worker(kor, col, ds, nn=""): return (kor, col, "", nn, "번호", "", "관리자 영역", ds)
ORDER = ("주문번호", "order_id", "FK", "Y", "번호", "", "orders.order_id", "")
def recipient(what, enc="암호화", nn="Y", tail=""):
    return [("수령인명", "recipient_name", "", nn, "암호문", "", "", f"{what} 받는 사람 이름({enc}){tail}"),
            ("수령인휴대전화번호", "recipient_mobile_phone_number", "", nn, "암호문", "", "", f"{what} 받는 사람 휴대전화번호({enc}){tail}"),
            ("수령인전화번호", "recipient_phone_number", "", "", "암호문", "", "", f"{what} 받는 사람 일반 전화번호({enc}). 없으면 비어 있다"),
            ("우편번호", "postal_code", "", nn, "우편번호", "", "", f"{what} 주소의 우편번호 다섯 자리{tail}"),
            ("기본주소", "base_address", "", nn, "암호문", "", "", f"{what} 도로명 주소({enc}){tail}"),
            ("나머지주소", "detail_address", "", nn, "암호문", "", "", f"{what} 동·호수 등 나머지 주소({enc}){tail}")]

table("delivery", "배송", "핵심(대상).\n송장 1장 = 1줄. 처음 보냄·다시 보냄·교환품·검수 불합격 반송·반품 회수를 모두 담는다.\n송장을 출력하면(회수는 택배사에 접수해 송장번호를 받으면) 생기고, 송장을 취소해도 남는다.\n받는 곳은 보낸 그때의 값을 복사해 둔다(D160). 상태의 누가·언제·왜는 주문상품상태이력이 남긴다(D196).\n삭제하지 않는다(D159, D188)", [
    pk("배송번호", "delivery_id", "송장 1장을"),
    ORDER[:7] + ("이 송장으로 보내는(회수는 돌려받는) 주문의 번호",),
    ("택배사번호", "carrier_id", "FK", "Y", "번호", "", "carrier.carrier_id", "송장을 낸 택배사의 번호"),
    ("송장번호", "tracking_number", "", "Y", "외부키", "", "", "택배사가 준 송장번호. 숫자만 저장한다(DLV-03)"),
    ("배송사유코드", "delivery_reason_code", "", "Y", "코드", "", "code(DELIVERY_RSN)", "FIRST 처음, RESEND 다시 보냄, EXCHANGE 교환품, RETURN_BACK 검수 불합격 반송, PICKUP 반품 회수(DLV-09)"),
    ("원배송번호", "origin_delivery_id", "FK", "", "번호", "", "delivery.delivery_id", "다시 보냄이면 되돌아오거나 잃어버린 원래 송장의 번호. 처음 보냄이면 비어 있다"),
    ("반품요청번호", "return_request_id", "FK", "", "번호", "", "return_request.return_request_id", "회수·교환품·반송이면 그 반품요청의 번호. 그 밖에는 비어 있다(D188)"),
    *recipient("이 송장을", nn="", tail=". 분리보관하면 비우므로 그 전에만 필수(조건)"),
    ("배송메시지", "delivery_message", "", "", "암호문", "", "", "택배 기사에게 남기는 요청(암호화). 주문배송지에서 복사하며 없으면 비어 있다"),
    ("배송상태코드", "delivery_status_code", "", "Y", "코드", "'PRINTED'", "code(DELIVERY_STATUS)", "PRINTED 송장출력, IN_TRANSIT 배송중, DELIVERED 배송완료, RETURNED 되돌아옴, CANCELED 송장취소"),
    ("송장출력일시", "tracking_printed_at", "", "Y", "일시", "now()", "", "송장을 출력한(회수는 접수해 송장번호를 받은) 일시"),
    ("택배사인계일시", "carrier_handover_at", "", "", "일시", "", "", "택배사에 물건을 넘긴 일시. 이때부터 바로 취소할 수 없다(DLV-05)"),
    ("배송완료일시", "delivery_completed_at", "", "", "일시", "", "", "받는 사람에게 전달된(회수는 창고에 도착한) 일시(DLV-07)"),
    ("배송완료주체코드", "delivery_completed_actor_code", "", "", "코드", "", "code(CHANGE_ACTOR)", "배송완료를 정한 쪽. SYSTEM 택배 조회로 자동, ADMIN 관리자가 고침(DLV-07)"),
    ("수령장소", "receive_place", "", "", "명", "", "", "부재로 고객과 합의해 맡긴 곳(경비실 등). 맡기면 배송완료로 본다(DLV-19, 택배 약관 15조 2항)"),
    ("배송취소일시", "delivery_canceled_at", "", "", "일시", "", "", "잘못 뽑은 송장을 취소한 일시(DLV-03)"),
    worker("작업자번호", "worker_id", "송장을 만들거나 마지막으로 상태를 고친 관리자의 번호. 시스템이 했으면 비어 있다"),
])

table("carrier", "택배사", "핵심(업무주체).\n우리가 쓰는 택배 회사.\n쓰지 않으면 사용여부만 끄고 지우지 않는다(DLV-13)", [
    pk("택배사번호", "carrier_id", "택배사를"),
    ("택배사명", "carrier_name", "", "Y", "명", "", "", "화면에 보이는 택배사 이름"),
    ("대행사택배사코드", "provider_carrier_code", "UK", "Y", "외부키", "", "", "토스 기관 코드의 택배사 코드. 에스크로 배송 등록의 carrierCode로 보낸다(D190)"),
    ("배송조회주소", "delivery_lookup_url", "", "", "URL", "", "", "고객이 배송을 조회하는 주소. 송장번호 자리는 {tracking_number}로 적는다(DLV-06)"),
    ("사용여부", "is_used", "", "Y", "여부", "true", "", "false이면 새 송장에 고를 수 없다"),
])

table("delivery_item", "배송상품", "파생(교차).\n송장 1장에 담은 주문상품과 수량.\n한 주문상품을 여러 송장에 나눠 보낼 수 있다(D159). 교환품이면 보낸 단품이 주문한 단품과 다르다(D206)", [
    ("배송번호", "delivery_id", "PK,FK", "Y", "번호", "", "delivery.delivery_id", "담긴 송장의 번호"),
    ("주문상품번호", "order_item_id", "PK,FK", "Y", "번호", "", "order_item.order_item_id", "보내는(회수는 돌려받는) 주문상품의 번호"),
    ("보낸단품번호", "sent_product_variant_id", "FK", "Y", "번호", "", "product_variant.product_variant_id", "실제로 보낸 단품. 평소에는 주문상품의 단품과 같고 교환품이면 반품상품의 교환단품(D206)"),
    ("배송수량", "delivery_quantity", "", "Y", "수량", "", "", "이 송장에 담은 개수(DLV-02)"),
])

table("escrow_delivery", "에스크로배송", "파생(상세).\n에스크로 결제의 상품을 보낼 때 토스에 배송을 등록한 결과. 배송상품과 1:1.\n토스는 상품 하나에 배송 하나만 받는다(D190, 토스 에스크로 가이드)", [
    ("배송번호", "delivery_id", "PK,FK", "Y", "번호", "", "delivery_item.delivery_id", "등록한 배송상품의 송장 번호"),
    ("주문상품번호", "order_item_id", "PK,FK", "Y", "번호", "", "delivery_item.order_item_id", "등록한 배송상품의 주문상품 번호"),
    ("대행사에스크로상품키", "provider_escrow_product_key", "", "Y", "외부키", "", "", "토스 에스크로 거래 조회의 products[].id. 배송 등록의 targetId로 보낸다"),
    ("대행사배송키", "provider_delivery_key", "", "", "외부키", "", "", "토스가 준 배송 ID. 등록에 성공하면 채운다"),
    ("에스크로배송방법코드", "escrow_delivery_method_code", "", "Y", "코드", "'SHIPMENT'", "code(ESCROW_DLV_METHOD)", "SHIPMENT 택배, DIRECT 직접 전달(등록 즉시 완료)"),
    ("에스크로배송상태코드", "escrow_delivery_status_code", "", "", "코드", "", "code(ESCROW_DLV_STATUS)", "토스가 알려 준 배송 상태. IN_TRANSIT 배송중, COMPLETED 배송완료. 등록 전에는 비어 있다"),
    ("에스크로배송요청상태코드", "escrow_delivery_request_status_code", "", "Y", "코드", "'REQUESTED'", "code(ESCROW_DLV_REQ)", "등록 요청 결과. REQUESTED 요청, DONE 완료, FAILED 실패(DLV-14)"),
    ("요청시도횟수", "request_attempt_count", "", "Y", "수량", "1", "", "등록을 요청한 횟수. 실패해 다시 시도하면 1씩 늘린다"),
    ("요청실패코드", "request_failure_code", "", "", "외부키", "", "", "토스가 준 실패 코드. 실패했을 때만"),
    ("요청실패내용", "request_failure_content", "", "", "내용", "", "", "토스가 준 실패 메시지. 실패했을 때만"),
    ("에스크로배송요청일시", "escrow_delivery_requested_at", "", "Y", "일시", "now()", "", "마지막으로 등록을 요청한 일시"),
    ("에스크로배송요청완료일시", "escrow_delivery_request_completed_at", "", "", "일시", "", "", "등록에 성공한 일시"),
])

table("delivery_issue", "배송문제", "파생(상세).\n보내는 중에 생긴 문제 1건과 처리, 택배사 배상.\n받은 뒤 알게 된 오배송·불량·파손은 반품요청의 사유로 담고, 파손의 택배사 배상만 여기에 둔다(D198)", [
    pk("배송문제번호", "delivery_issue_id", "배송 문제를"),
    ("배송번호", "delivery_id", "FK", "Y", "번호", "", "delivery.delivery_id", "문제가 생긴 송장의 번호"),
    ("문제유형코드", "issue_type_code", "", "Y", "코드", "", "code(ISSUE_TYPE)", "DELAY 지연, ADDRESS_ERROR 주소 오류, ABSENT 부재, REFUSED 수취 거부, LOST 분실, DAMAGED 파손, MISSING_ITEM 덜 보냄, NOT_RECEIVED 못 받음(DLV-08)"),
    ("문제발견일시", "issue_found_at", "", "Y", "일시", "now()", "", "문제를 알게 된 일시"),
    ("책임코드", "responsibility_code", "", "", "코드", "", "code(RESPONSIBILITY)", "SELLER 우리, CUSTOMER 고객, CARRIER 택배사. 확인 전에는 비어 있다"),
    ("처리방법코드", "handling_method_code", "", "", "코드", "", "code(ISSUE_HANDLING)", "RESEND 다시 보냄, PICKUP 회수, REFUND 환불, CLAIM_ONLY 택배사 배상만, NONE 조치 없음"),
    ("처리내용", "handling_content", "", "", "내용", "", "", "처리한 내용의 설명"),
    ("택배사확인내용", "carrier_check_content", "", "", "내용", "", "", "택배사에 물어 확인한 결과(받은 사람·장소 등, DLV-18)"),
    ("배상청구일시", "compensation_claimed_at", "", "", "일시", "", "", "택배사에 배상을 청구한 일시. 파손·일부 분실은 받은 날부터 14일 안(택배 약관 25조, DLV-17)"),
    ("배상청구금액", "compensation_claim_amount", "", "", "금액", "", "", "택배사에 청구한 금액(원)"),
    ("배상수령금액", "compensation_received_amount", "", "", "금액", "", "", "택배사에게 받은 금액(원)"),
    ("배상완료일시", "compensation_completed_at", "", "", "일시", "", "", "배상을 받은(또는 거절이 끝난) 일시"),
    ("문제해결일시", "issue_resolved_at", "", "", "일시", "", "", "문제가 끝난 일시. 비어 있으면 처리 중"),
    worker("작업자번호", "worker_id", "문제를 남기거나 마지막으로 고친 관리자의 번호. 시스템이 남겼으면 비어 있다"),
])

table("delivery_archive", "배송분리보관", "파생(상세).\n탈퇴하거나 동의를 철회한 사람의 송장 수령인 정보를 따로 보존하는 곳.\n주문을 분리보관할 때 함께 옮기고 배송에서는 비운다. 보존기한이 지나면 삭제한다(DLV-15, D97, D102)", [
    ("배송번호", "delivery_id", "PK,FK", "Y", "번호", "", "delivery.delivery_id", "정보를 분리한 송장의 번호(1:1)"),
    ("보관사유코드", "archive_reason_code", "", "Y", "코드", "", "code(ARCHIVE_RSN)", "WITHDRAWN 탈퇴, CONSENT_REVOKED 동의철회 중 하나"),
    ("보관일시", "archived_at", "", "Y", "일시", "now()", "", "이곳으로 옮긴 일시"),
    ("보존기한일자", "retention_until_date", "", "Y", "일자", "", "", "파기할 날짜. 같은 주문의 주문분리보관과 같다"),
    *recipient("옮긴 송장의", "암호화해 옮김"),
])

table("return_request", "반품요청", "핵심(대상).\n고객이 받은 뒤 반품이나 교환을 신청한 1건(D194). 화면에는 '반품 신청'으로 보인다(D202).\n회수 → 도착 → 검수 → 환불이나 교환품 발송으로 이어진다. 철회·거절해도 남는다(RFD-05·06·13)", [
    pk("반품요청번호", "return_request_id", "반품·교환 요청을"),
    ORDER[:7] + ("반품·교환하는 주문의 번호",),
    ("반품요청유형코드", "return_request_type_code", "", "Y", "코드", "", "code(RETURN_TYPE)", "RETURN 반품, EXCHANGE 교환(같은 상품의 색상·사이즈만, D176)"),
    ("반품사유코드", "return_reason_code", "", "Y", "코드", "", "code(RETURN_RSN)", "CHANGE_OF_MIND 단순변심, SIZE_COLOR 사이즈·색상 바꿈, DEFECT 불량, WRONG_ITEM 오배송, DAMAGED 파손, NOT_AS_DESCRIBED 광고와 다름, ETC 기타"),
    ("반품사유내용", "return_reason_content", "", "", "내용", "", "", "고객이 적은 자세한 사유. 적지 않으면 비어 있다"),
    ("책임코드", "responsibility_code", "", "Y", "코드", "", "code(RESPONSIBILITY)", "SELLER 우리, CUSTOMER 고객. 신청할 때 사유로 정하고 검수 뒤 관리자가 확정한다. 반품 배송비를 누가 내는지 정한다(법 18조 9항)"),
    ("요청주체코드", "request_actor_code", "", "Y", "코드", "", "code(CHANGE_ACTOR)", "신청한 쪽. CUSTOMER 고객, ADMIN 관리자(전화로 받은 신청 등)"),
    ("반품요청일시", "return_requested_at", "", "Y", "일시", "now()", "", "신청한 일시. 변심은 받은 날부터 7일 안만 받는다(RFD-02)"),
    ("반품요청상태코드", "return_request_status_code", "", "Y", "코드", "'REQUESTED'", "code(RETURN_STATUS)", "REQUESTED 요청, PICKING_UP 회수중, ARRIVED 도착, INSPECTED 검수완료, COMPLETED 완료, REVOKED 철회, REJECTED 거절"),
    ("반품도착일시", "return_arrived_at", "", "", "일시", "", "", "돌려받은 물건이 창고에 들어온 일시. 환불 기한 3영업일의 시작(법 18조 2항, D199)"),
    ("반품요청철회일시", "return_request_revoked_at", "", "", "일시", "", "", "고객이 회수 전에 신청을 철회한 일시(RFD-04)"),
    ("반품완료일시", "return_completed_at", "", "", "일시", "", "", "환불이나 교환품 발송까지 끝난 일시"),
    ("반품배송비금액", "return_delivery_fee_amount", "", "Y", "금액", "0", "", "고객 책임이면 반품정책의 반품 배송비, 우리 책임이면 0(원). 실제로 빼는 일은 환불이 한다(D185)"),
    ("교환왕복배송비금액", "exchange_round_trip_delivery_fee_amount", "", "Y", "금액", "0", "", "고객 책임 교환이면 반품정책의 교환 왕복 배송비, 아니면 0(원). 받는 방법은 PAY-16에서 정한다"),
])

table("return_item", "반품상품", "파생(교차).\n반품요청에 담은 주문상품·수량, 교환이면 바꿀 단품, 검수 결과(RFD-06, D194)", [
    ("반품요청번호", "return_request_id", "PK,FK", "Y", "번호", "", "return_request.return_request_id", "담긴 반품요청의 번호"),
    ("주문상품번호", "order_item_id", "PK,FK", "Y", "번호", "", "order_item.order_item_id", "돌려보내는 주문상품의 번호"),
    ("반품요청수량", "return_request_quantity", "", "Y", "수량", "", "", "돌려보내는 개수"),
    ("교환단품번호", "exchange_product_variant_id", "FK", "", "번호", "", "product_variant.product_variant_id", "교환이면 새로 받을 단품(같은 상품의 다른 색상·사이즈). 반품이면 비어 있다"),
    ("검수결과코드", "inspection_result_code", "", "", "코드", "", "code(INSPECTION_RESULT)", "PASS 합격, PARTIAL 일부 합격, REJECT 불합격. 검수 전에는 비어 있다"),
    ("검수합격수량", "inspection_pass_quantity", "", "", "수량", "", "", "검수에 합격한 개수. 이만큼 환불·교환하고 재고를 되돌린다(RFD-14)"),
    ("검수불합격사유내용", "inspection_reject_reason_content", "", "", "내용", "", "", "불합격 까닭(사용 흔적 등). 불합격이면 안내하고 반송한다(RFD-06)"),
    ("검수일시", "inspected_at", "", "", "일시", "", "", "검수한 일시"),
    worker("검수작업자번호", "inspection_worker_id", "검수한 관리자의 번호"),
])

table("return_image", "반품이미지", "파생(상세).\n불량·오배송·파손을 보여 주는 사진. 여러 장 올릴 수 있다(RFD-03, D177)", [
    pk("반품이미지번호", "return_image_id", "반품 사진을"),
    ("반품요청번호", "return_request_id", "FK", "Y", "번호", "", "return_request.return_request_id", "사진이 붙은 반품요청의 번호"),
    ("반품이미지URL", "return_image_url", "", "Y", "URL", "", "", "사진 파일의 주소"),
    ("반품이미지순번", "return_image_sequence", "", "Y", "순번", "", "", "보여 주는 순서(1부터)"),
])

table("return_request_status_history", "반품요청상태이력", "파생(이력).\n반품요청의 상태가 언제, 무엇에서 무엇으로, 누가, 왜 바뀌었는지 바뀔 때마다 1줄.\n주문상품상태이력과 같은 칸(RFD-15)", [
    pk("반품요청상태이력번호", "return_request_status_history_id", "상태 이력을"),
    ("반품요청번호", "return_request_id", "FK", "Y", "번호", "", "return_request.return_request_id", "상태가 바뀐 반품요청의 번호"),
    ("이전상태코드", "previous_status_code", "", "", "코드", "", "code(RETURN_STATUS)", "변경 전 상태. 처음 줄이면 비어 있다"),
    ("이후상태코드", "changed_status_code", "", "Y", "코드", "", "code(RETURN_STATUS)", "변경 후 상태"),
    ("상태변경일시", "status_changed_at", "", "Y", "정밀일시", "now(6)", "", "상태가 바뀐 일시. 같은 초의 순서도 구분한다(D110)"),
    ("변경주체코드", "change_actor_code", "", "Y", "코드", "", "code(CHANGE_ACTOR)", "CUSTOMER 고객, ADMIN 관리자, SYSTEM 시스템"),
    worker("작업자번호", "worker_id", "상태를 바꾼 관리자의 번호. 관리자가 바꾼 이력에만 있다"),
    ("변경사유코드", "change_reason_code", "", "", "코드", "", "code(RETURN_CHG_RSN)", "OVERDUE 기한 지남, INSPECTION_REJECT 검수 불합격, CUSTOMER_REVOKE 고객 철회, ETC 기타"),
    ("변경사유내용", "change_reason_content", "", "", "내용", "", "", "사유의 자세한 설명. 입력하지 않아도 된다"),
])

table("delivery_fee_policy", "배송비정책", "핵심(업무규칙).\n무료 배송 기준 금액과 기본 배송비.\n바꿀 때 고치지 않고 새 줄을 더해 예전 값이 남는다. 주문은 그때 금액을 저장한다(DLV-11)", [
    pk("배송비정책번호", "delivery_fee_policy_id", "배송비 정책을"),
    ("정책시작일시", "policy_start_at", "UK", "Y", "일시", "", "", "이 기준을 적용하기 시작한 일시. 주문일시 이전의 가장 늦은 행이 그 주문의 정책이다"),
    ("무료배송기준금액", "free_delivery_standard_amount", "", "Y", "금액", "", "", "이 금액 이상이면 기본 배송비가 무료(처음 값 30,000, 이용안내)"),
    ("기본배송비금액", "base_delivery_fee_amount", "", "Y", "금액", "", "", "무료 기준 미만일 때 받는 배송비(처음 값 3,000, 이용안내)"),
])

table("extra_delivery_fee_area", "추가배송비지역", "핵심(업무규칙).\n산간·도서 지역의 우편번호 범위와 추가금액.\n무료 배송이어도 받는다(DLV-12, D161)", [
    pk("추가배송비지역번호", "extra_delivery_fee_area_id", "추가 배송비 지역을"),
    ("지역명", "area_name", "", "Y", "명", "", "", "관리용 이름(예: 제주, 울릉도)"),
    ("시작우편번호", "start_postal_code", "", "Y", "우편번호", "", "", "범위의 첫 우편번호"),
    ("종료우편번호", "end_postal_code", "", "Y", "우편번호", "", "", "범위의 끝 우편번호(포함)"),
    ("추가배송비금액", "extra_delivery_fee_amount", "", "Y", "금액", "", "", "이 범위로 보낼 때 더 받는 금액(원)"),
    ("지역시작일시", "area_start_at", "", "Y", "일시", "", "", "이 금액을 적용하기 시작한 일시"),
    ("지역종료일시", "area_end_at", "", "", "일시", "", "", "적용을 끝낸 일시. 비어 있으면 지금도 적용"),
])

table("return_policy", "반품정책", "핵심(업무규칙).\n반품·교환에 쓰는 기준 값. 바꿀 때 새 줄을 더한다(D192).\n반품 배송비 금액은 교환·반품 안내에 미리 적는다(RFD-18)", [
    pk("반품정책번호", "return_policy_id", "반품 정책을"),
    ("정책시작일시", "policy_start_at", "UK", "Y", "일시", "", "", "이 기준을 적용하기 시작한 일시. 신청일시 이전의 가장 늦은 행이 그 신청의 정책이다"),
    ("변심반품일수", "change_of_mind_return_day_count", "", "Y", "수량", "", "", "변심 반품을 받는 기간. 받은 날부터 셈(처음 값 7, 법 17조 1항)"),
    ("반품배송비금액", "return_delivery_fee_amount", "", "Y", "금액", "", "", "고객 책임 반품의 편도 배송비(원)"),
    ("교환왕복배송비금액", "exchange_round_trip_delivery_fee_amount", "", "Y", "금액", "", "", "고객 책임 교환의 왕복 배송비(원)"),
])

# 공통 영역(D193): 공통_테이블.numbers에 넣는다
HOLIDAY = dict(name="holiday", kor="휴일", ent="휴일", desc="핵심(업무규칙, 공통).\n공휴일·대체공휴일·회사 휴무. 토·일은 넣지 않고 계산으로 뺀다.\n출고 3영업일(DLV-01), 환불 3영업일(RFD-08)을 셀 때 쓴다(D193)", cols=[
    ("휴일일자", "holiday_date", "PK", "Y", "일자", "", "", "쉬는 날짜"),
    ("휴일명", "holiday_name", "", "Y", "명", "", "", "쉬는 날 이름(예: 설날)"),
    ("휴일유형코드", "holiday_type_code", "", "Y", "코드", "", "code(HOLIDAY_TYPE)", "PUBLIC 공휴일, SUBSTITUTE 대체공휴일, COMPANY 회사 휴무"),
] + SYS, checks=[], idx=[])

CHECKS, INDEXES = {}, {}   # 조건 목록은 사용자 확인(안내 6번) 뒤에 채운다
for t in T:
    t["checks"], t["idx"] = CHECKS.get(t["name"], []), INDEXES.get(t["name"], [])

if __name__ == "__main__":
    build(T, "배송_테이블")
