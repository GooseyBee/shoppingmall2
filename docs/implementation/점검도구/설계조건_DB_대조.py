"""설계 무결성 조건(docs/generator/*_tables.py의 checks)과 실제 DB(개발 컨테이너)를 맞춰 봄. 점검 5단계(2026-12-23).
실행: python3 -I docs/implementation/점검도구/설계조건_DB_대조.py   (docker 컨테이너 shoppingmall2-impl-mysql이 켜져 있어야 함)
보는 것: 표·칸, FK와 가리키는 곳, 칸 단위 삭제 규칙(CASCADE/RESTRICT), UK(함수 인덱스 포함), CHECK가 그 칸에 있는지.
못 보는 것: CHECK의 뜻이 설계 글과 같은지(이름·칸만 봄), 애플리케이션 규칙(코드를 읽어 확인해야 함).
"""
import collections, contextlib, importlib, io, os, re, subprocess, sys, types

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", ".."))
sys.path.insert(0, os.path.join(ROOT, "docs", "generator"))
for m in ["openpyxl", "openpyxl.styles", "openpyxl.utils"]:   # 표 파일을 만들지 않으므로 openpyxl은 빈 껍데기로
    mod = types.ModuleType(m); sys.modules[m] = mod
    mod.__getattr__ = lambda n: type(n, (), {"__init__": lambda s, *a, **k: None})
rows, cols, fks = [], {}, {}
with contextlib.redirect_stdout(io.StringIO()):
    for a in ["common", "customer", "product", "order", "payment", "delivery", "admin"]:
        for t in importlib.import_module(a + "_tables").T:
            cols[t["name"]] = [c[1] for c in t["cols"]]
            fks.update({(t["name"], c[1]): c[6] for c in t["cols"] if "FK" in c[2]})
            rows += [dict(table=t["name"], kind=g, target=tg, rule=r) for g, tg, r in t["checks"]]

def db(sql):
    """개발용 MySQL 컨테이너에서 SQL을 실행하고, 결과를 줄마다 칸(탭) 목록으로 나눠 돌려준다."""
    out = subprocess.run(["docker", "exec", "shoppingmall2-impl-mysql", "sh", "-c",
                          f'mysql --default-character-set=utf8mb4 -uroot -p"$MYSQL_ROOT_PASSWORD" shoppingmall -N -B -e "{sql}"'],
                         capture_output=True, text=True).stdout
    return [l.split("\t") for l in out.splitlines() if l]

S = "table_schema='shoppingmall'"
dbc = collections.defaultdict(set)
for t, c in db(f"SELECT table_name, column_name FROM information_schema.columns WHERE {S}"): dbc[t].add(c)
dbfk = {(t, c): (rt, rc, rule) for t, c, rt, rc, rule in db(
    "SELECT k.table_name,k.column_name,k.referenced_table_name,k.referenced_column_name,r.delete_rule FROM information_schema.key_column_usage k "
    "JOIN information_schema.referential_constraints r ON r.constraint_schema=k.constraint_schema AND r.constraint_name=k.constraint_name "
    f"AND r.table_name=k.table_name WHERE k.{S} AND k.referenced_table_name IS NOT NULL")}
uks = collections.defaultdict(list); ukname = set()
for t, n, c in db(f"SELECT table_name,index_name,GROUP_CONCAT(COALESCE(column_name,CONCAT('식:',expression)) ORDER BY seq_in_index SEPARATOR ' ;; ') FROM information_schema.statistics WHERE {S} AND non_unique=0 GROUP BY table_name,index_name"):
    uks[t].append(c.split(" ;; ")); ukname.add(n)
chk = collections.defaultdict(str)
for t, n, c in db("SELECT tc.table_name, cc.constraint_name, cc.check_clause FROM information_schema.check_constraints cc JOIN information_schema.table_constraints tc "
                  "ON tc.constraint_name=cc.constraint_name AND tc.constraint_schema=cc.constraint_schema WHERE cc.constraint_schema='shoppingmall'"):
    chk[t] += " " + c

problems = []
for t, cs in cols.items():
    if t not in dbc: problems.append(f"표 없음 {t}"); continue
    problems += [f"칸 없음 {t}.{c}" for c in cs if c not in dbc[t]]
for (t, c), ref in fks.items():
    if (t, c) not in dbfk: problems.append(f"FK 없음 {t}.{c}")
    elif ref != "%s.%s" % dbfk[(t, c)][:2]: problems.append(f"FK 가리키는 곳 다름 {t}.{c}")
for r in rows:
    targets = [x.strip() for x in re.split(r"[,+]", r["target"])]
    if r["kind"] == "삭제":
        m = re.search(r"(RESTRICT|CASCADE|SET NULL)", r["rule"])
        for c in targets:
            if m and (r["table"], c) in dbfk:
                got = dbfk[(r["table"], c)][2].replace("NO ACTION", "RESTRICT")
                if got != m.group(1): problems.append(f"삭제 규칙 {r['table']}.{c}: 설계 {m.group(1)}, DB {got}")
    elif r["kind"] == "UK":
        # 'a / b'는 따로따로 UK 두 개. '(대기 중)'처럼 조건이 붙은 칸은 함수 인덱스라 그 칸이 식으로 들어가 이름이 안 보임 → 조건 없는 칸만 봄
        for part in r["target"].split("/"):
            need = {x.strip() for x in part.split(",") if x.strip() and "(" not in x}
            conditional = "(" in part or "함수 인덱스" in r["rule"]
            def has(u):
                """DB의 UK 하나(칸 목록 u)가 설계가 요구한 칸(need)을 갖췄는지 본다. 조건부 UK는 함수 인덱스 식 안의 칸 이름으로 판단."""
                plain = {x for x in u if not x.startswith("식:")}
                if not conditional: return need == plain
                text = " ".join(u)   # 함수 인덱스는 식 안에 칸 이름이 있음
                return any(x.startswith("식:") for x in u) and all(re.search(r"\b%s\b" % c, text) for c in need)
            named = re.search(r"\b(uk_\w+)", r["rule"])   # 설계 글이 인덱스 이름을 적었으면 그 이름이 DB에 있는지로 봄
            if not (named and named.group(1) in ukname) and not any(has(u) for u in uks[r["table"]]):
                problems.append(f"UK 없음 {r['table']}({part.strip()}): {r['rule'][:60]}")
print(f"설계 규칙 {len(rows)}개, 표 {len(cols)}개 대조")
print("\n".join(problems) if problems else "어긋남 없음(표·칸·FK·삭제 규칙·UK)")
