"""MySQL 8.4 시험(D116, D269): sql/테이블/*/*.sql 76개로 표를 만들고, 설계 예시 데이터를 한 줄씩 넣어
CHECK·FK·중복 금지에 걸리는 줄을 찾는다.
실행: python3 docs/generator/mysql_test.py
- 시험용 DB는 구현 창 DB와 따로: Docker 컨테이너 sm2-design-test(127.0.0.1:3308, 데이터는 메모리, 끄면 사라짐)
- 표 만들기는 FK 검사를 끄고(파일 순서와 FK 순서가 달라서), 데이터 넣기는 FK 검사를 켠 채 FK 순서대로
- 결과: docs/reviews/MySQL_시험.md"""
import contextlib, glob, io, os, re, subprocess, sys
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
with contextlib.redirect_stdout(io.StringIO()):
    import code_data, example_data, customer_product_example as CP, admin_example as AE
    import common_tables, customer_tables, product_tables, order_tables, payment_tables, delivery_tables, admin_tables
ROOT = os.path.join(HERE, "..", "..")
MODS = [common_tables, customer_tables, product_tables, order_tables, payment_tables, delivery_tables, admin_tables]
SCHEMA = {t["name"]: t for m in MODS for t in m.T}
CONTAINER = "sm2-design-test"
MYSQL = ["docker", "exec", "-i", CONTAINER, "mysql", "-uroot", "-pdesigntest", "--default-character-set=utf8mb4", "design_test"]
BASE = "2020-01-01 00:00"


def data():
    """시험에 넣을 데이터를 모은다: 코드 사전(code_data), 주문·결제·배송 예시, 고객·상품 예시, 관리자 예시. 표 이름 → 줄 목록 사전을 돌려준다."""
    d = {"code_group": [[g, n, True, BASE, None, BASE, None] for g, n in code_data.groups],
         "code": [[g, c, n, s, True, BASE, None, BASE, None] for g, c, n, s in code_data.codes]}
    with contextlib.redirect_stdout(io.StringIO()):
        ex, _ = example_data._all()
    d.update({k: v for k, v in ex.items() if k in SCHEMA})
    d.update(CP.DATA)
    d.update(AE.DATA)
    return d


SYSFK = ("created_by", "updated_by")
def order(names):
    # 등록·수정사용자번호는 모두 admin을 가리킴(D280). admin_role ↔ admin이 서로 가리키므로 이 두 칸은 빼고,
    # admin_role(만든 이 비어 있음)과 admin 뒤에 나머지를 넣는다
    """표 이름들을 FK가 가리키는 표가 먼저 오도록 순서를 정해 돌려준다. 순환 참조가 있으면 멈춘다."""
    deps = {n: ({c[6].split(".")[0] for c in SCHEMA[n]["cols"] if "FK" in c[2] and c[1] not in SYSFK}
                | ({"admin"} if n not in ("admin", "admin_role") else set())) - {n} for n in names}
    out, done = [], set()
    while len(out) < len(names):
        ready = [n for n in names if n not in done and deps[n] & set(names) <= done]
        assert ready, f"순환 참조: {[n for n in names if n not in done]}"
        out += ready; done |= set(ready)
    return out


def lit(v, dom):
    """파이썬 값 v를 SQL 글자(NULL, TRUE/FALSE, 숫자, 따옴표 글)로 바꾼다. dom이 '여부'이면 "true"·"Y" 글자도 참/거짓으로 본다."""
    if dom == "여부" and v in ("true", "false", "Y", "N"): v = v in ("true", "Y")
    if v is None: return "NULL"
    if isinstance(v, bool): return "TRUE" if v else "FALSE"
    if isinstance(v, (int, float)): return repr(v)
    return "'" + str(v).replace("\\", "\\\\").replace("'", "''") + "'"


def run(sql):
    """SQL 글을 시험용 MySQL에 넣어 실행하고(--force: 오류가 나도 계속), 오류 줄 목록을 돌려준다."""
    r = subprocess.run(MYSQL + ["--force"], input=sql.encode(), capture_output=True)
    return [l for l in r.stderr.decode().splitlines() if "Using a password" not in l]


# 틀린 값이 막히는지(빈칸 함정 포함): (설명, 틀린 UPDATE, 걸려야 할 제약)
NEG = [
 ("PRICE 할인인데 할인가 빈칸", "UPDATE product_price_history SET discount_method_code='PRICE', discount_rate=NULL, discount_price=NULL LIMIT 1", "ck_product_price_history_discount"),
 ("검수 합격인데 합격수량 빈칸", "UPDATE return_item SET inspection_result_code='PASS', inspection_pass_quantity=NULL, inspected_at='2026-12-01 10:00', inspection_worker_id=1 LIMIT 1", "ck_return_item_inspection"),
 ("에스크로 상태 없이 확정일시", "UPDATE payment SET escrow_confirmed_at='2026-12-01 10:00', escrow_status_code=NULL, provider_escrow_key=NULL WHERE is_escrow LIMIT 1", "ck_payment_escrow"),
 ("탈퇴 상태인데 탈퇴일시 빈칸", "UPDATE member SET member_status_code='WITHDRAWN' WHERE withdrawn_at IS NULL LIMIT 1", "ck_member_withdrawn"),
 ("입고인데 묶인 개수 바뀜", "UPDATE stock_change_history SET held_change_quantity=5 WHERE stock_change_reason_code='IN' LIMIT 1", "ck_stock_change_history_sign"),
 ("아이디에 대문자", "UPDATE member_login SET login_identifier='ABC' WHERE login_method_code='ID' LIMIT 1", "ck_member_login_identifier"),
 ("환불금액 계산이 안 맞음", "UPDATE refund SET refund_amount=refund_amount+1 LIMIT 1", "ck_refund_amounts"),
 ("배송완료인데 완료일시 빈칸", "UPDATE delivery SET delivery_status_code='DELIVERED', delivery_completed_at=NULL LIMIT 1", "ck_delivery_status_dates"),
 ("자기 자신과 연결", "UPDATE product_link SET linked_product_id=product_id LIMIT 1", "ck_product_link_not_self"),
 ("분리보관을 열었는데 열람사유 없음", "UPDATE admin_access_log SET view_reason=NULL WHERE data_subject_type_code='ARCHIVE' LIMIT 1", "ck_admin_access_log_view_reason"),
 ("관리자 없는 기록인데 로그인 실패가 아님", "UPDATE admin_access_log SET admin_task_code='VIEW' WHERE admin_id IS NULL LIMIT 1", "ck_admin_access_log_fail_only"),
 ("관리자 아이디에 대문자", "UPDATE admin SET admin_login_identifier='Owner' WHERE admin_id=1", "ck_admin_text"),
 ("카드번호를 가리지 않음", "UPDATE payment_card SET masked_card_number='1234567812345678' LIMIT 1", "ck_payment_card_card"),
]


def main():
    """SQL 파일로 표를 모두 만들고, 예시 데이터를 FK 순서대로 한 줄씩 넣어 막힌 줄을 찾은 뒤 결과를 docs/reviews/MySQL_시험.md에 적는다."""
    files = sorted(glob.glob(os.path.join(ROOT, "sql", "테이블", "*", "*.sql")))
    create = ["SET NAMES utf8mb4;", "SET FOREIGN_KEY_CHECKS = 0;"]
    for f in files:
        name = re.search(r"CREATE TABLE (\w+)", open(f, encoding="utf-8").read()).group(1)
        create.append(f"DROP TABLE IF EXISTS {name};")
    create += [open(f, encoding="utf-8").read() for f in files] + ["SET FOREIGN_KEY_CHECKS = 1;"]
    err_create = run("\n".join(create))
    n_tables = subprocess.run(MYSQL + ["-N", "-e", "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='design_test'"], capture_output=True).stdout.decode().strip()

    d = data()
    lines, where = ["SET NAMES utf8mb4;"], {}
    for n in order([n for n in SCHEMA if n in d]):
        cols = [c[1] for c in SCHEMA[n]["cols"]]; doms = [c[4] for c in SCHEMA[n]["cols"]]
        for i, r in enumerate(d[n], 1):
            assert len(r) == len(cols), (n, i, len(r), len(cols))
            lines.append(f"INSERT INTO {n} ({', '.join(cols)}) VALUES (" + ", ".join(lit(v, dm) for v, dm in zip(r, doms)) + ");")
            where[len(lines)] = (n, i, r)
    err_insert = run("\n".join(lines))
    fails = []
    for e in err_insert:
        m = re.search(r"at line (\d+): (.*)", e)
        if m:
            n, i, r = where[int(m.group(1))]
            fails.append((n, i, m.group(2), r))
        else:
            fails.append(("?", 0, e, None))
    neg_err = run("\n".join(x[1] + ";" for x in NEG))
    neg_ok = [(desc, ck, any(f"at line {i}:" in e and ck in e for e in neg_err)) for i, (desc, _, ck) in enumerate(NEG, 1)]
    total = sum(len(v) for v in d.values())
    missing = [n for n in SCHEMA if n not in d]

    out = ["# MySQL 8.4 시험 결과", "", "자동 생성: docs/generator/mysql_test.py (D116, D269). 시험용 DB는 Docker sm2-design-test(구현 DB와 따로).", "",
           f"- 표 만들기: SQL 파일 {len(files)}개 → MySQL에 생긴 표 {n_tables}개, 오류 {len(err_create)}개",
           f"- 예시 데이터: {len(d)}개 표 {total}줄을 한 줄씩 넣음 → 거부 {len(fails)}줄",
           f"- 예시가 없는 표: {', '.join(missing) or '없음'}",
           f"- 틀린 값 막기: {len(NEG)}개 중 {sum(ok for *_, ok in neg_ok)}개 막힘", ""]
    out += ["## 틀린 값 막기", "", "| 틀린 값 | 걸려야 할 제약 | 결과 |", "|---|---|---|"] + [f"| {a} | {b} | {'막힘' if ok else '❌ 통과함'} |" for a, b, ok in neg_ok] + [""]
    if err_create:
        out += ["## 표 만들기 오류", "", *("- " + e for e in err_create), ""]
    if fails:
        out += ["## 거부된 줄", "", "| 표 | 몇 번째 줄 | MySQL 오류 |", "|---|---|---|"]
        out += [f"| {n} | {i} | {msg.replace('|', '/')} |" for n, i, msg, _ in fails]
    open(os.path.join(ROOT, "docs", "reviews", "MySQL_시험.md"), "w", encoding="utf-8").write("\n".join(out) + "\n")
    print("\n".join(out[4:9]))
    for e in err_create[:20]: print("CREATE:", e)
    for n, i, msg, r in fails[:60]: print(f"{n} #{i}: {msg}")


if __name__ == "__main__":
    main()
