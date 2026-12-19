-- V18 예시 데이터: 취소한 송장의 사유(설계 예시 docs/generator/delivery_example.py, D299)
UPDATE delivery SET delivery_cancel_reason_content = '받는 분 주소를 잘못 골라 다시 뽑음' WHERE delivery_status_code = 'CANCELED';
