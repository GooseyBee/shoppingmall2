"""전체 관계도(ERD) PDF. 선은 설계 자료(*_tables.py)의 FK에서 뽑는다(D149).
실행: python3 docs/generator/erd_pdf.py "docs/design/erd/전체관계도.pdf"
영역이 늘면 AREAS와 LAYOUT에 더한다. 빠진 테이블·FK가 있으면 멈춘다.
"""
import html, importlib, os, subprocess, sys, tempfile

AREAS = [("customer", "고객", "#1d4ed8", "#eff4ff"), ("product", "상품·전시", "#047857", "#ecfdf5"),
         ("order", "주문", "#b45309", "#fff7ed"), ("payment", "결제", "#be123c", "#fff1f2"),
         ("delivery", "배송", "#6d28d9", "#f5f3ff"),
         ("common", "공통", "#4b5563", "#f3f4f6"), ("admin", "관리자", "#0f766e", "#f0fdfa")]
KOR = {a[0]: a[1] for a in AREAS}; COL = {a[0]: a[2:] for a in AREAS}
TB, AREA, FK, SKIP = {}, {}, [], []
SYSC = ("created_by", "updated_by")
for a in KOR:
    for t in importlib.import_module(a + "_tables").T:
        TB[t["name"]], AREA[t["name"]] = t, a
for n, t in TB.items():
    pks = [c[1] for c in t["cols"] if "PK" in c[2]]
    uks = [x[1] for x in t["idx"] if x[0].startswith("uk_")]
    for c in t["cols"]:
        if "FK" in c[2]:
            p, pc = c[6].split("."); assert p in TB and pc in [k[1] for k in TB[p]["cols"]], (n, c[1])
            # 등록·수정사용자번호와 다른 영역의 작업자 칸 → admin(D280)은 모든 표에 있어 선을 그리지 않고 관리자 쪽에 글로 남김
            if p == "admin" and (c[1] in SYSC or AREA[n] != "admin"): SKIP.append((n, c[1])); continue
            FK.append(dict(child=n, col=c[1], parent=p, pcol=pc, need=bool(c[3]), one=pks == [c[1]] or c[1] in uks))
CROSS = [f for f in FK if AREA[f["child"]] != AREA[f["parent"]]]

# 쪽마다 칸(왼쪽→오른쪽)에 놓을 테이블. 선은 같은 칸이나 옆 칸끼리만 잇는다.
LAYOUT = {
 "customer": [["member_login", "member_password", "member_verification", "member_address", "member_status_history", "member_change_history", "login_history"],
              ["member_grade", "member"],
              ["member_grade_history", "member_terms_agreement", "product_like", "wishlist", "restock_alert"],
              ["terms", "product", "product_variant"]],
 "product": [["product_image", "product_measurement", "product_material", "product_price_history", "sale_status_history", "product_notice"],
             ["product", "display_group"],
             ["product_variant", "display_product", "product_link", "common_notice"],
             ["stock_change_history"], ["orders"]],
 "order": [["member", "order_policy"], ["cart", "orders"],
           ["cart_item", "order_item", "order_address", "guest_order", "order_memo", "order_archive", "order_terms_agreement"],
           ["product_variant", "order_item_status_history", "terms"]],
 "payment": [["payment_hold", "payment_provider_notification", "payment_provider_merchant", "payment_archive", "payment_policy"],
             ["orders", "payment_collection", "payment", "refund", "order_item"],
             ["payment_card", "payment_virtual_account", "payment_easy", "payment_cancel", "payment_provider_request", "cash_receipt", "refund_item", "return_request"]],
 "delivery": [["carrier", "delivery_archive", "delivery_fee_policy", "extra_delivery_fee_area", "return_policy"],
              ["delivery", "orders"], ["delivery_item", "delivery_issue", "return_request"],
              ["escrow_delivery", "order_item", "product_variant", "return_item", "return_image", "return_request_status_history"]],
 "common": [["code_group", "holiday"], ["code"]],
 "admin": [["admin_permission"], ["admin_role_permission", "admin_permission_change_history", "admin_access_log", "admin_role_assignment"], ["admin_role", "admin"]],
}
OVER = [["member", "terms"], ["cart", "orders", "order_terms_agreement"], ["payment_collection", "refund", "delivery", "return_request", "stock_change_history"],
        ["product", "product_variant"], ["product_like", "wishlist", "restock_alert", "cart_item", "order_item", "refund_item", "delivery_item", "return_item"]]
DASH = ' stroke-dasharray="6 4"'
W, H, RH, HH = 1580, 1060, 24, 30


def page(title, lead, cols, edges, rows_of, dim):
    """관계도 한 쪽을 SVG로 그려 돌려준다. cols(열마다 테이블 이름)에 상자를 놓고 edges(FK)마다 선을 긋는다. dim에 든 테이블은 흐리게 한다."""
    n = len(cols); BW = 268 if n < 5 else 236; gap = (W - 60 - n * BW) / max(1, n - 1); gap = min(gap, 250)
    left = (W - n * BW - (n - 1) * gap) / 2
    pos, out = {}, []
    for k, names in enumerate(cols):
        hs = [HH + RH * len(rows_of(t)) + 6 for t in names]
        sp = min(60, (H - 120 - sum(hs)) / max(1, len(hs)))
        assert sp >= 10, (title, names, sp)
        y = 100 + (H - 120 - sum(hs) - sp * (len(hs) - 1)) / 2
        for t, h in zip(names, hs):
            pos[t] = (k, left + k * (BW + gap), y, h); y += h + sp
    # 테이블 t 상자에서 컬럼 c 줄의 세로 가운데 위치(y)를 돌려준다.
    def rowy(t, c): return pos[t][2] + HH + RH * ([r[0] for r in rows_of(t)].index(c) + .5)
    # 선: 사이 공간마다 세로 자리(lane)를 따로 준다
    gut = {}
    for e in edges:
        kc, kp = pos[e["child"]][0], pos[e["parent"]][0]
        assert abs(kc - kp) <= 1, ("옆 칸이 아님", title, e)
        g = min(kc, kp) if kc != kp else (kc if kc < n - 1 else kc - 1)
        gut.setdefault(g, []).append(e)
    for g, es in gut.items():
        es.sort(key=lambda e: (e["parent"], rowy(e["child"], e["col"])))
        ps = sorted({(e["parent"], pos[e["parent"]][0] == pos[e["child"]][0], e["pcol"]) for e in es})
        x0 = left + g * (BW + gap) + BW; x1 = x0 + gap
        for e in es:
            kc, kp = pos[e["child"]][0], pos[e["parent"]][0]
            same = kc == kp
            lane = ps.index((e["parent"], same, e["pcol"]))
            x = x0 + 26 + (gap - 52) * (lane + .5) / len(ps)
            cx, cd = (x0, 1) if kc == g else (x1, -1)
            px, pd = (x0, 1) if kp == g else (x1, -1)
            cy, py = rowy(e["child"], e["col"]), rowy(e["parent"], e["pcol"])
            py += 0 if e["need"] else 12
            c = COL[AREA[e["parent"]]][0]
            out.append(f'<path d="M{cx} {cy}H{x}V{py}H{px}" fill="none" stroke="{c}" stroke-width="1.5"{"" if e["need"] else DASH}/>')
            # 부모 쪽: | 필수, ○ 선택
            if e["need"]: out.append(f'<path d="M{px+pd*9} {py-6}v12" stroke="{c}" stroke-width="1.8"/>')
            else: out.append(f'<circle cx="{px+pd*9}" cy="{py}" r="4.5" fill="#fff" stroke="{c}" stroke-width="1.6"/>')
            # 자식 쪽: ○ + (까마귀발 = 여러 개, | = 하나)
            if e["one"]: out.append(f'<path d="M{cx+cd*7} {cy-6}v12" stroke="{c}" stroke-width="1.8"/>')
            else: out.append(f'<path d="M{cx} {cy-7}L{cx+cd*12} {cy}L{cx} {cy+7}" fill="none" stroke="{c}" stroke-width="1.5"/>')
            out.append(f'<circle cx="{cx+cd*18}" cy="{cy}" r="4.2" fill="#fff" stroke="{c}" stroke-width="1.5"/>')
    for t, (k, x, y, h) in pos.items():
        a = AREA[t]; c, bg = COL[a]; ext = t in dim
        out.append(f'<g><rect x="{x}" y="{y}" width="{BW}" height="{h}" rx="5" fill="#fff" stroke="{c}" stroke-width="{1.2 if ext else 1.8}"{DASH if ext else ""}/>'
                   f'<rect x="{x+1}" y="{y+1}" width="{BW-2}" height="{HH-2}" rx="4" fill="{bg}"/>'
                   f'<text x="{x+9}" y="{y+20}" font-size="{12.5 if len(t) > 22 or n > 4 else 14}" font-weight="700" fill="{c}">{t}</text>'
                   f'<text x="{x+BW-8}" y="{y+20}" font-size="11.5" text-anchor="end" fill="#4b5563">{"" if len(t) > 24 else html.escape(TB[t]["kor"])}</text>')
        for i, (cn, kl) in enumerate(rows_of(t)):
            yy = y + HH + RH * i + 16
            out.append(f'<text x="{x+9}" y="{yy}" font-size="10.5" font-weight="700" fill="#6b7280">{kl}</text><text x="{x+52}" y="{yy}" font-size="12" fill="#111827">{cn}</text>')
        out.append("</g>")
    return f'<svg viewBox="0 0 {W} {H}"><text x="30" y="42" font-size="26" font-weight="700" fill="#111827">{title}</text><text x="30" y="68" font-size="14" fill="#4b5563">{lead}</text>{"".join(out)}</svg>'


def keyrows(t, extra=()):
    """테이블 t에서 관계도에 보일 줄(PK·FK 칸, extra 칸)을 (칸 이름, 키 종류)로 모아 돌려준다. 시스템 컬럼은 뺀다."""
    r = []
    for c in TB[t]["cols"]:
        k = [x for x in ("PK", "FK") if x in c[2]]
        if (k and c[1] not in SYSC) or c[1] in extra: r.append((c[1], "·".join(k)))
    return r


LEGEND = "부모 쪽 | 필수 ○ 선택(점선) · 자식 쪽 까마귀발 = 여러 개, | = 하나(1:1), ○ = 0개일 수 있음 · 점선 상자 = 다른 영역의 테이블 · 컬럼은 PK·FK만"


def main(out):
    """전체 관계도 쪽들(영역을 잇는 관계 1쪽 + 영역마다 1쪽)을 SVG로 그리고, 빠진 테이블·FK가 없는지 확인한 뒤 PDF(out)로 만든다."""
    svgs, drawn = [], []
    used = {t for f in CROSS for t in (f["child"], f["parent"])}
    assert sorted(used) == sorted(t for c in OVER for t in c), used ^ {t for c in OVER for t in c}
    def over_rows(t):
        """영역을 잇는 관계도에서 테이블 t에 보일 줄(다른 영역과 잇는 FK 칸과 그 FK가 가리키는 칸)만 돌려준다."""
        need = {f["col"] for f in CROSS if f["child"] == t} | {f["pcol"] for f in CROSS if f["parent"] == t}
        return [r for r in keyrows(t) if r[0] in need]
    key = " · ".join(f'<tspan fill="{a[2]}" font-weight="700">{a[1]}</tspan> {sum(v == a[0] for v in AREA.values())}개' for a in AREAS)
    svgs.append(page(f"전체 관계도 1 · 영역을 잇는 관계 {len(CROSS)}개", key + f" · 모두 {len(TB)}개 테이블, FK {len(FK)}개 · 영역을 잇는 선만 그림", OVER, CROSS, over_rows, set()))
    for n, (a, cols) in enumerate(LAYOUT.items(), 2):
        names = [t for c in cols for t in c]; own = [t for t in TB if AREA[t] == a]
        assert len(names) == len(set(names)) and set(own) <= set(names), (a, set(own) - set(names))
        edges = [f for f in FK if f["child"] in own]; drawn += edges
        ext = set(names) - set(own)
        assert ext == {f["parent"] for f in edges} - set(own), (a, ext)
        def rows(t, ext=ext, edges=edges):
            """영역 관계도에서 테이블 t에 보일 줄을 돌려준다. 다른 영역 테이블(ext)이면 이 영역에서 가리키는 칸만 남긴다."""
            r = keyrows(t)
            return [x for x in r if x[0] in {f["pcol"] for f in edges if f["parent"] == t}] if t in ext else r
        lead = LEGEND
        if a == "admin":
            others = sorted({x for x, c in SKIP if c not in SYSC})
            lead = (f"모든 표의 created_by·updated_by, 다른 영역 {len(others)}개 표의 작업자 칸 {sum(c not in SYSC for _, c in SKIP)}개는 admin을 가리킴(D280, 선 생략) · " + LEGEND.split(" · ")[0])
        svgs.append(page(f"전체 관계도 {n} · {KOR[a]} {len(own)}개 테이블", lead, cols, edges, rows, ext))
    assert len(drawn) == len(FK) and all(f in drawn for f in FK)
    doc = '<meta charset="utf-8"><style>@page{size:A3 landscape;margin:0}*{margin:0}body{font-family:"Apple SD Gothic Neo",sans-serif}svg{display:block;width:420mm;height:281.8mm;page-break-after:always;break-inside:avoid}svg:last-child{page-break-after:auto}</style>' + "".join(svgs)
    h = os.path.join(tempfile.mkdtemp(), "erd.html"); open(h, "w").write(doc)
    subprocess.run(["/Applications/Google Chrome.app/Contents/MacOS/Google Chrome", "--headless", "--disable-gpu", "--no-pdf-header-footer", f"--user-data-dir={tempfile.mkdtemp()}", f"--print-to-pdf={os.path.abspath(out)}", "file://" + h], check=True, stderr=subprocess.DEVNULL, timeout=90)
    print(len(TB), "개 테이블, FK", len(FK), "개, 영역 사이", len(CROSS), "개,", len(svgs), "쪽")


if __name__ == "__main__":
    main(sys.argv[1])
