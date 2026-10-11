package org.a52.optimizer;
import java.io.*;
public final class LagCorrelationTest {
    private static int checks;
    private static void check(boolean condition) { checks++; if (!condition) throw new AssertionError("case " + checks); }
    private static String row(long epoch, String phase, String session, long mono, long ram, long delay, boolean low, int thermal) {
        return epoch + "," + phase + "," + (ram < 0 ? "" : ram) + ",3574796288,226492416," + low + "," +
                thermal + "," + (delay < 0 ? "" : delay) + ",agent," + session + ",," + mono + ",0,0,0\n";
    }
    public static void main(String[] args) throws Exception {
        String header = CsvCompat.HEADER + "\n";
        String empty = LagCorrelation.analyze(new StringReader(header));
        check(empty.contains("пока нет"));
        String csv = header +
                row(1791721226554L, "background_sample", "a", 10000, 794816512, 3, false, 0) +
                row(1791721228921L, "user_lag_mark", "a", 10363, -1, -1, false, -1) +
                row(1791721230554L, "background_sample", "a", 12005, 741982208, 2, false, 0) +
                row(1791721232554L, "background_sample", "b", 14000, 10, 999, true, 5);
        String report = LagCorrelation.analyze(new StringReader(csv));
        check(report.contains("Автоанализ отметок: 1"));
        check(report.contains("-0.4 с"));
        check(report.contains("+1.6 с"));
        check(report.contains("758 МиБ"));
        check(report.contains("708 МиБ"));
        check(report.contains("максимум 3 мс"));
        check(report.contains("не обнаружена"));
        check(!report.contains("999 мс")); // other session must not leak into result
        String noSample = LagCorrelation.analyze(new StringReader(header + row(1, "user_lag_mark", "a", 100, -1, -1, false, -1)));
        check(noSample.contains("Нет измерений"));
        boolean badHeader = false;
        try { LagCorrelation.analyze(new StringReader("other,header\n")); } catch (IOException e) { badHeader = true; }
        check(badHeader);
        String malformed = LagCorrelation.analyze(new StringReader(header + "bad\n" + row(1,"user_lag_mark","a",100,-1,-1,false,-1)));
        check(malformed.contains("Пропущено некорректных строк: 1"));
        StringBuilder many = new StringBuilder(header);
        for (int i=0; i<8; i++) many.append(row(1000+i, "user_lag_mark", "s"+i, 100+i, -1, -1, false, -1));
        String limited = LagCorrelation.analyze(new StringReader(many.toString()));
        check(limited.contains("Автоанализ отметок: 8 (показаны последние 5)"));
        String unknown = LagCorrelation.analyze(new StringReader(header +
                row(1,"background_sample","u",100,-1,-1,false,-1) +
                row(2,"user_lag_mark","u",101,-1,-1,false,-1)));
        check(unknown.contains("нагрев ≥умеренного: н/д"));
        System.out.println("Lag correlation: " + checks + "/" + checks + " PASS");
    }
}