# backend/db — 구현용 DB 스키마

- `schema.sql`: **자동 생성 파일**(손으로 고치지 않음). 원본은 설계 생성기 `docs/generator/*_tables.py`.
- 다시 만들기: `python3 backend/db/generate_schema.py` (설계가 바뀌면 다시 실행)
- 만드는 방식
  - 테이블을 모두 만든 뒤 FK를 `ALTER TABLE`로 붙임(순환 참조 대비)
  - 설계의 부분 고유 인덱스(`WHERE …`)는 MySQL에 없어서 `CASE WHEN 조건 THEN 칸 END` 함수 인덱스로 바꿈
  - 같은 테이블의 복합 PK를 가리키는 FK 칸들은 복합 FK 하나로 묶음
  - CHECK는 설계에 SQL 식이 있는 주문 영역만(`order_sql.CHECKS`). 나머지 규칙은 앱에서 검사
  - **2026-12-14 V5**: 설계 창이 모든 영역의 CHECK를 SQL로 옮김(D268). 나머지 111개를 `V5__design_checks.sql`로 더함(원본 `sql/테이블/*/*.sql`, 지금 CHECK 147개). 약관동의 동의변경일시 DATETIME(6)(D270), 고유 인덱스 이름 3개를 설계 이름으로. D267·D269는 V1에 이미 같은 모양. 이 생성기는 V1을 다시 쓰므로 실행하지 말고, 설계 변경은 새 V 파일로 더함

## 시험 결과 (2026-12-13, MySQL 8.4 Docker, 빈 DB)
- 테이블 70개, FK 87개, CHECK 36개 모두 오류 없이 생성

## 예시 데이터 (2026-12-13)
- `python3 db/generate_seed.py` → `seed.sql` + `src/main/resources/db/seed/V2__seed.sql`(개발 DB에 Flyway가 자동으로 넣음)
- 70개 테이블, 1,508줄. FK 검사를 켠 채로 모두 들어감
- 출처: 코드 사전·휴일·주문·결제·배송 = 설계 예시 그대로 / 고객·상품 = `seed_customer_product.py`(구현 쪽에서 만듦)
- 시험 계정: 아이디 `user01`~`user16`(아이디 가입 회원만), 비밀번호 모두 `Test12345!`(설계 비밀번호 규칙 10~16자)
- 줄 수 규칙(10~15줄)과 다른 표: common_notice 1줄(설계상 한 행만), 코드 사전·회원 이력·설계 예시의 주문·결제·배송 일부는 15줄 초과(설계 예시를 그대로 쓰거나, 회원 16명에 맞춘 이력이라 줄이면 앞뒤가 안 맞음)

## 제약 시험
- `python3 db/test_constraints.py` → 18/18 통과(FK·복합 FK·CASCADE·고유·부분 고유·CHECK). 시험마다 되돌려서 데이터는 그대로

## Workbench로 보기
- 새 연결: Hostname `127.0.0.1`, Port `3307`, Username `shop`, 비밀번호는 `backend/.env`의 `DB_PASSWORD`, 기본 스키마 `shoppingmall`
- 관계도: Database → Reverse Engineer… → 위 연결 → `shoppingmall` 선택

## 동시 시험 전용 DB (2026-12-23)
`ConcurrencyTest`는 실제로 커밋하므로 개발 DB가 아닌 `shoppingmall_concurrency`를 씁니다. 처음 한 번:

```bash
docker exec shoppingmall2-impl-mysql sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" -e "CREATE DATABASE IF NOT EXISTS shoppingmall_concurrency CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_as_cs"'
bash db/setup_users.sh shoppingmall_concurrency
```
표와 예시 데이터는 시험이 켜질 때 Flyway가 만듭니다.
