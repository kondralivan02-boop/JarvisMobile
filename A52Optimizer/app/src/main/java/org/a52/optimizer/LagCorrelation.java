package org.a52.optimizer;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Read-only correlation of manual lag marks with this app's own nearby samples. */
final class LagCorrelation {
    private static final long WINDOW_MS = 10_000L;
    private static final int MAX_REPORTS = 5;
    private static final DateTimeFormatter LOCAL_TIME =
            DateTimeFormatter.ofPattern("dd.MM HH:mm:ss", Locale.ROOT);

    private static final class Point {
        long mono, epoch, ram, threshold, lateness;
        int thermal;
        boolean low;
        String scenario;
    }

    private static final class Session {
        final List<Point> samples = new ArrayList<>();
        final List<Point> marks = new ArrayList<>();
        String id;
        void clear(String newId) { samples.clear(); marks.clear(); id = newId; }
    }

    private LagCorrelation() {}

    static String analyze(Reader source) throws IOException {
        BufferedReader input = new BufferedReader(source);
        String line;
        boolean headerSeen = false;
        int invalid = 0, totalMarks = 0;
        Session session = new Session();
        ArrayDeque<String> reports = new ArrayDeque<>();
        while ((line = input.readLine()) != null) {
            if (line.isEmpty()) continue;
            if (line.startsWith("time_ms,")) {
                if (!line.equals(CsvCompat.HEADER))
                    throw new IOException("Unsupported diagnostics CSV header");
                headerSeen = true;
                continue;
            }
            if (!headerSeen) throw new IOException("Diagnostics CSV header missing");
            // All fields written by DiagnosticService are fixed tokens or numeric values.
            // No user-entered text is written to measurements_v3.csv.
            String[] cells = line.split(",", -1);
            if (cells.length != 15) { invalid++; continue; }
            String phase = cells[1], id = cells[9];
            if (id.isEmpty() || (!"background_sample".equals(phase) &&
                    !"user_lag_mark".equals(phase))) continue;
            if (!id.equals(session.id)) {
                totalMarks += flush(session, reports);
                session.clear(id);
            }
            Point p = parse(cells);
            if (p == null) { invalid++; continue; }
            if ("background_sample".equals(phase)) session.samples.add(p);
            else session.marks.add(p);
        }
        totalMarks += flush(session, reports);
        if (!headerSeen) return "Измерений v3 пока нет.";
        if (totalMarks == 0) return "Отметок зависания пока нет. Во время диагностики нажми «Отметить лаг» в уведомлении.";
        StringBuilder out = new StringBuilder("Автоанализ отметок: ").append(totalMarks)
                .append(" (показаны последние ").append(reports.size()).append(")");
        for (String report : reports) out.append("\n\n").append(report);
        if (invalid != 0) out.append("\nПропущено некорректных строк: ").append(invalid);
        out.append("\n\nИзмеряется Android и процесс A52 Optimizer, а не интерфейс/CPU ChatGPT. " +
                "Отметка фиксирует момент обработки нажатия, а не начало зависания.");
        return out.toString();
    }

    private static Point parse(String[] cells) {
        try {
            Point p = new Point();
            p.epoch = Long.parseLong(cells[0]);
            p.mono = Long.parseLong(cells[11]);
            if (p.mono <= 0) return null;
            p.scenario = cells[8];
            p.ram = number(cells[2]);
            p.threshold = number(cells[4]);
            p.lateness = number(cells[7]);
            p.thermal = cells[6].isEmpty() ? -1 : Integer.parseInt(cells[6]);
            p.low = "true".equalsIgnoreCase(cells[5]);
            return p;
        } catch (NumberFormatException e) { return null; }
    }

    private static long number(String value) {
        return value.isEmpty() ? -1L : Long.parseLong(value);
    }

    private static int flush(Session session, ArrayDeque<String> reports) {
        for (Point mark : session.marks) {
            reports.addLast(summarize(mark, session.samples));
            if (reports.size() > MAX_REPORTS) reports.removeFirst();
        }
        return session.marks.size();
    }

    private static String summarize(Point mark, List<Point> samples) {
        Point before = null, after = null;
        long minRam = Long.MAX_VALUE, maxLate = -1;
        boolean pressure = false, warm = false, thermalKnown = false;
        int nearby = 0;
        for (Point s : samples) {
            long delta = s.mono - mark.mono;
            if (delta < -WINDOW_MS || delta > WINDOW_MS) continue;
            nearby++;
            if (delta <= 0 && (before == null || s.mono > before.mono)) before = s;
            if (delta >= 0 && (after == null || s.mono < after.mono)) after = s;
            if (s.ram >= 0) minRam = Math.min(minRam, s.ram);
            if (s.lateness >= 0) maxLate = Math.max(maxLate, s.lateness);
            pressure |= s.low || (s.threshold >= 0 && s.ram >= 0 && s.ram <= s.threshold);
            thermalKnown |= s.thermal >= 0;
            warm |= s.thermal >= 2;
        }
        String timestamp = Instant.ofEpochMilli(mark.epoch).atZone(ZoneId.systemDefault()).format(LOCAL_TIME);
        StringBuilder b = new StringBuilder(timestamp).append(" · ").append(mark.scenario)
                .append("\nДо: ").append(describe(before, mark.mono))
                .append("\nПосле: ").append(describe(after, mark.mono));
        if (nearby == 0) b.append("\nНет измерений в пределах ±10 с.");
        else b.append("\n±10 с: RAM минимум ").append(minRam == Long.MAX_VALUE ? "н/д" : mib(minRam))
                .append(", задержка таймера максимум ").append(maxLate < 0 ? "н/д" : maxLate + " мс")
                .append(", нехватка RAM: ").append(pressure ? "есть признаки" : "не обнаружена")
                .append(", нагрев ≥умеренного: ").append(warm ? "да" : thermalKnown ? "нет" : "н/д");
        return b.toString();
    }

    private static String describe(Point p, long markMono) {
        if (p == null) return "нет близкого измерения";
        double delta = (p.mono - markMono) / 1000.0;
        return String.format(Locale.ROOT, "%+.1f с · RAM %s · таймер %s", delta,
                p.ram < 0 ? "н/д" : mib(p.ram), p.lateness < 0 ? "н/д" : p.lateness + " мс");
    }

    private static String mib(long bytes) {
        return String.format(Locale.ROOT, "%.0f МиБ", bytes / 1048576.0);
    }
}