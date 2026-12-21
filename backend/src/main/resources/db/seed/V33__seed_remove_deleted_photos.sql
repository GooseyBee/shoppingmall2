-- V33 지운 사진 주소 정리(사용자 2026-12-21 "ㅇ": 상품 1~42번에 남은 옛 사진 주소를 지울까요? → 예).
-- 사진 파일(Unsplash 40장)은 사용자가 지움. 상품 1~8은 V28이 바꾸기 전 설계 예시 주소(V2)로 되돌리고, 11~42는 V28이 넣은 줄을 뺌.
-- 화면은 '/'로 시작하는 주소만 열어 보므로 예시 주소(img.example.com)는 옷 그림으로 보임
UPDATE product_image SET image_url = CONCAT('https://img.example.com/products/T', product_id, '_1.jpg'), updated_at = '2026-12-21 16:20', updated_by = 1
 WHERE product_id BETWEEN 1 AND 8 AND image_sequence = 1 AND image_url = CONCAT('/shop/img/T', product_id, '_1.jpg');
DELETE FROM product_image WHERE product_id BETWEEN 11 AND 42 AND image_url = CONCAT('/shop/img/T', product_id, '_1.jpg');
