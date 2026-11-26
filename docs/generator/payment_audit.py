"""결제 영역 자동 점검(사용자 요청 2026-11-26: "이 부분만 시스템 만들어서 돌려봐").
설계 자료(payment_tables.py)·설계 기록(docs/설계_기록.md)·예시 데이터(payment_example.py)·코드 사전(code_data.py)을 서로 맞춰 본다.
MySQL에 넣는 시험이 아님(D116). 글과 표끼리 맞는지만 본다.
실행: python3 docs/generator/payment_audit.py   결과: docs/점검/결제_자동점검.md
"""
import contextlib, io, os, re, subprocess, sys
sys.dont_write_bytecode = True
HERE = os.path.dirname(os.path.abspath(__file__)); DOCS = os.path.dirname(HERE)
with contextlib.redirect_stdout(io.StringIO()):
    import payment_tables as M, example_data as X, code_data as CD, table_builder as TB
LOG = open(os.path.join(DOCS, "설계_기록.md"), encoding="utf-8").read()
ALL = dict(X.TABLES); ALL.update({t["name"]: t for t in M.T})
R = []   # (점검, 결과, 대상, 내용)
def add(chk, ok, where="", what=""): R.append((chk, "통과" if ok is True else ("확인 필요" if ok == "warn" else "문제"), where, what))

def section(title):
    m = re.search(rf"^### {re.escape(title)}\n(.*?)(?=^### )", LOG, re.M | re.S); return m.group(1) if m else ""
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
os.makedirs(os.path.join(DOCS, "점검"), exist_ok=True)
open(os.path.join(DOCS, "점검", "결제_자동점검.md"), "w", encoding="utf-8").write("\n".join(out) + "\n")
for r in sorted(R, key=lambda r: (order[r[1]], r[0])):
    if r[1] != "통과": print(r[1], "|", r[0], "|", r[2], "|", r[3][:300])
print(out[4]); print(out[5])
