"""구현 3단계: 설계 생성기(docs/generator/*_tables.py)의 테이블 정의를 읽어 MySQL 8.4 스키마 한 파일을 만든다.

실행: python3 backend/db/generate_schema.py  → backend/db/schema.sql
- 설계가 바뀌면 다시 실행하면 된다(설계 파일은 읽기만 하고 고치지 않음).
- FK는 순환 참조를 피하려고 모든 CREATE TABLE 뒤에 ALTER TABLE로 붙인다.
- CHECK 제약은 설계에 SQL 식이 있는 주문 영역(order_sql.CHECKS)만 넣는다. 다른 영역은 앱에서 검사.
"""
import os, sys

HERE = os.path.dirname(os.path.abspath(__file__))
GEN = os.path.join(HERE, "..", "..", "docs", "generator")
sys.path.insert(0, GEN)

import common_tables, customer_tables, product_tables, order_tables, payment_tables, delivery_tables  # noqa: E402
from table_builder import DOM  # noqa: E402
from order_sql import CHECKS, CASCADE  # noqa: E402

AREAS = [("공통", common_tables), ("고객", customer_tables), ("상품", product_tables),
         ("주문", order_tables), ("결제", payment_tables), ("배송", delivery_tables)]
# 칸에 식을 넣어야 하는 인덱스(order_sql.py와 같음)
# MySQL에는 WHERE 붙은 부분 인덱스가 없어서, 조건이 아니면 NULL이 되는 식으로 바꾼다(NULL끼리는 중복으로 보지 않음).
EXPR_IDX = {
    "uk_order_item_variant": "order_id, (CASE WHEN origin_order_item_id IS NULL THEN product_variant_id END)",
    "uk_member_address_default": "(CASE WHEN is_default THEN member_id END)",
    "uk_member_grade_current": "(CASE WHEN grade_end_at IS NULL THEN member_id END)",
    "uk_restock_alert_waiting": "product_variant_id, (CASE WHEN notified_at IS NULL AND canceled_at IS NULL THEN member_id END)",
    "uk_payment_collection_order": "(CASE WHEN collection_reason_code = 'ORDER' THEN order_id END)",
    "uk_payment_active": "(CASE WHEN payment_status_code IN ('IN_PROGRESS','WAITING_DEPOSIT','PAID','PARTIAL_CANCELED') THEN payment_collection_id END)",
    "uk_payment_hold_open": "(CASE WHEN hold_released_at IS NULL THEN payment_id END)",
}

q = lambda x: "'" + x.replace("\\", "\\\\").replace("'", "''").replace("\n", " ") + "'"


def default(df):
    """설계의 기본값 글(now(), now(6))을 MySQL 글(CURRENT_TIMESTAMP)로 바꾼다."""
    return df.replace("now(6)", "CURRENT_TIMESTAMP(6)").replace("now()", "CURRENT_TIMESTAMP")


def create(t):
    """테이블 하나의 설계 자료로 CREATE TABLE 글을 만든다(칸·기본값·주석, PK, 인덱스 등). FK는 따로 붙인다."""
    n, cols = t["name"], t["cols"]
    L = []
    for lg, ph, k, nn, dm, df, ref, ds in cols:
        x = f"  {ph} {DOM[dm].upper()} " + ("NOT NULL" if nn else "NULL")
        if "AUTO" in df:
            x += " AUTO_INCREMENT"
        elif df:
            x += " DEFAULT " + default(df)
        L.append(x + f" COMMENT {q(lg + ': ' + ds)}")
    L.append("  PRIMARY KEY (" + ", ".join(c[1] for c in cols if "PK" in c[2]) + ")")
    for nm, cl, _ in t["idx"]:
        L.append(f"  {'UNIQUE KEY' if nm.startswith('uk') else 'KEY'} {nm} ({EXPR_IDX.get(nm, cl)})")
    # 컬럼에 UK 표시는 있는데 인덱스 목록에 없는 것(product_code 등)도 고유 키로 만든다. 설계 창에 알릴 것
    in_uk = {w.strip() for nm, cl, _ in t["idx"] if nm.startswith("uk") for w in cl.replace("(", ",").replace(")", ",").split(",")}
    for c in cols:
        if "UK" in c[2].split(",") and c[1] not in in_uk:
            L.append(f"  UNIQUE KEY uk_{n}_{c[1]} ({c[1]})")
    for no, nm, ex in CHECKS.get(n, []):
        L.append(f"  CONSTRAINT ck_{n}_{nm} CHECK ({ex}) /* 조건 {no} */")
    return f"CREATE TABLE {n} (\n" + ",\n".join(L) + f"\n) ENGINE=InnoDB COMMENT={q(t['kor'])};\n"


def fks(t, pk):
    """같은 테이블을 가리키는 FK 칸들이 그 테이블의 복합 PK 전체이면 복합 FK 하나로 묶는다."""
    groups = {}
    for c in t["cols"]:
        if "FK" in c[2]:
            a, b = c[6].split(".")
            groups.setdefault(a, []).append((c[1], b))
    out = []
    for a, pairs in groups.items():
        if len(pairs) > 1 and len(pk[a]) > 1 and sorted(b for _, b in pairs) == sorted(pk[a]):
            sets = [pairs]
        else:
            sets = [[p] for p in pairs]
        for s in sets:
            mine, theirs = ", ".join(x for x, _ in s), ", ".join(y for _, y in s)
            name = f"fk_{t['name']}_{s[0][0]}"
            assert len(name) <= 64, name
            rule = "CASCADE" if (t["name"], s[0][0]) in CASCADE else "RESTRICT"
            out.append(f"ALTER TABLE {t['name']} ADD CONSTRAINT {name} FOREIGN KEY ({mine}) "
                       f"REFERENCES {a} ({theirs}) ON DELETE {rule} ON UPDATE RESTRICT;")
    return out


def main():
    """모든 영역의 테이블을 CREATE TABLE로 만들고, FK는 끝에 ALTER TABLE로 붙여 schema.sql 한 파일로 쓴다."""
    parts = ["-- 자동 생성: backend/db/generate_schema.py (손으로 고치지 말 것)",
             "-- 원본: docs/generator/*_tables.py / MySQL 8.4, utf8mb4_0900_as_cs", "",
             "SET NAMES utf8mb4;", "SET FOREIGN_KEY_CHECKS = 0;", ""]
    fk_lines, count = [], 0
    pk = {t["name"]: [c[1] for c in t["cols"] if "PK" in c[2]] for _, m in AREAS for t in m.T}
    for area, mod in AREAS:
        parts.append(f"-- ===== {area} ({len(mod.T)}개) =====")
        for t in mod.T:
            parts += [create(t)]
            fk_lines += fks(t, pk)
            count += 1
    parts += ["-- ===== 외래키 =====", *fk_lines, "", "SET FOREIGN_KEY_CHECKS = 1;", ""]
    out = os.path.join(HERE, "schema.sql")
    open(out, "w").write("\n".join(parts))
    # Spring Boot가 시작할 때 Flyway가 실행하는 파일. 개발 중에는 설계가 바뀌면 DB를 지우고 다시 만든다(README 참고)
    mig = os.path.join(HERE, "..", "src", "main", "resources", "db", "migration", "V1__schema.sql")
    os.makedirs(os.path.dirname(mig), exist_ok=True)
    open(mig, "w").write("\n".join(parts))
    # 암호화할 칸 목록(도메인이 암호문·긴암호문). 서버의 V3 마이그레이션이 예시 데이터를 이 목록대로 암호화한다
    enc = [f"{t['name']}.{c[1]}" for _, m in AREAS for t in m.T for c in t["cols"] if c[4] in ("암호문", "긴암호문")]
    lst = os.path.join(HERE, "..", "src", "main", "resources", "db", "encrypted-columns.txt")
    open(lst, "w").write("# 자동 생성: backend/db/generate_schema.py (도메인이 암호문·긴암호문인 칸)\n" + "\n".join(enc) + "\n")
    print(f"{count} tables, {len(fk_lines)} FKs -> {out}, V1__schema.sql, 암호화 칸 {len(enc)}개")


if __name__ == "__main__":
    main()
