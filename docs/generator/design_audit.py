"""설계 전체 점검(프로그램). 설계를 바꿀 때마다 다시 돌린다(D233).
읽는 것: *_tables.py(6개 영역), code_data.py(설계_기록.md의 표준코드), 설계_기록.md의 D행, 예시 데이터.
실행: python3 docs/generator/design_audit.py
결과: 점검마다 '문제'와 '확인 필요'를 줄로 보여 주고 끝에 합계. 글로 쓴 규칙의 뜻이 맞는지는 보지 못한다.
"""
import contextlib, importlib, io, os, re, sys
from collections import defaultdict

HERE = os.path.dirname(os.path.abspath(__file__)); sys.path.insert(0, HERE)
from table_builder import DOM

AREAS = ["common", "customer", "product", "order", "payment", "delivery", "admin"]
SYSC = ["created_at", "created_by", "updated_at", "updated_by"]
TB, AREA = {}, {}
for a in AREAS:
    for t in importlib.import_module(a + "_tables").T:
        if t["name"] in TB: print("문제 | 테이블 이름 중복 |", t["name"])
        TB[t["name"]], AREA[t["name"]] = t, a
COLS = {n: [c[1] for c in t["cols"]] for n, t in TB.items()}
ALLC = {c for cs in COLS.values() for c in cs}
with contextlib.redirect_stdout(io.StringIO()):
    import code_data
CODES = defaultdict(set)
for g, c, *_ in code_data.codes: CODES[g].add(c)
REC = open(os.path.join(os.path.dirname(HERE), "design", "설계_기록.md"), encoding="utf-8").read()
DROWS = set(int(x) for x in re.findall(r"^\| D(\d+) \|", REC, re.M))

out = defaultdict(list)
L, R = r"(?<![A-Za-z0-9_])", r"(?![A-Za-z0-9_])"  # 한글 조사가 붙어도 이름을 잡음(\b는 한글을 글자로 봄)
# 점검 종류(kind)에 '문제' 한 줄을 더한다.
def bad(kind, *msg): out[kind].append(("문제", " | ".join(map(str, msg))))
# 점검 종류(kind)에 '확인 필요' 한 줄을 더한다.
def check(kind, *msg): out[kind].append(("확인 필요", " | ".join(map(str, msg))))

def texts(t):
    """테이블의 모든 글: (어디, 글)"""
    yield "설명", t["desc"]
    for c in t["cols"]: yield c[1], c[7]
    for gb, tg, rule in t["checks"]: yield f"{gb} {tg}", rule
    for nm, cl, why in t["idx"]: yield nm, why

# 1. 구조: PK, 컬럼 중복, 도메인, 시스템 컬럼, 이름 규칙
for n, t in TB.items():
    cs = COLS[n]
    if not any("PK" in c[2] for c in t["cols"]): bad("1 구조", n, "PK 없음")
    for c in {x for x in cs if cs.count(x) > 1}: bad("1 구조", n, "컬럼 중복", c)
    for c in t["cols"]:
        if c[4] not in DOM: bad("1 구조", n, c[1], "표준도메인에 없음", c[4])
        if c[1] in ("id", "name", "status", "code", "type", "amount"):
            (check if c[1] == n else bad)("1 구조", n, c[1], "테이블 단어 없는 이름" + (" (테이블 이름과 같음)" if c[1] == n else ""))
    if cs[-4:] != SYSC: bad("1 구조", n, "끝 4칸이 시스템 컬럼 순서가 아님", cs[-4:])
    if any(c in SYSC for c in cs[:-4]): bad("1 구조", n, "시스템 컬럼이 중간에 있음")

# 2. FK: 가리키는 표·칸이 있고 도메인이 같음
for n, t in TB.items():
    for c in t["cols"]:
        if "FK" in c[2]:
            ref = c[6]
            if "." not in ref: bad("2 FK", n, c[1], "참조 칸 형식", ref); continue
            p, pc = ref.split(".")
            if p not in TB or pc not in COLS[p]: bad("2 FK", n, c[1], "없는 곳을 가리킴", ref); continue
            pcol = next(x for x in TB[p]["cols"] if x[1] == pc)
            if pcol[4] != c[4]: bad("2 FK", n, c[1], f"도메인 다름 {c[4]} ≠ {ref} {pcol[4]}")
            if "PK" not in pcol[2] and "UK" not in pcol[2]: check("2 FK", n, c[1], "PK·UK가 아닌 칸을 가리킴", ref)
        elif re.match(r"^[a-z_]+\.[a-z_]+$", c[6] or ""): check("2 FK", n, c[1], "참조가 있는데 FK 표시 없음", c[6])

# 3. 인덱스·무결성 대상 칸이 실제로 있음
for n, t in TB.items():
    for nm, cl, _ in t["idx"]:
        for x in re.findall(r"(?<![A-Za-z0-9_])[a-z][a-z0-9]*(?:_[a-z0-9]+)*(?![A-Za-z0-9_])", cl):  # 함수 인덱스는 글 속 칸 이름만
            if x and x not in COLS[n]: bad("3 인덱스·대상", n, nm, "없는 칸", x)
    for gb, tg, _ in t["checks"]:
        for x in re.findall(L + r"[a-z][a-z0-9]*(?:_[a-z0-9]+)+" + R, tg):
            if x not in COLS[n] and x not in TB: bad("3 인덱스·대상", n, f"{gb} {tg}", "없는 칸", x)

# 4. 글에 적힌 이름(표.칸, snake_case)이 실제로 있음 → 바꾼 뒤 남은 낡은 이름
for n, t in TB.items():
    for where, s in texts(t):
        for p, pc in re.findall(L + r"([a-z][a-z0-9_]*)\.([a-z][a-z0-9_]*)" + R, s):
            if p in TB and pc not in COLS[p]:
                (bad if "_" in pc else check)("4 글 속 이름", n, where, f"{p}.{pc} 없음" + ("" if "_" in pc else " (바깥 이름이면 괜찮음)"))
        for x in re.findall(L + r"[a-z][a-z0-9]*(?:_[a-z0-9]+)+" + R, s):
            if x not in ALLC and x not in TB and not x.startswith(("idx_", "uk_", "pk_", "fk_")):
                check("4 글 속 이름", n, where, x)

# 5. 조건 번호: 정의(“N. …”로 시작)가 한 곳뿐이고, “조건 N” 참조가 정의를 가리킴
DEF = defaultdict(list); REF = []
for n, t in TB.items():
    for gb, tg, rule in t["checks"]:
        m = re.match(r"^(\d+)\. ", rule) or re.search(r"조건 (\d+)\)$", rule)
        if m: DEF[int(m[1])].append(f"{n} {gb} {tg}")
    for where, s in texts(t):
        for grp in re.findall(r"조건 ((?:\d+[·,\s]*)+)", s):
            for x in re.findall(r"\d+", grp): REF.append((int(x), n, where))
# 한 번호를 여러 표에 같은 규칙으로 쓰는 것은 설계대로라 보지 않음
for k, n, where in REF:
    if k not in DEF: bad("5 조건 번호", n, where, f"조건 {k} 정의 없음")

# 6. 코드: 그룹이 사전에 있고, 설명에 적은 코드 값이 사전에 있음
for n, t in TB.items():
    for c in t["cols"]:
        m = re.match(r"^code\(([A-Z0-9_]+)\)$", c[6] or "")
        if not m: continue
        g = m[1]
        if g not in CODES: bad("6 코드", n, c[1], "사전에 없는 그룹", g); continue
        desc = re.sub(r"\([^)]*\)", "", c[7])  # 괄호 안은 바깥 이름·출처
        said = set(re.findall(r"(?<![-\w])[A-Z][A-Z0-9]*(?:_[A-Z0-9]+)*(?![-\w])", desc)) - {g, "ISO", "KC", "D"}
        for x in sorted(said - CODES[g]): bad("6 코드", n, c[1], f"설명의 {x}가 {g} 사전에 없음")
        # 사전 값 중 일부만 쓰는 칸(예: 반품요청은 PROVIDER 없음)은 설계대로라 보지 않음

# 7. 결정 번호: 글에 적은 D번호가 설계_기록.md에 있음
for n, t in TB.items():
    for where, s in texts(t):
        for x in re.findall(r"(?<![A-Za-z0-9_])D(\d+)(?![0-9])", s):
            if int(x) not in DROWS: bad("7 결정 번호", n, where, f"D{x} 기록에 없음")

# 8. 예시 데이터 줄 수(D216: 10줄 이상, 너무 많지 않게)
EX, NOEX = {}, []
with contextlib.redirect_stdout(io.StringIO()):
    for mod, attr in (("example_data", "DATA"), ("payment_example", "D"), ("delivery_example", "D"), ("customer_product_example", "DATA"), ("admin_example", "DATA")):
        try:
            import example_data as XV
            EX.update({k: len(XV.view(k, v, TB[k]["cols"])) for k, v in getattr(importlib.import_module(mod), attr).items() if v and k in TB})  # Numbers에 보이는 줄(D237)
        except Exception as e: check("8 예시 줄 수", mod, "읽지 못함", e)
# 줄 수 규칙 밖(D261): 코드 사전은 DB를 만들 때 넣는 값 전부(code_data.ROWS), 공통고시는 설계상 1줄
OUTSIDE = {"code_group": "코드 사전 전부(초기 데이터)", "code": "코드 사전 전부(초기 데이터)", "common_notice": "설계상 1줄(D38)", "admin_role": "설계상 역할 4개(D272)"}
with contextlib.redirect_stdout(io.StringIO()):
    import code_data as CDX
for n, why in OUTSIDE.items():
    k = len(CDX.ROWS[n]) if n in CDX.ROWS else EX.get(n)
    if k: check("8 예시 줄 수", n, f"{k}줄, 규칙 밖: {why}")
    EX.pop(n, None)
for n in TB:
    if n in OUTSIDE: continue
    k = EX.get(n)
    if k is None: NOEX.append(n)
    elif k < 10: bad("8 예시 줄 수", n, f"{k}줄 < 10")
    elif k > 15: bad("8 예시 줄 수", n, f"{k}줄 > 15 (D237)")

if NOEX: check("8 예시 줄 수", f"생성기에 예시가 없어 못 셈 {len(NOEX)}개", ", ".join(sorted({AREA[x] for x in NOEX})) + " 영역")

# 결과
tot = defaultdict(int)
for kind in sorted(out):
    print(f"\n## {kind}")
    for lv, msg in out[kind]: print(f"{lv} | {msg}"); tot[lv] += 1
print(f"\n테이블 {len(TB)}개, 컬럼 {sum(map(len, COLS.values()))}개 점검. 문제 {tot['문제']} · 확인 필요 {tot['확인 필요']}")
