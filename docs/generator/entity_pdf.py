"""핵심 엔티티와 파생 엔티티를 테이블별로 정리한 PDF(사용자 요청 2026-12-04).
구분(핵심·파생과 그 종류)은 각 테이블 설명의 첫 줄(5. 엔티티 정의에서 승인한 것)을 그대로 읽는다. 지어내지 않는다.
실행: python3 docs/generator/entity_pdf.py   결과: docs/design/erd/핵심_파생_엔티티.pdf
"""
import html, importlib, os, re, subprocess, tempfile
from table_summary import SUMMARY

HERE = os.path.dirname(os.path.abspath(__file__)); ROOT = os.path.dirname(os.path.dirname(HERE))
OUT = os.path.join(ROOT, "docs", "design", "erd", "핵심_파생_엔티티.pdf")
AREAS = [("customer", "고객"), ("product", "상품·전시"), ("order", "주문"), ("payment", "결제"), ("delivery", "배송"), ("common", "공통")]
TB, AREA = {}, {}
for a, _ in AREAS:
    for t in importlib.import_module(a + "_tables").T: TB[t["name"]], AREA[t["name"]] = t, a


def kind(t):
    """테이블 설명 첫머리 "핵심(...)"·"파생(...)"을 읽어 (핵심/파생, 종류)를 돌려준다."""
    m = re.match(r"^(핵심|파생)\(([^)]*)\)", t["desc"]); assert m, t["name"]
    return m[1], m[2].split(",")[0].strip()


def parents(t):
    """테이블 t가 FK로 가리키는 다른 테이블 이름 목록을 돌려준다(자기 자신은 뺌)."""
    return [c[6].split(".")[0] for c in t["cols"] if "FK" in c[2] and c[6].split(".")[0] != t["name"]]


# 핵심마다 딸린 파생: 파생 표의 첫 번째 부모(FK)가 그 표가 딸린 곳. 부모가 파생이면 그 파생의 이름으로 묶음
OWNER = {}
for n, t in TB.items():
    if kind(t)[0] == "파생":
        ps = parents(t)
        OWNER[n] = ps[0] if ps else "-"
GROUP = {}
for n, o in OWNER.items(): GROUP.setdefault(o, {"상세": [], "상태": [], "이력": [], "교차": []}).setdefault(kind(TB[n])[1], []).append(n)

e = html.escape
k_of = lambda n: f"{e(TB[n]['kor'])}<br><span class=en>{e(n)}</span>"
rows_sum = []
for n in TB:
    if n in GROUP:
        g = GROUP[n]
        rows_sum.append(f"<tr><td class={'core' if kind(TB[n])[0] == '핵심' else 'der'}>{k_of(n)}<div class=tag>{'·'.join(kind(TB[n]))}</div></td>" +
                        "".join(f"<td>{'<br>'.join(e(TB[x]['kor']) for x in g.get(k, [])) or '<span class=none>없음</span>'}</td>" for k in ("상세", "상태", "이력", "교차")) + "</tr>")

area_html = []
for a, kor in AREAS:
    trs = []
    for i, n in enumerate([x for x in TB if AREA[x] == a], 1):
        t = TB[n]; big, small = kind(t); ps = parents(t)
        trs.append(f"<tr class={'core' if big == '핵심' else 'der'}><td>{i}</td><td>{k_of(n)}</td><td><b>{big}</b></td><td>{e(small)}</td>"
                   f"<td>{'<br>'.join(e(TB[p]['kor']) for p in dict.fromkeys(ps)) or '-'}</td><td>{e(SUMMARY.get(n, ''))}</td></tr>")
    nc = sum(kind(TB[x])[0] == "핵심" for x in TB if AREA[x] == a)
    area_html.append(f"<h2>{kor} <small>{len(trs)}개 (핵심 {nc} · 파생 {len(trs) - nc})</small></h2>"
                     "<table class=list><tr><th>No</th><th>테이블</th><th>구분</th><th>종류</th><th>부모(FK)</th><th>설명</th></tr>" + "".join(trs) + "</table>")

total_core = sum(kind(t)[0] == "핵심" for t in TB.values())
page = f"""<!doctype html><meta charset=utf-8><title>핵심·파생 엔티티</title><style>
@page {{ size: A4 landscape; margin: 12mm; }} html, body {{ background: #fff; }}
body {{ font-family: 'Apple SD Gothic Neo', sans-serif; font-size: 10.5px; color: #111; margin: 0; }}
h1 {{ font-size: 20px; margin: 0 0 4px; }} h2 {{ font-size: 15px; margin: 14px 0 6px; break-after: avoid; }} h2 small {{ font-size: 11px; color: #555; font-weight: normal; }}
p, li {{ line-height: 1.55; }} .lead {{ color: #444; margin: 0 0 10px; }}
table {{ border-collapse: collapse; width: 100%; margin-bottom: 6px; }} th, td {{ border: 1px solid #bbb; padding: 4px 6px; vertical-align: top; }}
th {{ background: #dde7f3; text-align: left; }} tr {{ break-inside: avoid; }}
.en {{ color: #666; font-size: 9.5px; font-family: Menlo, monospace; }} .tag {{ color: #1d4ed8; font-size: 9.5px; margin-top: 2px; }}
tr.core td:nth-child(2), tr.core td:nth-child(3) {{ color: #1d4ed8; }} td.core {{ color: #1d4ed8; }} .none {{ color: #aaa; }}
.box {{ border: 1px solid #bbb; background: #f7f7f7; padding: 8px 12px; margin: 8px 0; }} .brk {{ break-before: page; }}
</style>
<h1>핵심 엔티티와 파생 엔티티 (테이블별)</h1>
<p class=lead>테이블 {len(TB)}개 = 핵심 {total_core}개 + 파생 {len(TB) - total_core}개. 구분은 각 테이블 설명 첫 줄(5. 엔티티 정의에서 승인)을 그대로 읽었다. 만든 날 2026-12-04.</p>
<div class=box><b>자료의 기준</b> (수업 자료 「DB 모델링」 45·46쪽)
<ul><li><b>핵심 엔티티</b>: 업무의 중심. 우리 설계의 종류 = 대상(회원·상품·주문 등), 행위(결제수납·환불), 유형·분류(코드·등급·진열묶음), 업무규칙(정책·약관·휴일), 업무주체(택배사)</li>
<li><b>파생 엔티티</b>: 핵심 엔티티와 관련된 엔티티. 자료 46쪽 "상세, 상태, 이력, 교차 등"
<ul><li>상세: 핵심 하나에 딸린 자세한 정보(예: 회원 → 배송지)</li><li>이력: 바뀔 때마다 한 줄씩 쌓음(예: 주문상품상태이력)</li>
<li>교차: 두 핵심을 잇는 표(예: 진열묶음 × 상품 = 진열상품)</li>
<li>상태: <b>두지 않음</b>. 상태는 원래 표의 코드 칸에 두고, 바뀐 기록은 이력 표나 상태별 일시 칸이 남긴다(D129, D238). 공개 코드 4개(Magento·Saleor·Sylius·Medusa)도 별도 상태 표가 없음</li></ul></li></ul></div>
<h2>핵심(또는 부모)마다 딸린 파생 엔티티</h2>
<p class=lead>파생 표가 가리키는 첫 번째 부모(FK) 아래에 놓았다. 부모가 파생이면(예: 주문상품 → 주문상품상태이력) 그 파생 아래에 놓았다.</p>
<table><tr><th style="width:17%">부모</th><th>상세</th><th style="width:8%">상태</th><th>이력</th><th>교차</th></tr>{''.join(rows_sum)}</table>
<div class=box><b>종류를 맞춘 기준 (D239)</b>: 부모 한 건에 딸린 줄이고 수량·금액 같은 자기 정보가 많으면 <b>상세</b>(주문상품·장바구니상품·환불상품·반품상품). 두 핵심을 잇기만 하면 <b>교차</b>(진열상품·좋아요·위시리스트·재입고알림·주문약관동의·배송상품). 이 기준은 출처 없음(Claude 생각).</div>
<div class=brk></div><h1>영역별 테이블</h1><p class=lead>파란 글자 = 핵심. 부모(FK) = 이 표가 가리키는 다른 표(자기 자신 제외).</p>
{''.join(area_html)}"""
h = os.path.join(tempfile.mkdtemp(), "e.html"); open(h, "w").write(page)
subprocess.run(["/Applications/Google Chrome.app/Contents/MacOS/Google Chrome", "--headless", "--disable-gpu", "--no-pdf-header-footer",
                f"--user-data-dir={tempfile.mkdtemp()}", f"--print-to-pdf={OUT}", "file://" + h], check=True, stderr=subprocess.DEVNULL, timeout=90)
print(f"테이블 {len(TB)}개 (핵심 {total_core}, 파생 {len(TB) - total_core}) → {OUT}")
