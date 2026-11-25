"""주문 화면과 테이블 컬럼을 나란히 놓은 PDF를 만든다. 실행: python3 docs/generator/order_screen_pdf.py 결과.pdf
화면은 주문서 캡처의 칸과 순서만 참고해 새로 그린 것. 예시 값은 example_data.py에서 읽는다. 10개 테이블, 5쪽."""
import html, os, subprocess, sys, tempfile
sys.path.insert(0, os.path.dirname(__file__))
import example_data as X

# 컬럼 → (종류, 설명). S 화면에 보임·입력, C 화면 값으로 계산·복사, 없으면 화면에 없음
PLACE = {
 "orders": {
  "orderer_name": ("C", "비회원·이름 없는 회원은 '받으시는 분'을 복사. 그 밖의 회원은 회원 정보"),
  "orderer_mobile_phone_number": ("C", "비회원은 '휴대전화'를 복사. 회원은 회원 정보"),
  "orderer_mobile_phone_hash": ("C", "주문자 휴대전화를 해시"),
  "orderer_email": ("S", "이메일 칸"), "guest_password_hash": ("C", "조회 비밀번호 칸(비회원만)을 해시"),
  "normal_total_amount": ("S", "상품금액"), "product_discount_total_amount": ("S", "상품할인"), "coupon_discount_total_amount": ("S", "쿠폰"),
  "delivery_fee_amount": ("S", "배송비"), "used_point_amount": ("S", "적립금"), "expected_payment_amount": ("S", "결제예정금액"),
  "order_id": ("N", "DB가 자동으로 붙임"), "order_number": ("N", "주문할 때 만듦. 주문 완료·상세 화면에 보일 값(캡처 없음)"),
  "order_request_key": ("N", "주문서를 열 때 자동. 두 번 눌러도 한 번만 주문"), "member_id": ("N", "로그인한 회원. 비회원이면 비어 있음"),
  "guest_lookup_failure_count": ("N", "비회원 주문조회 때 씀"), "guest_lookup_locked_until_at": ("N", "비회원 주문조회 때 씀"),
  "ordered_at": ("N", "결제하기를 누른 일시"), "order_channel_code": ("N", "접속한 곳을 자동 저장"), "payment_expires_at": ("N", "결제수단에 따라 정함(결제 영역)"),
  "personal_data_removed_at": ("N", "탈퇴·파기할 때")},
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
  **{c: ("N", "orders에서 옮김") for c in ("orderer_name", "orderer_mobile_phone_number", "orderer_mobile_phone_hash", "orderer_email")},
  **{c: ("N", "order_address에서 옮김") for c in ("recipient_name", "recipient_mobile_phone_number", "recipient_phone_number", "postal_code", "base_address", "detail_address")}},
 "order_policy": {"order_policy_id": ("N", "DB가 자동으로 붙임"), "policy_start_at": ("N", "관리자가 정한 적용 시작"), "auto_confirm_day_count": ("N", "관리자가 정함"),
  "guest_cart_keep_day_count": ("N", "관리자가 정함"), "unpaid_order_keep_day_count": ("N", "관리자가 정함")},
}
# 표에 보일 예시 행(줄 고르는 조건, 이름). 없으면 첫 행
EX = {"order_terms_agreement": (lambda d: (d["order_id"], d["terms_id"]) == (2, 2), "주문 2번"), "cart": (lambda d: d["cart_id"] == 1, "장바구니 1번"),
      "cart_item": (lambda d: d["cart_id"] == 1, "상품 1"), "order_item_status_history": (lambda d: d["changed_status_code"] == "CANCELED", "취소한 줄"),
      "order_memo": (lambda d: d["order_memo_id"] == 1, "메모 1번"), "order_archive": (lambda d: d["order_id"] == 8, "주문 8번"), "order_policy": (lambda d: d["order_policy_id"] == 8, "정책 8번")}
SYS = {"created_at": "줄이 생긴 일시", "created_by": "관리자가 만들었을 때만", "updated_at": "줄을 고친 일시", "updated_by": "관리자가 고쳤을 때만"}
COLOR = {"orders": "#1d4ed8", "order_item": "#047857", "order_address": "#b45309", "order_terms_agreement": "#7e22ce", "cart": "#be123c", "cart_item": "#0f766e",
         "order_item_status_history": "#4338ca", "order_memo": "#a16207", "order_archive": "#9f1239", "order_policy": "#15803d"}
CART = ["cart", "cart_item"]
REST = ["order_item_status_history", "order_policy", "order_archive", "order_memo"]
PAGES = [CART, ["orders"], ["order_item"], ["order_address", "order_terms_agreement"], REST]
used = set()
def cols(t): return [c[1] for c in X.TABLES[t]["cols"]]
def kor(t, c): return next(x[0] for x in X.TABLES[t]["cols"] if x[1] == c)
def info(t, c): return PLACE[t].get(c) or ("N", SYS[c])
def tags(page, *refs):
    out = ""
    for r in refs:
        t, c = r.split(".")
        if t not in page: continue
        used.add((t, c)); k = info(t, c)[0]; assert k != "N", r
        out += f'<span class="tag {k}" style="--c:{COLOR[t]}"><b>{cols(t).index(c) + 1}</b><em>{kor(t, c)}</em>{c}</span>'
    return out
def row(left, body, tg="", cls=""):
    k = "on" if 'class="tag' in tg else ("memo" if tg else "off")
    return f'<div class="ln {k} {cls}">{left}<div class="bd">{body}</div><div class="tg">{tg}</div></div>'
def line(label, body, tg="", only="", cls=""):
    o = f'<i>{only}</i>' if only else ""
    return row(f'<div class="lb">{label}{o}</div>', body, tg, cls)
HEAD = '<div class="ln hd"><div>화면</div><div></div><div>저장되는 컬럼 (No = 오른쪽 표)</div></div>'
PIC = '<div class="pic">사진</div>'
won = lambda n: f"{n:,}원"
def goods(name, opt, normal, sale, qty):
    price = f'<s>{won(normal)}</s> <b>{won(sale)}</b>' if normal != sale else f'<b>{won(sale)}</b>'
    return f'<b class="nm">{name}</b> &nbsp;{opt} · {qty}개<br>{price}'
box = lambda v, w="": f'<span class="in" style="{w}">{html.escape(str(v)) if v else "&nbsp;"}</span>'
def screen(page):
    T = lambda *r: tags(page, *r)
    O = dict(zip(cols("orders"), X.DATA["orders"][0])); A = dict(zip(cols("order_address"), X.DATA["order_address"][0]))
    its = [d for d in (dict(zip(cols("order_item"), r)) for r in X.DATA["order_item"]) if d["order_id"] == 1]
    s = '<div class="scr"><h2>주문서 작성</h2>' + HEAD
    for n, i in enumerate(its):
        tg = T("order_item.product_name", "order_item.color_name", "order_item.size_name", "order_item.order_quantity", "order_item.normal_unit_price", "order_item.sale_unit_price") if n == 0 else ('<span class="nt">위와 같은 컬럼, 다음 행</span>' if "order_item" in page else "")
        s += row(PIC, goods(i["product_name"], i["color_name"] + " / " + i["size_name"], i["normal_unit_price"], i["sale_unit_price"], i["order_quantity"]), tg, "gd")
    s += '<h3>연락처 정보</h3>'
    s += line("조회 비밀번호*", box("", "min-width:30mm"), T("orders.guest_password_hash"), "비회원만")
    s += line("받으시는 분*", box(A["recipient_name"]), T("order_address.recipient_name", "orders.orderer_name"))
    s += line("우편번호*", box(A["postal_code"]), T("order_address.postal_code"))
    s += line("기본주소*", box(A["base_address"]), T("order_address.base_address"))
    s += line("나머지주소", box(A["detail_address"]), T("order_address.detail_address"))
    s += line("일반전화", box(A["recipient_phone_number"], "min-width:30mm"), T("order_address.recipient_phone_number"))
    s += line("휴대전화*", box("010") + "-" + box("0000") + "-" + box("0001"), T("order_address.recipient_mobile_phone_number", "orders.orderer_mobile_phone_number", "orders.orderer_mobile_phone_hash"))
    s += line("이메일*", box(O["orderer_email"]), T("orders.orderer_email"))
    s += line("배송메시지", box(A["delivery_message"]), T("order_address.delivery_message"))
    s += '<h3>약관 동의</h3>' + line("", "□ 이용약관 &nbsp; □ 개인정보 &nbsp; □ 14세 이상", T("order_terms_agreement.terms_id"), "비회원만")
    s += '<h3>결제 예정 금액</h3>'
    amt = lambda l, c, sg, *r, only="", cls="": line(l, f'<span class="am">{sg} {won(O[c])}</span>', T(f"orders.{c}", *r), only, cls)
    s += amt("상품금액", "normal_total_amount", "")
    s += amt("상품할인", "product_discount_total_amount", "−", "order_item.product_discount_amount")
    s += amt("쿠폰", "coupon_discount_total_amount", "−", "order_item.coupon_discount_amount", only="회원만")
    s += amt("배송비", "delivery_fee_amount", "+")
    s += amt("적립금", "used_point_amount", "−", "order_item.point_discount_amount", only="회원만")
    s += amt("<b>결제예정금액</b>", "expected_payment_amount", "", "order_item.order_item_payment_amount", cls="sum")
    s += '<h3>결제수단 <small>(결제 영역에서 설계)</small></h3><div class="pm">○ 카드 ○ 계좌이체 ○ 가상계좌 ○ 카카오페이 ○ 토스페이 ○ 페이코 ○ 네이버페이</div>'
    s += '<h3>적립 예정</h3>'
    sm = lambda f: sum(i[f] for i in its)
    P = [("상품별", "expected_product_point_amount"), ("회원", "expected_member_point_amount"), ("쿠폰", "expected_coupon_point_amount")]
    for n, (l, f) in enumerate(P): s += line(l, f'<span class="am">{won(sm(f))}</span>', T(f"order_item.{f}"), "회원만")
    tot = sum(sm(f) for _, f in P)
    return s + line("<b>합계</b>", f'<span class="am"><b>{won(tot)}</b></span>', '<span class="nt">저장하지 않고 더해서 보임</span>' if "order_item" in page else "", "회원만") + f'<div class="btn">{O["expected_payment_amount"]:,}원 결제하기</div></div>'
# 장바구니 1번의 단품. 2번은 예시 주문에 없는 단품이라 같은 후드(1번)의 M으로 적음(앞 시험의 단품 T1NVM)
SIZE = {2: (1, "M")}
def cart_screen():
    T = lambda *r: tags(CART, *r)
    names = {r[cols("order_item").index("product_variant_id")]: dict(zip(cols("order_item"), r)) for r in X.DATA["order_item"]}
    its = [d for d in (dict(zip(cols("cart_item"), r)) for r in X.DATA["cart_item"]) if d["cart_id"] == 1]
    assert len(its) == 2
    nt = lambda x: f'<span class="nt">{x}</span>'
    s, normal, sale = '<div class="scr big"><h2>장바구니</h2>' + HEAD, 0, 0
    for n, d in enumerate(its, 1):
        v, q = d["product_variant_id"], d["cart_quantity"]; base, size = SIZE.get(v, (v, names.get(v, {}).get("size_name"))); i = names[base]
        a, b = i["normal_unit_price"], i["sale_unit_price"]; normal += a * q; sale += b * q
        price = f'<s>{won(a)}</s> <b>{won(b)}</b>' if a != b else f'<b>{won(b)}</b>'
        s += f'<h3>상품 {n} <small>cart_item의 {n}번째 행</small></h3>'
        s += row(PIC, f'<b class="nm">☐ {i["product_name"]}</b><br>{price}', nt("이름·사진·가격은 상품에서 읽음<br>선택(☐)은 저장하지 않음"), "gd")
        s += line("옵션", f'{i["color_name"]} / {size} &nbsp;{box("옵션변경")}', T("cart_item.product_variant_id"))
        s += line("수량", box("−") + box(q) + box("+"), T("cart_item.cart_quantity"))
        s += line("상품 합계", f'<b>{won(b * q)}</b> &nbsp;<small>{b:,} × {q}</small>', nt("저장하지 않고 계산"))
        s += line("", box("삭제"), nt("누르면 이 행을 지움"))
    s += '<h3>결제 전 합계 <small>모두 저장하지 않고 볼 때 계산(D85)</small></h3>'
    for l, v, c in (("상품금액", won(normal), ""), ("총 할인금액", f"− {won(normal - sale)}", ""), ("배송비", "배송 영역에서 정함", ""), ("<b>총 주문금액</b>", f"<b>{won(sale)}</b> + 배송비", "sum")): s += line(l, f'<span class="am w">{v}</span>', nt("계산"), cls=c)
    return s + '<div class="btns"><span>선택상품주문</span><span class="btn">전체상품주문</span></div></div>'
def table(t):
    pick, label = EX.get(t, (lambda d: True, "주문 1번"))
    hit = [r for r in X.DATA[t] if pick(dict(zip(cols(t), r)))]; ex = hit[0]; ex2 = hit[1] if t == "cart_item" else None; kr = X.TABLES[t]["kor"]; n = {"S": 0, "C": 0, "N": 0}; rows = ""
    for i, c in enumerate(X.TABLES[t]["cols"]):
        k, d = info(t, c[1]); n[k] += 1; v = ex[i]
        v = "NULL" if v is None else (f"{v:,}" if isinstance(v, int) and "amount" in c[1] or isinstance(v, int) and "price" in c[1] else v)
        rows += f'<tr class="{k}"><td><span class="no {k}">{i + 1}</span></td><td><code>{c[1]}</code></td><td>{c[0]}</td><td class="ex">{html.escape(str(v))}</td>{"" if ex2 is None else "<td class=ex>" + ("NULL" if ex2[i] is None else html.escape(str(ex2[i]))) + "</td>"}<td>{d}</td></tr>'
    return f'<section style="--c:{COLOR[t]}"><h2>{t} <small>{kr} · 컬럼 {len(ex)}개 (보임·입력 {n["S"]} / 계산·복사 {n["C"]} / 화면에 없음 {n["N"]})</small></h2><table><tr><th>No</th><th>컬럼</th><th>이름</th><th>예시({label})</th>{"" if ex2 is None else "<th>예시(상품 2)</th>"}<th>{"무엇이 저장되나" if t in REST else "화면의 어디에서 오나"}</th></tr>{rows}</table></section>'
CSS = '''@page{size:420mm 297mm;margin:0}*{box-sizing:border-box}body{margin:0;font:9.4pt/1.35 "Apple SD Gothic Neo",sans-serif;color:#1f2937}
.pg{width:420mm;height:297mm;padding:9mm 10mm;page-break-after:always;overflow:hidden;position:relative}.pg:last-child{page-break-after:auto}
h1{font-size:15pt;margin:0 0 1mm}.lg{margin-bottom:3mm;color:#4b5563}.g{display:grid;grid-template-columns:204mm 1fr;gap:7mm;align-items:start}.g.h{grid-template-columns:1fr 1fr}.h code{font-size:7.4pt}.h td,.h th{padding:.75mm 1.2mm;font-size:8.2pt}.h .ex{font-size:7.8pt}
.scr{border:1.5px solid #9ca3af;border-radius:4mm;padding:3mm 4mm 4mm;background:#fff;font-size:10.6pt}.scr h2{margin:0 0 1.5mm;font-size:15pt}
.scr h3{margin:1.5mm 0 .4mm;font-size:11.2pt;background:#1f2937;color:#fff;padding:.7mm 2.5mm;border-radius:1mm}.scr h3 small{font-weight:400;font-size:8.8pt;color:#e5e7eb;margin-left:2mm}
.ln{display:grid;grid-template-columns:36mm 64mm 1fr;align-items:center;min-height:6.3mm;border-bottom:1px solid #e5e7eb;padding:0 1.5mm}
.ln.hd{min-height:5mm;border-bottom:1.5px solid #6b7280;font-size:8.8pt;font-weight:700;color:#4b5563}.ln.off{color:#6b7280}.ln.on{background:#f5f8ff}.ln.on .lb{font-weight:700}.tg{border-left:1px dashed #cbd5e1;padding-left:2mm;min-height:100%;display:flex;flex-wrap:wrap;align-items:center;align-content:center}
.ln.sum{border-top:1.5px solid #374151;font-size:12pt}.ln.sum .am{font-weight:700}.gd{min-height:12.2mm}.gd .bd{line-height:1.3}.nm{font-size:11.4pt}.bd small{color:#6b7280}
.lb i{font-style:normal;font-size:7.6pt;font-weight:400;border:1px solid #9ca3af;border-radius:1mm;padding:0 1mm;margin-left:1.2mm;color:#4b5563}
.in{display:inline-block;border:1.2px solid #9ca3af;border-radius:1mm;padding:0 2mm;background:#fff;line-height:4.8mm;margin-right:.6mm}.am{display:inline-block;width:40mm;text-align:right}.am.w{width:56mm}.pic{width:20mm;height:10.6mm;background:#e5e7eb;border-radius:1.5mm;display:grid;place-items:center;color:#6b7280;font-size:8.6pt}
.tag{display:inline-flex;align-items:center;font:7.4pt Menlo,monospace;color:#374151;margin:.35mm 2.4mm .35mm 0;white-space:nowrap}.tag b{font:700 9pt "Apple SD Gothic Neo",sans-serif;background:var(--c);color:#fff;border:1.4px solid var(--c);border-radius:3mm;min-width:6.4mm;text-align:center;line-height:4.3mm;margin-right:1.2mm}.tag em{font:700 9.4pt "Apple SD Gothic Neo",sans-serif;color:var(--c);margin-right:1.2mm}.tag.C b{background:#fff;color:var(--c);border-style:dashed}
.nt{color:#4b5563;font-size:9pt;line-height:1.3}.pm{padding:.6mm 2mm;color:#6b7280}.btn{margin:2.2mm auto 0;background:#111827;color:#fff;text-align:center;width:80mm;padding:1.5mm;border-radius:1.5mm;font-weight:700}
.btns{display:flex;gap:4mm;justify-content:center;align-items:stretch;margin-top:4mm}.btns span{width:75mm;margin:0;text-align:center;border:1.5px solid #111827;border-radius:1.5mm;padding:2mm}
.big{font-size:11.6pt}.big .ln{min-height:9mm}.big .ln.hd{min-height:6mm}.big .gd{min-height:19mm}.big .pic{height:15mm}.big h3{margin-top:3mm}
section h2{margin:0 0 1.5mm;font-size:13pt;color:var(--c)}section h2 small{color:#374151;font-size:9pt;font-weight:400}section{margin-bottom:6mm}table{border-collapse:collapse;width:100%}td,th{border:1px solid #d1d5db;padding:1mm 1.6mm;text-align:left;vertical-align:middle}th{background:#f3f4f6}td:nth-child(3){white-space:nowrap}code{font:8pt Menlo,monospace}.ex{font-size:8.6pt}
tr.N{color:#6b7280;background:#f9fafb}.no{display:inline-block;min-width:6mm;text-align:center;font-weight:700;border:1.2px solid var(--c);border-radius:1mm;color:var(--c)}.no.S{background:var(--c);color:#fff}.no.C{border-style:dashed}.no.N{border-color:#d1d5db;color:#9ca3af}'''
def main(out):
    body = ""
    for n, p in enumerate(PAGES, 1):
        lead = '왼쪽 화면의 번호 = 오른쪽 표의 No. &nbsp;<b>채운 번호</b>: 화면에 보이거나 입력 &nbsp;·&nbsp; <b>점선 번호</b>: 화면 값으로 계산·복사·해시 &nbsp;·&nbsp; <b>흐린 줄</b>: 이 쪽 테이블과 상관없거나 화면에 없음'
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
main(sys.argv[1])
