# V32 카테고리를 앤더슨벨 구조로 + 상품을 그 수만큼(사용자 2026-12-21:
#   "카테고리를 https://anderssonbell.com/ 여기있는걸로 다 바꾸고 상품도 그만큼 만들고 … 레이아웃만 our legacy랑 동일하게"
#   → 사진은 내려받지 않기로 하고 "일단 그렇게하고 이미지폴더에있는 두 상품사진 먼저 사용")
#
# 입력: 앤더슨벨 목록 화면에서 센 '분류별 상품 번호 목록'(JSON, 2026-12-21 읽음). 번호와 분류 소속만 쓰고
#       상품 이름·설명·사진·값은 가져오지 않음(CLAUDE.md "로고·사진·문구는 베끼지 않습니다"). 이름·값·재고는 이 스크립트가 지음 ◆
# 실행: python3 backend/db/seed_catalog_v32.py <분류 JSON> backend/src/main/resources/db/seed/V32__seed_catalog_andersson.sql
import json
import random
import sys

rnd = random.Random(20261221)
T = '2026-11-20 09:00'
START = '2026-12-01 10:00'
OFF_AT = '2026-12-15 00:00'

# ───────── 진열 묶음(카테고리) ─────────
# 시험이 쓰는 번호 1(최상위)·2(1의 하위)·10(최상위)·13(기획전)은 살림. 나머지 옛 분류 3·5·6·7·8·9·11·12는 지움
GROUPS = [  # id, 이름, 상위, 순서, 앤더슨벨 분류 열쇠
    (1, 'MEN', None, 1, 'M_ALL'),
    (2, 'OUTERWEAR', 1, 1, 'M_OUT'), (15, 'DOWN JACKET', 2, 1, 'M_DOWN'),
    (16, 'TOPS', 1, 2, 'M_TOPS'), (17, 'SHIRTS', 16, 1, 'M_SHIRTS'), (18, 'T-SHIRTS', 16, 2, 'M_TEE'), (19, 'KNITS & SWEATERS', 16, 3, 'M_KNIT'),
    (20, 'BOTTOMS', 1, 3, 'M_BOT'), (21, 'JEANS', 20, 1, 'M_JEANS'), (22, 'TROUSERS', 20, 2, 'M_TROUSERS'),
    (23, 'UNDERWEAR', 1, 4, 'M_UNDER'), (24, 'SHOES', 1, 5, 'M_SHOES'), (25, 'BAGS', 1, 6, 'M_BAGS'), (26, 'ACC', 1, 7, 'M_ACC'),
    (4, 'WOMEN', None, 2, 'W_ALL'),
    (27, 'OUTERWEAR', 4, 1, 'W_OUT'), (28, 'DOWN JACKET', 27, 1, 'W_DOWN'),
    (29, 'TOPS', 4, 2, 'W_TOPS'), (30, 'T-SHIRTS', 29, 1, 'W_TEE'), (31, 'KNITS & SWEATERS', 29, 2, 'W_KNIT'),
    (32, 'SHIRTS & BLOUSES', 29, 3, 'W_SHIRTS'), (33, 'SLEEVELESS', 29, 4, 'W_SLEEVELESS'),
    (34, 'BOTTOMS', 4, 3, 'W_BOT'), (35, 'PANTS', 34, 1, 'W_PANTS'), (36, 'SKIRTS', 34, 2, 'W_SKIRTS'),
    (37, 'DRESS', 4, 4, 'W_DRESS'), (38, 'SHOES', 4, 5, 'W_SHOES'), (39, 'BAGS', 4, 6, 'W_BAGS'), (40, 'ACC', 4, 7, 'W_ACC'),
    (10, 'UNISEX', None, 3, 'U_ALL'),
    (41, 'OUTERWEAR', 10, 1, 'U_OUT'), (42, 'DOWN JACKET', 41, 1, 'U_DOWN'),
    (43, 'TOPS', 10, 2, 'U_TOPS'), (44, 'T-SHIRTS', 43, 1, 'U_TEE'), (45, 'KNITS & SWEATERS', 43, 2, 'U_KNIT'),
    (46, 'BOTTOMS', 10, 3, 'U_BOT'), (47, 'SHOES', 10, 4, 'U_SHOES'), (48, 'ACC', 10, 5, 'U_ACC'),
]
EXH_NEW, EXH_RESTOCK = 49, 50
KEY2G = {k: g for g, _, _, _, k in GROUPS}
PARENT = {g: p for g, _, p, _, _ in GROUPS}

# 상품 종류: 가장 좁은 분류로 정함(앞에 있는 것이 먼저)
TYPE_OF_KEY = [('DOWN', 'DOWN'), ('SHIRTS', 'SHIRT'), ('TEE', 'TEE'), ('KNIT', 'KNIT'), ('SLEEVELESS', 'SLEEVELESS'),
               ('JEANS', 'JEANS'), ('TROUSERS', 'PANTS'), ('PANTS', 'PANTS'), ('SKIRTS', 'SKIRT'), ('DRESS', 'DRESS'),
               ('UNDER', 'UNDER'), ('SHOES', 'SHOES'), ('BAGS', 'BAG'), ('ACC', 'ACC'), ('OUT', 'OUTER'), ('TOPS', 'TOP'), ('BOT', 'PANTS')]

# 종류별: 이름 조각(한글, 영어), 값 범위(천 원), 고시 유형, 소재 후보, 실측 부위
WORDS = {
    'OUTER': (['블루종', '봄버 자켓', '워크 자켓', '트러커 자켓', '블레이저', '트렌치 코트', '발마칸 코트', '필드 자켓', '아노락', '바시티 자켓', '카 코트', '레이어드 자켓', '쇼트 코트', '라이더 자켓', '후드 자켓'],
              ['BLOUSON', 'BOMBER JACKET', 'WORK JACKET', 'TRUCKER JACKET', 'BLAZER', 'TRENCH COAT', 'BALMACAAN COAT', 'FIELD JACKET', 'ANORAK', 'VARSITY JACKET', 'CAR COAT', 'LAYERED JACKET', 'SHORT COAT', 'RIDER JACKET', 'HOODED JACKET'], (290, 690)),
    'DOWN': (['다운 자켓', '다운 파카', '다운 베스트', '쇼트 다운', '롱 다운 코트'], ['DOWN JACKET', 'DOWN PARKA', 'DOWN VEST', 'SHORT DOWN', 'LONG DOWN COAT'], (590, 890)),
    'SHIRT': (['셔츠', '오버셔츠', '블라우스', '밴드 칼라 셔츠', '포켓 셔츠', '셔츠 재킷'], ['SHIRT', 'OVERSHIRT', 'BLOUSE', 'BAND COLLAR SHIRT', 'POCKET SHIRT', 'SHIRT JACKET'], (129, 229)),
    'TEE': (['티셔츠', '롱슬리브 티셔츠', '크롭 티셔츠', '헨리넥 티셔츠', '레이어드 티셔츠', '그래픽 티셔츠'], ['T-SHIRT', 'LONG SLEEVE T-SHIRT', 'CROPPED T-SHIRT', 'HENLEY T-SHIRT', 'LAYERED T-SHIRT', 'GRAPHIC T-SHIRT'], (59, 99)),
    'KNIT': (['니트', '카디건', '터틀넥 니트', '집업 카디건', '니트 베스트', '모헤어 니트', '폴로 니트'], ['KNIT', 'CARDIGAN', 'TURTLENECK KNIT', 'ZIP CARDIGAN', 'KNIT VEST', 'MOHAIR KNIT', 'POLO KNIT'], (159, 329)),
    'SLEEVELESS': (['탱크 톱', '슬리브리스 톱', '캐미솔', '홀터 톱'], ['TANK TOP', 'SLEEVELESS TOP', 'CAMISOLE', 'HALTER TOP'], (59, 129)),
    'TOP': (['스웨트셔츠', '후드', '집업 후드', '하프집업', '럭비 셔츠', '트랙 톱'], ['SWEATSHIRT', 'HOODIE', 'ZIP-UP HOODIE', 'HALF-ZIP', 'RUGBY SHIRT', 'TRACK TOP'], (99, 199)),
    'JEANS': (['스트레이트 진', '와이드 진', '부츠컷 진', '배럴 진', '카펜터 진', '루즈 진'], ['STRAIGHT JEANS', 'WIDE JEANS', 'BOOTCUT JEANS', 'BARREL JEANS', 'CARPENTER JEANS', 'LOOSE JEANS'], (189, 289)),
    'PANTS': (['슬랙스', '카고 팬츠', '와이드 팬츠', '트랙 팬츠', '파라슈트 팬츠', '플리츠 팬츠', '조거 팬츠'], ['SLACKS', 'CARGO PANTS', 'WIDE PANTS', 'TRACK PANTS', 'PARACHUTE PANTS', 'PLEATED PANTS', 'JOGGER PANTS'], (169, 259)),
    'SKIRT': (['미니 스커트', '미디 스커트', '롱 스커트', '벌룬 스커트', '랩 스커트', '플리츠 스커트'], ['MINI SKIRT', 'MIDI SKIRT', 'LONG SKIRT', 'BALLOON SKIRT', 'WRAP SKIRT', 'PLEATED SKIRT'], (149, 259)),
    'DRESS': (['원피스', '셔츠 원피스', '니트 원피스', '슬립 원피스', '맥시 원피스'], ['DRESS', 'SHIRT DRESS', 'KNIT DRESS', 'SLIP DRESS', 'MAXI DRESS'], (229, 389)),
    'UNDER': (['트렁크', '브리프', '언더 셔츠'], ['TRUNKS', 'BRIEFS', 'UNDERSHIRT'], (39, 59)),
    'SHOES': (['더비 슈즈', '로퍼', '첼시 부츠', '스니커즈', '뮬', '웨스턴 부츠', '샌들'], ['DERBY SHOES', 'LOAFERS', 'CHELSEA BOOTS', 'SNEAKERS', 'MULES', 'WESTERN BOOTS', 'SANDALS'], (259, 489)),
    'BAG': (['토트백', '숄더백', '크로스백', '버킷백', '백팩', '미니 백', '호보백'], ['TOTE BAG', 'SHOULDER BAG', 'CROSSBODY BAG', 'BUCKET BAG', 'BACKPACK', 'MINI BAG', 'HOBO BAG'], (129, 459)),
    'ACC': (['볼캡', '비니', '머플러', '벨트', '장갑', '양말', '키링', '버킷햇', '발라클라바', '카드 지갑'], ['BALL CAP', 'BEANIE', 'MUFFLER', 'BELT', 'GLOVES', 'SOCKS', 'KEY RING', 'BUCKET HAT', 'BALACLAVA', 'CARD WALLET'], (39, 149)),
}
ADJ = [('울', 'WOOL'), ('나일론', 'NYLON'), ('왁스드', 'WAXED'), ('워시드', 'WASHED'), ('크롭', 'CROPPED'), ('오버사이즈', 'OVERSIZED'),
       ('리버서블', 'REVERSIBLE'), ('헤링본', 'HERRINGBONE'), ('코듀로이', 'CORDUROY'), ('스웨이드', 'SUEDE'), ('퀼티드', 'QUILTED'),
       ('빈티지', 'VINTAGE'), ('투톤', 'TWO-TONE'), ('스티치', 'STITCHED'), ('레이어드', 'LAYERED'), ('릴랙스드', 'RELAXED'),
       ('클래식', 'CLASSIC'), ('스트라이프', 'STRIPED'), ('체크', 'CHECK'), ('피그먼트', 'PIGMENT'), ('데미지드', 'DISTRESSED'),
       ('브러시드', 'BRUSHED'), ('패치워크', 'PATCHWORK'), ('유틸리티', 'UTILITY')]
NOTICE = {'SHOES': 'SHOES', 'BAG': 'BAG', 'ACC': 'FASHION_ACC'}
FIBERS = {'OUTER': [[('WOOL', 80), ('NYL', 20)], [('CTN', 100)], [('NYL', 100)], [('PES', 65), ('CTN', 35)]],
          'DOWN': [[('NYL', 100)], [('PES', 100)]], 'SHIRT': [[('CTN', 100)], [('CTN', 60), ('PES', 40)]],
          'TEE': [[('CTN', 100)], [('CTN', 95), ('PU', 5)]], 'KNIT': [[('WOOL', 100)], [('WOOL', 70), ('ACR', 30)], [('ACR', 60), ('NYL', 40)]],
          'SLEEVELESS': [[('CTN', 100)], [('PES', 100)]], 'TOP': [[('CTN', 100)], [('CTN', 80), ('PES', 20)]],
          'JEANS': [[('CTN', 100)], [('CTN', 98), ('PU', 2)]], 'PANTS': [[('CTN', 100)], [('WOOL', 70), ('PES', 30)], [('NYL', 100)]],
          'SKIRT': [[('PES', 100)], [('CTN', 100)], [('WOOL', 60), ('PES', 40)]], 'DRESS': [[('PES', 100)], [('CTN', 100)]],
          'UNDER': [[('CTN', 95), ('PU', 5)]], 'SHOES': [[('LTH', 100)]], 'BAG': [[('LTH', 100)], [('NYL', 100)], [('CTN', 100)]],
          'ACC': [[('WOOL', 100)], [('ACR', 100)], [('CTN', 100)], [('LTH', 100)]]}
FIBER_NAME = {'WOOL': '울', 'ACR': '아크릴', 'NYL': '나일론', 'PES': '폴리에스터', 'CTN': '면', 'PU': '폴리우레탄', 'LTH': '소가죽'}
WASH = {'OUTER': '드라이클리닝 권장.', 'DOWN': '전문 세탁 권장. 건조기 사용 금지.', 'KNIT': '손세탁 권장. 눕혀서 말림.',
        'SHOES': '마른 천으로 닦음. 물에 젖으면 그늘에서 말림.', 'BAG': '마른 천으로 닦음.', 'ACC': '손세탁 또는 마른 천으로 닦음.'}
MAKER = {'KNIT': '(주)고운니트', 'SHOES': '바른제화', 'BAG': '바른피혁', 'ACC': '단정모자', 'DOWN': '누리가먼트'}
COLORS = ['BK', 'WH', 'NV', 'GR', 'IV', 'BE', 'KH', 'BR', 'CH']
SIZES = {'M': ['S', 'M', 'L', 'XL'], 'W': ['XS', 'S', 'M', 'L'], 'U': ['S', 'M', 'L']}
SHOE_SIZES = {'M': ['250', '260', '270', '280'], 'W': ['230', '240', '250'], 'U': ['240', '250', '260', '270']}
STYLE = {'TOP': [('TOTAL', 68), ('SHLDR', 46), ('CHEST', 54), ('SLV', 60)], 'BOTTOM': [('TOTAL', 100), ('WAIST', 36), ('THIGH', 30), ('HEM', 21)],
         'SKIRT': [('TOTAL', 60), ('WAIST', 34)], 'DRESS': [('TOTAL', 110), ('CHEST', 46)]}
MEAS = {'OUTER': 'TOP', 'DOWN': 'TOP', 'SHIRT': 'TOP', 'TEE': 'TOP', 'KNIT': 'TOP', 'SLEEVELESS': 'TOP', 'TOP': 'TOP',
        'JEANS': 'BOTTOM', 'PANTS': 'BOTTOM', 'SKIRT': 'SKIRT', 'DRESS': 'DRESS'}
DESC = {'OUTER': '계절 사이에 걸치기 좋은 아우터. 어깨에 여유를 두어 겹쳐 입기 편합니다.', 'DOWN': '가볍고 따뜻한 충전재를 넣은 다운. 한겨울에 입기 좋습니다.',
        'SHIRT': '단정하게도, 풀어서 겉옷처럼도 입는 셔츠.', 'TEE': '매일 입기 좋은 기본 티셔츠. 목둘레가 쉽게 늘어나지 않습니다.',
        'KNIT': '부드러운 실로 짠 니트. 혼자 입어도, 겹쳐 입어도 좋습니다.', 'SLEEVELESS': '재킷 안에 받쳐 입기 좋은 민소매 톱.',
        'TOP': '편하게 입는 캐주얼 상의.', 'JEANS': '입을수록 몸에 맞게 길이 드는 데님.', 'PANTS': '허리가 편하고 실루엣이 깔끔한 바지.',
        'SKIRT': '걸을 때 자연스럽게 흔들리는 스커트.', 'DRESS': '한 벌로 완성되는 원피스.', 'UNDER': '피부에 닿는 면이 부드러운 속옷.',
        'SHOES': '오래 걸어도 편하도록 바닥을 도톰하게 만든 신발.', 'BAG': '매일 드는 물건이 넉넉하게 들어가는 가방.', 'ACC': '옷차림을 마무리하는 소품.'}


def type_of(keys):
    """분류 키 목록을 보고 상품 종류(TYPE_OF_KEY의 값)를 정해 돌려준다. 맞는 것이 없으면 'TOP'."""
    for word, t in TYPE_OF_KEY:
        if any(k.split('_', 1)[1].startswith(word) for k in keys if not k.endswith('ALL')):
            return t
    return 'TOP'


def main(src, dst):
    """분류별 상품 번호 JSON(src)을 읽어 카테고리·상품·단품·재고·가격·진열 등 예시 INSERT SQL을 만들어 dst 파일에 쓴다."""
    cats = json.load(open(src))
    view_keys = [k for k in cats if not any(x in k for x in ('NEW', 'RESTOCK', 'ALL'))]
    order = []   # 앤더슨벨에서 처음 나온 순서
    member = {}
    for k in view_keys:
        for i, no in enumerate(cats[k]):
            member.setdefault(no, {})[k] = i
            if no not in order:
                order.append(no)
    new_set = set(cats['M_NEW']) | set(cats['W_NEW']) | set(cats['U_NEW'])
    restock = cats['RESTOCK']

    # 기존 상품 43개 + 사진 P02 새 상품 44를 같은 종류의 앤더슨벨 자리에 앉힘
    EXIST = {1: 'TOP', 2: 'OUTER', 3: 'JEANS', 4: 'ACC', 5: 'OUTER', 6: 'KNIT', 7: 'OUTER', 8: 'SHIRT', 9: 'ACC', 10: 'ACC',
             11: 'OUTER', 12: 'OUTER', 13: 'OUTER', 14: 'OUTER', 15: 'OUTER', 16: 'DOWN', 17: 'TOP', 18: 'TOP', 19: 'TOP',
             20: 'KNIT', 21: 'KNIT', 22: 'KNIT', 23: 'SHIRT', 24: 'SHIRT', 25: 'SHIRT', 26: 'PANTS', 27: 'PANTS', 28: 'PANTS',
             29: 'PANTS', 30: 'PANTS', 31: 'JEANS', 32: 'PANTS', 33: 'ACC', 34: 'ACC', 35: 'ACC', 36: 'ACC', 37: 'ACC', 38: 'ACC',
             39: 'ACC', 40: 'OUTER', 41: 'OUTER', 42: 'OUTER', 43: 'OUTER', 44: 'OUTER'}
    types = {no: type_of(member[no]) for no in order}
    pid_of, used = {}, set()
    for pid, t in EXIST.items():
        want = (lambda no: 'W_OUT' in member[no] and 'U_OUT' in member[no]) if pid == 44 else (lambda no: True)
        no = next((n for n in order if n not in used and types[n] == t and want(n)), None) \
            or next((n for n in order if n not in used and types[n] == t), None) \
            or next(n for n in order if n not in used and types[n] == {'TOP': 'TEE'}.get(t, t))   # 기타 상의 자리가 모자라면 티셔츠 자리
        pid_of[no] = pid
        used.add(no)
    nxt = 45
    for no in order:
        if no not in pid_of:
            pid_of[no] = nxt
            nxt += 1
    total = len(order)

    q = lambda s: "'" + s.replace("'", "''") + "'" if s is not None else 'NULL'
    out = ["-- V32 카테고리를 앤더슨벨 구조로 바꾸고 상품을 그 수만큼(사용자 2026-12-21 \"카테고리를 https://anderssonbell.com/ 여기있는걸로 다 바꾸고 상품도 그만큼 만들고\" → \"일단 그렇게하고 이미지폴더에있는 두 상품사진 먼저 사용\").",
           f"-- 생성: backend/db/seed_catalog_v32.py. 앤더슨벨에서는 분류별 상품 수·소속만 씀(이름·문구·사진은 가져오지 않음). 상품 {total}개 = 기존 43 + P02 사진 상품 44 + 새 {total - 44}개.",
           "-- 이름·설명·값·재고·색·사이즈는 스크립트가 지음 ◆. 재고는 입고 이력 합계와 맞춤. 상품 관련 표만 15줄 규칙 예외(V27과 같음).", ""]

    # 코드: 차콜 색, 신발 사이즈
    out.append("INSERT INTO code (code_group_code, code, code_name, sort_sequence, is_used, created_at, created_by, updated_at, updated_by) VALUES")
    codes = [('COLR', 'CH', '차콜', 10)] + [('SIZE', s, s, 7 + i) for i, s in enumerate(['230', '240', '250', '260', '270', '280'])]
    out.append(",\n".join(f"  ('{g}', '{c}', '{n}', {s}, TRUE, '2020-01-01 00:00', NULL, '2020-01-01 00:00', NULL)" for g, c, n, s in codes) + ";\n")

    # 옛 분류 정리 → 새 분류
    out.append("DELETE FROM display_product WHERE display_group_id NOT IN (13, 14);")
    out.append("UPDATE product SET representative_display_group_id = NULL;")
    out.append("UPDATE display_group SET parent_display_group_id = NULL WHERE display_type_code = 'CAT';")
    out.append("DELETE FROM display_group WHERE display_group_id IN (3, 5, 6, 7, 8, 9, 11, 12);")
    for g, name, parent, seq, _ in GROUPS:
        if g in (1, 2, 4, 10):
            out.append(f"UPDATE display_group SET display_group_name = '{name}', parent_display_group_id = {parent or 'NULL'}, sort_sequence = {seq}, updated_at = '{T}', updated_by = 1 WHERE display_group_id = {g};")
    out.append("UPDATE display_group SET sort_sequence = 6 WHERE display_group_id = 13;")
    out.append("UPDATE display_group SET sort_sequence = 7 WHERE display_group_id = 14;")
    out.append("")
    rows = [f"  ({g}, {q(n)}, 'CAT', {p or 'NULL'}, NULL, NULL, {s}, '{T}', 1, '{T}', NULL)" for g, n, p, s, _ in GROUPS if g not in (1, 2, 4, 10)]
    rows.append(f"  ({EXH_NEW}, 'NEW ARRIVALS', 'EXH', NULL, '2026-12-01 00:00', '2027-02-28 23:59', 4, '{T}', 1, '{T}', NULL)")
    rows.append(f"  ({EXH_RESTOCK}, 'RESTOCK', 'EXH', NULL, '2026-12-01 00:00', '2027-01-31 23:59', 5, '{T}', 1, '{T}', NULL)")
    out.append("INSERT INTO display_group (display_group_id, display_group_name, display_type_code, parent_display_group_id, display_start_at, display_end_at, sort_sequence, created_at, created_by, updated_at, updated_by) VALUES")
    out.append(",\n".join(rows) + ";\n")

    # 진열: 성별마다 가장 좁은 분류에(하위가 있으면 상위에는 안 넣음 — 목록이 하위까지 모아 보여 줌)
    disp, rep = [], {}
    seq_in = {}
    first = {44: 0, 43: 1}   # 사진 있는 상품을 앞에

    def place(g, pid, rank):
        """진열 그룹 g에 상품 pid를 순서값 rank와 함께 넣어 둔다."""
        seq_in.setdefault(g, []).append((rank, pid))

    for no in order:
        pid = pid_of[no]
        keys = set(member[no])
        for k in sorted(keys):
            g = KEY2G[k]
            if any(PARENT.get(KEY2G[o]) == g for o in keys):
                continue
            rank = first.get(pid, 10 + member[no][k])
            place(g, pid, rank)
        rep[pid] = min((KEY2G[k] for k in keys), key=lambda g: [x[0] for x in GROUPS].index(g) * 0 + ([gg for gg, *_ in GROUPS].index(g)))
    for no in order:
        if no in new_set:
            place(EXH_NEW, pid_of[no], first.get(pid_of[no], 10 + order.index(no)))
    for i, no in enumerate(restock):
        if no in pid_of:
            place(EXH_RESTOCK, pid_of[no], 10 + i)
    for g, lst in seq_in.items():
        for i, (_, pid) in enumerate(sorted(lst)):
            disp.append(f"  ({g}, {pid}, {i + 1}, '{T}', 1, '{T}', NULL)")
    # 겨울 기획전 맨 앞에 P02(44)
    disp.append(f"  (13, 44, 0, '{T}', 1, '{T}', NULL)")

    tail = ["-- 진열(상품 줄을 넣은 뒤에)", "INSERT INTO display_product (display_group_id, product_id, display_sequence, created_at, created_by, updated_at, updated_by) VALUES",
            ",\n".join(disp) + ";\n"]
    tail += [f"UPDATE product SET representative_display_group_id = {rep[pid]} WHERE product_id = {pid};" for pid in sorted(p for p in rep if p <= 43)]

    # 새 상품
    prod, var, stk, price, hist, mat, meas, notice, img = [], [], [], [], [], [], [], [], []
    vid, sid = 109, 100
    names_used = set()
    restock_pids = {pid_of[n] for n in restock if n in pid_of}
    for no in order:
        pid = pid_of[no]
        if pid <= 43:
            continue
        t = types[no]
        keys = set(member[no])
        genders = sorted({k[0] for k in keys})
        gender = 'U' if 'U' in genders or len(genders) > 1 else genders[0]
        kws, ews, (lo, hi) = WORDS[t]
        if pid == 44:
            nm, en, colors = '유틸리티 레이어드 후드 자켓', 'UTILITY LAYERED HOODED JACKET', ['CH']
            desc = '니트 후드를 안에 겹쳐 단 유틸리티 자켓. 가슴과 허리의 큰 주머니, 앞 지퍼로 여닫습니다.'
        else:
            for _ in range(200):
                i = rnd.randrange(len(kws))
                a = rnd.choice(ADJ)
                nm, en = f'{a[0]} {kws[i]}', f'{a[1]} {ews[i]}'
                if nm not in names_used:
                    break
            else:
                nm, en = f'{nm} {pid}', f'{en} {pid}'
            colors = rnd.sample(COLORS, rnd.choice([1, 1, 2, 2, 3]))
            desc = DESC[t]
        names_used.add(nm)
        price_k = rnd.randrange(lo, hi + 1, 10) * 1000 - 1000 if lo >= 100 else rnd.randrange(lo, hi + 1, 10) * 1000
        price_k = max(price_k, lo * 1000)
        if t == 'SHOES':
            sizes = SHOE_SIZES[gender]
        elif t in ('BAG', 'ACC'):
            sizes = ['00F']
        else:
            sizes = SIZES[gender][:3] if rnd.random() < 0.5 else SIZES[gender][-3:]
            if pid == 44:
                sizes = ['S', 'M', 'L']
        nt = NOTICE.get(t, 'CLOTHING')
        fibers = rnd.choice(FIBERS[t])
        ctry = rnd.choice(['KR', 'KR', 'KR', 'CN', 'VN'])
        maker = MAKER.get(t, '(주)한결봉제')
        season = '26FW'
        prod.append(f"  ({pid}, 'T{pid}', {q(nm)}, {q(en)}, {q(desc)}, '{season}', 'ON_SALE', '{START}', NULL, {rep[pid]}, NULL, '{nt}', {q(maker)}, {q('(주)오래무역' if ctry != 'KR' else None)}, '{ctry}', '202611', {q(WASH.get(t, '세탁기 사용 가능. 뒤집어서 세탁.'))}, '{T}', 1, '{T}', NULL)")
        for c in colors:
            for s in sizes:
                qty = rnd.choice([0, 3, 5, 8, 10, 12, 15, 20]) if pid not in restock_pids else rnd.choice([5, 8, 12])
                if pid == 44:
                    qty = {'S': 6, 'M': 9, 'L': 5}[s]
                var.append(f"  ({vid}, {pid}, '{c}', '{s}', 'T{pid}{c}{'F' if s == '00F' else s}', {qty}, 0, 0, 3, '{T}', 1, '{T}', NULL)")
                if qty:
                    stk.append(f"  ({sid}, {vid}, {qty}, 0, 'IN', '2026-11-28 10:00', NULL, 1, '2026-11-28 10:00', 1, '2026-11-28 10:00', NULL)")
                    sid += 1
                vid += 1
        rate = rnd.choice([None] * 8 + [10, 20, 30]) if pid != 44 else None
        if rate:
            price.append(f"  ({pid}, '{START}:00.000000', '{OFF_AT}:00.000000', {price_k}, 'NONE', NULL, NULL, 1, '{START}', 1, '{START}', NULL)")
            price.append(f"  ({pid}, '{OFF_AT}:00.000000', NULL, {price_k}, 'RATE', {rate}, NULL, 1, '{OFF_AT}', 1, '{OFF_AT}', NULL)")
        else:
            price.append(f"  ({pid}, '{START}:00.000000', NULL, {price_k}, 'NONE', NULL, NULL, 1, '{START}', 1, '{START}', NULL)")
        hist.append(f"  ({pid}, '{T}:00.000000', NULL, 'READY', 1, '{T}', 1, '{T}', NULL)")
        hist.append(f"  ({pid}, '{START}:00.000000', 'READY', 'ON_SALE', NULL, '{START}', NULL, '{START}', NULL)")
        if nt == 'CLOTHING':
            for f, r in fibers:
                mat.append(f"  ({pid}, 'OUTER', '{f}', {r}, '{T}', 1, '{T}', NULL)")
            if t in ('OUTER', 'DOWN'):
                mat.append(f"  ({pid}, 'LINING', 'PES', 100, '{T}', 1, '{T}', NULL)")
        else:
            kind = {'SHOES': kws[0].split()[-1] if False else '신발', 'BAG': '가방'}.get(t)
            if t == 'ACC':
                kind = nm.split(' ', 1)[1]
            if t != 'SHOES':
                notice.append(f"  ({pid}, 'KIND', {q(kind)}, '{T}', 1, '{T}', NULL)")
            notice.append(f"  ({pid}, 'MATERIAL', {q(' '.join(f'{FIBER_NAME[f]} {r}%' for f, r in fibers))}, '{T}', 1, '{T}', NULL)")
        style = MEAS.get(t)
        if style and sizes != ['00F']:
            for b, s in enumerate(sizes):
                for part, v in STYLE[style]:
                    step = 2 if part in ('TOTAL', 'CHEST') else 1
                    meas.append(f"  ({pid}, '{s}', '{part}', {v + step * b + (4 if t in ('OUTER', 'DOWN') and part == 'TOTAL' else 0)}.0, '{T}', 1, '{T}', NULL)")
    for i in range(1, 10):   # 사용자 사진 P02(9장)
        img.append(f"  (44, {i}, '/shop/img/P02/P02_{i}.jpg', NULL, '{T}', 1, '{T}', NULL)")

    def block(head, rows):
        """INSERT 머리글(head)과 값 줄들(rows)로 INSERT 문 하나를 out에 더한다. 줄이 없으면 아무것도 안 한다."""
        if rows:
            out.append(head + " VALUES")
            out.append(",\n".join(rows) + ";\n")

    block("INSERT INTO product (product_id, product_code, product_name, product_english_name, product_description, season_code, sale_status_code, sale_start_at, sale_end_at, representative_display_group_id, max_purchase_quantity, notice_type_code, manufacture_company_name, importer_name, manufacture_country_code, manufacture_year_month, washing_method_content, created_at, created_by, updated_at, updated_by)", prod)
    block("INSERT INTO product_variant (product_variant_id, product_id, color_code, size_code, product_variant_code, stock_quantity, reserved_quantity, held_quantity, stock_alert_quantity, created_at, created_by, updated_at, updated_by)", var)
    block("INSERT INTO stock_change_history (stock_change_id, product_variant_id, stock_change_quantity, held_change_quantity, stock_change_reason_code, stock_changed_at, order_id, worker_id, created_at, created_by, updated_at, updated_by)", stk)
    block("INSERT INTO product_price_history (product_id, price_start_at, price_end_at, normal_price, discount_method_code, discount_rate, discount_price, worker_id, created_at, created_by, updated_at, updated_by)", price)
    block("INSERT INTO sale_status_history (product_id, sale_status_changed_at, previous_sale_status_code, changed_sale_status_code, worker_id, created_at, created_by, updated_at, updated_by)", hist)
    block("INSERT INTO product_material (product_id, material_part_code, fiber_code, material_rate, created_at, created_by, updated_at, updated_by)", mat)
    block("INSERT INTO product_measurement (product_id, size_code, measurement_part_code, measurement_length, created_at, created_by, updated_at, updated_by)", meas)
    block("INSERT INTO product_notice (product_id, notice_item_code, notice_content, created_at, created_by, updated_at, updated_by)", notice)
    block("INSERT INTO product_image (product_id, image_sequence, image_url, color_code, created_at, created_by, updated_at, updated_by)", img)
    out += tail
    open(dst, 'w').write("\n".join(out) + "\n")
    from collections import Counter
    print(total, 'products;', len(prod), 'new;', len(var), 'variants;', len(disp), 'display rows')
    print(Counter(types.values()))
    print('product 44 group', rep[44], 'P01(43) group', rep[43])


if __name__ == '__main__':
    main(sys.argv[1], sys.argv[2])
