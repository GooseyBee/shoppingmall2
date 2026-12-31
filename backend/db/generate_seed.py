"""구현 3단계 보강: 예시 데이터를 INSERT SQL로 만든다.

실행: python3 backend/db/generate_seed.py  → backend/db/seed.sql
출처
- 코드 사전: docs/generator/code_data.py (설계_기록.md 표준코드) + seed_customer_product.EXTRA_CODES
- 휴일·주문·결제·배송: docs/generator/example_data._all() (설계 예시 데이터 그대로)
- 고객·상품: backend/db/seed_customer_product.py (설계 예시가 없어 구현 쪽에서 만듦)
FK 검사를 켠 채로 넣으므로, 참조가 틀리면 MySQL이 거부한다(넣는 순서는 FK를 따라 정함).
"""
import contextlib, io, os, sys

HERE = os.path.dirname(os.path.abspath(__file__))
GEN = os.path.join(HERE, "..", "..", "docs", "generator")
sys.path.insert(0, GEN)
sys.path.insert(0, HERE)

with contextlib.redirect_stdout(io.StringIO()):
    import code_data
    import example_data
from generate_schema import AREAS  # noqa: E402
import seed_customer_product as CP  # noqa: E402

SCHEMA = {t["name"]: t for _, m in AREAS for t in m.T}
BASE = "2020-01-01 00:00"


def collect():
    """INSERT로 넣을 예시 데이터를 모은다(코드 사전, 주문·결제·배송 예시, 고객·상품 예시). 설계 CHECK에 걸리는 줄은 보정한다."""
    data = {}
    data["code_group"] = [[g, n, True, BASE, None, BASE, None] for g, n in code_data.groups]
    data["code"] = [[g, c, n, s, True, BASE, None, BASE, None] for g, c, n, s in code_data.codes + CP.EXTRA_CODES]
    d, _ = example_data._all()
    for name, rows in d.items():
        if name in SCHEMA:
            data[name] = rows
    data.update(CP.D)
    # 설계 예시가 설계 CHECK(조건 63: 사유 ETC면 내용 필수)에 걸리는 2줄(이력 34·92번)을 보정. 설계 창에 알릴 것(docs/implementation/설계에_알릴것.md)
    for r in data["order_item_status_history"]:
        if r[7] == "ETC" and r[8] is None:
            r[8] = "기타 사유(구현 예시 보정)"
    return data


def order(names):
    """FK를 따라 부모 테이블이 먼저 오게 정렬(자기 참조는 무시)."""
    deps = {n: {c[6].split(".")[0] for c in SCHEMA[n]["cols"] if "FK" in c[2]} - {n} for n in names}
    out, done = [], set()
    while len(out) < len(names):
        ready = [n for n in names if n not in done and deps[n] & set(names) <= done]
        if not ready:
            raise SystemExit(f"순환 참조: {[n for n in names if n not in done]}")
        for n in ready:
            out.append(n); done.add(n)
    return out


def lit(v, dom=None):
    """파이썬 값 v를 SQL 글자(NULL, TRUE/FALSE, 숫자, 따옴표 글)로 바꾼다. dom이 '여부'이면 "true"·"Y" 글자도 참/거짓으로 본다."""
    if dom == "여부" and v in ("true", "false", "Y", "N"):   # 설계 예시는 참/거짓을 글자로 적음
        v = v in ("true", "Y")
    if v is None:
        return "NULL"
    if isinstance(v, bool):
        return "TRUE" if v else "FALSE"
    if isinstance(v, (int, float)):
        return repr(v)
    return "'" + str(v).replace("\\", "\\\\").replace("'", "''") + "'"


def main():
    """모은 예시 데이터를 FK 순서대로 INSERT 문으로 만들어 seed.sql에 쓴다."""
    data = collect()
    missing = [n for n in SCHEMA if n not in data]
    lines = ["-- 자동 생성: backend/db/generate_seed.py (손으로 고치지 말 것)", "SET NAMES utf8mb4;", ""]
    counts = {}
    for n in order([n for n in SCHEMA if n in data]):
        cols = [c[1] for c in SCHEMA[n]["cols"]]
        doms = [c[4] for c in SCHEMA[n]["cols"]]
        rows = data[n]
        for r in rows:
            assert len(r) == len(cols), (n, len(r), len(cols), r)
        # 자기 참조(원래 줄 → 나눈 줄)가 있으면 PK 순서로 넣는다
        lines.append(f"-- {n} {SCHEMA[n]['kor']} ({len(rows)}줄)")
        lines.append(f"INSERT INTO {n} ({', '.join(cols)}) VALUES")
        lines.append(",\n".join("  (" + ", ".join(lit(v, dm) for v, dm in zip(r, doms)) + ")" for r in rows) + ";")
        lines.append("")
        counts[n] = len(rows)
    open(os.path.join(HERE, "seed.sql"), "w").write("\n".join(lines))
    # 개발용: Flyway가 스키마(V1) 다음에 넣는다. 운영에서는 db/seed 위치를 빼고 실행
    mig = os.path.join(HERE, "..", "src", "main", "resources", "db", "seed", "V2__seed.sql")
    os.makedirs(os.path.dirname(mig), exist_ok=True)
    open(mig, "w").write("\n".join(lines))
    print(f"{len(counts)} tables, {sum(counts.values())} rows -> seed.sql")
    if missing:
        print("데이터 없는 테이블:", missing)
    few = {n: c for n, c in counts.items() if c < 10}
    many = {n: c for n, c in counts.items() if c > 15}
    print("10줄 미만:", few or "없음")
    print("15줄 초과:", many or "없음")


if __name__ == "__main__":
    main()
