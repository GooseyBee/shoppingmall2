SELECT 'order before sale_start' k, COUNT(*) n FROM order_item oi JOIN orders o ON o.order_id=oi.order_id JOIN product_variant v ON v.product_variant_id=oi.product_variant_id JOIN product p ON p.product_id=v.product_id WHERE p.sale_start_at > o.ordered_at
UNION ALL SELECT 'order before product created', COUNT(*) FROM order_item oi JOIN orders o ON o.order_id=oi.order_id JOIN product_variant v ON v.product_variant_id=oi.product_variant_id JOIN product p ON p.product_id=v.product_id WHERE p.created_at > o.ordered_at
UNION ALL SELECT 'order before variant created', COUNT(*) FROM order_item oi JOIN orders o ON o.order_id=oi.order_id JOIN product_variant v ON v.product_variant_id=oi.product_variant_id WHERE v.created_at > o.ordered_at
UNION ALL SELECT 'order before first price', COUNT(*) FROM order_item oi JOIN orders o ON o.order_id=oi.order_id JOIN product_variant v ON v.product_variant_id=oi.product_variant_id WHERE o.ordered_at < (SELECT MIN(price_start_at) FROM product_price_history h WHERE h.product_id=v.product_id)
UNION ALL SELECT 'order month before mfg', COUNT(*) FROM order_item oi JOIN orders o ON o.order_id=oi.order_id JOIN product_variant v ON v.product_variant_id=oi.product_variant_id JOIN product p ON p.product_id=v.product_id WHERE p.manufacture_year_month > DATE_FORMAT(o.ordered_at,'%Y%m')
UNION ALL SELECT 'stock before variant created', COUNT(*) FROM stock_change_history s JOIN product_variant v ON v.product_variant_id=s.product_variant_id WHERE s.stock_changed_at < v.created_at
UNION ALL SELECT 'product created > sale_start', COUNT(*) FROM product WHERE created_at > sale_start_at
UNION ALL SELECT 'product updated < created', COUNT(*) FROM product WHERE updated_at < created_at
UNION ALL SELECT 'variant updated < created', COUNT(*) FROM product_variant WHERE updated_at < created_at
UNION ALL SELECT 'price start >= end', COUNT(*) FROM product_price_history WHERE price_end_at IS NOT NULL AND price_end_at <= price_start_at
UNION ALL SELECT 'inquiry before sale_start', COUNT(*) FROM product_inquiry q JOIN product p ON p.product_id=q.product_id WHERE q.inquiry_written_at < p.sale_start_at
UNION ALL SELECT 'review before sale_start', COUNT(*) FROM product_review r JOIN product p ON p.product_id=r.product_id WHERE r.created_at < p.sale_start_at;
