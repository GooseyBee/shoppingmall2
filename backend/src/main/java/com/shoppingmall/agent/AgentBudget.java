package com.shoppingmall.agent;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * 진짜 AI(Anthropic)에 쓴 돈을 적는 장부(◆ 2027-01-01, 사용자: "요금은 $10 이하로만").
 * 세 겹으로 막음: ① 모두 합쳐 $7(남는 $3는 장부가 틀렸을 때의 여유) ② 하루 한도(코드의 천장 $2, 설정 기본값은 application.yml의 $1) ③ 대화 하나 $0.15.
 * 돈은 1/1,000,000달러(micros) 정수로 셈. 장부는 파일 하나(DB 표를 만들지 않음 ◆)이고, 서버를 다시 켜도 누적이 남음.
 *
 * 막는 방식: 대화 한 차례를 시작하기 전에 "이 대화가 더 쓸 수 있는 최대치 + 마지막 요청 여유"를 먼저 잡아 파일에 적고(reserve),
 * 차례가 깨끗이 끝나면 실제 쓴 값으로 바꿈(settle). 서버가 도중에 꺼지거나 연결이 끊기면 잡아 둔 돈은 풀리지 않고 남아 한도에 계속 들어가며,
 * 나중에 실제 값을 다시 읽어(reconcile) 맞춤. 그래서 (쓴 돈 + 잡아 둔 돈)이 한도를 넘지 않음. (교차 검토 03의 지적을 반영)
 */
public class AgentBudget implements AutoCloseable {

    /** 코드에 박은 천장. 설정으로 낮출 수는 있어도 올릴 수는 없음 */
    public static final long HARD_TOTAL_MICROS = 7_000_000L;
    public static final long HARD_DAILY_MICROS = 2_000_000L;
    public static final long HARD_SESSION_MICROS = 150_000L;
    /**
     * Anthropic 세션 한도는 모델 요청과 요청 사이에서만 검사하므로 상한을 넘긴 마지막 요청 하나는 끝까지 감(안내 "Session budgets").
     * 그 몫으로 차례마다 2센트를 더 잡아 둠(Haiku 5.5 입력 20만 토큰어치).
     */
    public static final long LAST_REQUEST_ALLOWANCE_MICROS = 20_000L;
    static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
    static final int VERSION = 1;

    /** 대화 하나의 기록 */
    public static class SessionEntry {
        public String agentId;
        public long capMicros;
        public long spentMicros;
        public long heldMicros;     // 잡아 둔 돈(차례가 도는 중이거나, 깨끗이 끝나지 못해 아직 못 맞춘 돈)
        public String heldDay;      // 잡은 날(자정을 넘겨 끝나도 그날 쓴 것으로 적음)
        public boolean local;       // 연습용으로 도는 대화(처음부터, 또는 한도 때문에 넘어옴)
    }

    /** 장부 파일의 모양 */
    public static class Ledger {
        public int version;
        public long totalMicros;
        public Map<String, Long> days = new LinkedHashMap<>();
        public Map<String, SessionEntry> sessions = new LinkedHashMap<>();
    }

    /** 화면에 보여 줄 요약 */
    public record Snapshot(long totalMicros, long heldMicros, long totalLimitMicros, long todayMicros, long dailyLimitMicros,
                           long sessionLimitMicros, int realSessionCount, boolean blocked) { }

    private final Path file;
    private final long totalLimit, dailyLimit, sessionLimit;
    private final Supplier<LocalDate> today;
    private final ObjectMapper json = new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    private final Set<String> active = new HashSet<>();      // 지금 차례가 도는 대화(이 서버 안)
    private final Ledger ledger;
    private FileChannel lockChannel;
    private FileLock lock;

    public AgentBudget(Path file, long totalLimitMicros, long dailyLimitMicros, long sessionLimitMicros) {
        this(file, totalLimitMicros, dailyLimitMicros, sessionLimitMicros, () -> LocalDate.now(ZONE));
    }

    AgentBudget(Path file, long totalLimitMicros, long dailyLimitMicros, long sessionLimitMicros, Supplier<LocalDate> today) {
        this.file = file.toAbsolutePath();
        this.totalLimit = Math.max(0, Math.min(totalLimitMicros, HARD_TOTAL_MICROS));
        this.dailyLimit = Math.max(0, Math.min(dailyLimitMicros, HARD_DAILY_MICROS));
        this.sessionLimit = Math.max(0, Math.min(sessionLimitMicros, HARD_SESSION_MICROS));
        this.today = today;
        lockFile();
        try {
            this.ledger = load(this.file, json);
        } catch (RuntimeException e) {
            close();            // 못 읽었으면 잠금을 남기지 않음
            throw e;
        }
    }

    /** 같은 장부를 두 서버가 함께 쓰면 같은 잔액을 각자 쓰게 되므로, 서버 하나만 잡게 함. 이미 잡혀 있으면 켜지 않음 */
    private void lockFile() {
        try {
            if (file.getParent() != null) Files.createDirectories(file.getParent());
            lockChannel = FileChannel.open(file.resolveSibling(file.getFileName() + ".lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
            lock = lockChannel.tryLock();
        } catch (java.nio.channels.OverlappingFileLockException e) {
            lock = null;        // 같은 프로그램 안에서 이미 잡음
        } catch (Exception e) {
            throw new IllegalStateException("AI 요금 장부를 잠그지 못했습니다: " + file, e);
        }
        if (lock == null) throw new IllegalStateException("AI 요금 장부를 다른 서버가 쓰고 있습니다: " + file + " (진짜 AI는 서버 하나에서만 켭니다)");
    }

    /** 잠금을 풂(서버를 끌 때, 시험에서 '다시 켬'을 흉내 낼 때) */
    @Override
    public synchronized void close() {
        try {
            if (lock != null) lock.release();
            if (lockChannel != null) lockChannel.close();
        } catch (Exception ignored) {
            // 끄는 중이라 더 할 일이 없음
        }
        lock = null;
    }

    /**
     * 장부를 읽음. 파일이 있는데 못 읽거나 우리 장부 모양이 아니면(버전 없음) 서버를 켜지 않음: 빈 장부로 다시 시작하면 한도가 풀리므로.
     * 합계가 대화별 합보다 작으면 큰 쪽을 씀.
     */
    static Ledger load(Path file, ObjectMapper json) {
        if (!Files.exists(file)) {
            Ledger fresh = new Ledger();
            fresh.version = VERSION;
            return fresh;
        }
        Ledger l;
        try {
            l = json.readValue(file.toFile(), Ledger.class);
        } catch (Exception e) {
            throw new IllegalStateException("AI 요금 장부를 읽지 못했습니다: " + file + " (고치거나 옮긴 뒤 다시 켜 주세요)", e);
        }
        if (l == null || l.version != VERSION || l.sessions == null || l.days == null)
            throw new IllegalStateException("AI 요금 장부의 모양이 다릅니다(version " + VERSION + " 아님): " + file);
        long bySession = l.sessions.values().stream().mapToLong(e -> e.spentMicros).sum();
        l.totalMicros = Math.max(l.totalMicros, bySession);
        return l;
    }

    /** 잠그지 않고 읽기만 함(연습용 모드의 화면 표시용). 파일이 없으면 0 */
    public static Snapshot peek(Path file, long totalLimitMicros, long dailyLimitMicros, long sessionLimitMicros) {
        Ledger l = load(file.toAbsolutePath(), new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false));
        long held = l.sessions.values().stream().mapToLong(e -> e.heldMicros).sum();
        long total = Math.min(totalLimitMicros, HARD_TOTAL_MICROS), daily = Math.min(dailyLimitMicros, HARD_DAILY_MICROS);
        long todaySpent = l.days.getOrDefault(LocalDate.now(ZONE).toString(), 0L);
        return new Snapshot(l.totalMicros, held, total, todaySpent, daily, Math.min(sessionLimitMicros, HARD_SESSION_MICROS),
                (int) l.sessions.values().stream().filter(e -> e.capMicros > 0).count(),
                Math.min(total - l.totalMicros - held, daily - todaySpent - held) < 10_000 + LAST_REQUEST_ALLOWANCE_MICROS);
    }

    /** 임시 파일에 쓴 뒤 이름을 바꿈(쓰다 꺼져도 장부가 반쯤 쓰인 채 남지 않게). 못 쓰면 예외 → 부른 쪽이 진짜 호출을 하지 않음 */
    private void save() {
        if (lock == null) throw new IllegalStateException("닫힌 장부에는 쓰지 않습니다");
        try {
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            json.writerWithDefaultPrettyPrinter().writeValue(tmp.toFile(), ledger);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception e) {
            throw new IllegalStateException("AI 요금 장부를 쓰지 못했습니다: " + file, e);
        }
    }

    private long heldSum() {
        return ledger.sessions.values().stream().mapToLong(e -> e.heldMicros).sum();
    }

    private long heldOn(String day) {
        return ledger.sessions.values().stream().filter(e -> day.equals(e.heldDay)).mapToLong(e -> e.heldMicros).sum();
    }

    private long todaySpent() {
        return ledger.days.getOrDefault(today.get().toString(), 0L);
    }

    /** 지금 더 잡을 수 있는 돈(전체·하루 한도 가운데 적게 남은 쪽). 잡아 둔 돈은 쓴 돈처럼 셈 */
    private long room() {
        String day = today.get().toString();
        return Math.max(0, Math.min(totalLimit - ledger.totalMicros - heldSum(), dailyLimit - todaySpent() - heldOn(day)));
    }

    /**
     * 새 대화를 진짜로 열어도 되는지 보고, 되면 그 대화의 상한(센트, Anthropic 세션 한도로 보낼 값)을 돌려줌. 안 되면 0.
     * 마지막 요청 여유까지 들어갈 자리가 있어야 함. 상한은 1센트 단위로 내림.
     */
    public synchronized long capCentsForNewSession() {
        long cap = Math.min(sessionLimit, room() - LAST_REQUEST_ALLOWANCE_MICROS);
        return Math.max(0, cap / 10_000);
    }

    /** 진짜로 연 대화를 장부에 적음 */
    public synchronized void register(String sessionId, String agentId, long capCents) {
        SessionEntry e = new SessionEntry();
        e.agentId = agentId;
        e.capMicros = capCents * 10_000;
        ledger.sessions.put(sessionId, e);
        save();
    }

    /** 처음부터 연습용으로 연 대화를 적음(서버를 다시 켜도 손님용·관리자용을 잃지 않게). 돈은 0 */
    public synchronized void registerLocal(String sessionId, String agentId) {
        SessionEntry e = new SessionEntry();
        e.agentId = agentId;
        e.local = true;
        ledger.sessions.put(sessionId, e);
        save();
    }

    /** 연습용으로 도는 대화인지(장부에 없는 대화는 진짜가 아니므로 true) */
    public synchronized boolean isLocal(String sessionId) {
        SessionEntry e = ledger.sessions.get(sessionId);
        return e == null || e.local;
    }

    /** 진짜로 열었던 대화인지(지금은 연습용으로 넘어갔더라도) */
    public synchronized boolean wasReal(String sessionId) {
        SessionEntry e = ledger.sessions.get(sessionId);
        return e != null && e.capMicros > 0;
    }

    public synchronized String agentIdOf(String sessionId) {
        SessionEntry e = ledger.sessions.get(sessionId);
        return e == null ? null : e.agentId;
    }

    /** 지금 이 대화의 차례가 진짜 쪽에서 도는 중인지(보내기 메서드가 장부를 거치지 않고 나가는 것을 막는 데 씀) */
    public synchronized boolean isActive(String sessionId) {
        return active.contains(sessionId);
    }

    /** 이 대화를 연습용으로 넘김(되돌아오지 않음) */
    public synchronized void switchToLocal(String sessionId) {
        SessionEntry e = ledger.sessions.get(sessionId);
        if (e == null || e.local) return;
        e.local = true;
        save();
    }

    /**
     * 대화 한 차례를 시작하기 전: 이 대화가 더 쓸 수 있는 최대치(상한 − 이미 쓴 돈) + 마지막 요청 여유를 잡아 파일에 적음.
     * 잡을 수 없으면(이 대화 상한에 닿음, 전체·하루 한도) 이 대화를 연습용으로 넘기고 false.
     * 같은 대화의 차례가 이미 도는 중이면 예외(한 대화의 차례는 하나씩만).
     */
    public synchronized boolean reserve(String sessionId) {
        SessionEntry e = ledger.sessions.get(sessionId);
        if (e == null || e.local) return false;
        if (active.contains(sessionId)) throw new IllegalStateException("이 대화의 차례가 이미 진행 중입니다: " + sessionId);
        long cap = Math.min(e.capMicros, sessionLimit);        // 설정을 낮춘 뒤에는 낮춘 값으로
        long headroom = cap - e.spentMicros;
        long need = headroom + LAST_REQUEST_ALLOWANCE_MICROS;
        if (e.heldMicros == 0) {                                // 앞 차례가 못 맞춘 돈이 남아 있으면 그만큼은 이미 잡혀 있음
            if (headroom <= 0 || need > room()) {
                e.local = true;
                save();
                return false;
            }
            e.heldMicros = need;
            e.heldDay = today.get().toString();
            save();
        } else if (headroom <= 0) {
            e.local = true;
            save();
            return false;
        }
        active.add(sessionId);
        return true;
    }

    /**
     * 차례가 끝난 뒤. clean = 대화가 멈춘 것을 확인하고 끝났는가(도중에 끊겼으면 false).
     * reportedMicros = 이 대화가 지금까지 쓴 돈(Anthropic이 알려 준 누적값), 모르면 null.
     * - 깨끗이 끝났고 값을 알면: 그 값으로 적고 잡아 둔 돈을 풂.
     * - 끊겼거나 값을 모르면: 아는 만큼만 적고 잡아 둔 돈은 그대로 둠(한도에는 계속 들어감). 나중에 reconcile이 실제 값으로 맞춤.
     */
    public synchronized void settle(String sessionId, Long reportedMicros, boolean clean) {
        active.remove(sessionId);
        SessionEntry e = ledger.sessions.get(sessionId);
        if (e == null) return;
        String day = e.heldDay != null ? e.heldDay : today.get().toString();
        if (reportedMicros == null) clean = false;
        long now = reportedMicros != null ? reportedMicros : e.spentMicros;
        long delta = Math.max(0, now - e.spentMicros);          // 누적값은 줄지 않는다고 보고, 줄어 보이면 그대로 둠
        e.spentMicros += delta;
        ledger.totalMicros += delta;
        if (delta > 0) ledger.days.merge(day, delta, Long::sum);
        if (clean) {
            e.heldMicros = 0;
            e.heldDay = null;
        } else {
            e.heldMicros = Math.max(0, e.heldMicros - delta);   // 적은 만큼은 잡아 둔 돈에서 뺌(두 번 세지 않게)
        }
        save();
    }

    /** 못 맞춘 돈이 남은 대화 번호(지금 도는 차례는 빼고) */
    public synchronized List<String> unsettled() {
        return ledger.sessions.entrySet().stream().filter(x -> x.getValue().heldMicros > 0 && !active.contains(x.getKey()))
                .map(Map.Entry::getKey).toList();
    }

    /**
     * 못 맞춘 대화들의 실제 값을 다시 읽어 맞춤(서버를 켤 때, 새 대화를 열기 전).
     * read가 값을 돌려주면서 그 대화가 멈춰 있다고 하면(idle) 잡아 둔 돈을 풀고, 아니면 그대로 둠.
     */
    public void reconcile(Function<String, Reading> read) {
        for (String id : unsettled()) {
            Reading r;
            try {
                r = read.apply(id);
            } catch (RuntimeException ex) {
                continue;                                       // 못 읽으면 잡아 둔 채로 둠
            }
            if (r == null) continue;
            synchronized (this) {
                if (active.contains(id)) continue;
                settle(id, r.spentMicros(), r.stopped() && r.spentMicros() != null);
            }
        }
    }

    /** reconcile이 읽어 온 값: 지금까지 쓴 돈(모르면 null)과, 대화가 멈춰 있는지 */
    public record Reading(Long spentMicros, boolean stopped) { }

    public synchronized Snapshot snapshot() {
        return new Snapshot(ledger.totalMicros, heldSum(), totalLimit, todaySpent(), dailyLimit, sessionLimit,
                (int) ledger.sessions.values().stream().filter(e -> e.capMicros > 0).count(), capCentsForNewSession() < 1);
    }
}
