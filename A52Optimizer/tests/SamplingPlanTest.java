package org.a52.optimizer;

public final class SamplingPlanTest {
    private static int checks;
    private static void verify(boolean ok) { if (!ok) throw new AssertionError("check " + checks); checks++; }
    public static void main(String[] args) {
        SamplingPlan p = new SamplingPlan(1000);
        verify(p.nextAt() == 1000);
        verify(p.remaining(1000) == 90000);
        verify(!p.expired(90999)); verify(p.expired(91000));
        verify(p.lateness(1400) == 400);
        verify(p.advance(1000) == 0 && p.nextAt() == 3000);
        verify(p.advance(7200) == 2 && p.nextAt() == 9000);
        verify(p.nextAt() > 7200); // no catch-up burst
        SamplingPlan regular = new SamplingPlan(0);
        for (int i = 0; i < 45; i++) { verify(regular.nextAt() == i * 2000L); regular.advance(i * 2000L); }
        verify(regular.nextAt() == 90000);
        verify(!regular.expired(88000)); // 45th sample does not finish early
        verify(regular.expired(90000));
        SamplingPlan stall = new SamplingPlan(0);
        verify(stall.advance(90000) == 44); verify(stall.nextAt() == 90000);
        verify(CsvCodec.cell("normal").equals("normal"));
        verify(CsvCodec.cell("a,b").equals("\"a,b\""));
        verify(CsvCodec.cell("a\"b").equals("\"a\"\"b\""));
        verify(CsvCodec.cell("a\nb").equals("\"a\nb\""));
        System.out.println("A52 sampling/CSV: " + checks + "/" + checks + " PASS");
    }
}
