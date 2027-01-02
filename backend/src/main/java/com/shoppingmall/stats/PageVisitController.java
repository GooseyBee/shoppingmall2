package com.shoppingmall.stats;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import lombok.RequiredArgsConstructor;

/**
 * 손님 화면이 떠날 때 부르는 길(◆ 2027-01-02). POST /api/visits {visit, page, from, dwellMillis, who}
 * 로그인 없이 받음(누구인지 남기지 않음). 모양이 안 맞는 값은 조용히 버리고 204. 본문이 없거나 JSON이 깨지면 공통 처리기가 400을 돌려줌.
 */
@RestController
@RequiredArgsConstructor
public class PageVisitController {

    /** 화면 하나를 떠날 때의 기록. visit = 탭마다 무작위 번호, page·from = 화면 이름(영문 소문자), dwellMillis = 머문 시간 */
    public record Visit(String visit, String page, String from, Long dwellMillis, String who) { }

    private final PageVisits visits;

    @PostMapping("/api/visits")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void add(@RequestBody Visit v) {
        visits.add(v.visit(), v.page(), v.from(), v.dwellMillis(), v.who(), System.currentTimeMillis());
    }
}
