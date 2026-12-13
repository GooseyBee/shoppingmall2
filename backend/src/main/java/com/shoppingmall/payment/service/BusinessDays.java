package com.shoppingmall.payment.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;

/**
 * 영업일 계산. 환불기한 = 취소·반품 받은 날 + 3영업일(환불 조건 150, RFD-08).
 * 쉬는 날 = 토·일(◆ 영업일의 보통 뜻) + 휴일 표(holiday: 공휴일·대체공휴일·회사휴무).
 */
@Service
@RequiredArgsConstructor
public class BusinessDays {

    private final JdbcTemplate jdbc;

    /** from의 날짜에서 n영업일 뒤의 같은 시각 */
    public LocalDateTime plus(LocalDateTime from, int n) {
        LocalDate d = from.toLocalDate();
        Set<LocalDate> holidays = new HashSet<>(jdbc.queryForList(
                "SELECT holiday_date FROM holiday WHERE holiday_date > ? AND holiday_date <= ?", LocalDate.class, d, d.plusDays(n * 3L + 30)));
        int added = 0;
        while (added < n) {
            d = d.plusDays(1);
            if (d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY && !holidays.contains(d)) added++;
        }
        return d.atTime(from.toLocalTime());
    }
}
