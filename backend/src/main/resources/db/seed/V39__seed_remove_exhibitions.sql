-- 기획전 3개 지움(2026-12-21, 사용자 "remove restock, holiday gift, and winter drop") ◆
-- 13 WINTER DROP · 14 HOLIDAY GIFT · 50 RESTOCK. 대표 카테고리로 쓰는 상품 없음(기획전은 대표가 될 수 없음). 진열만 빼고 지움, 상품은 그대로
DELETE FROM display_product WHERE display_group_id IN (13, 14, 50);
DELETE FROM display_group WHERE display_group_id IN (13, 14, 50);
