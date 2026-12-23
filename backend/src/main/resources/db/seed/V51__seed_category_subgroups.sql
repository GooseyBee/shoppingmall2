-- 카테고리 다시 나누기(2026-12-23, 사용자 "outerwear 카테고리가 다운자켓밖에없는데 왜 없지" → "ㅇ", "다른 큰 분류도 확인해서 변경") ◆
-- 그전: OUTERWEAR 아래 DOWN JACKET 하나뿐이라 아우터 173개가 큰 분류에 바로 걸림. 크로스백·벨트가 바지·치마에, 머리띠가 티셔츠에 들어가 있었음.
-- 규칙(◆, 출처 없음 · Claude 생각): 상품 이름의 마지막 단어로 작은 카테고리 하나를 정함. 한 상품은 카테고리 하나에만 진열(기획전은 그대로).
--   '다운'이 이름에 있으면 DOWN JACKET, '니트·스웨터·카디건'이 있는 베스트는 KNITS & SWEATERS, 카디건은 아우터가 아니라 KNITS & SWEATERS.
-- 큰 분류는 아래 단계 상품을 함께 보여 주므로(ProductQueryService.collect) 큰 분류 목록에서 빠지는 상품은 없음.

SET @t = '2026-12-23 21:00';

-- 1) 새 작은 카테고리
INSERT INTO display_group (display_group_name, display_type_code, parent_display_group_id, sort_sequence, created_at, created_by, updated_at, updated_by) VALUES
  ('COATS', 'CAT', 2, 1, @t, 1, @t, 1), ('JACKETS', 'CAT', 2, 2, @t, 1, @t, 1), ('VESTS', 'CAT', 2, 4, @t, 1, @t, 1),
  ('SWEATSHIRTS & HOODIES', 'CAT', 16, 4, @t, 1, @t, 1), ('SHORTS', 'CAT', 20, 4, @t, 1, @t, 1),
  ('SNEAKERS', 'CAT', 24, 1, @t, 1, @t, 1), ('BOOTS', 'CAT', 24, 2, @t, 1, @t, 1), ('LOAFERS & SLIDES', 'CAT', 24, 3, @t, 1, @t, 1),
  ('TOTE & SHOULDER BAGS', 'CAT', 25, 1, @t, 1, @t, 1), ('CROSSBODY BAGS', 'CAT', 25, 2, @t, 1, @t, 1), ('BACKPACKS', 'CAT', 25, 3, @t, 1, @t, 1),
  ('HATS', 'CAT', 26, 1, @t, 1, @t, 1), ('SCARVES & MUFFLERS', 'CAT', 26, 2, @t, 1, @t, 1), ('WALLETS', 'CAT', 26, 3, @t, 1, @t, 1),
  ('BELTS', 'CAT', 26, 4, @t, 1, @t, 1), ('OTHER ACCESSORIES', 'CAT', 26, 5, @t, 1, @t, 1);
UPDATE display_group SET sort_sequence = 3, updated_at = @t, updated_by = 1 WHERE display_group_id = 15;   -- DOWN JACKET: 코트·자켓 다음
UPDATE display_group SET sort_sequence = 5, updated_at = @t, updated_by = 1 WHERE display_group_id = 33;   -- SLEEVELESS: 후디 다음

-- 2) 상품마다 갈 곳(카테고리에 진열된 상품만)
CREATE TEMPORARY TABLE cat_target (product_id BIGINT PRIMARY KEY, group_name VARCHAR(100), parent_id BIGINT, seq INT);
INSERT INTO cat_target (product_id, group_name, parent_id, seq)
SELECT p.product_id,
  CASE
    WHEN w IN ('자켓','코트','베스트','파카') AND p.product_name LIKE '%다운%' THEN 'DOWN JACKET'
    WHEN w = '베스트' AND (p.product_name LIKE '%니트%' OR p.product_name LIKE '%스웨터%' OR p.product_name LIKE '%카디건%') THEN 'KNITS & SWEATERS'
    WHEN w = '코트' THEN 'COATS'
    WHEN w IN ('자켓','블레이저','봄버','블루종','아노락','파카') THEN 'JACKETS'
    WHEN w = '베스트' THEN 'VESTS'
    WHEN w IN ('스웨터','카디건','니트','풀오버') THEN 'KNITS & SWEATERS'
    WHEN w IN ('집업','후디','후드','스웨트셔츠') THEN 'SWEATSHIRTS & HOODIES'
    WHEN w = '셔츠' THEN 'SHIRTS & BLOUSES'
    WHEN w IN ('티셔츠','톱','저지','폴로','바디수트') THEN 'T-SHIRTS'
    WHEN w IN ('슬리브리스','탱크톱','뷔스티에','브라렛') THEN 'SLEEVELESS'
    WHEN w = '원피스' THEN 'DRESS'
    WHEN w = '진' THEN 'JEANS'
    WHEN w IN ('팬츠','트라우저','슬랙스') THEN 'PANTS'
    WHEN w = '쇼츠' THEN 'SHORTS'
    WHEN w = '스커트' THEN 'SKIRTS'
    WHEN w IN ('트레이너','스니커즈') THEN 'SNEAKERS'
    WHEN w = '부츠' THEN 'BOOTS'
    WHEN w IN ('로퍼','슈즈','슬라이드','미드') THEN 'LOAFERS & SLIDES'
    WHEN w = '백팩' THEN 'BACKPACKS'
    WHEN w = '크로스백' THEN 'CROSSBODY BAGS'
    WHEN w = '백' THEN 'TOTE & SHOULDER BAGS'
    WHEN w IN ('비니','캡','볼캡','바라클라바') THEN 'HATS'
    WHEN w IN ('머플러','스카프') THEN 'SCARVES & MUFFLERS'
    WHEN w = '지갑' THEN 'WALLETS'
    WHEN w = '벨트' THEN 'BELTS'
    WHEN w IN ('키링','목걸이','액세서리','케이스') THEN 'OTHER ACCESSORIES'
  END,
  CASE
    WHEN w IN ('자켓','코트','베스트','파카','블레이저','봄버','블루종','아노락') AND NOT (w = '베스트' AND (p.product_name LIKE '%니트%' OR p.product_name LIKE '%스웨터%' OR p.product_name LIKE '%카디건%')) THEN 2
    WHEN w IN ('베스트','스웨터','카디건','니트','풀오버','집업','후디','후드','스웨트셔츠','셔츠','티셔츠','톱','저지','폴로','바디수트','슬리브리스','탱크톱','뷔스티에','브라렛') THEN 16
    WHEN w = '원피스' THEN NULL
    WHEN w IN ('진','팬츠','트라우저','슬랙스','쇼츠','스커트') THEN 20
    WHEN w IN ('트레이너','스니커즈','부츠','로퍼','슈즈','슬라이드','미드') THEN 24
    WHEN w IN ('백팩','크로스백','백') THEN 25
    ELSE 26
  END,
  (SELECT MIN(dp2.display_sequence) FROM display_product dp2 JOIN display_group g2 ON g2.display_group_id = dp2.display_group_id
    WHERE dp2.product_id = p.product_id AND g2.display_type_code = 'CAT')
FROM (SELECT product_id, product_name, SUBSTRING_INDEX(product_name, ' ', -1) AS w FROM product) p
WHERE EXISTS (SELECT 1 FROM display_product dp JOIN display_group g ON g.display_group_id = dp.display_group_id
              WHERE dp.product_id = p.product_id AND g.display_type_code = 'CAT');

-- 이름의 끝말이 위 목록에 없는 상품은 그대로 둠(대상에서 뺌)
DELETE FROM cat_target WHERE group_name IS NULL;

CREATE TEMPORARY TABLE cat_target_id (product_id BIGINT PRIMARY KEY, group_id BIGINT NOT NULL, seq INT);
INSERT INTO cat_target_id
SELECT t.product_id, g.display_group_id, t.seq FROM cat_target t
JOIN display_group g ON g.display_type_code = 'CAT' AND g.display_group_name = t.group_name AND g.parent_display_group_id <=> t.parent_id;

-- 3) 다른 카테고리 진열을 빼고, 갈 곳에 진열(순서는 예전 가장 앞 순서), 대표 카테고리도 같게
DELETE dp FROM display_product dp JOIN display_group g ON g.display_group_id = dp.display_group_id JOIN cat_target_id t ON t.product_id = dp.product_id
WHERE g.display_type_code = 'CAT' AND dp.display_group_id <> t.group_id;
INSERT IGNORE INTO display_product (display_group_id, product_id, display_sequence, created_at, created_by, updated_at, updated_by)
SELECT group_id, product_id, COALESCE(seq, 0), @t, 1, @t, 1 FROM cat_target_id;
UPDATE product p JOIN cat_target_id t ON t.product_id = p.product_id
SET p.representative_display_group_id = t.group_id, p.updated_at = @t, p.updated_by = 1
WHERE NOT (p.representative_display_group_id <=> t.group_id);

DROP TEMPORARY TABLE cat_target_id;
DROP TEMPORARY TABLE cat_target;
