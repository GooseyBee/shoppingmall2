-- V28 상품 사진(사용자 2026-12-21: "무료사진 찾아서 앤더슨벨과 가장 유사한 사진들로 채워줘").
-- Unsplash 무료 사진(Unsplash License: 상업 사용 가능, 출처 표시 의무 없음). 파일은 static/shop/img, 출처는 docs/구현/사진_출처.md
-- 사진 속 옷은 실제 상품과 다를 수 있음(예시 화면용).

UPDATE product_image SET image_url = '/shop/img/T1_1.jpg', updated_at = '2026-12-21 09:00', updated_by = 1 WHERE product_id = 1 AND image_sequence = 1;
UPDATE product_image SET image_url = '/shop/img/T2_1.jpg', updated_at = '2026-12-21 09:00', updated_by = 1 WHERE product_id = 2 AND image_sequence = 1;
UPDATE product_image SET image_url = '/shop/img/T3_1.jpg', updated_at = '2026-12-21 09:00', updated_by = 1 WHERE product_id = 3 AND image_sequence = 1;
UPDATE product_image SET image_url = '/shop/img/T4_1.jpg', updated_at = '2026-12-21 09:00', updated_by = 1 WHERE product_id = 4 AND image_sequence = 1;
UPDATE product_image SET image_url = '/shop/img/T5_1.jpg', updated_at = '2026-12-21 09:00', updated_by = 1 WHERE product_id = 5 AND image_sequence = 1;
UPDATE product_image SET image_url = '/shop/img/T6_1.jpg', updated_at = '2026-12-21 09:00', updated_by = 1 WHERE product_id = 6 AND image_sequence = 1;
UPDATE product_image SET image_url = '/shop/img/T7_1.jpg', updated_at = '2026-12-21 09:00', updated_by = 1 WHERE product_id = 7 AND image_sequence = 1;
UPDATE product_image SET image_url = '/shop/img/T8_1.jpg', updated_at = '2026-12-21 09:00', updated_by = 1 WHERE product_id = 8 AND image_sequence = 1;

INSERT INTO product_image (product_id, image_sequence, image_url, color_code, created_at, created_by, updated_at, updated_by) VALUES
  (11, 1, '/shop/img/T11_1.jpg', NULL, '2026-12-21 09:00', 1, '2026-12-21 09:00', NULL),
  (12, 1, '/shop/img/T12_1.jpg', NULL, '2026-12-21 09:00', 1, '2026-12-21 09:00', NULL),
  (13, 1, '/shop/img/T13_1.jpg', NULL, '2026-12-21 09:00', 1, '2026-12-21 09:00', NULL),
  (14, 1, '/shop/img/T14_1.jpg', NULL, '2026-12-21 09:00', 1, '2026-12-21 09:00', NULL),
  (15, 1, '/shop/img/T15_1.jpg', NULL, '2026-12-21 09:00', 1, '2026-12-21 09:00', NULL),
  (16, 1, '/shop/img/T16_1.jpg', NULL, '2026-12-21 09:00', 1, '2026-12-21 09:00', NULL),
  (17, 1, '/shop/img/T17_1.jpg', NULL, '2026-12-21 09:00', 1, '2026-12-21 09:00', NULL),
  (18, 1, '/shop/img/T18_1.jpg', NULL, '2026-12-21 09:00', 1, '2026-12-21 09:00', NULL),
  (19, 1, '/shop/img/T19_1.jpg', NULL, '2026-12-21 09:00', 1, '2026-12-21 09:00', NULL),
  (20, 1, '/shop/img/T20_1.jpg', NULL, '2026-12-21 09:00', 1, '2026-12-21 09:00', NULL),
  (21, 1, '/shop/img/T21_1.jpg', NULL, '2026-12-21 09:00', 1, '2026-12-21 09:00', NULL),
  (22, 1, '/shop/img/T22_1.jpg', NULL, '2026-12-21 09:00', 1, '2026-12-21 09:00', NULL),
  (23, 1, '/shop/img/T23_1.jpg', NULL, '2026-12-21 09:00', 1, '2026-12-21 09:00', NULL),
  (24, 1, '/shop/img/T24_1.jpg', NULL, '2026-12-21 09:00', 1, '2026-12-21 09:00', NULL),
  (25, 1, '/shop/img/T25_1.jpg', NULL, '2026-12-21 09:00', 1, '2026-12-21 09:00', NULL),
  (26, 1, '/shop/img/T26_1.jpg', NULL, '2026-12-21 09:00', 1, '2026-12-21 09:00', NULL),
  (27, 1, '/shop/img/T27_1.jpg', NULL, '2026-12-21 09:00', 1, '2026-12-21 09:00', NULL),
  (28, 1, '/shop/img/T28_1.jpg', NULL, '2026-12-21 09:00', 1, '2026-12-21 09:00', NULL),
  (29, 1, '/shop/img/T29_1.jpg', NULL, '2026-12-21 09:00', 1, '2026-12-21 09:00', NULL),
  (30, 1, '/shop/img/T30_1.jpg', NULL, '2026-12-21 09:00', 1, '2026-12-21 09:00', NULL),
  (31, 1, '/shop/img/T31_1.jpg', NULL, '2026-12-21 09:00', 1, '2026-12-21 09:00', NULL),
  (32, 1, '/shop/img/T32_1.jpg', NULL, '2026-12-21 09:00', 1, '2026-12-21 09:00', NULL),
  (33, 1, '/shop/img/T33_1.jpg', NULL, '2026-12-21 09:00', 1, '2026-12-21 09:00', NULL),
  (34, 1, '/shop/img/T34_1.jpg', NULL, '2026-12-21 09:00', 1, '2026-12-21 09:00', NULL),
  (35, 1, '/shop/img/T35_1.jpg', NULL, '2026-12-21 09:00', 1, '2026-12-21 09:00', NULL),
  (36, 1, '/shop/img/T36_1.jpg', NULL, '2026-12-21 09:00', 1, '2026-12-21 09:00', NULL),
  (37, 1, '/shop/img/T37_1.jpg', NULL, '2026-12-21 09:00', 1, '2026-12-21 09:00', NULL),
  (38, 1, '/shop/img/T38_1.jpg', NULL, '2026-12-21 09:00', 1, '2026-12-21 09:00', NULL),
  (39, 1, '/shop/img/T39_1.jpg', NULL, '2026-12-21 09:00', 1, '2026-12-21 09:00', NULL),
  (40, 1, '/shop/img/T40_1.jpg', NULL, '2026-12-21 09:00', 1, '2026-12-21 09:00', NULL),
  (41, 1, '/shop/img/T41_1.jpg', NULL, '2026-12-21 09:00', 1, '2026-12-21 09:00', NULL),
  (42, 1, '/shop/img/T42_1.jpg', NULL, '2026-12-21 09:00', 1, '2026-12-21 09:00', NULL);
