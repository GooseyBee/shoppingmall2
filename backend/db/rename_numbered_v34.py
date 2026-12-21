# V34 이름 끝에 번호가 붙은 상품의 이름 다시 짓기(사용자 2026-12-21 "ㅇ"). V32 스크립트가 같은 종류에서 이름이 모자라 번호를 붙였음.
# 앞에 모양 말 하나를 더해 겹치지 않는 이름으로 ◆. 입력: product_id·이름·영문명 TSV(DB에서 뽑음)
import re
import sys

FIT = [('슬림', 'SLIM'), ('루즈핏', 'LOOSE FIT'), ('숏', 'SHORT'), ('롱', 'LONG'), ('라이트', 'LIGHT'), ('헤비', 'HEAVY'), ('소프트', 'SOFT'),
       ('더블', 'DOUBLE'), ('박시', 'BOXY'), ('컴팩트', 'COMPACT'), ('하이넥', 'HIGH NECK'), ('드롭숄더', 'DROP SHOULDER'), ('립', 'RIBBED'),
       ('와플', 'WAFFLE'), ('케이블', 'CABLE'), ('멜란지', 'MELANGE'), ('에센셜', 'ESSENTIAL'), ('데일리', 'DAILY')]
rows = [l.rstrip('\n').split('\t') for l in open(sys.argv[1], encoding='utf-8') if l.strip()]
names = {r[1] for r in rows}
out = ["-- V34 번호가 붙은 상품 이름 다시 짓기(사용자 2026-12-21 \"ㅇ\": 숫자 붙은 상품 이름을 숫자 없는 새 이름으로). 생성: backend/db/rename_numbered_v34.py. 이름은 ◆"]
k = 0
for pid, nm, en in rows:
    m = re.match(r'^(.*) (\d+)$', nm)
    if not m:
        continue
    base, ebase = m.group(1), re.sub(r' \d+$', '', en)
    for _ in range(len(FIT)):
        f = FIT[k % len(FIT)]
        k += 1
        new, enew = f'{f[0]} {base}', f'{f[1]} {ebase}'
        if new not in names:
            break
    else:
        raise SystemExit('이름이 모자람: ' + nm)
    names.add(new)
    q = lambda s: "'" + s.replace("'", "''") + "'"
    out.append(f"UPDATE product SET product_name = {q(new)}, product_english_name = {q(enew)}, updated_at = '2026-12-21 16:40', updated_by = 1 WHERE product_id = {pid};")
open(sys.argv[2], 'w', encoding='utf-8').write('\n'.join(out) + '\n')
print(len(out) - 1, 'renamed')
