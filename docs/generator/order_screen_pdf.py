"""주문 화면과 테이블 컬럼을 나란히 놓은 PDF를 만든다. 실행: python3 docs/generator/order_screen_pdf.py 결과.pdf
화면은 주문서 캡처의 칸과 순서만 참고해 새로 그린 것. 예시 값은 example_data.py의 1번 주문."""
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
 "order_terms_agreement": {"terms_id": ("C", "체크한 약관마다 한 줄. 그때 시행 중인 버전"), "order_id": ("N", "orders에서"), "agreed_at": ("N", "동의한 일시"), "revoked_at": ("N", "나중에 동의를 철회할 때")},
}
SYS = {"created_at": "줄이 생긴 일시", "created_by": "관리자가 만들었을 때만", "updated_at": "줄을 고친 일시", "updated_by": "관리자가 고쳤을 때만"}
COLOR = {"orders": "#1d4ed8", "order_item": "#047857", "order_address": "#b45309", "order_terms_agreement": "#7e22ce"}
PAGES = [["orders"], ["order_item"], ["order_address", "order_terms_agreement"]]
used = set()
def cols(t): return [c[1] for c in X.TABLES[t]["cols"]]
def info(t, c): return PLACE[t].get(c) or ("N", SYS[c])
def tags(page, *refs):
    out = ""
    for r in refs:
        t, c = r.split(".")
        if t not in page: continue
        used.add((t, c)); k = info(t, c)[0]; assert k != "N", r
        out += f'<span class="tag {k}" style="--c:{COLOR[t]}"><b>{cols(t).index(c) + 1}</b>{c}</span>'
    return out
def line(label, body, tg="", only=""):
    o = f'<i>{only}</i>' if only else ""
    return f'<div class="ln"><div class="lb">{o}{label}</div><div class="bd">{body}</div><div class="tg">{tg}</div></div>'
box = lambda v, w="": f'<span class="in" style="{w}">{html.escape(str(v)) if v else "&nbsp;"}</span>'
def screen(page):
    T = lambda *r: tags(page, *r)
    O = dict(zip(cols("orders"), X.DATA["orders"][0])); A = dict(zip(cols("order_address"), X.DATA["order_address"][0]))
    its = [d for d in (dict(zip(cols("order_item"), r)) for r in X.DATA["order_item"]) if d["order_id"] == 1]
    s = '<div class="scr"><h2>주문서 작성</h2>'
    for n, i in enumerate(its):
        tg = T("order_item.product_name", "order_item.color_name", "order_item.size_name", "order_item.order_quantity", "order_item.normal_unit_price", "order_item.sale_unit_price") if n == 0 else ('<span class="nt">위와 같은 컬럼, 다음 행</span>' if "order_item" in page else "")
        s += f'<div class="ln"><div class="pic">사진</div><div class="bd"><b>{i["product_name"]}</b> / {i["color_name"]} / {i["size_name"]} &nbsp; {i["order_quantity"]}개<br><s>{i["normal_unit_price"]:,}</s> → <b>{i["sale_unit_price"]:,}</b></div><div class="tg">{tg}</div></div>'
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
    amt = lambda l, c, sg, *r, only="": line(l, f'<span class="am">{sg} {O[c]:,}</span>', T(f"orders.{c}", *r), only)
    s += amt("상품금액", "normal_total_amount", "")
    s += amt("상품할인", "product_discount_total_amount", "−", "order_item.product_discount_amount")
    s += amt("쿠폰", "coupon_discount_total_amount", "−", "order_item.coupon_discount_amount", only="회원만")
    s += amt("적립금", "used_point_amount", "−", "order_item.point_discount_amount", only="회원만")
    s += amt("배송비", "delivery_fee_amount", "+")
    s += amt("<b>결제예정금액</b>", "expected_payment_amount", "", "order_item.order_item_payment_amount")
    s += '<h3>결제수단 <small>(결제 영역에서 설계)</small></h3><div class="pm">○ 카드 ○ 계좌이체 ○ 가상계좌 ○ 카카오페이 ○ 토스페이 ○ 페이코 ○ 네이버페이</div>'
    s += '<h3>적립 예정</h3>'
    sm = lambda f: sum(i[f] for i in its)
    P = [("상품별", "expected_product_point_amount"), ("회원", "expected_member_point_amount"), ("쿠폰", "expected_coupon_point_amount")]
    for n, (l, f) in enumerate(P): s += line(l, f'<span class="am">{sm(f):,}</span>', T(f"order_item.{f}"), "회원만")
    tot = sum(sm(f) for _, f in P)
    return s + line("<b>합계</b>", f'<span class="am"><b>{tot:,}</b></span>', '<span class="nt">저장하지 않고 더해서 보임</span>' if "order_item" in page else "", "회원만") + f'<div class="btn">{O["expected_payment_amount"]:,}원 결제하기</div></div>'
def table(t):
    ex = X.DATA[t][0]; kor = X.TABLES[t]["kor"]; n = {"S": 0, "C": 0, "N": 0}; rows = ""
    for i, c in enumerate(X.TABLES[t]["cols"]):
        k, d = info(t, c[1]); n[k] += 1; v = ex[i]
        v = "NULL" if v is None else (f"{v:,}" if isinstance(v, int) and "amount" in c[1] or isinstance(v, int) and "price" in c[1] else v)
        rows += f'<tr class="{k}"><td><span class="no {k}">{i + 1}</span></td><td><code>{c[1]}</code></td><td>{c[0]}</td><td class="ex">{html.escape(str(v))}</td><td>{d}</td></tr>'
    return f'<section style="--c:{COLOR[t]}"><h2>{t} <small>{kor} · 컬럼 {len(ex)}개 (보임·입력 {n["S"]} / 계산·복사 {n["C"]} / 화면에 없음 {n["N"]})</small></h2><table><tr><th>No</th><th>컬럼</th><th>이름</th><th>예시({"주문 2번" if t == "order_terms_agreement" else "주문 1번의 첫 행"})</th><th>화면의 어디에서 오나</th></tr>{rows}</table></section>'
CSS = '''@page{size:420mm 297mm;margin:0}*{box-sizing:border-box}body{margin:0;font:9.4pt/1.35 "Apple SD Gothic Neo",sans-serif;color:#1f2937}
.pg{width:420mm;height:297mm;padding:9mm 10mm;page-break-after:always;overflow:hidden;position:relative}.pg:last-child{page-break-after:auto}
h1{font-size:15pt;margin:0 0 1mm}.lg{margin-bottom:3mm;color:#4b5563}.g{display:grid;grid-template-columns:186mm 1fr;gap:8mm;align-items:start}
.scr{border:1.5px solid #374151;border-radius:3mm;padding:3mm 4mm}.scr h2{margin:0 0 1mm;font-size:12pt}.scr h3{margin:1.6mm 0 .6mm;font-size:10pt;background:#f3f4f6;padding:.6mm 2mm}
.ln{display:grid;grid-template-columns:34mm 60mm 1fr;align-items:center;min-height:6.3mm;border-bottom:1px solid #eef0f3}.lb i{font-style:normal;font-size:7.5pt;border:1px solid #9ca3af;border-radius:1mm;padding:0 1mm;margin-right:1mm;color:#6b7280}
.in{display:inline-block;border:1px solid #9ca3af;padding:0 2mm;background:#fff}.am{display:inline-block;width:32mm;text-align:right}.pic{width:15mm;height:9mm;background:#e5e7eb;display:grid;place-items:center;color:#6b7280;font-size:8pt}
.tag{display:inline-flex;align-items:center;font:7.6pt Menlo,monospace;border:1.2px solid var(--c);color:var(--c);border-radius:1mm;margin:.25mm 1mm .25mm 0;padding-right:1mm}.tag b{background:var(--c);color:#fff;padding:0 1.2mm;margin-right:1mm}.tag.C{border-style:dashed}.tag.C b{background:#fff;color:var(--c);border-right:1.2px dashed var(--c)}
.nt{color:#6b7280;font-size:8pt}.pm{padding:.5mm 2mm}.btn{margin:2mm auto 0;background:#111827;color:#fff;text-align:center;width:70mm;padding:1.4mm;border-radius:1mm}
section h2{margin:0 0 1.5mm;font-size:13pt;color:var(--c)}section h2 small{color:#374151;font-size:9pt;font-weight:400}section{margin-bottom:6mm}table{border-collapse:collapse;width:100%}td,th{border:1px solid #d1d5db;padding:1mm 1.6mm;text-align:left;vertical-align:middle}th{background:#f3f4f6}code{font:8.2pt Menlo,monospace}.ex{font-size:8.6pt}
tr.N{color:#6b7280;background:#f9fafb}.no{display:inline-block;min-width:6mm;text-align:center;font-weight:700;border:1.2px solid var(--c);border-radius:1mm;color:var(--c)}.no.S{background:var(--c);color:#fff}.no.C{border-style:dashed}.no.N{border-color:#d1d5db;color:#9ca3af}'''
def main(out):
    body = ""
    for n, p in enumerate(PAGES, 1):
        body += f'<div class="pg"><h1>주문 화면과 컬럼 위치 {n}/{len(PAGES)} · {", ".join(p)}</h1><div class="lg">왼쪽 화면의 번호 = 오른쪽 표의 No. &nbsp;<b>채운 번호</b>: 화면에 보이거나 입력 &nbsp;·&nbsp; <b>점선 번호</b>: 화면 값으로 계산·복사·해시 &nbsp;·&nbsp; <b>회색 줄</b>: 주문 화면에 없음</div><div class="g">{screen(p)}<div>{"".join(table(t) for t in p)}</div></div></div>'
    for t in PLACE:
        assert set(PLACE[t]) | set(SYS) == set(cols(t)), t
        miss = [c for c in cols(t) if info(t, c)[0] != "N" and (t, c) not in used]; assert not miss, (t, miss)
    h = os.path.join(tempfile.gettempdir(), "order_screen.html")
    open(h, "w").write(f'<!doctype html><html lang="ko"><meta charset="utf-8"><title>주문 화면과 컬럼 위치</title><style>{CSS}</style>{body}</html>')
    subprocess.run(["/Applications/Google Chrome.app/Contents/MacOS/Google Chrome", "--headless", "--disable-gpu", "--no-pdf-header-footer", f"--user-data-dir={tempfile.mkdtemp()}", f"--print-to-pdf={os.path.abspath(out)}", "file://" + h], check=True, stderr=subprocess.DEVNULL, timeout=90)
main(sys.argv[1])
