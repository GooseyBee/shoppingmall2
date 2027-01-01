package com.shoppingmall.stats;

import java.io.IOException;
import java.io.PrintWriter;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.shoppingmall.admin.AdminApi;
import com.shoppingmall.admin.Menu;
import com.shoppingmall.admin.Task;
import com.shoppingmall.common.web.ApiException;

import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.json.JsonMapper;

/**
 * 관제 화면의 실시간 길(◆ 2027-01-01). 권한은 매출 숫자가 나오므로 결제 보기.
 * - GET /api/admin/stats/live: 지금 한 장(화면이 5초마다 묻는 대비용)
 * - GET /api/admin/stats/live/stream: 1초마다 한 장씩 흘려보냄(text/event-stream). 5분 뒤 끊고 브라우저가 다시 이음.
 *   요청 스레드를 잡고 있으므로 동시에 4개까지만. 넘으면 429 → 화면은 5초 묻기로 돌아감.
 */
@RestController
@RequestMapping("/api/admin/stats")
@RequiredArgsConstructor
public class LiveStatsController {

    static final int MAX_STREAMS = 4;
    static final long STREAM_MILLIS = 5 * 60_000L;
    static final long EVERY_MILLIS = 1_000L;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final LiveStatsService live;
    private final AtomicInteger streams = new AtomicInteger();

    @GetMapping("/live")
    @AdminApi(menu = Menu.PAYMENT, task = Task.VIEW)
    public Map<String, Object> live() {
        return live.snapshot();
    }

    @GetMapping("/live/stream")
    @AdminApi(menu = Menu.PAYMENT, task = Task.VIEW)
    public void stream(HttpServletResponse res) throws IOException {
        if (streams.incrementAndGet() > MAX_STREAMS) {
            streams.decrementAndGet();
            throw new ApiException(org.springframework.http.HttpStatus.TOO_MANY_REQUESTS, "LIVE_STREAM_FULL", "실시간 연결이 가득 찼습니다. 잠시 뒤 다시 이어집니다");
        }
        try {
            res.setContentType("text/event-stream");
            res.setCharacterEncoding("UTF-8");
            res.setHeader("Cache-Control", "no-store");
            res.setHeader("X-Accel-Buffering", "no");
            PrintWriter w = res.getWriter();
            w.write("retry: 2000\n\n");
            long end = System.currentTimeMillis() + STREAM_MILLIS;
            while (System.currentTimeMillis() < end) {
                w.write("event: snapshot\ndata: " + JSON.writeValueAsString(live.snapshot()) + "\n\n");
                if (w.checkError()) return;     // 화면이 닫힘
                Thread.sleep(EVERY_MILLIS);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            streams.decrementAndGet();
        }
    }
}
