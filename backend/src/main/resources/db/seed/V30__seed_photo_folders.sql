-- V30 상품 사진을 상품별 폴더로(사용자 2026-12-21 "상품별로 폴더를 만들건데" → "ㅇ"). 사용자가 T43_1~14.jpg를 img/T43/ 폴더로 옮김
UPDATE product_image SET image_url = CONCAT('/shop/img/T43/T43_', image_sequence, '.jpg'), updated_at = '2026-12-21 15:45', updated_by = 1
 WHERE product_id = 43;
