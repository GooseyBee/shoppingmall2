-- V31 사진 폴더·이름 T43 → P01 (사용자 2026-12-21 "T43를 P01로 바꿨어. 사진들 prefix도 P01로 다 바꿔")
UPDATE product_image SET image_url = CONCAT('/shop/img/P01/P01_', image_sequence, '.jpg'), updated_at = '2026-12-21 16:00', updated_by = 1
 WHERE product_id = 43;
