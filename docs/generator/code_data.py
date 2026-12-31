"""코드 사전(code_group, code)의 초기 데이터. 설계_기록.md의 '표준코드' 절을 읽어 만든다(Q104).
실행: python3 docs/generator/code_data.py "공통_테이블.numbers" [--sync]   인자 없으면 점검만. --sync는 이미 넣은 표를 맞춤.
DB를 처음 만들 때 SQL INSERT로 넣을 값과 같다(SQL은 D116에 따라 모든 영역 뒤)."""
import os, re, sys
HERE = os.path.dirname(os.path.abspath(__file__)); ROOT = os.path.dirname(HERE); sys.path.insert(0, HERE)
s = open(os.path.join(ROOT, "design", "설계_기록.md"), encoding="utf-8").read()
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
used = set(re.findall(r"code\(([A-Z0-9_]+)\)", "".join(open(os.path.join(HERE, f"{a}_tables.py")).read() for a in ("common", "product", "customer", "order", "payment", "delivery", "admin"))))
G = {g for g, _ in groups}
print("표에서 쓰는데 사전에 없음:", sorted(used - G)); print("사전에 있는데 표에서 안 씀:", sorted(G - used))
print("코드 없는 그룹:", [g for g in G if g not in {c[0] for c in codes}])
assert not sorted(used - G), "표에서 쓰는 코드 그룹이 표준코드 절에 없음"
AT = "2026-11-26 00:00"
ROWS = {"code_group": [[g, n, "true", AT, None, AT, None] for g, n in groups],
        "code": [[g, c, n, k, "true", AT, None, AT, None] for g, c, n, k in codes]}

if __name__ == "__main__" and len(sys.argv) > 1 and "--sync" not in sys.argv:
    import example_data as X
    X.view = lambda name, rows, cols: rows   # 초기 데이터는 전부 보임(15줄 제한 D237 밖, D261)
    doc = sys.argv[1]
    for t in ("code_group", "code"):
        X.DATA[t] = ROWS[t]
        print(t, X.add(doc, t), flush=True)
        old, new = f"예시 데이터 {t} {X.TABLES[t]['kor']}", f"초기 데이터 {t} {X.TABLES[t]['kor']} (DB를 만들 때 넣는 값, 설계_기록 표준코드)"
        print(X.osa(f'tell application "Numbers"\nset s to first sheet of document "{doc}" whose name starts with "{t} "\nset name of (first table of s whose name is "{old}") to "{new}"\nset value of cell 1 of row 1 of (first table of s whose name is "{new}") to "{new}"\nsave document "{doc}"\nreturn name of every table of s\nend tell'))

def sync(doc):
    """열린 문서의 '초기 데이터' 표를 설계 기록과 맞춘다. 줄을 더하거나 지우고, 다른 칸만 고친다. 코드 값은 글자 형식(03 같은 값이 3이 되지 않게)."""
    import difflib, example_data as X
    esc = lambda x: x.replace("\\", "\\\\").replace('"', '\\"')
    for t in ("code_group", "code"):
        ref = f'(first table of (first sheet of document "{esc(doc)}" whose name starts with "{t} ") whose name starts with "초기 데이터")'
        n = len(ROWS[t][0])
        def grid():
            """Numbers 표(ref)의 4번째 줄부터 n칸 값을 AppleScript로 읽어 줄 × 칸 목록으로 돌려준다."""
            out = X.osa(f'tell application "Numbers"\nset t to {ref}\nset o to ""\nrepeat with r from 4 to row count of t\nrepeat with c from 1 to {n}\nset v to value of cell c of row r of t\nif v is missing value then\nset o to o & (character id 31)\nelse\nset o to o & (v as text) & (character id 31)\nend if\nend repeat\nset o to o & (character id 30)\nend repeat\nreturn o & "END"\nend tell')
            return [[c[:-2] if c.endswith(".0") and c[:-2].isdigit() else c for c in r.split("\x1f")[:-1]] for r in out.split("\x1e")[:-1]]
        want = [["NULL" if v is None else str(v) for v in r] for r in ROWS[t]]
        cur = grid(); L = ['tell application "Numbers"', f"set t to {ref}"]; new = [list(r) for r in cur]
        key = lambda g: [tuple(r[:2]) if t == "code" else (r[0],) for r in g]
        e = 0
        for op, a1, a2, b1, b2 in reversed(difflib.SequenceMatcher(None, key(cur), key(want), autojunk=False).get_opcodes()):
            if op == "equal": continue
            for k in reversed(range(a1, a2)) if op in ("delete", "replace") else (): L.append(f"delete row {k + 4} of t"); e += 1
            for _ in range(b2 - b1) if op in ("insert", "replace") else (): L.append(f"add row below row {a1 + 3} of t"); e += 1
            new[a1:a2] = [[""] * n for _ in range(b2 - b1)]
        for r, (x, y) in enumerate(zip(new, want)):
            for c in range(n):
                if x[c] != y[c]:
                    if t == "code" and c == 1: L.append(f"set format of cell {c + 1} of row {r + 4} of t to text")
                    L.append(f'set value of cell {c + 1} of row {r + 4} of t to "{esc(y[c])}"'); e += 1
        L += [f'save document "{esc(doc)}"', "end tell"]
        if e: X.osa("\n".join(L))
        assert grid() == want, t
        print(t, "고친 칸", e, flush=True)

if __name__ == "__main__" and "--sync" in sys.argv: sync(sys.argv[1])
