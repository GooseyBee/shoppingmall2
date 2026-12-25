package com.shoppingmall.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** 관리자 화면 허용 IP(ADM-06) */
class AllowedIpTest {

    /** 허용 IP를 비우면 모두 들어오고, 적으면 그 IP만(IPv6 줄임 표기 포함) 들어오며, IP가 아닌 값은 설정 오류가 나는지 검사한다. */
    @Test
    void 비우면_모두_적으면_그_IP만() {
        assertThat(new AdminWebConfig("").ipAllowed("198.51.100.7")).isTrue();
        var c = new AdminWebConfig("203.0.113.10, ::1");
        assertThat(c.ipAllowed("203.0.113.10")).isTrue();
        assertThat(c.ipAllowed("0:0:0:0:0:0:0:1")).isTrue();
        assertThat(c.ipAllowed("203.0.113.11")).isFalse();
        assertThatThrownBy(() -> new AdminWebConfig("my-office")).hasMessageContaining("IP 주소만");
    }
}
