"""결제 시험판: 브라우저 안에서 돌아가는 작은 결제 시스템(사용자 요청 2026-11-26 "실제로 작동하는 시스템을 직접 보고싶다", ①).
테이블·컬럼·코드·검증 조건 글은 설계 자료(payment_tables.py, code_data.py)에서 그대로 가져와 페이지에 넣는다.
조건 검사는 페이지의 자바스크립트가 한다(MySQL이 아님, D116). 토스는 가짜 버튼으로 흉내 낸다.
실행: python3 docs/generator/payment_sim.py   결과: docs/prototypes/결제_시험판.html
"""
import contextlib, io, json, os, re, sys
sys.dont_write_bytecode = True
HERE = os.path.dirname(os.path.abspath(__file__)); DOCS = os.path.dirname(HERE)
with contextlib.redirect_stdout(io.StringIO()):
    import payment_tables as M, code_data as CD
groups = sorted({c[6][5:-1] for t in M.T for c in t["cols"] if c[6].startswith("code(")})
schema = {"tables": [{"name": t["name"], "kor": t["kor"], "cols": [{"k": c[0], "e": c[1], "key": c[2], "req": bool(c[3]), "dom": c[4], "ref": c[6], "desc": c[7]} for c in t["cols"]]} for t in M.T],
          "codes": {g: [[c, n] for gg, c, n, *_ in CD.codes if gg == g] for g in groups},
          "rules": {}}
for tn, cs in M.CHECKS.items():
    for kind, col, txt in cs:
        m = re.match(r"(\d+)\. (.*)", txt)
        if m: schema["rules"][m.group(1)] = m.group(2)
for n in ("87", "95"):   # 주문 결제 조건(설계 기록 Q73)
    assert n in schema["rules"], n
tpl = open(os.path.join(HERE, "payment_sim_template.html"), encoding="utf-8").read()
out = tpl.replace("/*SCHEMA*/null", json.dumps(schema, ensure_ascii=False))
os.makedirs(os.path.join(DOCS, "prototypes"), exist_ok=True)
p = os.path.join(DOCS, "prototypes", "결제_시험판.html"); open(p, "w", encoding="utf-8").write(out)
print(p, len(out), "bytes,", len(schema["tables"]), "tables,", sum(len(t["cols"]) for t in schema["tables"]), "cols,", len(schema["rules"]), "rules")
