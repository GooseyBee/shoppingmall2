package com.shoppingmall.admin.service;

import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Map;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.admin.*;
import com.shoppingmall.common.crypto.CryptoService;
import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.member.service.Rules;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;

/**
 * 관리자 로그인(조건 252): 비밀번호 → 2단계 인증(처음이면 등록) → 비밀번호 변경 필요하면 변경.
 * 비밀번호와 인증번호 틀린 횟수를 합쳐 5번이면 30분 잠금(D262). 실패도 접속기록에 남긴다.
 */
@Service
@RequiredArgsConstructor
public class AdminAuthService {

    private static final String KEY = "LOGIN_ADMIN";

    /** 세션에 두는 것. stamp는 비밀번호·2단계 인증 값의 지문이라, 다른 관리자가 초기화하면 옛 로그인이 풀린다 */
    record Login(long adminId, String stamp, boolean passed, String newSecret) implements Serializable {
    }

    /** DB admin 표에서 읽은 관리자 한 명의 로그인 관련 값(아이디·비밀번호 해시·실패 횟수·잠금 시각·2단계 인증 값 등) */
    record Row(long id, String loginId, String name, String hash, boolean mustChange, String status, int failures,
               LocalDateTime lockedUntil, String secret, Long usedStep) {
    }

    /** 로그인 다음에 화면이 할 일: 2단계 인증 등록, 2단계 인증 번호 넣기, 비밀번호 변경, 끝 */
    public enum Next { SETUP_TWO_FACTOR, TWO_FACTOR, CHANGE_PASSWORD, DONE }

    private final JdbcTemplate jdbc;
    private final PasswordEncoder encoder;
    private final CryptoService crypto;
    private final AccessLog accessLog;
    private String dummyHash;

    /** false면 비밀번호만으로 로그인(테스트 기간용, 사용자 지시 2026-12-21). 설정 admin.two-factor-required */
    @Value("${admin.two-factor-required:true}")
    private boolean twoFactorRequired;

    /** 개발용: 이 번호를 넣으면 인증 앱 없이 2단계 인증을 통과(사용자 지시 2026-12-23 "일단 1234"). 비우면 꺼짐.
     *  설정 admin.two-factor-dev-code ← backend/.env의 ADMIN_TWO_FACTOR_DEV_CODE. 운영에서는 비워 둠 */
    @Value("${admin.two-factor-dev-code:}")
    private String devCode;

    /** 개발용 2단계 인증 번호(devCode)가 설정되어 있으면 true */
    private boolean devCodeOn() { return devCode != null && !devCode.isBlank(); }

    @Value("${admin.allowed-ips:}")
    private String allowedIps;

    /** 허용 IP를 채운 서버(운영)에서 개발용 번호가 켜져 있으면 서버를 켜지 않음(설계창 보안 점검 2026-12-23 제안 ◆).
     *  경고 로그만으로는 운영에 그대로 올라가 누구나 번호 하나로 통과할 수 있어서 */
    @jakarta.annotation.PostConstruct
    void checkDevCode() {
        if (!devCodeOn()) return;
        if (allowedIps != null && !allowedIps.isBlank())
            throw new IllegalStateException("ADMIN_ALLOWED_IPS가 있는 서버(운영)에서는 ADMIN_TWO_FACTOR_DEV_CODE를 비워야 합니다");
        org.slf4j.LoggerFactory.getLogger(AdminAuthService.class)
                .warn("관리자 2단계 인증 개발용 번호가 켜져 있음(ADMIN_TWO_FACTOR_DEV_CODE). 운영에서는 비울 것");
    }

    // ───────── 1. 비밀번호 ─────────

    /** 1단계: 아이디·비밀번호를 확인한다. 틀리면 실패 횟수를 늘리고, 맞으면 세션에 기록한 뒤 다음 할 일(Next)을 돌려준다 */
    @Transactional(noRollbackFor = ApiException.class)
    public Next login(String loginId, String password, HttpServletRequest req) {
        String id = Rules.trimToNull(loginId);
        Rules.check(id != null && id.length() <= 100, "INVALID_INPUT", "아이디를 입력해 주세요");
        dropSession(req);
        LocalDateTime now = now();
        Row a = find("a.admin_login_identifier = ?", id, true);
        if (a == null) {
            if (dummyHash == null) dummyHash = encoder.encode("dummy-password");
            encoder.matches(password == null ? "" : password, dummyHash);   // 응답 시간으로 아이디 유무를 못 알게
            accessLog.login(null, id, req.getRemoteAddr(), Task.LOGIN_FAIL);
            throw wrong();
        }
        checkLock(a, id, now, req);
        if (password == null || !encoder.matches(password, a.hash())) throw failed(a, now, req, wrong());
        if (!a.status().equals("ACTIVE")) {
            accessLog.login(a.id(), id, req.getRemoteAddr(), Task.LOGIN_FAIL);
            throw new ApiException(HttpStatus.FORBIDDEN, "ADMIN_SUSPENDED", "사용이 중지된 계정입니다. 전체 관리 관리자에게 문의해 주세요");
        }
        if (!twoFactorRequired) return succeed(a, now, null, req);
        // 실패 횟수는 여기서 0으로 하지 않음(2단계 인증까지 끝나야 로그인 성공)
        save(req, new Login(a.id(), stamp(a), false, a.secret() == null ? Totp.newSecret() : null));
        return a.secret() == null && !devCodeOn() ? Next.SETUP_TWO_FACTOR : Next.TWO_FACTOR;   // 개발용 번호가 켜져 있으면 QR 등록 없이 바로 번호 칸
    }

    // ───────── 2. 2단계 인증 ─────────

    /** 처음 등록할 때 인증 앱에 넣을 값. 등록이 끝나면 다시 볼 수 없다 */
    @Transactional(readOnly = true)
    public Map<String, String> setup(HttpServletRequest req) {
        Login s = session(req);
        if (s == null) throw loginRequired();
        Row a = find("a.admin_id = ?", s.adminId(), false);
        if (a == null || !stamp(a).equals(s.stamp())) throw loginRequired();
        if (s.newSecret() == null || a.secret() != null) throw ApiException.conflict("TWO_FACTOR_REGISTERED", "2단계 인증이 이미 등록되어 있습니다");
        String uri = "otpauth://totp/ShoppingmallAdmin:" + a.loginId() + "?secret=" + s.newSecret() + "&issuer=ShoppingmallAdmin";
        return Map.of("secret", s.newSecret(), "qrImage", QrImage.dataUri(uri));
    }

    /** 2단계: 인증 앱 번호(또는 개발용 번호)를 확인한다. 처음 등록이면 비밀 값을 암호화해 저장하고, 맞으면 로그인 성공 처리 */
    @Transactional(noRollbackFor = ApiException.class)
    public Next twoFactor(String code, HttpServletRequest req) {
        Login s = session(req);
        if (s == null || s.passed()) throw loginRequired();
        LocalDateTime now = now();
        Row a = find("a.admin_id = ?", s.adminId(), true);
        if (a == null || !a.status().equals("ACTIVE") || !stamp(a).equals(s.stamp())) {
            dropSession(req);
            throw loginRequired();
        }
        checkLock(a, a.loginId(), now, req);
        if (devCodeOn() && code != null && devCode.equals(code.trim())) return succeed(a, now, null, req);
        boolean setup = a.secret() == null;
        if (setup && devCodeOn()) throw failed(a, now, req, new ApiException(HttpStatus.UNAUTHORIZED, "TWO_FACTOR_FAILED", "인증번호가 맞지 않습니다"));
        String secret = setup ? s.newSecret() : crypto.decrypt(a.secret());
        long step = Totp.match(secret, code == null ? null : code.trim(), Instant.now().getEpochSecond(), a.usedStep() == null ? -1 : a.usedStep());
        if (step < 0) throw failed(a, now, req, new ApiException(HttpStatus.UNAUTHORIZED, "TWO_FACTOR_FAILED",
                "인증번호가 맞지 않습니다. 방금 쓴 번호라면 다음 번호가 나온 뒤 넣어 주세요"));
        if (setup) jdbc.update("UPDATE admin SET two_factor_secret = ?, two_factor_created_at = ? WHERE admin_id = ?", crypto.encrypt(secret), now, a.id());
        return succeed(a, now, step, req);
    }

    /** 로그인 성공: 실패 횟수 0, 마지막 로그인 시각, 접속기록. step이 null이면 2단계 인증 없이 들어온 것(테스트 기간) */
    private Next succeed(Row a, LocalDateTime now, Long step, HttpServletRequest req) {
        jdbc.update("UPDATE admin SET login_failure_count = 0, locked_until_at = NULL, last_login_at = ?, "
                + "two_factor_last_used_step = COALESCE(?, two_factor_last_used_step), "
                + "updated_at = ?, updated_by = NULL WHERE admin_id = ?", now, step, now, a.id());
        accessLog.login(a.id(), a.loginId(), req.getRemoteAddr(), Task.LOGIN);
        if (req.getSession(false) != null) req.changeSessionId();   // 비밀번호만으로 들어오면 앞에서 세션을 버려 새 세션이 생김
        save(req, new Login(a.id(), stamp(find("a.admin_id = ?", a.id(), true)), true, null));
        return a.mustChange() ? Next.CHANGE_PASSWORD : Next.DONE;
    }

    // ───────── 3. 첫 로그인 비밀번호 변경 ─────────

    /** 첫 로그인 때 받은 임시 비밀번호를 새 비밀번호로 바꾼다. 받은 비밀번호와 같으면 거절하고, 바꾼 일을 접속기록에 남긴다 */
    @Transactional
    public Next changePassword(String newPassword, HttpServletRequest req) {
        AdminPrincipal p = loggedIn(req);
        if (!p.passwordChangeRequired()) throw ApiException.conflict("CHANGE_NOT_REQUIRED", "지금은 비밀번호를 바꿀 수 없습니다");
        Rules.password(newPassword);
        Row a = find("a.admin_id = ?", p.adminId(), true);
        Rules.check(!encoder.matches(newPassword, a.hash()), "SAME_PASSWORD", "받은 비밀번호와 다른 비밀번호를 넣어 주세요");
        LocalDateTime now = now();
        jdbc.update("UPDATE admin SET admin_password_hash = ?, admin_password_changed_at = ?, is_password_change_required = FALSE, "
                + "updated_at = ?, updated_by = ? WHERE admin_id = ?", encoder.encode(newPassword), now, now, p.adminId(), p.adminId());
        accessLog.write(p.adminId(), p.loginId(), req.getRemoteAddr(), Task.EDIT, Menu.ADMIN, null, null, null, null, null, false);
        save(req, new Login(p.adminId(), stamp(find("a.admin_id = ?", p.adminId(), true)), true, null));
        return Next.DONE;
    }

    /** 로그아웃: 로그인을 끝낸 관리자면 접속기록에 남기고 세션을 버린다 */
    @Transactional
    public void logout(HttpServletRequest req) {
        Login s = session(req);
        if (s != null && s.passed()) {
            Row a = find("a.admin_id = ?", s.adminId(), false);
            accessLog.login(a.id(), a.loginId(), req.getRemoteAddr(), Task.LOGOUT);
        }
        dropSession(req);
    }

    // ───────── 요청마다 확인 ─────────

    /** 모두 끝낸 관리자만. 아니면 어디까지 했는지 알려 주는 오류 */
    public AdminPrincipal require(HttpServletRequest req) {
        AdminPrincipal p = loggedIn(req);
        if (p.passwordChangeRequired())
            throw new ApiException(HttpStatus.FORBIDDEN, "PASSWORD_CHANGE_REQUIRED", "비밀번호를 먼저 바꿔 주세요");
        return p;
    }

    /** 비밀번호·2단계 인증까지 끝낸 관리자를 돌려준다(비밀번호 변경 전이어도 됨). 계정이 중지됐거나 비밀번호가 초기화됐으면 세션을 버리고 오류 */
    public AdminPrincipal loggedIn(HttpServletRequest req) {
        Login s = session(req);
        if (s == null || !s.passed()) throw loginRequired();
        Row a = find("a.admin_id = ?", s.adminId(), false);
        if (a == null || !a.status().equals("ACTIVE") || !stamp(a).equals(s.stamp())) {   // 중지·초기화되면 바로 풀림
            dropSession(req);
            throw loginRequired();
        }
        return principal(a);
    }

    /** 요청 객체를 스레드 밖에 보관하지 않고 실행 시점의 세션과 역할을 다시 읽는다. */
    public java.util.function.Supplier<AdminPrincipal> forBackgroundWork(HttpServletRequest req) {
        HttpSession session = req.getSession(false);
        Login login = session(req);
        if (login == null || !login.passed()) throw loginRequired();
        return () -> {
            if (!login.equals(session.getAttribute(KEY))) throw loginRequired();
            Row a = find("a.admin_id = ?", login.adminId(), false);
            if (a == null || a.mustChange() || !a.status().equals("ACTIVE") || !stamp(a).equals(login.stamp()))
                throw loginRequired();
            return principal(a);
        };
    }

    /** 관리자가 맡은 역할 코드(FULL·PRODUCT·CS·SHIPPING) 목록. 화면에서 역할 색·바로 가기를 고를 때만 씀(권한 판단은 permissions) ◆ */
    public List<String> roleCodes(long adminId) {
        return jdbc.queryForList("SELECT r.admin_role_code FROM admin_role_assignment ra JOIN admin_role r USING (admin_role_id) "
                + "WHERE ra.admin_id = ? ORDER BY r.admin_role_id", String.class, adminId);
    }

    /** 관리자 한 명의 역할과 권한(메뉴:업무 목록)을 DB에서 읽어 AdminPrincipal로 만든다 */
    private AdminPrincipal principal(Row a) {
        Set<String> can = new HashSet<>(jdbc.queryForList("SELECT CONCAT(p.admin_menu_code, ':', p.admin_task_code) FROM admin_role_permission rp "
                + "JOIN admin_permission p USING (admin_permission_id) JOIN admin_role_assignment ra USING (admin_role_id) WHERE ra.admin_id = ?", String.class, a.id()));
        var roles = jdbc.queryForList("SELECT r.admin_role_code AS code, r.admin_role_name AS name FROM admin_role_assignment ra "
                + "JOIN admin_role r USING (admin_role_id) WHERE ra.admin_id = ? ORDER BY r.admin_role_id", a.id());
        return new AdminPrincipal(a.id(), a.loginId(), a.name(), roles.stream().anyMatch(r -> AdminPrincipal.FULL.equals(r.get("code"))),
                roles.stream().map(r -> (String) r.get("name")).collect(Collectors.joining(", ")), a.mustChange(), can);
    }

    // ───────── 도우미 ─────────

    /** 조건(where)에 맞는 관리자 한 명을 읽는다. lock이 true면 같은 줄을 다른 처리가 못 바꾸게 잠그고 읽는다. 없으면 null */
    private Row find(String where, Object arg, boolean lock) {
        var rows = jdbc.query("SELECT a.* FROM admin a WHERE " + where
                        + (lock ? " FOR UPDATE" : ""),
                (r, i) -> new Row(r.getLong("admin_id"), r.getString("admin_login_identifier"), r.getString("admin_name"),
                        r.getString("admin_password_hash"), r.getBoolean("is_password_change_required"), r.getString("admin_status_code"),
                        r.getInt("login_failure_count"), r.getObject("locked_until_at", LocalDateTime.class), r.getString("two_factor_secret"),
                        r.getObject("two_factor_last_used_step", Long.class)), arg);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** 잠금 시각이 아직 안 지났으면 실패를 접속기록에 남기고 잠금 오류를 던진다 */
    private void checkLock(Row a, String enteredId, LocalDateTime now, HttpServletRequest req) {
        if (a.lockedUntil() == null || !a.lockedUntil().isAfter(now)) return;
        accessLog.login(a.id(), enteredId, req.getRemoteAddr(), Task.LOGIN_FAIL);
        throw locked(a.lockedUntil());
    }

    /** 로그인 실패 처리: 실패 횟수를 1 늘리고 5번째면 잠금 시각을 정한다. 잠기면 잠금 오류, 아니면 받은 오류(otherwise)를 돌려준다 */
    private ApiException failed(Row a, LocalDateTime now, HttpServletRequest req, ApiException otherwise) {
        int n = (a.lockedUntil() != null ? 0 : a.failures()) + 1;   // 여기까지 왔는데 잠금 값이 있으면 이미 끝난 잠금
        LocalDateTime until = n >= Rules.LOGIN_MAX_FAILURES ? now.plusMinutes(Rules.LOGIN_LOCK_MINUTES) : null;
        jdbc.update("UPDATE admin SET login_failure_count = ?, locked_until_at = ?, updated_at = ?, updated_by = NULL WHERE admin_id = ?",
                n, until, now, a.id());
        accessLog.login(a.id(), a.loginId(), req.getRemoteAddr(), Task.LOGIN_FAIL);
        return until == null ? otherwise : locked(until);
    }

    /** "몇 시까지 로그인할 수 없다"는 잠금 오류를 만든다 */
    private static ApiException locked(LocalDateTime until) {
        return new ApiException(HttpStatus.LOCKED, "ACCOUNT_LOCKED", "5번 틀려 "
                + until.format(DateTimeFormatter.ofPattern("HH:mm")) + "까지 로그인할 수 없습니다");
    }

    /** 아이디나 비밀번호가 틀렸을 때의 오류(어느 쪽이 틀렸는지는 알려 주지 않음) */
    private static ApiException wrong() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "LOGIN_FAILED", "아이디 또는 비밀번호가 맞지 않습니다");
    }

    /** 관리자 로그인이 필요하다는 오류 */
    private static ApiException loginRequired() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "ADMIN_LOGIN_REQUIRED", "관리자 로그인이 필요합니다");
    }

    /** 지금 시각(초 아래는 버림) */
    private static LocalDateTime now() {
        return LocalDateTime.now().withNano(0);
    }

    /** 비밀번호 해시와 2단계 인증 값을 합친 SHA-256 지문. 둘 중 하나가 바뀌면 지문도 바뀌어 옛 로그인이 풀린다 */
    private static String stamp(Row a) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest((a.hash() + "|" + a.secret()).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 세션에 저장된 로그인 정보(Login)를 꺼낸다. 세션이 없으면 null */
    private static Login session(HttpServletRequest req) {
        HttpSession s = req.getSession(false);
        return s == null ? null : (Login) s.getAttribute(KEY);
    }

    /** 로그인 정보(Login)를 세션에 저장한다(세션이 없으면 새로 만든다) */
    private static void save(HttpServletRequest req, Login l) {
        req.getSession(true).setAttribute(KEY, l);
    }

    /** 손님으로 로그인한 세션도 함께 버린다(관리자와 손님이 한 세션에 섞이지 않게) */
    private static void dropSession(HttpServletRequest req) {
        HttpSession s = req.getSession(false);
        if (s != null) s.invalidate();
    }
}
