"""주문 화면과 테이블 컬럼을 나란히 놓은 PDF를 만든다. 실행: python3 docs/generator/order_screen_pdf.py 결과.pdf
화면은 캡처의 칸만 참고해 새로 그린 와이어프레임. 예시 값은 example_data.py에서 읽는다. 11개 테이블, 5쪽."""
import html, os, subprocess, sys, tempfile
sys.path.insert(0, os.path.dirname(__file__))
import example_data as X

# 컬럼 → (종류, 설명). S 화면에 보임·입력, C 화면 값으로 계산·복사, 없으면 화면에 없음
PLACE = {
 "orders": {
  "normal_total_amount": ("S", "상품금액"), "product_discount_total_amount": ("S", "상품할인"), "coupon_discount_total_amount": ("S", "쿠폰"),
  "delivery_fee_amount": ("S", "배송비"), "used_point_amount": ("S", "적립금"), "expected_payment_amount": ("S", "결제예정금액"),
  "order_id": ("N", "DB가 자동으로 붙임"), "order_number": ("N", "주문할 때 만듦. 주문 완료·상세 화면에 보일 값(캡처 없음)"),
  "order_request_key": ("N", "주문서를 열 때 자동. 두 번 눌러도 한 번만 주문"), "member_id": ("N", "로그인한 회원. 비회원이면 비어 있음"),
  "ordered_at": ("N", "결제하기를 누른 일시"), "order_channel_code": ("N", "접속한 곳을 자동 저장"), "order_source_code": ("N", "장바구니 주문하기·바로구매 중 누른 버튼으로 자동 저장(D260)"), "payment_expires_at": ("N", "결제수단에 따라 정함(결제 영역)"),
  "personal_data_removed_at": ("N", "비회원주문 줄·주문배송지를 분리보관·파기할 때"), "extra_delivery_fee_amount": ("N", "주소가 추가배송비지역이면 서버가 계산(DLV-12, D200). 예시 주문 1은 0원"), "member_linked_at": ("N", "가입한 뒤 '내 주문 가져오기'에서 채움(D225)")},
 "guest_order": {"order_id": ("N", "orders에서. 비회원 주문만 줄이 있음(D227)"),
  "orderer_name": ("C", "'받으시는 분'을 복사. 회원 주문은 저장하지 않고 회원 정보를 읽음(D227)"),
  "orderer_mobile_phone_number": ("C", "'휴대전화'를 복사"), "orderer_mobile_phone_hash": ("C", "주문자 휴대전화를 해시"),
  "orderer_email": ("S", "이메일 칸. 예시 값은 비회원 주문 2번"), "guest_password_hash": ("C", "조회 비밀번호 칸을 해시"),
  "guest_lookup_failure_count": ("N", "비회원 주문조회 때 씀"), "guest_lookup_locked_until_at": ("N", "비회원 주문조회 때 씀")},
 "order_item": {
  "product_name": ("S", "상품 줄"), "color_name": ("S", "상품 줄"), "size_name": ("S", "상품 줄"), "order_quantity": ("S", "상품 줄"),
  "normal_unit_price": ("S", "상품 줄의 할인 전 가격"), "sale_unit_price": ("S", "상품 줄의 판매 가격"),
  "product_discount_amount": ("C", "모두 더하면 '상품할인'"), "coupon_discount_amount": ("C", "모두 더하면 '쿠폰'"), "point_discount_amount": ("C", "모두 더하면 '적립금'"),
  "order_item_payment_amount": ("C", "모두 더하고 배송비를 더하면 '결제예정금액'"), "expected_product_point_amount": ("C", "모두 더하면 '상품별'"),
  "expected_member_point_amount": ("C", "모두 더하면 '회원'"), "expected_coupon_point_amount": ("C", "모두 더하면 적립 예정의 '쿠폰'"),
  "order_item_id": ("N", "DB가 자동으로 붙임"), "order_id": ("N", "orders에서"), "product_variant_id": ("N", "고른 색상·사이즈의 단품"),
  "origin_order_item_id": ("N", "일부 수량을 취소해 나눌 때"), "product_variant_code": ("N", "출고·바코드용 품번"), "order_item_status_code": ("N", "주문할 때 PENDING. 예시 값은 배송중으로 바뀐 뒤")},
 "order_address": {
  "recipient_name": ("S", "받으시는 분"), "recipient_mobile_phone_number": ("S", "휴대전화"), "recipient_phone_number": ("S", "일반전화"), "postal_code": ("S", "우편번호"),
  "base_address": ("S", "기본주소"), "detail_address": ("S", "나머지주소"), "delivery_message": ("S", "배송메시지"), "order_id": ("N", "orders에서")},
 "order_terms_agreement": {"terms_id": ("C", "체크한 약관마다 한 줄. 그때 시행 중인 버전"), "order_id": ("N", "orders에서"), "agreed_at": ("N", "동의한 일시"), "revoked_at": ("N", "나중에 동의를 철회할 때. 예시는 2번 약관(비회원 개인정보)")},
 "cart": {"cart_id": ("N", "DB가 자동으로 붙임"), "member_id": ("N", "로그인한 회원. 비회원이면 비어 있음"), "guest_token_hash": ("N", "비회원 브라우저 쿠키 값을 해시"),
  "expires_at": ("N", "마지막으로 담거나 바꾼 때 + 보관 일수(비회원만)")},
 "cart_item": {"cart_item_id": ("N", "DB가 자동으로 붙임"), "cart_id": ("N", "cart에서"), "product_variant_id": ("C", "고른 색상·사이즈의 단품. 옵션변경하면 바뀜"), "cart_quantity": ("S", "수량 칸")},
 "order_item_status_history": {"order_item_status_history_id": ("N", "DB가 자동으로 붙임"), "order_item_id": ("N", "상태가 바뀐 주문상품"), "previous_status_code": ("N", "바뀌기 전 상태. 첫 줄이면 비어 있음"),
  "changed_status_code": ("N", "바뀐 뒤 상태"), "status_changed_at": ("N", "바뀐 일시"), "change_actor_code": ("N", "고객·관리자·시스템 중 누가 바꿨나"), "worker_id": ("N", "관리자가 바꿨을 때만"),
  "change_reason_code": ("N", "취소하면 꼭 남김"), "change_reason_content": ("N", "사유가 기타이면 꼭 남김")},
 "order_memo": {"order_memo_id": ("N", "DB가 자동으로 붙임"), "order_id": ("N", "메모를 남긴 주문"), "memo_writer_id": ("N", "메모를 쓴 상담사·관리자"), "memo_content": ("N", "상담사·관리자가 적은 내용")},
 "order_archive": {"order_id": ("N", "옮긴 주문"), "archive_reason_code": ("N", "탈퇴 또는 동의 철회"), "archived_at": ("N", "옮긴 일시"), "retention_until_date": ("N", "주문이 끝난 날 + 5년"),
  **{c: ("N", "비회원은 guest_order, 회원은 회원 표에서 옮김(D227)") for c in ("orderer_name", "orderer_mobile_phone_number", "orderer_mobile_phone_hash", "orderer_email")},
  **{c: ("N", "order_address에서 옮김") for c in ("recipient_name", "recipient_mobile_phone_number", "recipient_phone_number", "postal_code", "base_address", "detail_address")}},
 "order_policy": {"order_policy_id": ("N", "DB가 자동으로 붙임"), "policy_start_at": ("N", "관리자가 정한 적용 시작"), "auto_confirm_day_count": ("N", "관리자가 정함"),
  "guest_cart_keep_day_count": ("N", "관리자가 정함"), "unpaid_order_keep_day_count": ("N", "관리자가 정함")},
}
# 표에 보일 예시 행(줄 고르는 조건, 이름). 없으면 첫 행
EX = {"order_terms_agreement": (lambda d: (d["order_id"], d["terms_id"]) == (2, 2), "주문 2번"), "cart": (lambda d: d["cart_id"] == 1, "1번, 결제 전"),
      "cart_item": (lambda d: d["cart_id"] == 1, "상품 1"), "order_item_status_history": (lambda d: d["changed_status_code"] == "CANCELED", "취소한 줄"),
      "order_memo": (lambda d: d["order_memo_id"] == 1, "메모 1번"), "order_archive": (lambda d: d["order_id"] == 8, "주문 8번"), "order_policy": (lambda d: d["order_policy_id"] == 8, "정책 8번")}
SYS = {"created_at": "줄이 생긴 일시", "created_by": "관리자가 만들었을 때만", "updated_at": "줄을 고친 일시", "updated_by": "관리자가 고쳤을 때만"}
COLOR = {"orders": "#1d4ed8", "order_item": "#047857", "order_address": "#b45309", "order_terms_agreement": "#7e22ce", "cart": "#be123c", "cart_item": "#0f766e",
         "order_item_status_history": "#4338ca", "order_memo": "#a16207", "order_archive": "#9f1239", "order_policy": "#15803d", "guest_order": "#0e7490"}
CART = ["cart", "cart_item"]
REST = ["order_item_status_history", "order_policy", "order_archive", "order_memo"]
PAGES = [CART, ["orders", "guest_order"], ["order_item"], ["order_address", "order_terms_agreement"], REST]
used = set()
# 테이블 t의 영문 컬럼 이름 목록을 돌려준다.
def cols(t): return [c[1] for c in X.TABLES[t]["cols"]]
# 테이블 t의 컬럼 c의 한글 이름을 돌려준다.
def kor(t, c): return next(x[0] for x in X.TABLES[t]["cols"] if x[1] == c)
# 테이블 t의 컬럼 c가 화면 어디에 있는지(구분, 설명)를 돌려준다. PLACE에 없으면 시스템 컬럼 설명을 쓴다.
def info(t, c): return PLACE[t].get(c) or ("N", SYS[c])
def pins(page, *refs):
    """번호 핀. 이 쪽의 테이블 컬럼만 그린다. 돌려주는 값: (핀 HTML, 강조 색 style)"""
    out, color = "", ""
    for r in refs:
        t, c = r.split(".")
        if t not in page: continue
        used.add((t, c)); k = info(t, c)[0]; assert k != "N", r
        color = color or COLOR[t]; out += f'<span class="pin {k}" style="--c:{COLOR[t]}" title="{c}">{cols(t).index(c) + 1}</span>'
    return out, color
won = lambda n: f"{n:,}원"
esc = lambda v: html.escape(str(v)) if v not in (None, "") else "&nbsp;"
PIC = '<svg class="pic" viewBox="0 0 60 72" preserveAspectRatio="none"><rect x=".7" y=".7" width="58.6" height="70.6"/><path d="M0 0L60 72M60 0L0 72"/></svg>'
def hot(page, body, *refs, cls=""):
    """화면 요소 글(body)을 감싸고, 연결된 컬럼(refs)이 있으면 번호 핀과 색을 붙인 HTML을 돌려준다."""
    p, c = pins(page, *refs)
    return f'<span class="el {cls}{" hot" if p else ""}" style="--c:{c}">{body}</span>' + (f'<span class="ps">{p}</span>' if p else "")
def inp(page, v, *refs, w="", ph=""):
    """입력칸 모양의 HTML을 만든다. 값이 없으면 밑줄과 안내 글(ph)을 보이고, 컬럼 핀을 붙인다."""
    body = esc(v) if v not in (None, "") else f'<u>{ph or "&nbsp;"}</u>'
    return f'<span class="f" style="--{w.replace("width", "w")}">' + hot(page, body, *refs, cls="inp") + '</span>'
def frame(title, url, step, body, login):
    """브라우저 창 틀(주소창·로고·메뉴·단계 표시) 안에 화면 본문(body)을 넣은 와이어프레임 HTML을 돌려준다."""
    st = " <i>›</i> ".join(f'<b>{x}</b>' if x == step else x for x in ("장바구니", "주문서", "주문완료"))
    return f'''<div class="wf"><div class="bar"><span class="dot"></span><span class="dot"></span><span class="dot"></span><span class="url">https://shop.example.com/{url}</span></div>
<div class="top"><span class="logo">LOGO</span><span class="nav">신상품 &nbsp;&nbsp; 아우터 &nbsp;&nbsp; 상의 &nbsp;&nbsp; 하의 &nbsp;&nbsp; 기획전</span><span class="ut">검색 &nbsp; {login} &nbsp; 장바구니</span></div>
<div class="pt"><span class="h">{title}</span><span class="st">{st}</span></div>{body}</div>'''
def screen(page):
    """주문서 화면(주문 상품·배송지·결제 금액·적립 예정·약관 동의) 와이어프레임 HTML을 주문 1번 예시 값으로 만든다."""
    H = lambda body, *r, cls="": hot(page, body, *r, cls=cls)
    O = dict(zip(cols("orders"), X.DATA["orders"][0])); A = dict(zip(cols("order_address"), X.DATA["order_address"][0]))
    G = dict(zip(cols("guest_order"), X.DATA["guest_order"][0]))
    its = [d for d in (dict(zip(cols("order_item"), r)) for r in X.DATA["order_item"]) if d["order_id"] == 1]
    OI = lambda n, *c: ["order_item." + x for x in c] if n == 0 else []
    sec = lambda t, b, tag="": f'<div class="sec"><div class="sh">{t}{f"<em>{tag}</em>" if tag else ""}</div>{b}</div>'
    fr = lambda l, b: f'<div class="fr"><label>{l}</label><div class="fb">{b}</div></div>'
    g = "".join(f'''<div class="item">{PIC}<div class="inf"><div>{H(i["product_name"], *OI(n, "product_name"), cls="nm")}</div>
<div class="op">옵션 {H(i["color_name"], *OI(n, "color_name"))} / {H(i["size_name"], *OI(n, "size_name"))}</div><div class="op">수량 {H(str(i["order_quantity"]) + "개", *OI(n, "order_quantity"))}</div></div>
<div class="pr"><div><s>{H(won(i["normal_unit_price"]), *OI(n, "normal_unit_price"))}</s></div><div><b>{H(won(i["sale_unit_price"]), *OI(n, "sale_unit_price"))}</b></div></div></div>''' for n, i in enumerate(its))
    left = sec(f"주문 상품 {len(its)}", g)
    m = "010", "0000", "0001"
    d = '<div class="rad"><span class="ro on"></span>회원 정보와 같음 &nbsp;&nbsp;<span class="ro"></span>새 배송지 &nbsp;&nbsp;<span class="sb">주소록</span></div>'
    d += fr("받는 분 <q>*</q>", inp(page, A["recipient_name"], "order_address.recipient_name", "guest_order.orderer_name", w="width:46mm"))
    d += fr("주소 <q>*</q>", inp(page, A["postal_code"], "order_address.postal_code", w="width:26mm") + '<span class="sb">우편번호 찾기</span>')
    d += fr("", inp(page, A["base_address"], "order_address.base_address", w="width:88mm"))
    d += fr("", inp(page, A["detail_address"], "order_address.detail_address", w="width:88mm"))
    tel = lambda a, b, c: f'<span class="sel" style="width:15mm">{a}</span>-<span class="el inp" style="width:17mm">{b}</span>-<span class="el inp" style="width:17mm">{c}</span>'
    d += fr("휴대전화 <q>*</q>", H(tel(*m), "order_address.recipient_mobile_phone_number", "guest_order.orderer_mobile_phone_number", "guest_order.orderer_mobile_phone_hash", cls="grp"))
    assert A["recipient_phone_number"] is None
    d += fr("일반전화", H(tel("선택", "&nbsp;", "&nbsp;"), "order_address.recipient_phone_number", cls="grp"))
    d += fr("이메일 <q>*</q>", inp(page, G["orderer_email"], "guest_order.orderer_email", w="width:62mm"))
    d += fr("배송메시지", inp(page, A["delivery_message"], "order_address.delivery_message", w="width:88mm"))
    left += sec("배송 정보", d)
    left += sec("주문조회 비밀번호", fr("비밀번호 <q>*</q>", inp(page, None, "guest_order.guest_password_hash", w="width:36mm", ph="••••••••") + '<span class="el inp" style="width:34mm"><u>한 번 더 입력</u></span>'), "비회원일 때만")
    c = fr("쿠폰", f'<span class="sel" style="width:46mm">사용할 쿠폰 선택</span>') + fr("적립금", f'<span class="el inp r" style="width:32mm">{O["used_point_amount"]:,}</span>원 <span class="sb">전액 사용</span>')
    left += sec("할인 · 적립금", c, "회원일 때만")
    pm = "".join(f'<span class="pm{" on" if n == 0 else ""}">{x}</span>' for n, x in enumerate(("카드", "계좌이체", "가상계좌", "카카오페이", "토스페이", "페이코", "네이버페이")))
    left += sec("결제수단", f'<div class="pms">{pm}</div>', "결제 영역에서 설계")
    ln = lambda l, v, *r, cls="": f'<div class="ln {cls}"><span>{l}</span><span class="v">{H(v, *r)}</span></div>'
    a = ln("상품금액", won(O["normal_total_amount"]), "orders.normal_total_amount")
    a += ln("상품할인", "− " + won(O["product_discount_total_amount"]), "orders.product_discount_total_amount", "order_item.product_discount_amount")
    a += ln("쿠폰할인", "− " + won(O["coupon_discount_total_amount"]), "orders.coupon_discount_total_amount", "order_item.coupon_discount_amount")
    a += ln("배송비", "+ " + won(O["delivery_fee_amount"]), "orders.delivery_fee_amount")
    a += ln("적립금 사용", "− " + won(O["used_point_amount"]), "orders.used_point_amount", "order_item.point_discount_amount")
    a += ln("결제예정금액", won(O["expected_payment_amount"]), "orders.expected_payment_amount", "order_item.order_item_payment_amount", cls="tot")
    sm = lambda f: sum(i[f] for i in its); P = [("상품별", "expected_product_point_amount"), ("회원 등급", "expected_member_point_amount"), ("쿠폰", "expected_coupon_point_amount")]
    e = "".join(ln(l, won(sm(f)), "order_item." + f) for l, f in P) + ln("합계", won(sum(sm(f) for _, f in P)), cls="t2")
    ck = lambda x: f'<div class="ck"><span class="cb"></span>{x}<span class="more">보기</span></div>'
    t = f'<div class="ck all"><span class="cb"></span><b>모두 동의</b></div>' + f'<div class="cks">{H(ck("이용약관 (필수)") + ck("개인정보 수집·이용 (필수)") + ck("14세 이상입니다 (필수)"), "order_terms_agreement.terms_id", cls="blk")}</div>'
    right = f'<div class="box"><div class="sh">결제 금액</div>{a}</div><div class="box"><div class="sh">적립 예정<em>회원일 때만</em></div>{e}</div><div class="box"><div class="sh">약관 동의<em>비회원일 때만</em></div>{t}</div><div class="pay">{won(O["expected_payment_amount"])} 결제하기</div>'
    return frame("주문서", "order", "주문서", f'<div class="two"><div>{left}</div><div>{right}</div></div>', "마이페이지")
# 장바구니는 주문 1번을 결제하기 전 모습. 예시 자료(example_data)의 장바구니 1번은 결제 뒤라 주문한 줄이 이미 지워져 있어(D113) 주문상품에서 되살려 그림.
# 장바구니상품번호(11~)와 담은 일시는 이 그림에서만 쓰는 값
PUT = "2026-11-25 09:30"
def order1():
    """예시 데이터에서 주문 1번의 주문상품 줄들을 사전 목록으로 돌려준다."""
    return [d for d in (dict(zip(cols("order_item"), r)) for r in X.DATA["order_item"]) if d["order_id"] == 1]
def before_pay():
    """주문 1번을 결제하기 전 장바구니상품 줄들을 주문상품에서 되살려 만든다(번호 11부터, 담은 일시는 PUT)."""
    return [[11 + n, 1, d["product_variant_id"], d["order_quantity"], PUT, None, PUT, None] for n, d in enumerate(order1())]
def cart_screen():
    """결제 전 장바구니 화면 와이어프레임 HTML을 만든다(상품·옵션·수량·금액 합계)."""
    H = lambda body, *r, cls="": hot(CART, body, *r, cls=cls)
    its = [dict(zip(cols("cart_item"), r)) for r in before_pay()]
    O = dict(zip(cols("orders"), X.DATA["orders"][0])); fee = O["delivery_fee_amount"]
    rows, normal, sale = "", 0, 0
    for d, i in zip(its, order1()):
        v, q = d["product_variant_id"], d["cart_quantity"]; assert v == i["product_variant_id"]; size = i["size_name"]
        a, b = i["normal_unit_price"], i["sale_unit_price"]; normal += a * q; sale += b * q
        price = f'<s>{won(a)}</s> <b>{won(b)}</b>' if a != b else f'<b>{won(b)}</b>'
        rows += f'''<div class="cr"><span class="cb on"></span>{PIC}<div class="inf"><div class="nm">{i["product_name"]}</div><div class="op">{price}</div>
<div class="op2">{H(f'옵션: {i["color_name"]} / {size}', "cart_item.product_variant_id")}<span class="sb">옵션변경</span></div></div>
<div class="qt">{H(f'<span>−</span><span>{q}</span><span>＋</span>', "cart_item.cart_quantity", cls="step")}</div><div class="am"><b>{won(b * q)}</b></div><div class="x">✕</div></div>'''
    one = lambda l, v, c="": f'<div class="{c}"><small>{l}</small>{v}</div>'
    assert (normal, normal - sale, sale + fee) == (O["normal_total_amount"], O["product_discount_total_amount"], O["expected_payment_amount"])
    tot = f'<div class="sum">{one("상품금액", won(normal))}<i>−</i>{one("할인금액", won(normal - sale))}<i>＋</i>{one("배송비", won(fee))}<i>=</i>{one("총 주문금액", f"<b>{won(sale + fee)}</b>", "t")}</div>'
    body = f'''<div class="cart"><div class="ch"><span class="cb on"></span><span>전체선택 ({len(its)}/{len(its)})</span><span class="c2">상품정보</span><span>수량</span><span>금액</span><span></span></div>{rows}
<div class="sel2"><span class="sb">선택삭제</span><span class="sb">장바구니 비우기</span></div>{tot}<div class="bt"><span>선택상품 주문</span><span class="on">전체상품 주문</span></div>
<div class="note">핀이 없는 값은 이 화면에서 저장하지 않음. 상품명·사진·가격은 상품에서 읽고, 금액은 볼 때 계산하며, 선택 여부는 남기지 않음(D85). 상품 1개가 <b>cart_item 1행</b>이고 ✕를 누르면 그 행을 지움. 주문 1번을 결제하기 전 모습이고, 결제를 마치면 주문한 행을 지움(D113).</div></div>'''
    return frame("장바구니", "cart", "장바구니", body, "마이페이지")
def table(t):
    """테이블 t의 컬럼 표 HTML을 만든다(번호·영문·한글 이름·예시 값·화면 위치). 화면에 보임/계산/없음 개수도 머리에 적는다."""
    pick, label = EX.get(t, (lambda d: True, "주문 1번"))
    hit = before_pay() if t == "cart_item" else [r for r in X.DATA[t] if pick(dict(zip(cols(t), r)))]
    if t == "cart": hit = [[PUT if c == "updated_at" else v for c, v in zip(cols(t), hit[0])]]
    ex = hit[0]; more = hit[1:] if t == "cart_item" else []; kr = X.TABLES[t]["kor"]; n = {"S": 0, "C": 0, "N": 0}; rows = ""
    for i, c in enumerate(X.TABLES[t]["cols"]):
        k, d = info(t, c[1]); n[k] += 1; v = ex[i]
        v = "NULL" if v is None else (f"{v:,}" if isinstance(v, int) and "amount" in c[1] or isinstance(v, int) and "price" in c[1] else v)
        rows += f'<tr class="{k}"><td><span class="no {k}">{i + 1}</span></td><td><code>{c[1]}</code></td><td>{c[0]}</td><td class="ex">{html.escape(str(v))}</td>{"".join("<td class=ex>" + ("NULL" if r[i] is None else html.escape(str(r[i]))) + "</td>" for r in more)}<td>{d}</td></tr>'
    return f'<section class="t-{t}" style="--c:{COLOR[t]}"><h2>{t} <small>{kr} · 컬럼 {len(ex)}개 (보임·입력 {n["S"]} / 계산·복사 {n["C"]} / 화면에 없음 {n["N"]})</small></h2><table><tr><th>No</th><th>컬럼</th><th>이름</th><th>{label if more else f"예시({label})"}</th>{"".join(f"<th>상품 {n}</th>" for n in range(2, len(more) + 2))}<th>{"무엇이 저장되나" if t in REST else "화면의 어디에서 오나"}</th></tr>{rows}</table></section>'
CSS = '''@page{size:420mm 297mm;margin:0}*{box-sizing:border-box}body{margin:0;font:9.4pt/1.35 "Apple SD Gothic Neo",sans-serif;color:#1f2937}
.pg{width:420mm;height:297mm;padding:9mm 10mm;page-break-after:always;overflow:hidden;position:relative}.pg:last-child{page-break-after:auto}
h1{font-size:15pt;margin:0 0 1mm}.lg{margin-bottom:3mm;color:#4b5563}.g{display:grid;grid-template-columns:222mm 1fr;gap:6mm;align-items:start}.g.h{grid-template-columns:1fr 1fr}.h code{font-size:7.4pt}.h td,.h th{padding:.75mm 1.2mm;font-size:8.2pt}.h .ex{font-size:7.8pt}
.wf{border:1.6px solid #374151;border-radius:2.5mm;overflow:hidden;background:#fff;font-size:9.4pt;color:#374151}.bar{background:#e5e7eb;height:6.6mm;display:flex;align-items:center;gap:1.4mm;padding:0 3mm}.dot{width:2.5mm;height:2.5mm;border-radius:50%;background:#9ca3af}.url{background:#fff;border-radius:2mm;flex:1;margin-left:3mm;padding:0 3mm;font-size:7.6pt;color:#6b7280;line-height:4.4mm}
.top{display:flex;align-items:center;justify-content:space-between;padding:0 6mm;height:11mm;border-bottom:1px solid #d1d5db}.logo{border:1.4px solid #6b7280;padding:.6mm 4mm;font-weight:700;letter-spacing:.6mm}.nav{font-weight:600}.ut{font-size:8.4pt;color:#6b7280}
.pt{display:flex;align-items:center;justify-content:space-between;padding:2.4mm 6mm 1.6mm}.pt .h{font-size:16pt;font-weight:700;color:#111827}.st{color:#9ca3af;font-size:9pt}.st b{color:#111827}.st i{font-style:normal;margin:0 1mm}
.two{display:grid;grid-template-columns:1fr 72mm;gap:5mm;padding:0 6mm 4mm}.sec{border-top:1.6px solid #374151;padding:1.4mm 0 2.2mm}.sh{font-weight:700;font-size:10.8pt;color:#111827;margin-bottom:1.2mm}.sh em{font-style:normal;font-weight:500;font-size:7.8pt;border:1px dashed #6b7280;border-radius:2mm;padding:.3mm 1.8mm;margin-left:2mm;color:#4b5563}
.item{display:grid;grid-template-columns:15mm 1fr auto;gap:3mm;align-items:center;padding:1.2mm 0;border-top:1px solid #e5e7eb}.item .pic{width:15mm;height:16.5mm}.pic rect,.pic path{fill:#f3f4f6;stroke:#9ca3af;stroke-width:1;vector-effect:non-scaling-stroke}.pic path{fill:none;stroke:#cbd0d8}.nm{font-weight:700;color:#111827;font-size:10.4pt}.op{font-size:9pt;margin-top:.7mm;color:#4b5563}.pr{text-align:right;line-height:1.3}.pr>div{margin:1.3mm 0;display:flex;justify-content:flex-end;align-items:center}.pr s .el{text-decoration:line-through}.pr s{text-decoration:none}.pr b,.pr s{display:inline-flex;align-items:center}.op .el{padding:0 .5mm;margin:0 .2mm}.pr .el,.v .el{padding:0 .7mm}.pr b{font-size:11pt;color:#111827}
.fr{display:grid;grid-template-columns:23mm 1fr;align-items:center;min-height:7.3mm}.fr label{font-weight:600;font-size:9pt}.fr q{quotes:none;color:#dc2626}.fr q:before,.fr q:after{content:""}.fb{display:flex;align-items:center;gap:1.4mm}.f{display:inline-flex;align-items:center;position:relative}.f .inp{width:var(--w)}.grp{display:inline-flex;align-items:center;gap:1.4mm;padding:0 .4mm}.f+.sb,.f+.inp{margin-left:0}
.el{display:inline-block}.inp{border:1.1px solid #9ca3af;border-radius:.8mm;padding:0 2mm;line-height:5.5mm;background:#fff;color:#111827;display:inline-block}.inp u{text-decoration:none;color:#9ca3af}.r{text-align:right}.sel{display:inline-block;border:1.1px solid #9ca3af;border-radius:.8mm;padding:0 1.6mm;line-height:5.5mm;position:relative}.sel:after{content:"⌄";position:absolute;right:1.4mm;top:-.6mm;color:#6b7280}.sb{display:inline-block;border:1.1px solid #6b7280;background:#f3f4f6;border-radius:.8mm;padding:0 2mm;line-height:5.2mm;font-size:8.4pt}
.hot{outline:1.7px solid var(--c);outline-offset:.5mm;border-radius:.6mm;background:color-mix(in srgb,var(--c) 9%,#fff)}.ps{display:inline-flex;gap:.5mm;margin:0 1mm 0 1.1mm;vertical-align:middle}.pin{display:inline-grid;place-items:center;min-width:5mm;height:5mm;border-radius:2.5mm;padding:0 .9mm;background:var(--c);border:1.4px solid var(--c);color:#fff;font:700 8.8pt/1 "Apple SD Gothic Neo",sans-serif;text-decoration:none}.pin.C{background:#fff;color:var(--c);border-style:dashed}
.rad{font-size:9pt;margin:.4mm 0 1mm;display:flex;align-items:center}.ro{width:3.4mm;height:3.4mm;border:1.2px solid #6b7280;border-radius:50%;margin-right:1.2mm}.ro.on{border:1.15mm solid #374151}.pms{display:grid;grid-template-columns:repeat(4,1fr);gap:1.4mm}.pms .pm{border:1.1px solid #9ca3af;border-radius:1mm;text-align:center;line-height:6.6mm;padding:0;font-size:9pt}.pms .pm.on{border:1.8px solid #111827;font-weight:700}
.box{border:1.3px solid #9ca3af;border-radius:1.6mm;padding:2.6mm 3.2mm;margin-bottom:3mm}.ln{display:flex;justify-content:space-between;align-items:center;min-height:7.6mm;font-size:9.4pt}.v{display:inline-flex;align-items:center;color:#111827}.v .ps{order:-1;margin:0 1.8mm 0 0}.ln.tot{border-top:1.6px solid #374151;margin-top:1.4mm;padding-top:1.6mm;font-weight:700}.ln.tot .el{font-size:13.5pt}.ln.t2{border-top:1px solid #d1d5db;font-weight:700}
.cb{display:inline-block;width:3.6mm;height:3.6mm;border:1.3px solid #6b7280;border-radius:.6mm;margin-right:1.6mm;flex:none;background:#fff}.cb.on{background:#374151;box-shadow:inset 0 0 0 .7mm #fff}.ck{display:flex;align-items:center;min-height:6.4mm;font-size:8.8pt}.ck.all{border-bottom:1px solid #d1d5db}.more{margin-left:auto;text-decoration:underline;color:#6b7280;font-size:8pt}.cks{display:flex;align-items:center}.blk{flex:1;padding:0 1.2mm}.pay{background:#111827;color:#fff;text-align:center;font-weight:700;font-size:12.5pt;line-height:12mm;border-radius:1.4mm}
.cart{padding:0 6mm 5mm}.ch,.cr{display:grid;grid-template-columns:7mm 33mm 1fr 44mm 32mm 10mm;align-items:center}.ch{border-top:1.8px solid #111827;border-bottom:1.2px solid #6b7280;min-height:9mm;font-weight:600}.ch span:nth-child(n+4){text-align:center}.cr{border-bottom:1px solid #d1d5db;padding:4mm 0;font-size:10.4pt}.cr .pic{width:28mm;height:34mm}.cr .nm{font-size:13pt}.cr .op{font-size:11.4pt;margin:1.6mm 0 3mm}.op2{display:flex;align-items:center;gap:.6mm}.qt{display:flex;justify-content:center;align-items:center}.step{display:inline-flex;border:1.1px solid #6b7280;border-radius:.8mm}.step span{width:8mm;line-height:8mm;text-align:center}.step span:nth-child(2){border:1px solid #6b7280;border-width:0 1px;background:#fff;font-weight:700}.cr .am{width:auto;text-align:center;font-size:12.6pt;color:#111827}.x{text-align:center;color:#6b7280;font-size:12pt}
.sel2{display:flex;gap:2mm;padding:3mm 0}.sum{display:flex;justify-content:space-between;align-items:center;border:1.6px solid #374151;border-radius:1.6mm;padding:4.5mm 6mm;font-size:12pt;color:#111827;background:#f9fafb}.sum small{display:block;font-size:9pt;color:#6b7280;margin-bottom:1mm}.sum div{text-align:center}.sum i{font-style:normal;color:#6b7280}.sum .q{font-size:9.4pt}.sum .t b{font-size:15pt}.bt{display:flex;gap:4mm;justify-content:center;margin:6mm 0 5mm}.bt span{width:62mm;line-height:12mm;border:1.5px solid #111827;border-radius:1.4mm;text-align:center;font-weight:700;font-size:11.4pt}.bt .on{background:#111827;color:#fff}.note{border:1.2px dashed #9ca3af;border-radius:1.4mm;padding:2mm 3mm;font-size:8.8pt;color:#4b5563}
section h2{margin:0 0 1.5mm;font-size:13pt;color:var(--c)}section h2 small{color:#374151;font-size:9pt;font-weight:400}section{margin-bottom:6mm}table{border-collapse:collapse;width:100%}td,th{border:1px solid #d1d5db;padding:1mm 1.6mm;text-align:left;vertical-align:middle}th{background:#f3f4f6}td:nth-child(3){white-space:nowrap}td.ex{white-space:nowrap}.t-cart_item td.ex{white-space:normal;width:19mm}code{font:8pt Menlo,monospace}.ex{font-size:8.6pt}
tr.N{color:#6b7280;background:#f9fafb}.no{display:inline-block;min-width:6mm;text-align:center;font-weight:700;border:1.2px solid var(--c);border-radius:1mm;color:var(--c)}.no.S{background:var(--c);color:#fff}.no.C{border-style:dashed}.no.N{border-color:#d1d5db;color:#9ca3af}'''
def main(out):
    """쪽마다 화면과 컬럼 표를 나란히 놓은 HTML을 만들고, 빠진 컬럼이 없는지 점검한 뒤 Chrome으로 PDF(out)를 만든다."""
    body = ""
    for n, p in enumerate(PAGES, 1):
        lead = '와이어프레임의 번호 핀 = 오른쪽 표의 No. &nbsp;<b>채운 핀</b>: 화면에 보이거나 입력 &nbsp;·&nbsp; <b>점선 핀</b>: 화면 값으로 계산·복사·해시 &nbsp;·&nbsp; <b>표의 흐린 줄</b>: 이 화면에 없음'
        if p == REST:
            lead = '장바구니·주문서에 없는 테이블. 시스템이 자동으로 남기거나 상담사·관리자가 넣는다. <b>관리자 화면과 주문 상세 화면은 캡처가 없어 그리지 않음</b>'
            inner = '<div class="g h"><div>' + "".join(table(t) for t in p[:2]) + '</div><div>' + "".join(table(t) for t in p[2:]) + '</div></div>'
        else: inner = f'<div class="g">{cart_screen() if p == CART else screen(p)}<div>{"".join(table(t) for t in p)}</div></div>'
        body += f'<div class="pg"><h1>주문 화면과 컬럼 위치 {n}/{len(PAGES)} · {", ".join(p)}</h1><div class="lg">{lead}</div>{inner}</div>'
    assert set(PLACE) == {t["name"] for t in X.O.T} and sorted(sum(PAGES, [])) == sorted(PLACE)
    for t in PLACE:
        assert set(PLACE[t]) | set(SYS) == set(cols(t)), t
        miss = [c for c in cols(t) if info(t, c)[0] != "N" and (t, c) not in used]; assert not miss, (t, miss)
    h = os.path.join(tempfile.gettempdir(), "order_screen.html")
    open(h, "w").write(f'<!doctype html><html lang="ko"><meta charset="utf-8"><title>주문 화면과 컬럼 위치</title><style>{CSS}</style>{body}</html>')
    subprocess.run(["/Applications/Google Chrome.app/Contents/MacOS/Google Chrome", "--headless", "--disable-gpu", "--no-pdf-header-footer", f"--user-data-dir={tempfile.mkdtemp()}", f"--print-to-pdf={os.path.abspath(out)}", "file://" + h], check=True, stderr=subprocess.DEVNULL, timeout=90)
if __name__ == "__main__": main(sys.argv[1])
