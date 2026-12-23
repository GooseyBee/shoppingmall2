-- 사진이 베스트인데 이름이 '오버사이즈 코트'였던 예시 상품을 사진에 맞게 바꿈(2026-12-23, 사용자 "ㅇ").
-- 이 컴퓨터에만 있는 예시 상품(668, V39.1)이라 번호와 이전 이름이 둘 다 맞을 때만 바꿈. 지난 주문의 상품명(order_item 복사본)은 그대로 둠.
-- 이름이 베스트가 되었으므로 카테고리도 VESTS로(V51 규칙)
UPDATE product SET product_name = '오버사이즈 베스트', product_english_name = 'OVERSIZED VEST', updated_at = '2026-12-23 21:30', updated_by = 1
WHERE product_id = 668 AND product_name = '오버사이즈 코트';
SET @vests = (SELECT display_group_id FROM display_group WHERE display_type_code = 'CAT' AND display_group_name = 'VESTS' AND parent_display_group_id = 2);
UPDATE display_product dp JOIN display_group g ON g.display_group_id = dp.display_group_id JOIN product p ON p.product_id = dp.product_id
SET dp.display_group_id = @vests, dp.updated_at = '2026-12-23 21:30', dp.updated_by = 1
WHERE p.product_id = 668 AND p.product_name = '오버사이즈 베스트' AND g.display_type_code = 'CAT' AND g.display_group_name = 'COATS' AND @vests IS NOT NULL;
UPDATE product SET representative_display_group_id = @vests WHERE product_id = 668 AND product_name = '오버사이즈 베스트' AND @vests IS NOT NULL;
