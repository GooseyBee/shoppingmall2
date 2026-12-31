package com.shoppingmall.search;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;

/**
 * 유사 검색 정확도 기록(사용자 지시 2026-12-24 "테스트 할때마다 더해서 기록", "통계를 다이어그램이나 그래프로").
 * 진짜 모델 시험(FaqEmbeddingModelTest)이 돌 때마다 docs/implementation/AI에이전트/유사검색/정확도_기록.csv에 한 줄 더하고,
 * docs/implementation/AI에이전트/유사검색_정리.md의 그래프 칸(표시 사이)을 다시 그림. 바로 앞 줄과 커밋·방법·숫자가 다 같으면 안 더함(같은 시험을 여러 번 돌린 경우)
 */
final class AccuracyLog {

    static final Path DIR = Paths.get("..", "docs", "구현", "AI에이전트");
    static final Path CSV = DIR.resolve("유사검색").resolve("정확도_기록.csv");
    static final Path MD = DIR.resolve("유사검색_정리.md");
    static final String START = "<!-- 그래프 시작: AccuracyLog가 다시 씀, 손으로 고치지 않음 -->", END = "<!-- 그래프 끝 -->";

    /** 객체를 만들지 않고 static 메서드만 쓰게 막는다. */
    private AccuracyLog() {
    }

    /** n: [조정 맞힘, 조정 상관있음, 조정 거름, 조정 상관없음, 확인 맞힘, 확인 상관있음, 확인 거름, 확인 상관없음] */
    static void record(String set, String method, double minScore, int[] n, String memo) {
        if (!Files.isDirectory(CSV.getParent())) return;   // 저장소 밖에서 돌면 기록 안 함
        try {
            List<String> lines = new ArrayList<>(Files.readAllLines(CSV, StandardCharsets.UTF_8));
            String commit = git();
            String row = String.join(",", LocalDate.now().toString(), commit, q(set), q(method), String.valueOf(minScore),
                    "" + n[4], "" + n[5], "" + n[6], "" + n[7], "" + n[0], "" + n[1], "" + n[2], "" + n[3], q(memo));
            String key = row.substring(row.indexOf(',') + 1, row.lastIndexOf(','));   // 날짜·메모 빼고 비교
            String last = lines.get(lines.size() - 1);
            String lastKey = last.substring(last.indexOf(',') + 1, last.lastIndexOf(','));
            if (!key.equals(lastKey)) {
                lines.add(row);
                Files.write(CSV, lines, StandardCharsets.UTF_8);
            }
            redraw(lines);
        } catch (IOException e) {
            System.out.println("[유사검색] 기록 못 함: " + e.getMessage());
        }
    }

    /** 글에 쉼표가 있으면 CSV 칸이 깨지지 않게 큰따옴표로 감싼다. */
    static String q(String s) {
        return s.contains(",") ? "\"" + s.replace("\"", "'") + "\"" : s;
    }

    /** 지금 git 커밋 줄임 번호를 돌려준다. backend/src에 커밋 안 한 고침이 있으면 "+고침"을 붙인다. 실패하면 "?". */
    static String git() {
        try {
            Process p = new ProcessBuilder("git", "rev-parse", "--short", "HEAD").redirectErrorStream(true).start();
            String h = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
            Process d = new ProcessBuilder("git", "status", "--porcelain", "--", "backend/src").directory(Paths.get("..").toFile()).redirectErrorStream(true).start();
            String dirty = new String(d.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
            return h + (dirty.isEmpty() ? "" : "+고침");
        } catch (Exception e) {
            return "?";
        }
    }

    /** CSV 한 줄을 칸으로(따옴표 안 쉼표 처리) */
    static List<String> cells(String line) {
        List<String> r = new ArrayList<>();
        StringBuilder b = new StringBuilder();
        boolean in = false;
        for (char c : line.toCharArray()) {
            if (c == '"') in = !in;
            else if (c == ',' && !in) { r.add(b.toString()); b.setLength(0); }
            else b.append(c);
        }
        r.add(b.toString());
        return r;
    }

    /** a/b를 백분율로 반올림해 돌려준다. */
    static int pct(String a, String b) {
        return (int) Math.round(100.0 * Integer.parseInt(a) / Integer.parseInt(b));
    }

    /** 기록 CSV 전체로 mermaid 그래프 2개와 표를 만들어, 정리 문서의 그래프 표시 사이를 다시 쓴다. */
    static void redraw(List<String> lines) throws IOException {
        if (!Files.exists(MD)) return;
        List<String> xs = new ArrayList<>(), hit = new ArrayList<>(), rej = new ArrayList<>(), all = new ArrayList<>();
        StringBuilder table = new StringBuilder("| 번호 | 날짜 | 커밋 | 시험 세트 | 방법 | 기준 | 확인용 맞힘 | 확인용 거름 | 확인용 전체 | 메모 |\n|---|---|---|---|---|---|---|---|---|---|\n");
        for (int i = 1; i < lines.size(); i++) {
            List<String> c = cells(lines.get(i));
            int h = pct(c.get(5), c.get(6)), r = pct(c.get(7), c.get(8));
            int a = (int) Math.round(100.0 * (Integer.parseInt(c.get(5)) + Integer.parseInt(c.get(7))) / (Integer.parseInt(c.get(6)) + Integer.parseInt(c.get(8))));
            xs.add("\"" + i + "\"");
            hit.add("" + h); rej.add("" + r); all.add("" + a);
            table.append(String.format("| %d | %s | %s | %s | %s | %s | %s/%s (%d%%) | %s/%s (%d%%) | %d%% | %s |%n", i, c.get(0), c.get(1), c.get(2), c.get(3), c.get(4),
                    c.get(5), c.get(6), h, c.get(7), c.get(8), r, a, c.get(13)));
        }
        String chart = "```mermaid\nxychart-beta\n  title \"확인용 세트 정확도(%) — 막대: 상관있는 말 맞힘, 선: 상관없는 말 거름\"\n  x-axis \"기록 번호\" [" + String.join(", ", xs)
                + "]\n  y-axis \"%\" 0 --> 100\n  bar [" + String.join(", ", hit) + "]\n  line [" + String.join(", ", rej) + "]\n```\n\n"
                + "```mermaid\nxychart-beta\n  title \"확인용 세트 전체 정답률(%) — 맞힘+거름\"\n  x-axis \"기록 번호\" [" + String.join(", ", xs)
                + "]\n  y-axis \"%\" 0 --> 100\n  line [" + String.join(", ", all) + "]\n```\n\n" + table;
        String md = Files.readString(MD, StandardCharsets.UTF_8);
        int s = md.indexOf(START), e = md.indexOf(END);
        if (s < 0 || e < s) return;
        Files.writeString(MD, md.substring(0, s + START.length()) + "\n" + chart + md.substring(e), StandardCharsets.UTF_8);
    }
}
