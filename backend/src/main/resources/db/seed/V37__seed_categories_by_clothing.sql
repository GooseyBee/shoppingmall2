-- 카테고리를 성별 없이 옷 종류로(2026-12-21, 사용자 "forget the genders, I just want the clothing categories") ◆
-- MEN·WOMEN·UNISEX 아래 같은 이름의 카테고리를 하나로 합침. 남기는 번호(앞 번호)에 나머지의 진열을 옮기고, 대표 카테고리도 옮긴 뒤 빈 카테고리를 지움.
--   OUTERWEAR 2 ← 27, 41 / DOWN JACKET 15 ← 28, 42
--   TOPS 16 ← 29, 43 / T-SHIRTS 18 ← 30, 44 / SHIRTS & BLOUSES 17 ← 32 / KNITS & SWEATERS 19 ← 31, 45 / SLEEVELESS 33(옮김)
--   BOTTOMS 20 ← 34, 46 / JEANS 21 / PANTS 22 ← 35 / SKIRTS 36(옮김)
--   DRESS 37 / UNDERWEAR 23 / SHOES 24 ← 38, 47 / BAGS 25 ← 39 / ACC 26 ← 40, 48
-- 성별 카테고리 1 MEN·4 WOMEN·10 UNISEX는 지움(자기 진열 상품 없음). 기획전(13·14·49·50)은 그대로.

CREATE TEMPORARY TABLE cat_merge (from_id BIGINT PRIMARY KEY, to_id BIGINT NOT NULL);
INSERT INTO cat_merge VALUES (27, 2), (41, 2), (28, 15), (42, 15), (29, 16), (43, 16), (30, 18), (44, 18), (32, 17), (31, 19), (45, 19),
  (34, 20), (46, 20), (35, 22), (38, 24), (47, 24), (39, 25), (40, 26), (48, 26);

-- 진열 옮기기(이미 있는 상품은 그대로, 순서는 원래 순서 뒤에)
INSERT IGNORE INTO display_product (display_group_id, product_id, display_sequence, created_at, created_by, updated_at, updated_by)
  SELECT m.to_id, dp.product_id, dp.display_sequence + 100 * (m.from_id % 50), '2026-12-21 19:00', 1, '2026-12-21 19:00', 1
  FROM display_product dp JOIN cat_merge m ON m.from_id = dp.display_group_id;
UPDATE product p JOIN cat_merge m ON m.from_id = p.representative_display_group_id
  SET p.representative_display_group_id = m.to_id, p.updated_at = '2026-12-21 19:00', p.updated_by = 1;
DELETE dp FROM display_product dp JOIN cat_merge m ON m.from_id = dp.display_group_id;

-- 자리 옮기기·이름
UPDATE display_group SET parent_display_group_id = 16, sort_sequence = 4, updated_at = '2026-12-21 19:00', updated_by = 1 WHERE display_group_id = 33;
UPDATE display_group SET parent_display_group_id = 20, sort_sequence = 3, updated_at = '2026-12-21 19:00', updated_by = 1 WHERE display_group_id = 36;
UPDATE display_group SET display_group_name = 'SHIRTS & BLOUSES', sort_sequence = 2, updated_at = '2026-12-21 19:00', updated_by = 1 WHERE display_group_id = 17;
UPDATE display_group SET sort_sequence = 1, updated_at = '2026-12-21 19:00', updated_by = 1 WHERE display_group_id = 18;
UPDATE display_group SET display_group_name = 'PANTS', updated_at = '2026-12-21 19:00', updated_by = 1 WHERE display_group_id = 22;

-- 맨 위 단계: 옷 종류 순서
UPDATE display_group SET parent_display_group_id = NULL, updated_at = '2026-12-21 19:00', updated_by = 1 WHERE display_group_id IN (2, 16, 20, 37, 23, 24, 25, 26);
UPDATE display_group SET sort_sequence = CASE display_group_id WHEN 2 THEN 1 WHEN 16 THEN 2 WHEN 20 THEN 3 WHEN 37 THEN 4 WHEN 23 THEN 5
  WHEN 24 THEN 6 WHEN 25 THEN 7 WHEN 26 THEN 8 END WHERE display_group_id IN (2, 16, 20, 37, 23, 24, 25, 26);
UPDATE display_group SET sort_sequence = sort_sequence + 10 WHERE display_type_code = 'EXH';

-- 빈 카테고리 지우기(아래 단계부터)
DELETE FROM display_group WHERE display_group_id IN (28, 42, 30, 44, 32, 31, 45, 35);
DELETE FROM display_group WHERE display_group_id IN (27, 41, 29, 43, 34, 46, 38, 39, 40, 47, 48);
DELETE FROM display_group WHERE display_group_id IN (1, 4, 10);
DROP TEMPORARY TABLE cat_merge;
