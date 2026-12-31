"""결제 영역 자동 점검(사용자 요청 2026-11-26: "이 부분만 시스템 만들어서 돌려봐").
설계 자료(payment_tables.py)·설계 기록(docs/design/설계_기록.md)·예시 데이터(payment_example.py)·코드 사전(code_data.py)을 서로 맞춰 본다.
MySQL에 넣는 시험이 아님(D116). 글과 표끼리 맞는지만 본다.
실행: python3 docs/generator/payment_audit.py   결과: docs/reviews/결제_자동점검.md
"""
import contextlib, io, os, re, subprocess, sys
sys.dont_write_bytecode = True
HERE = os.path.dirname(os.path.abspath(__file__)); DOCS = os.path.dirname(HERE)
with contextlib.redirect_stdout(io.StringIO()):
    import payment_tables as M, example_data as X, code_data as CD, table_builder as TB
LOG = open(os.path.join(DOCS, "design", "설계_기록.md"), encoding="utf-8").read()
with contextlib.redirect_stdout(io.StringIO()):
    import delivery_tables as DT
ALL = dict(X.TABLES); ALL.update({t["name"]: t for t in DT.T}); ALL.update({t["name"]: t for t in M.T})
R = []   # (점검, 결과, 대상, 내용)
# 점검 결과 한 줄(점검 항목, 통과/확인 필요/문제, 위치, 내용)을 결과 목록 R에 더한다.
def add(chk, ok, where="", what=""): R.append((chk, "통과" if ok is True else ("확인 필요" if ok == "warn" else "문제"), where, what))

def section(title):
    """설계 기록(LOG)에서 "### 제목" 절의 본문을 찾아 돌려준다. 없으면 빈 글자."""
    m = re.search(rf"^### {re.escape(title)}\n(.*?)(?=^### )", LOG, re.M | re.S); return m.group(1) if m else ""
# 마크다운 표 글에서 머리 구분줄(|---)을 뺀 줄마다 칸 글자 목록을 만들어 돌려준다.
def rows(text): return [[c.strip() for c in l.strip().strip("|").split("|")] for l in text.split("\n") if l.startswith("|") and not l.startswith("|---")]

# ---------- A. 구조 ----------
SYSN = [c[1] for c in TB.SYS]
DOMS = {r[0] for r in rows(section("표준도메인"))[1:]}
CODES = {}
for g, c, *_ in CD.codes: CODES.setdefault(g, set()).add(c)
BARE = {"id", "name", "status", "code", "type", "amount", "content", "date"}
for t in M.T:
    n, cols = t["name"], t["cols"]
    add("A1 시스템 컬럼 4개가 끝에 순서대로(안내 4번, D153)", [c[1] for c in cols[-4:]] == SYSN, n)
    add("A2 PK가 있음", any("PK" in c[2] for c in cols), n)
    seen = set()
    for c in cols:
        k, e, key, req, dom, dft, ref, desc = c
        if e in seen: add("A3 한 테이블에 같은 영문 이름 없음", False, n, e)
        seen.add(e)
        if not re.fullmatch(r"[a-z][a-z0-9]*(_[a-z0-9]+)*", e) or e in BARE: add("A4 영문 이름 규칙(소문자_밑줄, id·name·status만 쓰지 않음)", False, n, e)
        if dom not in DOMS: add("A5 도메인이 표준도메인에 있음", False, n, f"{e}: {dom}")
        m = re.fullmatch(r"code\((\w+)\)", ref)
        if m and m.group(1) not in CODES: add("A6 코드 그룹이 코드 사전에 있고 값이 있음(D175)", False, n, f"{e}: {m.group(1)}")
        if "FK" in key:
            if "." not in ref: add("A7 FK가 가리키는 테이블이 있음", "warn", n, f"{e} → '{ref}'(아직 없는 영역)")
            else:
                tt, cc = ref.split(".")
                tc = {x[1]: x for x in ALL.get(tt, {"cols": []})["cols"]}
                if cc not in tc: add("A7 FK가 가리키는 테이블이 있음", False, n, f"{e} → {ref}")
                elif tc[cc][4] != dom: add("A8 FK와 대상 컬럼의 도메인이 같음", False, n, f"{e}({dom}) → {ref}({tc[cc][4]})")
        if not req and "PK" not in key and not dft and not re.search(r"비어 있|빈칸|비운다|비면|없으면|NULL", desc) and e not in SYSN:
            add("A9 필수가 아닌 칸은 언제 비는지 설명에 있음", "warn", n, e)
for chk in ("A3 한 테이블에 같은 영문 이름 없음", "A4 영문 이름 규칙(소문자_밑줄, id·name·status만 쓰지 않음)", "A5 도메인이 표준도메인에 있음",
            "A6 코드 그룹이 코드 사전에 있고 값이 있음(D175)", "A7 FK가 가리키는 테이블이 있음", "A8 FK와 대상 컬럼의 도메인이 같음", "A9 필수가 아닌 칸은 언제 비는지 설명에 있음"):
    if not any(r[0] == chk for r in R): add(chk, True, "10개 테이블")
# 같은 영문 이름이 영역 전체에서 다른 뜻·도메인
by = {}
for tn, t in ALL.items():
    for c in t["cols"]:
        if c[1] not in SYSN: by.setdefault(c[1], set()).add((c[0], c[4]))
bad = [f"{e}: {sorted(v)}" for e, v in by.items() if len(v) > 1 and any(e == c[1] for t in M.T for c in t["cols"])]
add("A10 같은 영문 이름은 모든 영역에서 같은 한글·도메인(한 단어 한 뜻)", not bad or "warn", "영역 전체", "; ".join(bad))

# ---------- B. 기록과 맞는지 ----------
TERM = {}
for r in rows(section("표준용어")):
    if len(r) >= 3 and re.fullmatch(r"[a-z0-9_]+", r[1]): TERM.setdefault(r[1], set()).add((r[0], r[-1]))
miss = []
for t in M.T:
    for c in t["cols"][:-4]:
        if c[1] not in TERM: miss.append(f"{t['name']}.{c[1]}(없음)")
        elif (c[0], c[4]) not in TERM[c[1]]: miss.append(f"{t['name']}.{c[1]}: 표={c[0]}/{c[4]}, 용어={sorted(TERM[c[1]])}")
add("B1 컬럼이 표준용어에 같은 한글·도메인으로 있음", not miss, "표준용어", "; ".join(miss))

att = {}
for r in rows(LOG[LOG.index("**결제 (Q68"):][:20000].split("\n\n")[0]):
    if len(r) >= 2 and r[0] != "엔티티": att[r[0].split(" (")[0]] = r[1].split()
for t in M.T:
    want = [c[0] + ("●" if c[3] else "○") for c in t["cols"][:-4]]
    got = att.get(t["ent"])
    if got is None: add("B2 5단계 속성 표와 컬럼이 같음(이름·순서·필수)", False, t["name"], f"속성 표에 엔티티 '{t['ent']}' 없음")
    elif got != want:
        d = [f"표에만 {x}" for x in want if x not in got] + [f"기록에만 {x}" for x in got if x not in want]
        add("B2 5단계 속성 표와 컬럼이 같음(이름·순서·필수)", False, t["name"], ", ".join(d) or "순서가 다름")
if not any(r[0].startswith("B2") for r in R): add("B2 5단계 속성 표와 컬럼이 같음(이름·순서·필수)", True, "10개 테이블")

gen = {}
for tn, cs in M.CHECKS.items():
    for kind, col, txt in cs:
        m = re.match(r"(\d+)\. ", txt)
        if m: gen.setdefault(int(m.group(1)), set()).add((tn, re.sub(r"\(애플리케이션\)$", "", txt).strip()))
doc = {}
for r in rows(section("Q73 (결제 · 7. 무결성 설계) 검증 조건 목록 — 초안 → 승인")):
    m = re.match(r"(\d+)\. ", r[-1]) if len(r) == 3 else None
    if m: doc.setdefault(int(m.group(1)), set()).add((r[0], re.sub(r"\(애플리케이션\)$", "", r[-1]).strip()))
d = [f"{n}: 설계 자료에만" for n in sorted(set(gen) - set(doc))] + [f"{n}: 기록에만" for n in sorted(set(doc) - set(gen))]
d += [f"{n}: 글이 다름" for n in sorted(set(gen) & set(doc)) if {x[1] for x in gen[n]} != {x[1] for x in doc[n]}]
add("B3 검증 조건이 설계 자료와 기록(Q73 표)에 같게 있음", not d, f"조건 {len(gen)}개", "; ".join(d))

bad = []
for t in M.T:
    names = {c[1] for c in t["cols"]}; other = {c[1] for x in ALL.values() for c in x["cols"]}
    for kind, col, txt in t["checks"]:
        for w in re.findall(r"[a-z]+(?:_[a-z]+)+", col):
            if w not in names and w not in ALL: bad.append(f"{t['name']} 조건 '{txt[:12]}…': {w}")
    for name, col, why in t["idx"]:
        for w in re.findall(r"[a-z]+(?:_[a-z]+)+", col):
            if w not in names: bad.append(f"{t['name']} 인덱스 {name}: {w}")
add("B4 조건·인덱스에 쓴 컬럼이 그 테이블에 있음", not bad, "", "; ".join(bad))

# ---------- C. 예시 데이터 ----------
p = subprocess.run([sys.executable, os.path.join(HERE, "payment_example.py")], capture_output=True, text=True, env={**os.environ, "PYTHONDONTWRITEBYTECODE": "1"})
add("C1 예시 데이터가 조건을 지킴(payment_example.py의 점검)", p.returncode == 0, "예시", p.stderr.strip().split("\n")[-1] if p.returncode else "")
with contextlib.redirect_stdout(io.StringIO()):
    import payment_example as PE
bad = []
for t in M.T:
    for i, c in enumerate(t["cols"]):
        m = re.fullmatch(r"code\((\w+)\)", c[6])
        if m:
            for r in PE.D[t["name"]]:
                v = r[i]
                if v is not None and str(v) not in CODES.get(m.group(1), set()): bad.append(f"{t['name']}.{c[1]}={v}")
add("C2 예시의 코드 값이 코드 사전에 있음", not bad, "예시", "; ".join(sorted(set(bad))))
empty = [t["name"] for t in M.T if not PE.D[t["name"]]]
add("C3 테이블마다 예시가 있음", not empty, "예시", ", ".join(empty))
used = {t["name"]: {c[1] for c in t["cols"] if all(r[i] is None for r in PE.D[t["name"]]) and PE.D[t["name"]]} for t in M.T for i, c in [(0, t["cols"][0])]}
nul = []
for t in M.T:
    for i, c in enumerate(t["cols"]):
        if PE.D[t["name"]] and all(r[i] is None for r in PE.D[t["name"]]) and c[1] not in SYSN: nul.append(f"{t['name']}.{c[1]}")
add("C4 예시에서 한 번도 값이 들어가지 않은 칸이 없음", not nul or "warn", "예시", ", ".join(nul))

# ---------- D. 요구사항 ----------
text = " ".join(c[7] for t in M.T for c in t["cols"]) + " ".join(x[2] for cs in M.CHECKS.values() for x in cs) + " ".join(t["desc"] for t in M.T)
req = [r[0] for r in rows(LOG) if re.fullmatch(r"PAY-\d+", r[0]) and int(r[0][4:]) <= 15]
pay = ["RFD-01", "RFD-07", "RFD-08", "RFD-09", "RFD-10", "RFD-12", "RFD-16", "RFD-17"]   # D182
nolink = [x for x in req if x not in text]
add("D1 결제 요구사항(PAY-01~15)이 설명·조건에 번호로 이어짐", not nolink or "warn", "요구사항", ", ".join(nolink) + (" — 번호로 안 이어졌을 뿐 담겼을 수 있음. 직접 확인" if nolink else ""))
add("D2 결제로 옮긴 환불 요구사항(D182)이 표에 담김", not [x for x in pay if x not in text], "요구사항", ", ".join(x for x in pay if x not in text) + " — 아직 설계 전(Q112)")
add("D3 승인 대기인 Q88 요구사항(PAY-16~21)", "warn", "요구사항", "PAY-16 추가 결제, PAY-17 결제수단 관리, PAY-18 대행사 관리(D179로 한 곳), PAY-19 요청·응답 기록, PAY-20 대사, PAY-21 보류 근거 — 출처 없음(D169)이라 근거부터")

# ---------- E. 개인정보 ----------
enc = [(t["name"], c[1]) for t in M.T for c in t["cols"] if c[4] in ("암호문", "긴암호문", "가린번호")]
arc = {c[1] for t in M.T if t["name"] == "payment_archive" for c in t["cols"]}
rule = " ".join(x[2] for cs in M.CHECKS.values() for x in cs) + " ".join(c[7] for t in M.T for c in t["cols"])
bad = [f"{t}.{c}" for t, c in enc if t != "payment_archive" and c not in arc and not re.search(r"파기|비운다|비움|비웠", next(x[7] for x in ALL[t]["cols"] if x[1] == c))]
add("E1 암호문·가린번호 칸마다 파기·분리보관 방법이 있음(PAY-15)", not bad or "warn", "개인정보", ", ".join(bad))

# ---------- F. 기록 ----------
wait = re.findall(r"^### (Q\d+) \((결제[^)]*)\)[^\n]*승인 대기", LOG, re.M)
add("F1 결제 질문 중 아직 승인 대기", not wait or "warn", "설계 기록", ", ".join(f"{q} {w}" for q, w in wait))

# ---------- 결과 ----------
out = ["# 결제 영역 자동 점검 결과", "", f"실행: `python3 docs/generator/payment_audit.py` (2026-11-26). MySQL 시험이 아니라 설계 자료·기록·예시·코드 사전을 서로 맞춰 본 것(D116).", "",
       f"- 테이블 {len(M.T)}개, 컬럼 {sum(len(t['cols']) for t in M.T)}개, 검증 조건 {len(gen)}개, 예시 {sum(len(PE.D[t['name']]) for t in M.T)}줄",
       f"- 통과 {sum(r[1] == '통과' for r in R)} · 문제 {sum(r[1] == '문제' for r in R)} · 확인 필요 {sum(r[1] == '확인 필요' for r in R)}", "",
       "| 점검 | 결과 | 대상 | 내용 |", "|---|---|---|---|"]
order = {"문제": 0, "확인 필요": 1, "통과": 2}
for r in sorted(R, key=lambda r: (order[r[1]], r[0])): out.append("| " + " | ".join(x.replace("|", "/") for x in r) + " |")
out += ["", "## 이 점검이 보지 못하는 것", "- 토스 문서와 맞는지(Q111·Q113에서 사람이 대조함)", "- 실제 DB에 넣어 보는 시험(D116, 모든 영역 뒤)", "- 요구사항이 '뜻으로' 담겼는지(번호로 이어졌는지만 봄)", "- 배송·환불처럼 아직 없는 영역과의 연결"]
os.makedirs(os.path.join(DOCS, "reviews"), exist_ok=True)
open(os.path.join(DOCS, "reviews", "결제_자동점검.md"), "w", encoding="utf-8").write("\n".join(out) + "\n")
for r in sorted(R, key=lambda r: (order[r[1]], r[0])):
    if r[1] != "통과": print(r[1], "|", r[0], "|", r[2], "|", r[3][:300])
print(out[4]); print(out[5])

# ---------- 볼 수 있는 페이지(사용자 요청: "시스템 내가 볼수있게해줘") ----------
import html as H, datetime as _dt
GROUP = {"A": ("구조", "테이블 하나하나의 모양: 시스템 컬럼, PK, 이름 규칙, 도메인, 코드 그룹, FK"),
         "B": ("기록과 일치", "설계 자료(payment_tables.py)와 설계 기록(설계_기록.md)의 표준용어·속성 표·조건 표가 같은지"),
         "C": ("예시 데이터", "Numbers 예시 줄이 조건을 지키는지, 코드 값이 사전에 있는지"),
         "D": ("요구사항", "PAY·RFD 요구사항이 설명·조건에 번호로 이어지는지"),
         "E": ("개인정보", "암호문·가린번호 칸마다 파기나 분리보관 방법이 있는지(PAY-15)"),
         "F": ("기록 상태", "결제 질문 중 아직 승인받지 않은 것")}
cnt = {k: sum(r[1] == k for r in R) for k in ("문제", "확인 필요", "통과")}
CLS = {"문제": "bad", "확인 필요": "warn", "통과": "ok"}
# 값을 글자로 바꾸고 HTML 특수문자를 이스케이프한다.
def esc(x): return H.escape(str(x))
cards = []
for g, (gn, gd) in GROUP.items():
    items = sorted([r for r in R if r[0].startswith(g)], key=lambda r: (order[r[1]], r[0]))
    li = "".join(f'<li class="row {CLS[r[1]]}" data-s="{CLS[r[1]]}"><span class="chip {CLS[r[1]]}">{esc(r[1])}</span>'
                 f'<div class="txt"><b>{esc(r[0])}</b>{f"<span class=where>{esc(r[2])}</span>" if r[2] else ""}'
                 f'{f"<p>{esc(r[3])}</p>" if r[3] else ""}</div></li>' for r in items)
    bad = sum(r[1] != "통과" for r in items)
    cards.append(f'<section class="grp"><header><h2><span class="g">{g}</span>{esc(gn)}</h2><span class="n">{len(items) - bad}/{len(items)} 통과</span></header><p class="gd">{esc(gd)}</p><ul>{li}</ul></section>')
page = f'''<title>결제 자동 점검</title>
<meta name="claude:viewport-fit-sides" content="cover">
<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Noto+Sans+KR:wght@400;500;700&family=IBM+Plex+Mono:wght@400;500&display=swap">
<style>
/* 점검표: 위에 요약 숫자, 아래에 묶음별 점검 줄. 상태는 색 칩으로 */
:root {{ --bg:#f6f7f9; --panel:#ffffff; --fg:#1d2430; --mute:#5d6878; --line:#dde2ea; --accent:#2f5fb3;
  --ok:#1f7a4d; --ok-bg:#e3f3ea; --warn:#9a5b00; --warn-bg:#fdf0d9; --bad:#b3261e; --bad-bg:#fbe4e2;
  --sans:"Noto Sans KR",system-ui,sans-serif; --mono:"IBM Plex Mono",ui-monospace,monospace; }}
@media (prefers-color-scheme: dark) {{ :root:not([data-theme="light"]) {{ --bg:#12161d; --panel:#1a2029; --fg:#e4e8ef; --mute:#9aa5b5; --line:#2c3440; --accent:#7fa6ea;
  --ok:#6fd09d; --ok-bg:#163326; --warn:#f0b75a; --warn-bg:#3a2b12; --bad:#f28b82; --bad-bg:#3d1c1a; color-scheme:dark }} }}
:root[data-theme="dark"] {{ --bg:#12161d; --panel:#1a2029; --fg:#e4e8ef; --mute:#9aa5b5; --line:#2c3440; --accent:#7fa6ea;
  --ok:#6fd09d; --ok-bg:#163326; --warn:#f0b75a; --warn-bg:#3a2b12; --bad:#f28b82; --bad-bg:#3d1c1a; color-scheme:dark }}
body {{ background:var(--bg); color:var(--fg); font-family:var(--sans); line-height:1.6 }}
.wrap {{ max-width:960px; margin:0 auto; padding-block:28px 48px; padding-left:max(16px,env(safe-area-inset-left,0px)); padding-right:max(16px,env(safe-area-inset-right,0px)); display:grid; gap:20px }}
h1 {{ font-size:1.6rem; margin:0; text-wrap:balance }}
.sub {{ color:var(--mute); margin:4px 0 0 }}
.sum {{ display:grid; grid-template-columns:repeat(auto-fit,minmax(140px,1fr)); gap:12px }}
.stat {{ background:var(--panel); border:1px solid var(--line); border-radius:8px; padding:12px 14px }}
.stat b {{ display:block; font-size:1.8rem; font-variant-numeric:tabular-nums; line-height:1.2 }}
.stat.bad b {{ color:var(--bad) }} .stat.warn b {{ color:var(--warn) }} .stat.ok b {{ color:var(--ok) }}
.stat span {{ color:var(--mute); font-size:.85rem }}
.filter {{ display:flex; flex-wrap:wrap; gap:8px }}
.filter button {{ font:inherit; border:1px solid var(--line); background:var(--panel); color:var(--fg); padding:6px 12px; border-radius:999px; cursor:pointer }}
.filter button[aria-pressed="true"] {{ border-color:var(--accent); color:var(--accent); font-weight:700 }}
.filter button:focus-visible {{ outline:2px solid var(--accent); outline-offset:2px }}
.grp {{ background:var(--panel); border:1px solid var(--line); border-radius:8px; padding:14px 16px; min-width:0 }}
.grp header {{ display:flex; justify-content:space-between; align-items:baseline; gap:8px; flex-wrap:wrap }}
.grp h2 {{ font-size:1.1rem; margin:0; display:flex; gap:8px; align-items:center }}
.g {{ font-family:var(--mono); font-size:.8rem; border:1px solid var(--line); border-radius:4px; padding:0 6px; color:var(--mute) }}
.n {{ color:var(--mute); font-size:.85rem; font-variant-numeric:tabular-nums }}
.gd {{ color:var(--mute); margin:4px 0 10px; font-size:.9rem }}
ul {{ list-style:none; margin:0; padding:0; display:grid; gap:6px }}
.row {{ display:flex; gap:10px; align-items:flex-start; padding:8px 0; border-top:1px solid var(--line) }}
.txt {{ min-width:0; overflow-wrap:anywhere }}
.txt b {{ font-weight:500 }}
.where {{ margin-left:8px; font-family:var(--mono); font-size:.8rem; color:var(--mute) }}
.txt p {{ margin:4px 0 0; font-size:.88rem; color:var(--mute) }}
.chip {{ flex:none; font-size:.75rem; font-weight:700; padding:2px 8px; border-radius:999px; white-space:nowrap }}
.chip.ok {{ background:var(--ok-bg); color:var(--ok) }} .chip.warn {{ background:var(--warn-bg); color:var(--warn) }} .chip.bad {{ background:var(--bad-bg); color:var(--bad) }}
.how {{ background:var(--panel); border:1px solid var(--line); border-radius:8px; padding:14px 16px; display:grid; gap:8px }}
.how h2 {{ font-size:1.05rem; margin:0 }}
code {{ font-family:var(--mono); font-size:.85rem; background:var(--bg); border:1px solid var(--line); border-radius:4px; padding:1px 6px; overflow-wrap:anywhere }}
.how ul {{ list-style:disc; padding-left:20px; gap:2px; color:var(--mute) }}
</style>
<div class="wrap">
<div><h1>결제 영역 자동 점검</h1><p class="sub">설계 자료·설계 기록·예시 데이터·코드 사전을 서로 맞춰 본 결과. 실행 {_dt.datetime.now().strftime("%Y-%m-%d %H:%M")}</p></div>
<div class="sum">
<div class="stat bad"><b>{cnt["문제"]}</b><span>문제</span></div>
<div class="stat warn"><b>{cnt["확인 필요"]}</b><span>확인 필요</span></div>
<div class="stat ok"><b>{cnt["통과"]}</b><span>통과</span></div>
<div class="stat"><b>{len(M.T)} · {sum(len(t["cols"]) for t in M.T)}</b><span>테이블 · 컬럼</span></div>
<div class="stat"><b>{len(gen)}</b><span>검증 조건</span></div>
<div class="stat"><b>{sum(len(PE.D[t["name"]]) for t in M.T)}</b><span>예시 줄</span></div>
</div>
<div class="filter" role="group" aria-label="보기">
<button id="f-all" aria-pressed="true" data-f="all">모두</button><button id="f-bad" aria-pressed="false" data-f="bad">문제만</button><button id="f-warn" aria-pressed="false" data-f="warn">확인 필요만</button><button id="f-ok" aria-pressed="false" data-f="ok">통과만</button>
</div>
{"".join(cards)}
<div class="how"><h2>이 점검이 보지 못하는 것</h2><ul><li>토스 문서와 맞는지 (사람이 대조함, Q111·Q113)</li><li>실제 DB에 넣어 보는 시험 (D116, 모든 영역을 만든 뒤)</li><li>요구사항이 뜻으로 담겼는지 (번호로 이어졌는지만 봄)</li><li>배송·환불처럼 아직 없는 영역과의 연결</li></ul>
<h2>다시 돌리는 방법</h2><p style="margin:0">터미널에서 <code>python3 docs/generator/payment_audit.py</code> → 결과는 <code>docs/reviews/결제_자동점검.md</code>와 이 페이지</p></div>
</div>
<script>
const bs=[...document.querySelectorAll('.filter button')];
bs.forEach(b=>b.addEventListener('click',()=>{{const f=b.dataset.f;bs.forEach(x=>x.setAttribute('aria-pressed',x===b));
document.querySelectorAll('.row').forEach(r=>r.hidden=!(f==='all'||r.dataset.s===f));
document.querySelectorAll('.grp').forEach(g=>g.hidden=![...g.querySelectorAll('.row')].some(r=>!r.hidden));}}));
</script>
'''
open(os.path.join(DOCS, "reviews", "결제_자동점검.html"), "w", encoding="utf-8").write(page)
