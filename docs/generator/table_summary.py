"""'테이블 목록' 탭의 한 줄 설명(사용자 요청 2026-11-25). 자세한 설명은 각 테이블 탭의 2행(생성기의 desc)."""
SUMMARY = {
    # 상품·전시
    "product": "파는 옷 한 모델의 이름, 설명, 판매 상태를 저장한다",
    "product_variant": "상품의 색상×사이즈 조합과 남은 재고 수량을 저장한다",
    "product_image": "상품 사진의 주소와 보여 줄 순서를 저장한다",
    "product_measurement": "사이즈마다 부위별로 잰 길이(cm)를 저장한다",
    "product_material": "옷의 부위마다 쓴 섬유와 비율(%)을 저장한다",
    "product_price_history": "상품의 정상가격과 할인을 적용 기간별로 저장한다",
    "sale_status_history": "상품의 판매 상태를 언제, 누가, 어떻게 바꿨는지 저장한다",
    "stock_change_history": "단품 재고가 늘거나 준 수량과 이유를 저장한다",
    "display_group": "상품을 모아 보여 주는 카테고리와 기획전을 저장한다",
    "display_product": "카테고리·기획전에 어떤 상품을 몇 번째로 보여 줄지 저장한다",
    "product_notice": "품목(의류·신발·가방 등)마다 다른 상품정보고시 내용을 저장한다",
    "common_notice": "모든 상품에 똑같이 보여 주는 품질보증기준과 A/S 정보를 저장한다",
    "code_group": "코드를 종류별로 묶는 이름을 저장한다(예: 색상, 판매상태)",
    "code": "화면에서 고르는 코드 값과 이름을 저장한다(예: BK 블랙)",
    # 고객
    "member": "가입한 회원의 이름, 연락처, 현재 상태와 등급을 저장한다",
    "member_login": "회원이 로그인하는 방법(아이디·네이버·카카오·구글)을 저장한다",
    "member_password": "아이디로 로그인하는 회원의 비밀번호(해시)와 잠금 정보를 저장한다",
    "member_verification": "문자·이메일로 보낸 인증번호나 링크의 요청을 저장한다",
    "member_address": "회원이 주소록에 등록한 받는 사람과 주소를 저장한다",
    "member_grade": "회원 등급의 이름, 되는 기준, 추가 적립률을 저장한다",
    "member_grade_history": "회원이 어느 등급을 언제부터 언제까지 가졌는지 저장한다",
    "member_status_history": "회원 상태(정상·정지·탈퇴)가 언제, 왜 바뀌었는지 저장한다",
    "terms": "이용약관·개인정보 등 약관의 내용을 버전마다 저장한다",
    "member_terms_agreement": "회원이 어느 약관에 언제 동의하거나 철회했는지 저장한다",
    "member_change_history": "이름·연락처 같은 회원 정보가 언제 어떻게 바뀌었는지 저장한다",
    "login_history": "로그인을 시도한 일시, 성공 여부, 접속한 IP 주소를 저장한다",
    "product_like": "회원이 좋아요를 누른 상품을 저장한다",
    "wishlist": "회원이 나중에 보려고 담아 둔 상품을 저장한다",
    "restock_alert": "품절 단품이 다시 들어오면 알려 달라는 회원의 신청을 저장한다",
    # 주문
    "cart": "장바구니의 주인(회원 또는 비회원 브라우저)을 저장한다",
    "cart_item": "장바구니에 담은 단품과 수량을 저장한다",
    "orders": "주문 1건의 주문자, 주문일시, 결제할 금액을 저장한다",
    "order_item": "주문에 담긴 단품마다 주문 당시 가격, 수량, 현재 상태를 저장한다",
    "order_item_status_history": "주문상품의 상태를 언제, 누가, 왜 바꿨는지 저장한다",
    "order_address": "주문한 상품을 받을 사람과 주소를 저장한다",
    "order_terms_agreement": "비회원이 주문할 때 동의한 약관을 저장한다",
    "order_memo": "상담사나 관리자가 주문에 남긴 내부 메모를 저장한다",
    "order_archive": "탈퇴하거나 동의를 철회한 사람의 주문 개인정보를 따로 보관한다",
    "order_policy": "자동 구매확정 일수처럼 주문에 적용하는 기준 값을 저장한다",
    # 결제
    "payment": "주문을 결제하려고 한 시도 1건을 저장한다",
    "payment_policy": "결제수단마다 적용하는 결제 기한을 저장한다",
    "payment_card": "카드로 낸 결제의 카드사·할부·승인번호를 저장한다",
    "payment_virtual_account": "발급한 가상계좌와 입금 기한·입금 일시를 저장한다",
    "payment_easy": "간편결제로 실제 낸 금액과 할인 금액을 저장한다",
    "refund": "고객에게 돌려줄 돈 1건과 차감·지연배상을 저장한다",
    "refund_item": "환불에서 돌려주는 주문상품과 수량·금액을 저장한다",
    "payment_cancel": "결제를 취소한 요청과 결과를 저장한다",
    "payment_hold": "의심 결제를 보류하고 푼 기록을 저장한다",
    "payment_provider_notification": "결제 대행사가 보낸 통지와 처리 결과를 저장한다",
    "cash_receipt": "현금영수증 발급과 취소를 저장한다",
    "payment_archive": "탈퇴한 사람의 가상계좌번호·입금자명을 따로 저장한다",
}


def split(t):
    """desc '핵심(대상).\\n설명…' → (구분, 유형, 자세한 설명)"""
    head, detail = t["desc"].split("\n", 1)
    kind, sub = head.rstrip(".").rstrip(")").split("(")
    return kind, sub, detail
