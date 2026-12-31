-- 생성 주문보다 늦게 되어 있는 상품 날짜를 당김(A+, 사용자 승인 2026-12-26 "ㅇ"). 이미 이른 값은 그대로
SET autocommit=0;
DROP TEMPORARY TABLE IF EXISTS fo;
CREATE TEMPORARY TABLE fo AS
SELECT v.product_id, MIN(o.ordered_at) first_order_at,
       (SELECT MIN(s.stock_changed_at) FROM stock_change_history s JOIN product_variant v2 ON v2.product_variant_id = s.product_variant_id WHERE v2.product_id = v.product_id) first_stock_at
FROM product_variant v JOIN order_item oi ON oi.product_variant_id = v.product_variant_id JOIN orders o ON o.order_id = oi.order_id
GROUP BY v.product_id;
ALTER TABLE fo ADD new_start DATETIME;
UPDATE fo SET new_start = TIMESTAMP(DATE(first_order_at - INTERVAL (1 + CRC32(product_id) % 14) DAY), '10:00:00');

-- 1) 판매 시작일
UPDATE product p JOIN fo ON fo.product_id = p.product_id
SET p.sale_start_at = fo.new_start WHERE p.sale_start_at > fo.first_order_at;
-- 2) 상품 등록일: 판매 시작 7일 전, 첫 입고보다도 앞
UPDATE product p JOIN fo ON fo.product_id = p.product_id
SET p.created_at = LEAST(TIMESTAMP(DATE(p.sale_start_at - INTERVAL 7 DAY), '09:00:00'), COALESCE(TIMESTAMP(DATE(fo.first_stock_at - INTERVAL 1 DAY), '09:00:00'), '9999-12-31'))
WHERE p.created_at > p.sale_start_at OR p.created_at > fo.first_stock_at;
-- 3) 단품 등록일
UPDATE product_variant v JOIN product p ON p.product_id = v.product_id JOIN fo ON fo.product_id = p.product_id
SET v.created_at = p.created_at WHERE v.created_at > p.sale_start_at OR v.created_at > fo.first_stock_at;
-- 4) 가장 이른 가격 기록의 시작일(금액은 그대로)
UPDATE product_price_history h
JOIN (SELECT product_id, MIN(price_start_at) m FROM product_price_history GROUP BY product_id) e ON e.product_id = h.product_id AND e.m = h.price_start_at
JOIN product p ON p.product_id = h.product_id
SET h.price_start_at = p.sale_start_at WHERE h.price_start_at > p.sale_start_at;
-- 5) 제조 연월: 판매 시작 1~3개월 전
UPDATE product p JOIN fo ON fo.product_id = p.product_id
SET p.manufacture_year_month = DATE_FORMAT(p.sale_start_at - INTERVAL (1 + CRC32(p.product_id) % 3) MONTH, '%Y%m')
WHERE p.manufacture_year_month IS NOT NULL AND p.manufacture_year_month > DATE_FORMAT(p.sale_start_at, '%Y%m');
COMMIT;
