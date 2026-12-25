"""구현 3단계 보강: 제약 시험. 잘못된 값은 막히고(오류), 맞는 값은 들어가는지(성공) 확인한다.

실행: python3 backend/db/test_constraints.py [DB이름, 기본 shoppingmall(개발 DB)]
먼저 schema.sql + seed.sql을 넣은 DB가 있어야 한다. 시험마다 트랜잭션을 되돌려서 데이터는 바뀌지 않는다.
"""
import subprocess, sys

DB = sys.argv[1] if len(sys.argv) > 1 else "shoppingmall"
OK = None  # 성공해야 함

# (이름, 기대: 오류 코드 또는 OK, SQL)
TESTS = [
    # FK
    ("FK: 없는 회원의 배송지", 1452, "INSERT INTO member_address (member_id,address_name,recipient_name,recipient_mobile_phone_number,postal_code,base_address) VALUES (999,'집','가','010','12345','주소')"),
    ("FK: 주문상품이 있는 단품 삭제", 1451, "DELETE FROM product_variant WHERE product_variant_id=1"),
    ("FK 복합: 없는 배송상품으로 에스크로 등록", 1452, "INSERT INTO escrow_delivery (delivery_id,order_item_id,provider_escrow_product_key) VALUES (1,999,'k')"),
    ("FK CASCADE: 장바구니 삭제 시 담긴 상품도 삭제", OK, "DELETE FROM cart WHERE cart_id=1"),
    # 고유
    ("UK: 같은 품번 상품", 1062, "INSERT INTO product (product_code,product_name) VALUES ('T1','중복')"),
    ("UK: 같은 단품 품번", 1062, "UPDATE product_variant SET product_variant_code='T1NVS' WHERE product_variant_id=2"),
    ("UK: 같은 등급 이름", 1062, "INSERT INTO member_grade (member_grade_name) VALUES ('VIP')"),
    ("UK: 같은 아이디 두 번", 1062, "INSERT INTO member_login (member_id,login_method_code,login_identifier) VALUES (3,'NAVER','nv_9a8b7c6d')"),
    ("UK: 장바구니에 같은 단품 두 줄", 1062, "INSERT INTO cart_item (cart_id,product_variant_id,cart_quantity) SELECT cart_id,product_variant_id,1 FROM cart_item WHERE cart_item_id=1"),
    # 부분 고유(함수 인덱스)
    ("부분UK: 기본 배송지 두 개", 1062, "UPDATE member_address SET is_default=TRUE WHERE member_address_id=2"),
    ("부분UK: 기본 아닌 배송지는 여러 개 가능", OK, "INSERT INTO member_address (member_id,address_name,recipient_name,recipient_mobile_phone_number,postal_code,base_address,is_default) VALUES (1,'친구집','가','010','12345','주소',FALSE)"),
    ("부분UK: 현재 등급 두 줄", 1062, "INSERT INTO member_grade_history (member_id,grade_start_at,member_grade_id,grade_change_reason_code) VALUES (1,'2026-12-12 00:00:00',3,'MANUAL')"),
    ("부분UK: 주문 결제수납(ORDER) 두 번", 1062, "INSERT INTO payment_collection (order_id,collection_reason_code,collection_amount,collection_status_code) SELECT order_id,'ORDER',1000,'PENDING' FROM payment_collection WHERE payment_collection_id=1"),
    ("부분UK: 진행·성공 결제 두 건", 1062, "UPDATE payment SET payment_status_code='PAID' WHERE payment_id=(SELECT id FROM (SELECT p2.payment_id id FROM payment p1 JOIN payment p2 ON p1.payment_collection_id=p2.payment_collection_id AND p1.payment_id<>p2.payment_id WHERE p1.payment_status_code='PAID' AND p2.payment_status_code IN ('FAILED','CANCELED','EXPIRED') LIMIT 1) x)"),
    # CHECK
    ("CHECK: 장바구니 수량 0", 3819, "UPDATE cart_item SET cart_quantity=0 WHERE cart_item_id=1"),
    ("CHECK: 우편번호 4자리", 3819, "UPDATE order_address SET postal_code='1234' LIMIT 1"),
    ("CHECK: 결제예정금액 계산이 안 맞음", 3819, "UPDATE orders SET expected_payment_amount=expected_payment_amount+1 WHERE order_id=1"),
    ("CHECK: 장바구니 주인 둘 다 없음", 3819, "UPDATE cart SET member_id=NULL WHERE cart_id=1"),
]


def run(sql):
    """SQL 하나를 트랜잭션 안에서 실행하고 되돌린다. 오류가 나면 (오류 번호, 오류 글), 아니면 (OK, 바뀐 줄 수)를 돌려준다."""
    script = f"SET NAMES utf8mb4; START TRANSACTION; {sql}; SELECT ROW_COUNT(); ROLLBACK;"
    p = subprocess.run(["docker", "exec", "-i", "shoppingmall2-impl-mysql", "sh", "-c",
                        'mysql --default-character-set=utf8mb4 -uroot -p"$MYSQL_ROOT_PASSWORD" -N ' + DB],
                       input=script, capture_output=True, text=True)
    err = [l for l in p.stderr.splitlines() if l.startswith("ERROR")]
    if err:
        return int(err[0].split()[1]), err[0]
    return OK, p.stdout.strip()


def main():
    """시험(TESTS)을 모두 돌려 기대한 결과(오류 번호 또는 성공)와 같은지 출력하고, 실패가 있으면 종료 코드 1로 끝낸다."""
    fails = 0
    for name, want, sql in TESTS:
        got, msg = run(sql)
        good = got == want and not (want is OK and msg.strip() in ("0", "-1"))
        fails += not good
        print(f"{'통과' if good else '실패'} | {name} | 기대 {want or '성공'} / 결과 {got or '성공'} {'' if good else msg}")
    print(f"\n{len(TESTS) - fails}/{len(TESTS)} 통과")
    sys.exit(1 if fails else 0)


if __name__ == "__main__":
    main()
