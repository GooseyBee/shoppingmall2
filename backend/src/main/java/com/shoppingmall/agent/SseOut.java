package com.shoppingmall.agent;

import java.io.IOException;
import java.io.PrintWriter;
import java.util.Map;

import com.shoppingmall.common.web.ApiException;

import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.json.JsonMapper;

/**
 * 화면으로 흘려보내기(text/event-stream). 요청 스레드에서 바로 써서 로그인 세션·AdminGate가 그대로 동작함 ◆.
 * 브라우저는 EventSource 대신 fetch로 읽음(POST라서). Anthropic 키와 세션 번호는 화면으로 가지 않음
 */
@Slf4j
final class SseOut implements AgentService.Sink {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final PrintWriter w;

    /** 응답에 글을 쓰는 통로를 받아 둠(open으로만 만듦). */
    private SseOut(PrintWriter w) {
        this.w = w;
    }

    /** 응답을 text/event-stream으로 설정하고(저장·모아 두기 막음) 흘려보내기 통로를 만듦. */
    static SseOut open(HttpServletResponse res) throws IOException {
        res.setContentType("text/event-stream");
        res.setCharacterEncoding("UTF-8");
        res.setHeader("Cache-Control", "no-store");
        res.setHeader("X-Accel-Buffering", "no");   // 프록시가 모아 두지 않게
        return new SseOut(res.getWriter());
    }

    /** 이벤트 이름과 데이터(JSON)를 한 덩어리로 써서 바로 화면에 보냄. */
    @Override
    public void send(String event, Object data) {
        w.write("event: " + event + "\ndata: " + JSON.writeValueAsString(data) + "\n\n");
        w.flush();
    }

    /** 스트림 중에 난 오류도 화면에 한 줄로 알림(이미 200을 보냈으므로) */
    void run(Runnable work) {
        try {
            work.run();
        } catch (ApiException e) {
            send("error", Map.of("code", e.getCode(), "message", e.getMessage()));
        } catch (RuntimeException e) {
            log.error("AI 상담 스트림 실패", e);
            send("error", Map.of("code", "AGENT_FAILED", "message", "AI 상담 중 문제가 생겼습니다. 잠시 뒤 다시 시도해 주세요"));
        }
    }
}
