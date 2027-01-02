package com.shoppingmall.agent;

import static com.shoppingmall.agent.Operations.*;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import com.shoppingmall.admin.AdminPrincipal;
import lombok.RequiredArgsConstructor;

/**
 * 운영 점검을 사람이 누르지 않아도 정해진 간격으로 돌려, 가장 최근 결과를 메모리에 들고 있는 곳.
 * 읽기만 함: DB에 아무것도 쓰지 않고(실행 기록 표에도 남기지 않음), 서버를 끄면 결과도 사라짐.
 * 도는 것은 대상 없이 돌릴 수 있는 다섯 가지(거래 정합성·AI 보안 관제·AI 행동 감사·개인정보 보호·장애 원인 분석).
 * ◆ 간격 기본 5분: 보안 관제가 '최근 5분' 접속기록을 보므로 빈 구간이 없게 맞춤(operations.watch.every-millis로 바꿈)
 */
@Component
@RequiredArgsConstructor
class OpsWatch {
    static final List<Role> WATCHED = List.of(Role.RECONCILE, Role.SECURITY, Role.GOVERNANCE, Role.PRIVACY, Role.INCIDENT);
    static final int MAX_FINDINGS = 20;

    private final OperationalChecks checks;
    private final ToolAudit audit;
    private final OrderEvidence orders;
    private final PlatformTransactionManager manager;
    @Value("${operations.watch.enabled:true}") private boolean enabled;

    /** 점검 하나의 가장 최근 결과. status: OK(발견 없음)·FOUND(발견 있음)·ERROR(점검이 끝나지 못함) */
    record Result(Role role, LocalDateTime ranAt, String status, int count, List<Finding> findings, long millis, String scope) {}

    private final Map<Role, Result> latest = new ConcurrentHashMap<>();
    /** 발견(역할·코드·주문)이 처음 보인 시각. 다음 점검에서 사라지면 지움 */
    private final Map<String, LocalDateTime> firstSeen = new ConcurrentHashMap<>();

    /** 정해진 간격마다 다섯 점검을 한 번씩 돌림. 꺼 두면(operations.watch.enabled=false) 아무것도 하지 않음 */
    @Scheduled(initialDelayString = "${operations.watch.first-millis:20000}", fixedDelayString = "${operations.watch.every-millis:300000}")
    void tick() {
        if (enabled) runOnce(LocalDateTime.now());
    }

    /** 다섯 점검을 차례로 돌려 결과를 바꿔 넣음. 하나가 실패해도 나머지는 돎 */
    void runOnce(LocalDateTime now) {
        var seen = new HashSet<String>();
        for (Role role : WATCHED) {
            var result = run(role, now);
            latest.put(role, result);
            for (Finding f : result.findings) {
                String key = key(role, f);
                seen.add(key);
                firstSeen.putIfAbsent(key, now);
            }
        }
        firstSeen.keySet().retainAll(seen);
    }

    /** 점검 하나를 읽기 전용 트랜잭션에서 돌림 */
    private Result run(Role role, LocalDateTime now) {
        long start = System.nanoTime();
        var report = new Report();
        Consumer<Report> work = switch (role) {
            case RECONCILE -> r -> orders.inspect(null, r);
            case SECURITY -> checks::security;
            case GOVERNANCE -> audit::run;
            case PRIVACY -> checks::lifecycle;
            case INCIDENT -> checks::incident;
            default -> throw new IllegalArgumentException(role.name());
        };
        String status;
        try {
            var tx = new TransactionTemplate(manager);
            tx.setReadOnly(true);
            tx.executeWithoutResult(s -> work.accept(report));
            status = report.findings.isEmpty() ? "OK" : "FOUND";
        } catch (RuntimeException e) {
            org.slf4j.LoggerFactory.getLogger(getClass()).warn("자동 점검 실패 {} {}", role, e.getClass().getSimpleName());
            report.findings.clear();
            status = "ERROR";
        }
        int count = report.findings.size();
        // 무엇을 얼마나 봤는지 한 줄(숫자만). 정합성은 검사한 주문 수, 보안은 읽은 접속 기록 수
        String scope = report.facts.get("검사 주문") instanceof Integer n ? "오늘 주문 " + n + "건 검사"
                : report.facts.get("접속 기록 수") instanceof Integer n ? "최근 접속 기록 " + n + "줄 검사" : null;
        return new Result(role, now, status, count, List.copyOf(report.findings.subList(0, Math.min(count, MAX_FINDINGS))),
                (System.nanoTime() - start) / 1_000_000, "ERROR".equals(status) ? null : scope);
    }

    private static String key(Role role, Finding f) {
        return role + "|" + f.code() + "|" + f.orderId();
    }

    /**
     * 이 관리자가 볼 수 있는 점검만 골라 화면·도우미에 줄 모양으로 돌려줌. 발견은 점검마다 가장 많이 limit개.
     * 아직 한 번도 돌지 않은 점검은 status가 WAITING
     */
    List<Map<String, Object>> view(AdminPrincipal user, boolean prod, int limit) {
        var out = new ArrayList<Map<String, Object>>();
        for (Role role : WATCHED) {
            if (!role.allowed(user, prod)) continue;
            var m = new LinkedHashMap<String, Object>();
            m.put("code", role.name());
            m.put("name", role.title);
            var r = latest.get(role);
            if (r == null) {
                m.put("status", "WAITING");
                out.add(m);
                continue;
            }
            m.put("status", r.status);
            m.put("ranAt", r.ranAt.toString());
            m.put("millis", r.millis);
            m.put("count", r.count);
            m.put("scope", r.scope);
            m.put("findings", r.findings.stream().limit(limit).map(f -> {
                var x = new LinkedHashMap<String, Object>();
                x.put("finding", f.code());
                x.put("severity", f.severity());
                x.put("orderId", f.orderId());
                x.put("evidence", f.evidence());
                x.put("advice", f.advice());
                var since = firstSeen.get(key(role, f));
                x.put("firstSeen", since == null ? null : since.toString());
                return x;
            }).toList());
            out.add(m);
        }
        return out;
    }

    /** 켜져 있는지 */
    boolean enabled() { return enabled; }
}
