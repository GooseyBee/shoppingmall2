-- UNDERWEAR 카테고리 지움(2026-12-21, 사용자 "remove underwear") ◆
-- 안에 있던 4개(356~359)는 판매 전(준비중)·주문 없음 → 진열과 대표 카테고리만 비우고 상품은 그대로 둠(상품은 지우지 않음, D33)
UPDATE product SET representative_display_group_id = NULL, updated_at = '2026-12-21 19:30', updated_by = 1 WHERE representative_display_group_id = 23;
DELETE FROM display_product WHERE display_group_id = 23;
DELETE FROM display_group WHERE display_group_id = 23;
UPDATE display_group SET sort_sequence = sort_sequence - 1, updated_at = '2026-12-21 19:30', updated_by = 1
  WHERE display_type_code = 'CAT' AND parent_display_group_id IS NULL AND sort_sequence > 5;
