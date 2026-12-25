"""고객·상품 화면과 컬럼 위치 PDF의 공통 부분. 모양은 order_screen_pdf.py와 같음(와이어프레임 + 번호 핀)."""
import html, os, subprocess, tempfile
from order_screen_pdf import CSS, PIC, won, frame
SYS = {"created_at": "줄이 생긴 일시", "created_by": "관리자가 만들었을 때만", "updated_at": "줄을 고친 일시", "updated_by": "관리자가 고쳤을 때만"}
COLORS = ["#1d4ed8", "#047857", "#b45309", "#7e22ce", "#be123c", "#0f766e", "#4338ca", "#a16207", "#9f1239", "#15803d", "#0369a1", "#c2410c", "#6d28d9", "#334155", "#86198f"]
CSS += '''.g td,.g th{padding:.62mm 1.2mm;font-size:8.3pt}.g code{font-size:7.5pt}.g .ex{font-size:7.9pt;white-space:normal}section{margin-bottom:4mm}section h2{margin-bottom:1mm}
.pad{padding:1mm 6mm 5mm}.two.eq{grid-template-columns:1fr 1fr}.two.rt{grid-template-columns:1fr 84mm}.fr{min-height:8.6mm}.hint{font-size:8pt;color:#6b7280}.go{background:#111827;color:#fff;text-align:center;font-weight:700;font-size:12pt;line-height:11mm;border-radius:1.4mm;margin-top:3mm}.go.w{background:#fff;color:#111827;border:1.4px solid #111827}
.fb{flex-wrap:wrap}.wf table{font-size:9pt}.wf td,.wf th{padding:1.2mm 1.6mm;font-size:8.8pt}.wf td:nth-child(3){white-space:normal}.gal .pic{width:100%;height:78mm}.pic rect,.pic path{fill:#f3f4f6;stroke:#9ca3af;stroke-width:1;vector-effect:non-scaling-stroke}.pic path{fill:none;stroke:#cbd0d8}.ths{display:grid;grid-template-columns:repeat(5,1fr);gap:1.6mm;margin-top:1.6mm}.ths .pic{height:15mm;width:100%}
.opt{display:inline-block;min-width:13mm;text-align:center;border:1.1px solid #9ca3af;border-radius:1mm;line-height:6.6mm;padding:0 2mm;margin-right:1.4mm}.opt.on{border:1.8px solid #111827;font-weight:700}.opt.out{color:#9ca3af;text-decoration:line-through;background:#f3f4f6}.ttl{font-size:15pt;font-weight:700;color:#111827}.big2{font-size:15pt;font-weight:700;color:#111827}.crumb{font-size:8.8pt;color:#6b7280;margin-bottom:1.6mm}
.side{display:grid;grid-template-columns:34mm 1fr;gap:6mm;padding:0 6mm 5mm}.side .mn{border-right:1px solid #d1d5db;line-height:2.1;font-size:9.4pt}.side .mn b{color:#111827}.gridp{display:grid;grid-template-columns:repeat(4,1fr);gap:4mm}.gridp .pic{width:100%;height:46mm}.menu{display:grid;grid-template-columns:repeat(4,1fr);gap:4mm;border:1.2px solid #9ca3af;border-radius:1.4mm;padding:3mm 4mm;margin-bottom:4mm;line-height:1.9}.menu b{color:#111827}.row2{display:flex;align-items:center;gap:1.6mm;margin:1.6mm 0;flex-wrap:wrap}'''
class Doc:
    """화면·컬럼 위치 PDF 한 권. 테이블 목록(T)과 칸마다 화면 위치 설명(spec)을 담고, 와이어프레임 핀과 컬럼 표를 만든다."""
    def __init__(self, title, T, spec):
        """spec 글을 읽어 테이블마다 칸별 (구분 S·C·N, 예시, 설명)을 만든다. 시스템 컬럼은 자동으로 채우고, 빠진 칸이 없는지 확인한다."""
        self.title, self.T, self.used, self.spec = title, {t["name"]: t for t in T}, set(), {}
        self.color = {t["name"]: COLORS[i] for i, t in enumerate(T)}
        for block in spec.strip().split("\n#"):
            head, *rows = block.lstrip("#").strip().split("\n"); t, label, at, by = head.split("|")
            d = {r.split("|")[0]: r.split("|")[1:] for r in rows}; assert all(len(v) == 3 and v[0] in "SCN" for v in d.values()), (t, d)
            for c, v in (("created_at", at.split(">")[0]), ("created_by", by), ("updated_at", (at.split(">") * 2)[1]), ("updated_by", by)): d[c] = ["N", v, SYS[c]]
            assert list(d) and set(d) == set(self.cols(t)), (t, set(d) ^ set(self.cols(t))); self.spec[t] = (label, d)
        assert set(self.spec) == set(self.T), set(self.spec) ^ set(self.T)
    # 테이블 t의 영문 컬럼 이름 목록을 돌려준다.
    def cols(self, t): return [c[1] for c in self.T[t]["cols"]]
    # "테이블.컬럼" 글 r의 예시 값을 HTML 이스케이프해서 돌려준다.
    def v(self, r): t, c = r.split("."); return html.escape(self.spec[t][1][c][1])
    def hot(self, page, body, *refs, cls=""):
        """화면 요소 글(body)을 감싸고, 이 쪽(page)에 있는 테이블의 컬럼(refs)마다 번호 핀을 붙인다. 쓴 컬럼은 used에 적는다."""
        out, color = "", ""
        for r in refs:
            t, c = r.split(".")
            if t not in page: continue
            k = self.spec[t][1][c][0]; assert k != "N", r
            self.used.add((t, c)); color = color or self.color[t]
            out += f'<span class="pin {k}" style="--c:{self.color[t]}">{self.cols(t).index(c) + 1}</span>'
        return f'<span class="el {cls}{" hot" if out else ""}" style="--c:{color}">{body}</span>' + (f'<span class="ps">{out}</span>' if out else "")
    def inp(self, page, v, *refs, w=60, ph=""):
        """입력칸 모양의 HTML을 만든다(너비 w mm). 값이 없으면 밑줄과 안내 글(ph)을 보이고 컬럼 핀을 붙인다."""
        return f'<span class="f" style="--w:{w}mm">' + self.hot(page, html.escape(str(v)) if v else f'<u>{ph or "&nbsp;"}</u>', *refs, cls="inp") + '</span>'
    def table(self, t, rest=False):
        """테이블 t의 컬럼 표 HTML을 만든다(번호·영문·한글 이름·예시·설명). 화면에 보임/계산/없음 개수도 머리에 적는다."""
        label, d = self.spec[t]; n = dict(S=0, C=0, N=0); rows = ""
        for i, c in enumerate(self.T[t]["cols"]):
            k, ex, note = d[c[1]]; n[k] += 1
            rows += f'<tr class="{k}"><td><span class="no {k}">{i + 1}</span></td><td><code>{c[1]}</code></td><td>{c[0]}</td><td class="ex">{html.escape(ex)}</td><td>{note}</td></tr>'
        return f'<section style="--c:{self.color[t]}"><h2>{t} <small>{self.T[t]["kor"]} · 컬럼 {len(d)}개 (보임·입력 {n["S"]} / 계산·복사 {n["C"]} / 화면에 없음 {n["N"]})</small></h2><table><tr><th>No</th><th>컬럼</th><th>이름</th><th>예시({label})</th><th>{"무엇이 저장되나" if rest else "화면의 어디에서 오나"}</th></tr>{rows}</table></section>'
    def save(self, out, pages, restlead, extra=""):
        """pages: (테이블 이름들, 화면 함수 또는 None)"""
        body = ""
        for n, (p, f) in enumerate(pages, 1):
            lead = '와이어프레임의 번호 핀 = 오른쪽 표의 No. &nbsp;<b>채운 핀</b>: 화면에 보이거나 입력 &nbsp;·&nbsp; <b>점선 핀</b>: 화면 값으로 계산·변환·복사 &nbsp;·&nbsp; <b>표의 흐린 줄</b>: 이 화면에 없음' + extra
            if f is None:
                h = (len(p) + 1) // 2; lead = restlead
                inner = '<div class="g h"><div>' + "".join(self.table(t, True) for t in p[:h]) + '</div><div>' + "".join(self.table(t, True) for t in p[h:]) + '</div></div>'
            else: inner = f'<div class="g">{f(p)}<div>{"".join(self.table(t) for t in p)}</div></div>'
            body += f'<div class="pg"><h1>{self.title} {n}/{len(pages)} · {", ".join(p)}</h1><div class="lg">{lead}</div>{inner}</div>'
        assert sorted(sum((p for p, _ in pages), [])) == sorted(self.T)
        miss = [(t, c) for t in self.spec for c, x in self.spec[t][1].items() if x[0] != "N" and (t, c) not in self.used]; assert not miss, miss
        h = os.path.join(tempfile.gettempdir(), "screen.html")
        open(h, "w").write(f'<!doctype html><html lang="ko"><meta charset="utf-8"><title>{self.title}</title><style>{CSS}</style>{body}</html>')
        subprocess.run(["/Applications/Google Chrome.app/Contents/MacOS/Google Chrome", "--headless", "--disable-gpu", "--no-pdf-header-footer", f"--user-data-dir={tempfile.mkdtemp()}", f"--print-to-pdf={os.path.abspath(out)}", "file://" + h], check=True, stderr=subprocess.DEVNULL, timeout=90)
        print(len(self.T), "개 테이블,", sum(len(self.cols(t)) for t in self.T), "개 컬럼,", len(pages), "쪽")
def shop(title, url, body, login="마이페이지"):
    """단계 표시(장바구니 › 주문서)가 없는 화면 틀"""
    import re
    return re.sub(r'<span class="st">.*?</span>', '', frame(title, url, "", body, login), count=1)
fr = lambda l, b: f'<div class="fr"><label>{l}</label><div class="fb">{b}</div></div>'
sec = lambda t, b, tag="": f'<div class="sec"><div class="sh">{t}{f"<em>{tag}</em>" if tag else ""}</div>{b}</div>'
CSS += '''.blk2{display:block;width:60mm;margin:1mm 0}.row2 .el.go{min-width:60mm}.hot.go{outline-offset:.8mm}.hot.go:not(.w){background:#111827}'''
CSS += '''.img{width:100%;display:block}.gal .ps{margin-top:1.4mm}.gal .pic{height:70mm}.ths .pic{height:13mm}.duo{display:inline-flex;gap:2mm}.duo span{width:36mm;text-align:center;line-height:10mm;font-weight:700;background:#111827;color:#fff;border:1.4px solid #111827;border-radius:1.2mm}.duo .w{background:#fff;color:#111827}.gridp .img .pic{display:block}'''
