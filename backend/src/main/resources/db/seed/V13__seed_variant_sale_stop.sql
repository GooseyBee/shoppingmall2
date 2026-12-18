-- 개발용 예시(D293): 단품 10번(T1 네이비 L) 판매중지
UPDATE product_variant SET is_variant_sale_stopped = TRUE, updated_at = '2026-12-18 09:00', updated_by = 1 WHERE product_variant_id = 10;
