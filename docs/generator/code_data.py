"""코드 사전(code_group, code)의 초기 데이터. 설계_기록.md의 '표준코드' 절을 읽어 만든다(Q104).
실행: python3 docs/generator/code_data.py "상품_전시_테이블.numbers"   인자 없으면 점검만.
DB를 처음 만들 때 SQL INSERT로 넣을 값과 같다(SQL은 D116에 따라 모든 영역 뒤)."""
import os, re, sys
HERE = os.path.dirname(os.path.abspath(__file__)); ROOT = os.path.dirname(HERE); sys.path.insert(0, HERE)
s = open(os.path.join(ROOT, "설계_기록.md"), encoding="utf-8").read()
sec = s[s.index("### 표준코드"):s.index("## 대화 기록")]
groups, codes, skipped = [], [], []
for line in sec.splitlines():
    m = re.match(r"^\| ([A-Z0-9_]+) (\S+) \| (.+) \|$", line)
    if not m: continue
    g, gname, body = m[1], m[2], m[3]
    if g in [x[0] for x in groups]: skipped.append(("중복 그룹", g)); continue
    groups.append((g, gname))
    body = re.sub(r"\s*\((?:D\d+|대행사|관리자|정렬|ISO|토스|결제만)[^)]*\)", "", body)
    n = 0
    for tok in body.split(" / "):
        tok = tok.strip().removesuffix(" …").strip()
        if not tok or "…" in tok or tok.startswith("("):
            if tok: skipped.append((g, tok))
            continue
        mm = re.match(r"^([A-Z0-9_]+)(?: (.+))?$", tok)
        if not mm: skipped.append((g, tok)); continue
        n += 1; codes.append((g, mm[1], mm[2] or mm[1], n))
print(len(groups), "그룹", len(codes), "코드")
for x in skipped: print("건너뜀", x)
used = set(re.findall(r"code\(([A-Z0-9_]+)\)", "".join(open(os.path.join(HERE, f"{a}_tables.py")).read() for a in ("common", "product", "customer", "order", "payment"))))
G = {g for g, _ in groups}
print("표에서 쓰는데 사전에 없음:", sorted(used - G)); print("사전에 있는데 표에서 안 씀:", sorted(G - used))
print("코드 없는 그룹:", [g for g in G if g not in {c[0] for c in codes}])
assert not sorted(used - G), "표에서 쓰는 코드 그룹이 표준코드 절에 없음"
AT = "2026-11-26 00:00"
ROWS = {"code_group": [[g, n, "true", AT, None, AT, None] for g, n in groups],
        "code": [[g, c, n, k, "true", AT, None, AT, None] for g, c, n, k in codes]}

if __name__ == "__main__" and len(sys.argv) > 1:
    import example_data as X
    doc = sys.argv[1]
    for t in ("code_group", "code"):
        X.DATA[t] = ROWS[t]
        print(t, X.add(doc, t), flush=True)
        old, new = f"예시 데이터 {t} {X.TABLES[t]['kor']}", f"초기 데이터 {t} {X.TABLES[t]['kor']} (DB를 만들 때 넣는 값, 설계_기록 표준코드)"
        print(X.osa(f'tell application "Numbers"\nset s to first sheet of document "{doc}" whose name starts with "{t} "\nset name of (first table of s whose name is "{old}") to "{new}"\nset value of cell 1 of row 1 of (first table of s whose name is "{new}") to "{new}"\nsave document "{doc}"\nreturn name of every table of s\nend tell'))
