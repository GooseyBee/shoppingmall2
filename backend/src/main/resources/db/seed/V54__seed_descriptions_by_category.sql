-- 상품 설명 글을 카테고리(옷 종류)에 맞춤(2026-12-23, 사용자 "ㅇ").
-- 원인: 예시 데이터를 만들 때 예전 분류의 설명 틀을 붙여서, '박시 니트'에 티셔츠 설명, 바지에 스커트 설명 같은 글이 수백 개 남음.
-- 바꾸는 것: 아래 '틀 문장' 14개 중 하나인데 그 상품의 대표 카테고리 문장과 다른 것만. 상품마다 따로 쓴 설명(예: '골이 굵은 코듀로이 팬츠.')은 그대로 둠.
-- 카테고리 문장: 이미 있는 틀 문장을 씀. 맞는 틀이 없던 VESTS·SWEATSHIRTS & HOODIES·SHORTS·HATS·SCARVES & MUFFLERS·WALLETS·BELTS는 새로 씀(◆ Claude가 쓴 예시 글).
-- HATS의 '6패널 볼캡' 문장은 이름이 '볼캡'으로 끝나는 상품이면 맞으므로 그대로 둠.

CREATE TEMPORARY TABLE v54_template (
  description VARCHAR(500) COLLATE utf8mb4_0900_as_cs PRIMARY KEY
);
INSERT INTO v54_template VALUES
  ('부드러운 실로 짠 니트. 혼자 입어도, 겹쳐 입어도 좋습니다.'),
  ('매일 입기 좋은 기본 티셔츠. 목둘레가 쉽게 늘어나지 않습니다.'),
  ('단정하게도, 풀어서 겉옷처럼도 입는 셔츠.'),
  ('재킷 안에 받쳐 입기 좋은 민소매 톱.'),
  ('계절 사이에 걸치기 좋은 아우터. 어깨에 여유를 두어 겹쳐 입기 편합니다.'),
  ('허리가 편하고 실루엣이 깔끔한 바지.'),
  ('입을수록 몸에 맞게 길이 드는 데님.'),
  ('걸을 때 자연스럽게 흔들리는 스커트.'),
  ('한 벌로 완성되는 원피스.'),
  ('오래 걸어도 편하도록 바닥을 도톰하게 만든 신발.'),
  ('매일 드는 물건이 넉넉하게 들어가는 가방.'),
  ('옷차림을 마무리하는 소품.'),
  ('챙이 너무 길지 않은 6패널 볼캡. 뒤 조절끈으로 크기를 맞춥니다.'),
  ('가볍고 따뜻한 충전재를 넣은 다운. 한겨울에 입기 좋습니다.');

CREATE TEMPORARY TABLE v54_category (
  cat_name VARCHAR(100) COLLATE utf8mb4_0900_as_cs PRIMARY KEY,
  description VARCHAR(500) COLLATE utf8mb4_0900_as_cs NOT NULL
);
INSERT INTO v54_category VALUES
  ('COATS', '계절 사이에 걸치기 좋은 아우터. 어깨에 여유를 두어 겹쳐 입기 편합니다.'),
  ('JACKETS', '계절 사이에 걸치기 좋은 아우터. 어깨에 여유를 두어 겹쳐 입기 편합니다.'),
  ('DOWN JACKET', '가볍고 따뜻한 충전재를 넣은 다운. 한겨울에 입기 좋습니다.'),
  ('VESTS', '소매 없이 걸치는 베스트. 셔츠나 니트 위에 겹쳐 입기 좋습니다.'),
  ('T-SHIRTS', '매일 입기 좋은 기본 티셔츠. 목둘레가 쉽게 늘어나지 않습니다.'),
  ('SHIRTS & BLOUSES', '단정하게도, 풀어서 겉옷처럼도 입는 셔츠.'),
  ('KNITS & SWEATERS', '부드러운 실로 짠 니트. 혼자 입어도, 겹쳐 입어도 좋습니다.'),
  ('SWEATSHIRTS & HOODIES', '도톰한 원단으로 만든 스웨트셔츠·후디. 혼자 입어도, 겉옷 안에 받쳐 입어도 좋습니다.'),
  ('SLEEVELESS', '재킷 안에 받쳐 입기 좋은 민소매 톱.'),
  ('JEANS', '입을수록 몸에 맞게 길이 드는 데님.'),
  ('PANTS', '허리가 편하고 실루엣이 깔끔한 바지.'),
  ('SKIRTS', '걸을 때 자연스럽게 흔들리는 스커트.'),
  ('SHORTS', '무릎 위로 오는 반바지. 더운 날 가볍게 입기 좋습니다.'),
  ('DRESS', '한 벌로 완성되는 원피스.'),
  ('SNEAKERS', '오래 걸어도 편하도록 바닥을 도톰하게 만든 신발.'),
  ('BOOTS', '오래 걸어도 편하도록 바닥을 도톰하게 만든 신발.'),
  ('LOAFERS & SLIDES', '오래 걸어도 편하도록 바닥을 도톰하게 만든 신발.'),
  ('TOTE & SHOULDER BAGS', '매일 드는 물건이 넉넉하게 들어가는 가방.'),
  ('CROSSBODY BAGS', '매일 드는 물건이 넉넉하게 들어가는 가방.'),
  ('BACKPACKS', '매일 드는 물건이 넉넉하게 들어가는 가방.'),
  ('HATS', '머리에 편하게 맞는 모자. 옷차림을 마무리하는 소품입니다.'),
  ('SCARVES & MUFFLERS', '목에 둘러 따뜻하게 감싸는 스카프·머플러.'),
  ('WALLETS', '카드와 지폐를 깔끔하게 넣는 지갑. 쓸수록 손에 익습니다.'),
  ('BELTS', '허리에 맞춰 길이를 고르는 벨트. 바지와 치마 모두에 잘 어울립니다.'),
  ('OTHER ACCESSORIES', '옷차림을 마무리하는 소품.');

UPDATE product p
JOIN display_group g ON g.display_group_id = p.representative_display_group_id AND g.display_type_code = 'CAT'
JOIN v54_category c ON c.cat_name = g.display_group_name
JOIN v54_template t ON t.description = p.product_description
SET p.product_description = c.description, p.updated_at = '2026-12-23 23:30', p.updated_by = 1
WHERE p.product_description <> c.description
  AND NOT (g.display_group_name = 'HATS' AND p.product_name LIKE '%볼캡'
           AND p.product_description = '챙이 너무 길지 않은 6패널 볼캡. 뒤 조절끈으로 크기를 맞춥니다.');

DROP TEMPORARY TABLE v54_category;
DROP TEMPORARY TABLE v54_template;
