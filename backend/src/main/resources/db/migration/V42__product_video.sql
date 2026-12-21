-- V42 상품 동영상 칸(D311). 이미지 줄에 넣어 두었던 영상(.mp4)을 옮기고 그 줄을 뺀다. 1번(대표 이미지)은 건드리지 않음
ALTER TABLE product ADD COLUMN product_video_url VARCHAR(500) NULL COMMENT '상품동영상URL: 상품 동영상 파일의 주소. 상품마다 많아야 1개이며, 있으면 상세 화면에서 사진보다 먼저 보여 준다. 목록은 지금처럼 이미지순번 1번 사진을 쓴다. 비어 있으면 동영상이 없음(D311)' AFTER product_description;
UPDATE product p JOIN (SELECT product_id, MIN(image_sequence) AS seq FROM product_image WHERE image_url LIKE '%.mp4' AND image_sequence > 1 GROUP BY product_id) v USING (product_id)
  JOIN product_image i ON i.product_id = v.product_id AND i.image_sequence = v.seq
SET p.product_video_url = i.image_url;
DELETE i FROM product_image i JOIN product p ON p.product_id = i.product_id AND p.product_video_url = i.image_url WHERE i.image_sequence > 1;
