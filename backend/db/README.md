# backend/db — 구현용 DB 스키마

- `schema.sql`: **자동 생성 파일**(손으로 고치지 않음). 원본은 설계 생성기 `docs/generator/*_tables.py`.
- 다시 만들기: `python3 backend/db/generate_schema.py` (설계가 바뀌면 다시 실행)
- 만드는 방식
  - 테이블을 모두 만든 뒤 FK를 `ALTER TABLE`로 붙임(순환 참조 대비)
  - 설계의 부분 고유 인덱스(`WHERE …`)는 MySQL에 없어서 `CASE WHEN 조건 THEN 칸 END` 함수 인덱스로 바꿈
  - 같은 테이블의 복합 PK를 가리키는 FK 칸들은 복합 FK 하나로 묶음
  - CHECK는 설계에 SQL 식이 있는 주문 영역만(`order_sql.CHECKS`). 나머지 규칙은 앱에서 검사

## 시험 결과 (2026-12-13, MySQL 8.4 Docker, 빈 DB)
- 테이블 70개, FK 87개, CHECK 36개 모두 오류 없이 생성
