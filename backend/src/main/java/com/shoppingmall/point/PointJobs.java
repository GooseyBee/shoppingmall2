package com.shoppingmall.point;

import java.time.LocalDateTime;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.shoppingmall.common.JobSteps;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** 적립금 3년 소멸: 하루 한 번(조건 293, D320). 시각은 다른 새벽 일과 겹치지 않게 ◆ */
@Slf4j
@Component
@RequiredArgsConstructor
public class PointJobs {

    private final PointService points;
    private final JobSteps steps;

    @Scheduled(cron = "0 40 4 * * *", zone = "Asia/Seoul")
    public int expireOld() {
        LocalDateTime now = LocalDateTime.now().withNano(0);
        int n = steps.each("적립금 소멸", points.expireTargets(now), id -> points.expireIfOld(id, now));
        if (n > 0) log.info("적립금 소멸: 회원 {}명", n);
        return n;
    }
}
