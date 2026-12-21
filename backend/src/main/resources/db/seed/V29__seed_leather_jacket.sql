-- V29 레더 자켓 상품 하나(사용자 2026-12-21: static/shop/img에 T43_1~14 사진을 넣고 "응 써도돼. 써. 일단 만들어봐").
-- 상품 43번, 사진 14장(모델 착용 9 · 가까이 3 · 상품만 2). 이름·설명·값·재고는 Claude가 지음 ◆(설계 예시에 없음)
-- 가죽 소재 코드(FIBR LTH 소가죽)를 더함 ◆. 재고는 입고 이력 합계와 맞춤

INSERT INTO code (code_group_code, code, code_name, sort_sequence, is_used, created_at, created_by, updated_at, updated_by) VALUES
  ('FIBR', 'LTH', '소가죽', 7, TRUE, '2020-01-01 00:00', NULL, '2020-01-01 00:00', NULL);

INSERT INTO product (product_id, product_code, product_name, product_english_name, product_description, season_code, sale_status_code, sale_start_at, sale_end_at, representative_display_group_id, max_purchase_quantity, notice_type_code, manufacture_company_name, importer_name, manufacture_country_code, manufacture_year_month, washing_method_content, created_at, created_by, updated_at, updated_by) VALUES
  (43, 'T43', '레더 필드 자켓', 'LEATHER FIELD JACKET', '주름이 살아 있는 소가죽으로 만든 넉넉한 필드 자켓. 앞주머니 네 개와 스탠드 칼라, 입을수록 길이 드는 광택이 특징입니다.', '26FW', 'ON_SALE', '2026-12-01 10:00', NULL, 2, NULL, 'CLOTHING', '바른피혁', NULL, 'KR', '202611', '가죽 전문 세탁 권장. 물·직사광선을 피해 보관.', '2026-11-25 09:00', 1, '2026-11-25 09:00', NULL);

INSERT INTO product_variant (product_variant_id, product_id, color_code, size_code, product_variant_code, stock_quantity, reserved_quantity, held_quantity, stock_alert_quantity, created_at, created_by, updated_at, updated_by) VALUES
  (106, 43, 'BR', 'S', 'T43BRS', 5, 0, 0, 2, '2026-11-25 09:00', 1, '2026-11-25 09:00', NULL),
  (107, 43, 'BR', 'M', 'T43BRM', 8, 0, 0, 2, '2026-11-25 09:00', 1, '2026-11-25 09:00', NULL),
  (108, 43, 'BR', 'L', 'T43BRL', 4, 0, 0, 2, '2026-11-25 09:00', 1, '2026-11-25 09:00', NULL);

INSERT INTO stock_change_history (stock_change_id, product_variant_id, stock_change_quantity, held_change_quantity, stock_change_reason_code, stock_changed_at, order_id, worker_id, created_at, created_by, updated_at, updated_by) VALUES
  (97, 106, 5, 0, 'IN', '2026-11-28 10:00', NULL, 1, '2026-11-28 10:00', 1, '2026-11-28 10:00', NULL),
  (98, 107, 8, 0, 'IN', '2026-11-28 10:00', NULL, 1, '2026-11-28 10:00', 1, '2026-11-28 10:00', NULL),
  (99, 108, 4, 0, 'IN', '2026-11-28 10:00', NULL, 1, '2026-11-28 10:00', 1, '2026-11-28 10:00', NULL);

INSERT INTO product_price_history (product_id, price_start_at, price_end_at, normal_price, discount_method_code, discount_rate, discount_price, worker_id, created_at, created_by, updated_at, updated_by) VALUES
  (43, '2026-12-01 10:00:00.000000', NULL, 890000, 'NONE', NULL, NULL, 1, '2026-12-01 10:00', 1, '2026-12-01 10:00', NULL);

INSERT INTO sale_status_history (product_id, sale_status_changed_at, previous_sale_status_code, changed_sale_status_code, worker_id, created_at, created_by, updated_at, updated_by) VALUES
  (43, '2026-11-25 09:00:00.000000', NULL, 'READY', 1, '2026-11-25 09:00', 1, '2026-11-25 09:00', NULL),
  (43, '2026-12-01 10:00:00.000000', 'READY', 'ON_SALE', NULL, '2026-12-01 10:00', NULL, '2026-12-01 10:00', NULL);

-- 진열: JACKET 맨 앞, WINTER DROP 맨 앞(첫 화면 첫 칸에 나옴) ◆
INSERT INTO display_product (display_group_id, product_id, display_sequence, created_at, created_by, updated_at, updated_by) VALUES
  (2, 43, 0, '2026-11-25 09:00', 1, '2026-11-25 09:00', NULL),
  (13, 43, 0, '2026-11-25 09:00', 1, '2026-11-25 09:00', NULL);

INSERT INTO product_material (product_id, material_part_code, fiber_code, material_rate, created_at, created_by, updated_at, updated_by) VALUES
  (43, 'OUTER', 'LTH', 100, '2026-11-25 09:00', 1, '2026-11-25 09:00', NULL),
  (43, 'LINING', 'PES', 100, '2026-11-25 09:00', 1, '2026-11-25 09:00', NULL);

INSERT INTO product_measurement (product_id, size_code, measurement_part_code, measurement_length, created_at, created_by, updated_at, updated_by) VALUES
  (43, 'S', 'TOTAL', 74.0, '2026-11-25 09:00', 1, '2026-11-25 09:00', NULL),
  (43, 'S', 'SHLDR', 52.0, '2026-11-25 09:00', 1, '2026-11-25 09:00', NULL),
  (43, 'S', 'CHEST', 62.0, '2026-11-25 09:00', 1, '2026-11-25 09:00', NULL),
  (43, 'S', 'SLV', 61.0, '2026-11-25 09:00', 1, '2026-11-25 09:00', NULL),
  (43, 'M', 'TOTAL', 76.0, '2026-11-25 09:00', 1, '2026-11-25 09:00', NULL),
  (43, 'M', 'SHLDR', 54.0, '2026-11-25 09:00', 1, '2026-11-25 09:00', NULL),
  (43, 'M', 'CHEST', 65.0, '2026-11-25 09:00', 1, '2026-11-25 09:00', NULL),
  (43, 'M', 'SLV', 62.5, '2026-11-25 09:00', 1, '2026-11-25 09:00', NULL),
  (43, 'L', 'TOTAL', 78.0, '2026-11-25 09:00', 1, '2026-11-25 09:00', NULL),
  (43, 'L', 'SHLDR', 56.0, '2026-11-25 09:00', 1, '2026-11-25 09:00', NULL),
  (43, 'L', 'CHEST', 68.0, '2026-11-25 09:00', 1, '2026-11-25 09:00', NULL),
  (43, 'L', 'SLV', 64.0, '2026-11-25 09:00', 1, '2026-11-25 09:00', NULL);

INSERT INTO product_image (product_id, image_sequence, image_url, color_code, created_at, created_by, updated_at, updated_by) VALUES
  (43, 1, '/shop/img/T43_1.jpg', NULL, '2026-11-25 09:00', 1, '2026-11-25 09:00', NULL),
  (43, 2, '/shop/img/T43_2.jpg', NULL, '2026-11-25 09:00', 1, '2026-11-25 09:00', NULL),
  (43, 3, '/shop/img/T43_3.jpg', NULL, '2026-11-25 09:00', 1, '2026-11-25 09:00', NULL),
  (43, 4, '/shop/img/T43_4.jpg', NULL, '2026-11-25 09:00', 1, '2026-11-25 09:00', NULL),
  (43, 5, '/shop/img/T43_5.jpg', NULL, '2026-11-25 09:00', 1, '2026-11-25 09:00', NULL),
  (43, 6, '/shop/img/T43_6.jpg', NULL, '2026-11-25 09:00', 1, '2026-11-25 09:00', NULL),
  (43, 7, '/shop/img/T43_7.jpg', NULL, '2026-11-25 09:00', 1, '2026-11-25 09:00', NULL),
  (43, 8, '/shop/img/T43_8.jpg', NULL, '2026-11-25 09:00', 1, '2026-11-25 09:00', NULL),
  (43, 9, '/shop/img/T43_9.jpg', NULL, '2026-11-25 09:00', 1, '2026-11-25 09:00', NULL),
  (43, 10, '/shop/img/T43_10.jpg', NULL, '2026-11-25 09:00', 1, '2026-11-25 09:00', NULL),
  (43, 11, '/shop/img/T43_11.jpg', NULL, '2026-11-25 09:00', 1, '2026-11-25 09:00', NULL),
  (43, 12, '/shop/img/T43_12.jpg', NULL, '2026-11-25 09:00', 1, '2026-11-25 09:00', NULL),
  (43, 13, '/shop/img/T43_13.jpg', NULL, '2026-11-25 09:00', 1, '2026-11-25 09:00', NULL),
  (43, 14, '/shop/img/T43_14.jpg', NULL, '2026-11-25 09:00', 1, '2026-11-25 09:00', NULL);
