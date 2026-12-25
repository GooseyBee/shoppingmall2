package com.shoppingmall.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;
import com.shoppingmall.admin.service.Totp;

/** 내려받기(권한 메뉴 × DOWNLOAD, D277·D278): 권한이 있어야 받음, 목록 조건 그대로 모든 쪽, 접속기록에 DOWNLOAD·조건·줄 수 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DownloadFlowTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;

    MockHttpSession admin;

    /** 관리자 세션으로 요청을 보내고, 세션이 새로 바뀌었으면 그것으로 갈아 끼운다. json이 있으면 본문으로 붙인다. */
    ResultActions adm(MockHttpServletRequestBuilder b, String json) throws Exception {
        if (json != null) b.contentType(MediaType.APPLICATION_JSON).content(json);
        var r = mvc.perform(b.session(admin));
        if (r.andReturn().getRequest().getSession(false) instanceof MockHttpSession s) admin = s;
        return r;
    }

    /** 주어진 역할의 시험 관리자를 만들고 로그인·2단계 인증까지 마친다. */
    void login(String id, long role) throws Exception {
        jdbc.update("INSERT INTO admin (admin_login_identifier, admin_name, admin_password_hash, admin_password_changed_at, is_password_change_required) "
                + "VALUES (?, '내려받기시험', ?, NOW(), FALSE)", id, encoder.encode("Admin12345!"));
        jdbc.update("INSERT INTO admin_role_assignment (admin_id, admin_role_id) VALUES (LAST_INSERT_ID(), ?)", role);
        admin = new MockHttpSession();
        adm(post("/api/admin/auth/login"), "{\"loginId\":\"" + id + "\",\"password\":\"Admin12345!\"}").andExpect(status().isOk());
        String secret = JsonPath.read(adm(get("/api/admin/auth/two-factor/setup"), null).andReturn().getResponse().getContentAsString(), "$.secret");
        adm(post("/api/admin/auth/two-factor"), "{\"code\":\"" + Totp.code(secret, Totp.step(Instant.now().getEpochSecond())) + "\"}")
                .andExpect(jsonPath("$.next").value("DONE"));
    }

    /** 내려받은 응답 본문을 UTF-8 글자(CSV)로 바꾼다. */
    String csv(ResultActions r) throws Exception {
        return new String(r.andReturn().getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }

    /** 관리자 접속 기록의 가장 최근 한 줄(작업·메뉴·조건·줄 수·거절 여부·사유)을 읽어 온다. */
    Map<String, Object> lastLog() {
        return jdbc.queryForMap("SELECT admin_task_code, admin_menu_code, lookup_condition_content, target_quantity, is_access_denied, view_reason "
                + "FROM admin_access_log ORDER BY admin_access_log_id DESC LIMIT 1");
    }

    /**
     * 전체 관리자는 사유를 적어야 회원을 내려받을 수 있고, 목록 조건 그대로 쪽 나눔 없이 모두 받으며
     * 접속 기록에 DOWNLOAD·조건·줄 수·사유가 남는지 검사한다. 다른 메뉴 내려받기도 되는지 본다.
     */
    @Test
    void 전체관리자는_회원을_조건_그대로_모든_쪽_내려받고_접속기록에_남는다() throws Exception {
        login("downadm01", 1);
        int total = jdbc.queryForObject("SELECT COUNT(*) FROM member", Integer.class);
        // ★4: 사유가 없으면 내려받지 못함(고시 제8조 2항)
        adm(get("/api/admin/members/download"), null).andExpect(status().isBadRequest());
        adm(get("/api/admin/members/download").param("reason", "  "), null).andExpect(status().isBadRequest());
        String body = csv(adm(get("/api/admin/members/download").param("reason", "월말 회원 점검"), null).andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("attachment"))));
        assertThat(body).startsWith("\uFEFF회원번호,로그인,등급,상태,가입일시,마지막 로그인,주문 수\r\n");
        assertThat(body.split("\r\n")).hasSize(total + 1);   // 쪽 나눔(50줄) 없이 모두
        assertThat(body).doesNotContain("member_name");
        var log = lastLog();
        assertThat(log.get("admin_task_code")).isEqualTo("DOWNLOAD");
        assertThat(log.get("admin_menu_code")).isEqualTo("MEMBER");
        assertThat(((Number) log.get("target_quantity")).intValue()).isEqualTo(total);
        assertThat((String) log.get("lookup_condition_content")).startsWith("회원 내려받기");
        assertThat(log.get("view_reason")).isEqualTo("월말 회원 점검");

        String one = csv(adm(get("/api/admin/members/download?loginId=user05").param("reason", "월말 회원 점검"), null).andExpect(status().isOk()));
        assertThat(one.split("\r\n")).hasSize(2);
        assertThat(one).contains("user05");
        assertThat((String) lastLog().get("lookup_condition_content")).isEqualTo("회원 내려받기 아이디 user05");

        String orders = csv(adm(get("/api/admin/orders/download").param("reason", "월말 회원 점검"), null).andExpect(status().isOk()));
        assertThat(orders.split("\r\n")).hasSize(jdbc.queryForObject("SELECT COUNT(*) FROM orders", Integer.class) + 1);
        for (String path : new String[] {"products", "stock", "deliveries", "returns", "refunds"})
            adm(get("/api/admin/" + path + "/download").param("reason", "월말 회원 점검"), null).andExpect(status().isOk());
    }

    /** 보기 권한만 있는 관리자는 내려받지 못하고 거절 기록이 남으며, 내려받기 권한이 있는 역할은 받을 수 있는지 검사한다. */
    @Test
    void 보기_권한만_있으면_내려받지_못하고_거절이_남는다() throws Exception {
        login("downadm02", 3);   // 상담: 회원 보기는 있고 회원 내려받기(32)는 없음
        adm(get("/api/admin/members"), null).andExpect(status().isOk());
        adm(get("/api/admin/members/download"), null).andExpect(status().isForbidden());
        var log = lastLog();
        assertThat(log.get("admin_task_code")).isEqualTo("DOWNLOAD");
        assertThat(log.get("is_access_denied")).isIn(true, 1, 1L);

        login("downadm03", 4);   // 출고: 배송 내려받기(24) 있음
        adm(get("/api/admin/deliveries/download").param("reason", "월말 회원 점검"), null).andExpect(status().isOk());
    }

    /** CSV 칸이 수식(=)으로 시작하면 엑셀이 실행하지 않게 앞에 '를 붙이고, 쉼표가 있으면 따옴표로 감싸는지 검사한다. */
    @Test
    void 글자_칸이_수식으로_시작하면_엑셀이_실행하지_않게_막는다() {
        assertThat(com.shoppingmall.common.web.Csv.cell("=HYPERLINK(\"x\")")).isEqualTo("\"'=HYPERLINK(\"\"x\"\")\"");
        assertThat(com.shoppingmall.common.web.Csv.cell("가, 나")).isEqualTo("\"가, 나\"");
        assertThat(com.shoppingmall.common.web.Csv.cell(-3)).isEqualTo("-3");
    }
}
