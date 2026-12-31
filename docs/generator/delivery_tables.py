"""7. 물리 모델링 — 배송 테이블을 Numbers로 만듦.
실행: python3 docs/generator/delivery_tables.py  → docs/design/tables/배송_테이블.numbers
근거: docs/design/설계_기록.md (D159~D164, D186~D207). 칸 이름은 D202~D204, 코드는 D205.
휴일(holiday)은 공통 영역(D193)이라 common_tables.py에 둔다.
"""
from table_builder import SYS, build

# 컬럼: (논리, 물리, 키, 필수, 도메인, 기본값, 참조, 설명)
T = []
def table(name, kor, desc, cols, checks=(), idx=()):
    """테이블 하나를 목록 T에 더한다. 컬럼 끝에 시스템 컬럼(SYS)을 붙이고, 무결성 조건·인덱스도 함께 담는다."""
    T.append(dict(name=name, kor=kor, ent=kor, desc=desc, cols=cols + SYS, checks=list(checks), idx=list(idx)))

AUTO = "자동(AUTO_INCREMENT)"
# 자동 증가 일련번호 PK 컬럼 한 줄을 만든다(what: 무엇을 식별하는지 설명에 넣는 말).
def pk(kor, col, what): return (kor, col, "PK", "Y", "번호", AUTO, "", f"{what} 식별하는 일련번호. DB가 자동으로 부여한다")
# 작업한 관리자(admin)를 가리키는 FK 컬럼 한 줄을 만든다(nn="Y"이면 필수).
def worker(kor, col, ds, nn=""): return (kor, col, "FK", nn, "번호", "", "admin.admin_id", ds)
ORDER = ("주문번호", "order_id", "FK", "Y", "번호", "", "orders.order_id", "")
def recipient(what, enc="암호화", nn="Y", tail=""):
    """수령인 이름·전화번호·주소 컬럼 6줄을 만든다(what: 누구의 수령인인지, enc: 암호화 표시, nn: 필수 여부, tail: 설명 끝말)."""
    return [("수령인명", "recipient_name", "", nn, "암호문", "", "", f"{what} 받는 사람 이름({enc}){tail}"),
            ("수령인휴대전화번호", "recipient_mobile_phone_number", "", nn, "암호문", "", "", f"{what} 받는 사람 휴대전화번호({enc}){tail}"),
            ("수령인전화번호", "recipient_phone_number", "", "", "암호문", "", "", f"{what} 받는 사람 일반 전화번호({enc}). 없으면 비어 있다"),
            ("우편번호", "postal_code", "", nn, "우편번호", "", "", f"{what} 주소의 우편번호 다섯 자리{tail}"),
            ("기본주소", "base_address", "", nn, "암호문", "", "", f"{what} 도로명 주소({enc}){tail}"),
            ("나머지주소", "detail_address", "", "", "암호문", "", "", f"{what} 동·호수 등 나머지 주소({enc}). 입력하지 않았으면 비어 있다(주문배송지와 같음)")]

table("delivery", "배송", "핵심(대상).\n송장 1장 = 1줄. 처음 보냄·다시 보냄·교환품·검수 불합격 반송·반품 회수를 모두 담는다.\n송장을 출력하면(회수는 택배사에 접수해 송장번호를 받으면) 생기고, 송장을 취소해도 남는다.\n받는 곳은 보낸 그때의 값을 복사해 둔다(D160). 상태의 누가·언제·왜는 주문상품상태이력이 남긴다(D196).\n삭제하지 않는다(D159, D188)", [
    pk("배송번호", "delivery_id", "송장 1장을"),
    ORDER[:7] + ("이 송장으로 보내는(회수는 돌려받는) 주문의 번호",),
    ("택배사번호", "carrier_id", "FK", "Y", "번호", "", "carrier.carrier_id", "송장을 낸 택배사의 번호"),
    ("송장번호", "tracking_number", "", "Y", "외부키", "", "", "택배사가 준 송장번호. 숫자만 저장한다. 입력의 하이픈·빈칸은 지우고, 다른 글자는 거절(DLV-03, D285)"),
    ("배송사유코드", "delivery_reason_code", "", "Y", "코드", "", "code(DELIVERY_RSN)", "FIRST 처음, RESEND 다시 보냄, EXCHANGE 교환품, RETURN_BACK 검수 불합격 반송, PICKUP 반품 회수(DLV-09)"),
    ("원배송번호", "origin_delivery_id", "FK", "", "번호", "", "delivery.delivery_id", "다시 보냄이면 되돌아오거나 잃어버린 원래 송장의 번호. 처음 보냄이면 비어 있다"),
    ("반품요청번호", "return_request_id", "FK", "", "번호", "", "return_request.return_request_id", "회수·교환품·반송이면 그 반품요청의 번호. 그 밖에는 비어 있다(D188)"),
    *recipient("이 송장을", nn="", tail=". 분리보관하거나 끝나고 5년 뒤 파기하면 비우므로 그 전에만 필수(조건 162, D235)"),
    ("배송메시지", "delivery_message", "", "", "암호문", "", "", "택배 기사에게 남기는 요청(암호화). 주문배송지에서 복사하며 없으면 비어 있다. 분리보관(조건 183)이나 끝나고 5년 뒤 파기(주문 조건 54) 때 비운다(D235)"),
    ("배송상태코드", "delivery_status_code", "", "Y", "코드", "'PRINTED'", "code(DELIVERY_STATUS)", "PRINTED 송장출력, IN_TRANSIT 배송중, DELIVERED 배송완료, RETURNED 되돌아옴(물건이 창고에 도착한 때, D298), LOST 분실(택배사 확인 뒤 확정, D306), CANCELED 송장취소"),
    ("송장출력일시", "tracking_printed_at", "", "Y", "일시", "now()", "", "송장을 출력한(회수는 접수해 송장번호를 받은) 일시"),
    ("택배사인계일시", "carrier_handover_at", "", "", "일시", "", "", "택배사에 물건을 넘긴 일시. 이때부터 바로 취소할 수 없다(DLV-05)"),
    ("배송완료일시", "delivery_completed_at", "", "", "일시", "", "", "받는 사람에게 전달된(회수는 창고에 도착한) 일시. 관리자가 실제 도착 일시를 적으며 인계일시 이후~지금이어야 한다. 자동 구매확정 일수는 이 칸이 아니라 주문상품이 DELIVERED가 된 이력 일시(처리한 때)부터 센다(DLV-07, 주문 조건 39, D297)"),
    ("배송완료주체코드", "delivery_completed_actor_code", "", "", "코드", "", "code(CHANGE_ACTOR)", "배송완료를 정한 쪽. SYSTEM 택배 조회로 자동, ADMIN 관리자가 고침(DLV-07). 택배 조회 서비스를 고르기 전에는 ADMIN만(D291)"),
    ("수령장소", "receive_place", "", "", "명", "", "", "부재로 고객과 합의해 맡긴 곳(경비실 등). 맡기면 배송완료로 본다(DLV-19, 택배 약관 15조 2항)"),
    ("배송취소일시", "delivery_canceled_at", "", "", "일시", "", "", "잘못 뽑은 송장을 취소한 일시(DLV-03)"),
    ("배송취소사유내용", "delivery_cancel_reason_content", "", "", "내용", "", "", "송장을 취소한 까닭(예: 주소 잘못 입력). 송장취소면 필수(DLV-07 '왜', D299)"),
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
    ("반품요청번호", "return_request_id", "FK", "", "번호", "", "return_request.return_request_id", "받은 뒤 알게 된 파손·분실을 택배사에 청구할 때 그 반품요청의 번호(사진·검수를 찾음). 보내는 중의 문제면 비어 있다(Q128)"),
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
    ("상자도착일시", "box_arrived_at", "", "", "일시", "", "", "배송완료로 둔 채 분실로 적은 상자가 나중에 창고로 돌아온 일시. 적을 때 창고 개수를 한 번 더한다. 비어 있으면 돌아오지 않음(D310)"),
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
    *[("회수"+k, "pickup_"+e, "", n, d, "", "", ds.replace("회수할 곳의 받는 사람", "회수 때 물건을 내주는 사람").replace("주소의 우편번호", "우편번호")) for k, e, _, n, d, _, _, ds in recipient("회수할 곳의", nn="", tail=". 분리보관하거나 끝나고 5년 뒤 파기하면 비우므로 그 전에만 필수(조건 205, D235)")],
])

table("return_item", "반품상품", "파생(상세).\n반품요청에 담은 주문상품·수량, 교환이면 바꿀 단품, 검수 결과(RFD-06, D194)", [
    ("반품요청번호", "return_request_id", "PK,FK", "Y", "번호", "", "return_request.return_request_id", "담긴 반품요청의 번호"),
    ("주문상품번호", "order_item_id", "PK,FK", "Y", "번호", "", "order_item.order_item_id", "돌려보내는 주문상품의 번호"),
    ("반품요청수량", "return_request_quantity", "", "Y", "수량", "", "", "돌려보내는 개수"),
    ("교환단품번호", "exchange_product_variant_id", "FK", "", "번호", "", "product_variant.product_variant_id", "교환이면 새로 받을 단품(같은 상품의 다른 색상·사이즈). 반품이면 비어 있다"),
    ("검수결과코드", "inspection_result_code", "", "", "코드", "", "code(INSPECTION_RESULT)", "PASS 합격, PARTIAL 일부 합격, REJECT 불합격. 검수 전에는 비어 있다"),
    ("검수합격수량", "inspection_pass_quantity", "", "", "수량", "", "", "검수에 합격한 개수. 이만큼 환불·교환하고 묶인 개수에서 풀어 팔 수 있게 한다(재고변동 RTN_OK, RFD-14, D253)"),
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
    ("무료배송기준금액", "free_delivery_standard_amount", "", "Y", "금액", "", "", "상품 할인·쿠폰 할인을 뺀 상품 금액 합이 이 금액 이상이면 기본 배송비가 무료(처음 값 50,000, D214, D265. 키르시 이용안내는 30,000)"),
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

# 무결성(D209, 조건 156~201)과 인덱스. 202는 결제(refund), 203은 주문(orders), 201은 공통(holiday)
DEL = ('삭제', '', '배송·반품 기록은 삭제 거부(RESTRICT). 분리보관만 기한 뒤 삭제')
CHECKS = {
    "delivery": [
        ('규칙', '재고', '243. 송장을 뽑으면 보낸 단품의 잡아 둔 개수와 창고 개수를 함께 빼고(재고변동 OUT), 송장을 취소하면 되돌림(OUT_CNCL). 되돌아온 물건이 창고에 도착하면 그때 배송을 RETURNED로 바꾸고 같은 트랜잭션에서 창고 개수를 더함(DLV_BACK, 바로 팔 수 있음. 상했으면 DFCT로 묶음). 다시 보냄(RESEND)은 잡아 두지 않았으므로 팔 수 있는 개수를 확인하고 창고 개수만 뺌(OUT). 다시 보내지 않으면 배송문제의 처리방법대로 하고 물건은 창고에 남음(애플리케이션, D251, D255, D298)'),
        ('FK', 'order_id, carrier_id, origin_delivery_id, return_request_id', '156. 주문·택배사·원배송·반품요청 번호는 그 표에 있어야 함. 지우기 금지(RESTRICT)'),
        ('UK', 'carrier_id, tracking_number', '157. 같은 택배사의 송장번호 중복 금지(D163)'),
        ('CHECK', 'origin_delivery_id', '158. 배송사유가 RESEND이면 NOT NULL, FIRST이면 NULL'),
        ('CHECK', 'return_request_id', '159. 배송사유가 EXCHANGE·RETURN_BACK·PICKUP이면 NOT NULL, FIRST·RESEND이면 NULL'),
        ('CHECK', '상태와 일시', '160. IN_TRANSIT·DELIVERED·RETURNED·LOST이면 택배사인계일시 NOT NULL, DELIVERED이면 배송완료일시·배송완료주체코드 NOT NULL, CANCELED이면 배송취소일시·배송취소사유내용 NOT NULL이고 택배사인계일시 NULL, 아니면 둘 다 NULL(D299)'),
        ('CHECK', '일시 순서', '161. 송장출력일시 ≤ 택배사인계일시 ≤ 배송완료일시'),
        ('규칙', '수령인 5칸', '162. 수령인명·수령인휴대전화번호·우편번호·기본주소는 배송분리보관이나 5년 뒤 파기(주문 조건 54) 전에는 필수(애플리케이션, D235)'),
        ('CHECK', 'postal_code, 글자 칸', '163. 우편번호는 숫자 5자리. 송장번호·수령장소 등 글자 칸은 NULL이 아니면 빈 글자 금지'),
        ('규칙', 'delivery_status_code', '164. 상태 순서: PRINTED → IN_TRANSIT → DELIVERED·RETURNED·LOST, PRINTED → CANCELED. LOST는 택배사가 못 찾는다고 확인한 뒤 바꾸고, 그 배송에 문제유형 LOST인 배송문제가 있어야 함. 잃어버린 상자가 창고로 돌아오면 LOST → RETURNED(조건 243의 DLV_BACK과 함께). 뒤늦게 고객에게 도착했는데 회수하지 않고 주기로 하면 LOST → DELIVERED(창고 개수 그대로, 배송문제 처리방법 NONE과 처리내용). 다시 보냄(RESEND)은 원래 배송이 RETURNED·LOST이거나, DELIVERED인데 그 배송에 문제유형 LOST·처리방법 RESEND인 배송문제가 있을 때만(D309), 그 배송을 원배송번호로 가리키는 취소되지 않은 배송이 없을 때만(한 번만). 배송완료는 되돌리지 않음(누르기 전에 한 번 더 확인). 배송완료인데 고객이 못 받았고 택배사도 못 찾으면 상태는 DELIVERED 그대로 두고 배송문제에만 LOST로 적음. RETURNED는 물건이 창고에 도착했을 때 바꿈(조건 243)(애플리케이션, D297, D298, D306, D307, D308, D309)'),
        ('규칙', '출고 대상', '165. FIRST 송장은 결제 완료이고 결제보류가 아닌 주문상품만. 출고 기한은 대금을 모두 받은 날부터 3영업일(법 제15조 1항), 적립금으로만 낸 주문은 주문일시부터(D299). 나눠 보내는 중(SHIPPING)인 주문상품의 남은 수량도 됨(애플리케이션, DLV-01, 조건 120, D285)'),
        ('규칙', '한 번에 처리', '276. 관리자의 인계·배송완료는 50장까지 한 번에 처리하고 하나라도 안 되면 모두 하지 않음(한 트랜잭션). 송장 뽑기는 한 주문씩(애플리케이션, D297)'),
        ('규칙', '동시 처리', '166. 인계와 고객 취소가 동시에 오면 주문상품 줄을 잠가 먼저 처리된 쪽을 따름(애플리케이션, DLV-05)'),
        ('규칙', '받는 곳 복사', '167. FIRST·RESEND는 주문배송지에서, PICKUP은 고객이 적은 회수지에서 복사(애플리케이션, D160)'),
        ('규칙', '주문상품 상태', '168. 하나라도 인계되면 주문상품은 SHIPPING, 모든 수량이 도착하면 DELIVERED. 주문상품상태이력에 남김(애플리케이션, D163, D196)'),
        ('규칙', '에스크로 나눠 보내기', '169. 에스크로 결제는 한 주문상품을 두 송장에 나눠 보내지 않음(애플리케이션, 토스 상품 하나 = 배송 하나, Q125)'),
        ('규칙', '인계 뒤 취소', '170. 택배사에 넘긴 뒤에는 바로 취소할 수 없고 반품으로 처리. 송장을 뽑은 뒤·넘기기 전에는 손님 취소·배송지 변경을 막고 관리자가 송장을 취소한 뒤에만 됨(주문 조건 35, D290)(애플리케이션, DLV-05)'),
        DEL],
    "carrier": [
        ('UK', 'provider_carrier_code', '171. 토스 택배사 코드 중복 금지. 지우지 않고 사용여부만 끔'),
        ('CHECK', 'carrier_name, delivery_lookup_url', '172. NULL이 아니면 빈 글자 금지'),
        ('삭제', 'carrier', '171. 송장이 있는 택배사는 삭제 거부(RESTRICT)')],
    "delivery_item": [
        ('FK', 'delivery_id, order_item_id, sent_product_variant_id', '156. 배송·주문상품·단품 번호는 그 표에 있어야 함'),
        ('CHECK', 'delivery_quantity', '173. 1 이상'),
        ('규칙', '수량 합', '174. 한 주문상품의 처음·다시 보냄 송장 수량 합(CANCELED 송장, 다시 보낸 원래 송장 제외) ≤ 주문 수량. 회수·교환품·반송 송장은 반품요청을 따름(애플리케이션, DLV-02, D212)'),
        ('규칙', 'sent_product_variant_id', '175. EXCHANGE가 아니면 주문상품의 단품과 같고, EXCHANGE이면 반품상품의 교환단품(애플리케이션, D206)'),
        DEL],
    "escrow_delivery": [
        ('FK', 'delivery_id, order_item_id', '176. 배송상품에 있어야 함(1:1). 에스크로 결제의 배송상품만(애플리케이션)'),
        ('CHECK', '요청 결과', '177. 요청상태 DONE이면 대행사배송키·요청완료일시 NOT NULL, FAILED이면 요청실패코드 NOT NULL. 요청시도횟수 1 이상'),
        ('규칙', 'request_failure_content', '228. 사람이 쓴 글은 개인정보를 파기할 때(분리보관 조건 41·183 또는 끝나고 5년 뒤 주문 조건 54) (개인정보 파기)로 바꿈. 결제 조건 131과 같음(애플리케이션, D236)'),
        ('규칙', 'provider_escrow_product_key', '178. 같은 토스 상품은 성공한 등록 하나. 다시 보내면 토스 배송 수정(송장 정정)으로 바꿈(애플리케이션, 토스 에스크로 가이드)'),
        DEL],
    "delivery_issue": [
        ('FK', 'delivery_id, return_request_id', '156. 배송·반품요청 번호는 그 표에 있어야 함(206: 반품요청번호, Q128)'),
        ('CHECK', '금액·일시', '179. 금액은 0 이상. 배상수령금액이 있으면 배상청구일시 NOT NULL. 문제해결일시 ≥ 문제발견일시. 상자도착일시는 문제유형이 LOST일 때만 있고 ≥ 문제발견일시(D310)'),
        ('규칙', 'box_arrived_at', '278. 배송이 DELIVERED인데 문제유형 LOST인 상자가 창고로 돌아오면 배송상태는 그대로 두고, 상자도착일시를 적으면서 같은 트랜잭션에서 창고 개수를 더함(재고변동 DLV_BACK, 상했으면 DFCT로 묶음). 상자도착일시가 비어 있을 때 한 번만. 문제해결일시가 차 있어도 적을 수 있음. 배송이 LOST이면 이 칸이 아니라 조건 164대로 RETURNED로 바꿈(애플리케이션, D307, D310)'),
        ('규칙', '배상 청구 기한', '180. 파손·일부 분실은 받은 날부터 14일 안에 청구하도록 관리자에게 알림(애플리케이션, 택배 약관 25조, DLV-17)'),
        ('규칙', 'handling_content, carrier_check_content', '228. 사람이 쓴 글은 개인정보를 파기할 때(분리보관 조건 41·183 또는 끝나고 5년 뒤 주문 조건 54) (개인정보 파기)로 바꿈. 결제 조건 131과 같음(애플리케이션, D236)'),
        ('규칙', '못 받음', '181. NOT_RECEIVED는 택배사확인내용을 채워야 해결. 못 찾으면 배송문제에 LOST로 새 줄을 만들고 배송상태는 바꾸지 않음(애플리케이션, D189, D309)'),
        ('규칙', '고객 부담', '182. ADDRESS_ERROR(고객이 잘못 적음)·ABSENT·REFUSED로 되돌아오면 왕복 배송비는 고객 부담(애플리케이션, D187)'),
        DEL],
    "delivery_archive": [
        ('규칙', '옮기기', '183. 옮길 때 같은 트랜잭션에서 배송의 수령인 칸·배송메시지·수령장소(D285)와 반품요청의 회수지 칸을 비움(배송메시지는 옮기지 않음, D235). 사람이 쓴 글(조건 228)과 반품 사진(조건 229)도 같은 때 처리(D236). 보존기한일자는 같은 주문의 주문분리보관과 같고, 지나면 삭제(애플리케이션, DLV-15)'),
        ('CHECK', 'postal_code', '163. 숫자 5자리')],
    "return_request": [
        ('규칙', '재고', '244. 회수한 물건이 창고에 도착하면(return_arrived_at) 반품상품마다 창고 개수와 묶인 개수를 함께 늘림(재고변동 RTN, 애플리케이션, D253)'),
        ('FK', 'order_id', '184. 주문 번호는 주문 표에 있어야 함. 지우기 금지'),
        ('CHECK', '상태와 일시', '185. ARRIVED·INSPECTED·COMPLETED이면 반품도착일시 NOT NULL, REVOKED이면 반품요청철회일시 NOT NULL, COMPLETED이면 반품완료일시 NOT NULL'),
        ('CHECK', '금액', '186. 두 금액은 0 이상. 책임이 SELLER이면 둘 다 0, 유형이 RETURN이면 교환왕복배송비금액 0'),
        ('규칙', '신청 기한', '187. 변심(CHANGE_OF_MIND·SIZE_COLOR)은 배송완료일부터 반품정책의 일수 안, 광고와 다름(불량 포함)은 받은 날부터 3개월·안 날부터 30일 안. 변심은 구매확정 전만, 광고와 다름은 구매확정 뒤에도 받음(D315)(애플리케이션, 법 17조, RFD-02)'),
        ('규칙', '철회', '188. 철회는 REQUESTED일 때만(애플리케이션, RFD-04)'),
        ('규칙', 'return_request_status_code', '189. 상태 순서: REQUESTED → PICKING_UP → ARRIVED → INSPECTED → COMPLETED, REQUESTED → REVOKED·REJECTED(애플리케이션)'),
        ('규칙', '에스크로', '190. 에스크로 결제는 구매확정 전에는 주문 전체만 반품(애플리케이션, RFD-17)'),
        ('규칙', '자동 구매확정', '191. 반품이 진행 중(REQUESTED~INSPECTED)인 주문상품은 자동·손님 직접 모두 구매확정하지 않음(애플리케이션, 주문 Q37, Q125, D285)'),
        ('CHECK', 'responsibility_code', '204. 반품의 책임은 SELLER·CUSTOMER만. 택배사 탓은 우리가 고객 대신 처리하므로 SELLER(Q128)'),
        ('규칙', '회수지', '205. 회수지 4칸(이름·휴대전화·우편번호·기본주소)은 분리보관 전에는 필수. 처음에는 주문배송지를 보여 주고 고객이 고칠 수 있음. 회수 송장을 만들 때 배송 수령인 칸에 복사(D203). 분리보관하거나 끝나고 5년 뒤 파기할 때 비움(회수 송장의 주소는 배송분리보관에 남음)(애플리케이션, Q128, D235)'),
        ('CHECK', 'pickup_postal_code', '163. 숫자 5자리'),
        ('규칙', 'return_reason_content', '228. 사람이 쓴 글은 개인정보를 파기할 때(분리보관 조건 41·183 또는 끝나고 5년 뒤 주문 조건 54) (개인정보 파기)로 바꿈. 결제 조건 131과 같음(애플리케이션, D236)'),
        ('규칙', '환불 기한', '192. 환불기한 = 반품도착일시 + 3영업일(휴일 표로 셈, 결제 조건 150과 함께)'),
        DEL],
    "return_item": [
        ('규칙', '재고', '245. 검수 합격은 묶인 개수에서 풂(RTN_OK), 불합격 반송은 창고·묶인 개수를 함께 뺌(RTN_BACK). 교환은 신청을 받아 줄 때 exchange_product_variant_id의 잡아 둔 개수를 늘리고, 없으면 RFD-13(애플리케이션, D253, D255)'),
        ('FK', 'return_request_id, order_item_id, exchange_product_variant_id', '184. 반품요청·주문상품·단품 번호는 그 표에 있어야 함'),
        ('CHECK', '수량·검수', '193. 반품요청수량 1 이상. 검수합격수량은 0~반품요청수량(PASS이면 같음, REJECT이면 0). 검수결과·검수일시·검수작업자번호는 함께 채움'),
        ('CHECK', 'exchange_product_variant_id', '194. 유형이 EXCHANGE이면 NOT NULL이고 같은 상품의 다른 단품(애플리케이션), RETURN이면 NULL'),
        ('규칙', 'inspection_reject_reason_content', '228. 사람이 쓴 글은 개인정보를 파기할 때(분리보관 조건 41·183 또는 끝나고 5년 뒤 주문 조건 54) (개인정보 파기)로 바꿈. 결제 조건 131과 같음(애플리케이션, D236)'),
        ('규칙', '수량 합', '195. 한 주문상품의 반품 수량 합(REVOKED·REJECTED 제외) ≤ 배송완료된 수량(애플리케이션)'),
        DEL],
    "return_image": [
        ('FK', 'return_request_id', '184. 반품요청 번호는 그 표에 있어야 함'),
        ('UK', 'return_request_id, return_image_sequence', '196. 같은 반품의 순번 중복 금지. 순번 1 이상'),
        ('삭제', 'return_image', '229. 개인정보를 파기할 때(분리보관 조건 41·183 또는 끝나고 5년 뒤 주문 조건 54) 사진 파일과 이 줄을 지움(애플리케이션, D236)')],
    "return_request_status_history": [
        ('규칙', 'change_reason_content', '228. 사람이 쓴 글은 개인정보를 파기할 때(분리보관 조건 41·183 또는 끝나고 5년 뒤 주문 조건 54) (개인정보 파기)로 바꿈. 결제 조건 131과 같음(애플리케이션, D236)'),
        ('CHECK', 'previous_status_code', '197. changed_status_code와 달라야 함. 변경주체가 ADMIN이면 작업자번호 NOT NULL, 아니면 NULL(주문 조건 24·61과 같음)'),
        DEL],
    "delivery_fee_policy": [
        ('UK', 'policy_start_at', '198. 중복 금지. 금액은 0 이상'),
        ('삭제', 'delivery_fee_policy', '적용한 정책은 삭제하지 않음')],
    "extra_delivery_fee_area": [
        ('CHECK', '범위', '199. 시작우편번호 ≤ 종료우편번호(숫자 5자리), 추가배송비금액 1 이상, 지역시작일시 < 지역종료일시'),
        ('규칙', '겹침', '199. 같은 때에 우편번호 범위가 겹치지 않음(애플리케이션)')],
    "return_policy": [
        ('UK', 'policy_start_at', '200. 중복 금지. 변심반품일수 1 이상, 금액 0 이상'),
        ('삭제', 'return_policy', '적용한 정책은 삭제하지 않음')],
}
INDEXES = {
    "delivery": [
        ('uk_delivery_tracking', 'carrier_id, tracking_number', '송장번호 중복 방지(조건 157)'),
        ('idx_delivery_order', 'order_id, tracking_printed_at', '주문의 송장 조회'),
        ('idx_delivery_status', 'delivery_status_code, tracking_printed_at', '배송중인 송장의 택배 조회'),
        ('idx_delivery_origin', 'origin_delivery_id', '다시 보낸 송장 찾기'),
        ('idx_delivery_return', 'return_request_id', '반품의 회수·교환품 송장'),
    ],
    "carrier": [('uk_carrier_provider_code', 'provider_carrier_code', '조건 171')],
    "delivery_item": [
        ('idx_delivery_item_order_item', 'order_item_id', '주문상품의 보낸 수량 합(조건 174)'),
        ('idx_delivery_item_variant', 'sent_product_variant_id', '단품의 출고 조회(재고)'),
    ],
    "escrow_delivery": [('idx_escrow_delivery_request', 'escrow_delivery_request_status_code, escrow_delivery_requested_at', '실패한 등록 다시 시도')],
    "delivery_issue": [
        ('idx_delivery_issue_return', 'return_request_id', '반품의 택배사 청구'),
        ('idx_delivery_issue_delivery', 'delivery_id, issue_found_at', '송장의 문제 조회'),
        ('idx_delivery_issue_open', 'issue_resolved_at, issue_found_at', '처리 중인 문제'),
    ],
    "delivery_archive": [('idx_delivery_archive_retention', 'retention_until_date', '기한이 지난 행 파기')],
    "return_request": [
        ('idx_return_request_order', 'order_id, return_requested_at', '주문의 반품 조회'),
        ('idx_return_request_status', 'return_request_status_code, return_requested_at', '처리할 반품 목록'),
    ],
    "return_item": [('idx_return_item_order_item', 'order_item_id', '주문상품의 반품 수량 합(조건 195)')],
    "return_image": [('uk_return_image_sequence', 'return_request_id, return_image_sequence', '조건 196')],
    "return_request_status_history": [('idx_return_history_request', 'return_request_id, status_changed_at', '반품의 이력 조회')],
    "delivery_fee_policy": [('uk_delivery_fee_policy_start', 'policy_start_at', '조건 198')],
    "extra_delivery_fee_area": [('idx_extra_area_postal', 'start_postal_code, end_postal_code', '우편번호로 추가금액 찾기')],
    "return_policy": [('uk_return_policy_start', 'policy_start_at', '조건 200')],
}
for t in T:
    t["checks"], t["idx"] = CHECKS[t["name"]], INDEXES[t["name"]]

if __name__ == "__main__":
    build(T, "배송_테이블")
