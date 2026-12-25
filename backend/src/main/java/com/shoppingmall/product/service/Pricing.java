package com.shoppingmall.product.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 가격 계산(D4, D20, product_price_history).
 * - 할인 방법 NONE: 할인가 = 정상가
 * - RATE: 정상가 × (100 − 할인율) / 100 을 10원 단위로 버림(5-2 ★4 사용자 결정 2026-12-13: '원 단위 절사' = 10원 단위 버림)
 * - PRICE: 지정 할인가
 * - 화면 할인율 = (정상가 − 할인가) / 정상가 × 100 반올림(D4)
 */
public final class Pricing {

    /** 계산 도구만 모은 클래스라 객체를 만들지 못하게 막음 */
    private Pricing() {
    }

    /** 계산한 가격: 정상가·할인가·화면 할인율·할인방법 */
    public record Price(int normalPrice, int salePrice, int discountRate, String discountMethodCode) {
    }

    /** 정상가와 할인방법(NONE·RATE·PRICE)·할인율·지정 할인가로 할인가와 화면 할인율을 계산해 돌려줌 */
    public static Price of(int normalPrice, String method, Integer rate, Integer discountPrice) {
        int sale = switch (method) {
            case "RATE" -> (int) ((long) normalPrice * (100 - rate) / 1000 * 10);
            case "PRICE" -> discountPrice;
            default -> normalPrice;
        };
        int shownRate = BigDecimal.valueOf((long) (normalPrice - sale) * 100)
                .divide(BigDecimal.valueOf(normalPrice), 0, RoundingMode.HALF_UP).intValue();
        return new Price(normalPrice, sale, shownRate, method);
    }
}
