package com.shoppingmall.common.web;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Function;
import java.util.function.IntFunction;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/**
 * 관리자 목록 내려받기(권한 DOWNLOAD, D277). 화면 목록과 같은 조건·같은 칸을 쪽 나눔 없이 CSV 한 파일로 ◆.
 * 엑셀에서 한글이 깨지지 않게 UTF-8 BOM을 붙이고 ◆, 글자 칸이 = + - @ 로 시작하면 앞에 ' 를 붙여 엑셀이 수식으로 실행하지 않게 함 ◆.
 */
public final class Csv {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** 도구 모음이라 객체를 만들지 않는다 */
    private Csv() {
    }

    /** CSV 칸 하나: 머리글(label)과 한 줄에서 값을 꺼내는 방법(value) */
    public record Col(String label, Function<Map<String, Object>, Object> value) {
    }

    /** 줄(Map)에서 key 값을 그대로 꺼내는 칸 */
    public static Col col(String label, String key) {
        return new Col(label, r -> r.get(key));
    }

    /** 값을 꺼내는 방법을 직접 주는 칸 */
    public static Col col(String label, Function<Map<String, Object>, Object> value) {
        return new Col(label, value);
    }

    /** 예/아니오 칸. MySQL은 계산한 참·거짓을 0/1 숫자로 돌려줌 */
    public static Col yes(String label, String key) {
        return new Col(label, r -> {
            Object v = r.get(key);
            return v instanceof Number n ? Boolean.valueOf(n.intValue() != 0) : v;
        });
    }

    /** 목록을 1쪽부터 끝까지 읽어 모음. 목록은 {rows, total}을 돌려준다 */
    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> all(IntFunction<Map<String, Object>> page) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (int p = 1; ; p++) {
            Map<String, Object> m = page.apply(p);
            List<Map<String, Object>> rows = (List<Map<String, Object>>) m.get("rows");
            out.addAll(rows);
            long total = ((Number) m.get("total")).longValue();
            if (rows.isEmpty() || out.size() >= total) return out;
        }
    }

    /** 머리글 + 줄들을 CSV 글로 만들어 "이름_날짜.csv" 내려받기 응답으로 돌려준다(BOM 붙임, 캐시 금지) */
    public static ResponseEntity<byte[]> file(String name, List<Col> cols, List<Map<String, Object>> rows) {
        StringBuilder b = new StringBuilder("\uFEFF");
        line(b, cols.stream().map(c -> (Object) c.label()).toList());
        for (var r : rows) line(b, cols.stream().map(c -> c.value().apply(r)).toList());
        String fileName = name + "_" + LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE) + ".csv";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(fileName, StandardCharsets.UTF_8).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(b.toString().getBytes(StandardCharsets.UTF_8));
    }

    /** 칸 값들을 쉼표로 이어 CSV 한 줄을 붙인다(줄 끝은 \r\n) */
    private static void line(StringBuilder b, List<Object> cells) {
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) b.append(',');
            b.append(cell(cells.get(i)));
        }
        b.append("\r\n");
    }

    /** 값 하나를 CSV 칸 글로 바꾼다: 참·거짓은 예/아니오, 시각은 yyyy-MM-dd HH:mm:ss, 수식 시작 글자 앞엔 ', 쉼표·따옴표가 있으면 따옴표로 감쌈 */
    public static String cell(Object v) {
        if (v == null) return "";
        if (v instanceof Boolean x) return x ? "예" : "아니오";
        if (v instanceof Number) return v.toString();
        String s;
        if (v instanceof Timestamp t) s = t.toLocalDateTime().format(TIME);
        else if (v instanceof LocalDateTime t) s = t.format(TIME);
        else {
            s = v.toString();
            if (!s.isEmpty() && "=+-@\t\r".indexOf(s.charAt(0)) >= 0) s = "'" + s;
        }
        if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r")) s = "\"" + s.replace("\"", "\"\"") + "\"";
        return s;
    }
}
