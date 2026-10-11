package org.a52.optimizer;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.Handler;
import android.os.Looper;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;

/** Single-action memory-pressure diagnostic; never claims to kill other apps. */
public final class MainActivity extends Activity {
    private TextView status;
    private android.widget.Spinner scenario;
    private final java.util.concurrent.ExecutorService io = java.util.concurrent.Executors.newSingleThreadExecutor();
    private Snapshot before;
    private boolean awaitingReturn;
    private long beforeElapsed;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean sampling;
    private int samples;
    private int lateSamples;
    private long maxDelayMs;
    private long expectedTick;
    private static final int SAMPLE_LIMIT = 30;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!sampling) return;
            long now = SystemClock.uptimeMillis();
            long delay = Math.max(0L, now - expectedTick);
            maxDelayMs = Math.max(maxDelayMs, delay);
            if (delay >= 200) lateSamples++;
            Snapshot snapshot = capture();
            appendLog("sample_" + delay + "ms", snapshot);
            samples++;
            if (samples >= SAMPLE_LIMIT) {
                sampling = false;
                render(snapshot, "30 замеров завершены. Задержки интерфейса ≥200 мс: " +
                        lateSamples + "; максимум: " + maxDelayMs + " мс. " +
                        "Это задержки интерфейса A52 Optimizer, не ChatGPT.");
            } else {
                expectedTick = now + 1000L;
                handler.postAtTime(this, expectedTick);
                render(snapshot, "Замеры: " + samples + "/30; задержки ≥200 мс: " + lateSamples);
            }
        }
    };
    private static final String LOG_FILE = "measurements.csv";

    private static final class Snapshot {
        final long available, total, threshold;
        final boolean low;
        final int thermal;
        Snapshot(long a, long t, long th, boolean l, int ts) {
            available = a; total = t; threshold = th; low = l; thermal = ts;
        }
        Snapshot(ActivityManager.MemoryInfo m, int thermalStatus) {
            thermal = thermalStatus;
            available = m.availMem;
            total = m.totalMem;
            threshold = m.threshold;
            low = m.lowMemory;
        }
    }

    private Snapshot capture() {
        ActivityManager manager = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        info.availMem=info.totalMem=info.threshold=-1;
        try { if(manager!=null) manager.getMemoryInfo(info); } catch(RuntimeException ignored) {}
        PowerManager power = (PowerManager) getSystemService(POWER_SERVICE);
        int thermal = -1;
        try { if(android.os.Build.VERSION.SDK_INT>=29 && power!=null)thermal=power.getCurrentThermalStatus(); } catch(RuntimeException ignored) {}
        return new Snapshot(info, thermal);
    }

    private static String mib(long bytes) {
        if(bytes<0)return "НЕДОСТУПНО";
        return String.format(Locale.getDefault(), "%.0f МиБ", bytes / 1048576.0);
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) {
            awaitingReturn = state.getBoolean("awaitingReturn", false);
            beforeElapsed = state.getLong("beforeElapsed", 0L);
            if (awaitingReturn) {
                if (state.containsKey("beforeAvailable")) {
                    before = new Snapshot(state.getLong("beforeAvailable"),
                            state.getLong("beforeTotal"), state.getLong("beforeThreshold"),
                            state.getBoolean("beforeLow"), state.getInt("beforeThermal", -1));
                }
            }
        }
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(36, 64, 36, 36);
        layout.setGravity(Gravity.CENTER);
        layout.setBackgroundColor(Color.rgb(245, 247, 250));
        status = new TextView(this);
        status.setTextSize(17);
        status.setTextColor(Color.DKGRAY);
        status.setGravity(Gravity.CENTER);
        android.widget.ScrollView scroll=new android.widget.ScrollView(this);
        scroll.addView(status); layout.addView(scroll, new LinearLayout.LayoutParams(-1,0,1));
        Button button = new Button(this);
        button.setText("Открыть настройки приложений");
        layout.addView(button, new LinearLayout.LayoutParams(-1, -2));
        scenario = new android.widget.Spinner(this);
        scenario.setAdapter(new android.widget.ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item,
            new String[]{"Обычный разговор ChatGPT", "AI-агент: инструменты и репозитории"}));
        layout.addView(scenario);
        Button diagnose = new Button(this); diagnose.setText("Диагностика 90 секунд"); layout.addView(diagnose);
        diagnose.setOnClickListener(v -> beginSession());
        Button stop = new Button(this); stop.setText("Остановить диагностику"); layout.addView(stop);
        stop.setOnClickListener(v -> { try { startService(new Intent(this, DiagnosticService.class).setAction("stop")); }
            catch(RuntimeException e){render(capture(), "Остановка недоступна: "+e.getClass().getSimpleName());} });
        Button export = new Button(this);
        export.setText("Сохранить CSV (затем можно поделиться файлом)");
        layout.addView(export, new LinearLayout.LayoutParams(-1, -2));
        export.setOnClickListener(v -> shareLog());
        Button analyze = new Button(this);
        analyze.setText("Анализ отметок зависания");
        layout.addView(analyze, new LinearLayout.LayoutParams(-1, -2));
        analyze.setOnClickListener(v -> analyzeLagMarks(true));
        button.setOnClickListener(v -> {
            if (sampling) {
                sampling = false;
                handler.removeCallbacks(tick);
            }
            before = capture();
            beforeElapsed = SystemClock.elapsedRealtime();
            appendLog("before", before);
            awaitingReturn = true;
            // On Android 14, ordinary apps cannot force-stop arbitrary packages.
            // Offer the real system UI, then measure the outcome on return.
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS));
            } catch (Exception e) {
                awaitingReturn = false;
                render(capture(), "Системное управление приложениями недоступно.");
            }
        });
        // A bounded foreground session continues while the user opens ChatGPT.
        button.setOnLongClickListener(v -> { beginSession(); return true; });
        setContentView(layout);
        render(capture(), null);
    }

    @Override protected void onResume() {
        super.onResume();
        if (status == null) return;
        Snapshot now = capture();
        appendLog("resume", now);
        if (awaitingReturn && before != null && before.available>=0 && now.available>=0) {
            long delta = now.available - before.available;
            String sign = delta > 0 ? "+" : delta < 0 ? "−" : "";
            render(now, "Изменение доступной RAM: " + sign + mib(Math.abs(delta)) +
                    "\nПрошло: " + ((SystemClock.elapsedRealtime() - beforeElapsed) / 1000) + " с" +
                    "\nЭто замер, а не доказательство ускорения.");
            awaitingReturn = false;
            before = null;
        } else render(now, null);
        analyzeLagMarks(false);
    }

    @Override protected void onPause() {
        if (sampling) {
            sampling = false;
            handler.removeCallbacks(tick);
            appendLog("sampling_interrupted", capture());
        }
        super.onPause();
    }

    @Override protected void onDestroy() {
        handler.removeCallbacks(tick);
        io.shutdown();
        super.onDestroy();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putBoolean("awaitingReturn", awaitingReturn);
        out.putLong("beforeElapsed", beforeElapsed);
        if (before != null) {
            out.putLong("beforeAvailable", before.available);
            out.putLong("beforeTotal", before.total);
            out.putLong("beforeThreshold", before.threshold);
            out.putBoolean("beforeLow", before.low);
            out.putInt("beforeThermal", before.thermal);
        }
        super.onSaveInstanceState(out);
    }


    private static String thermalLabel(int status) {
        switch (status) {
            case 0: return "нет ограничений";
            case 1: return "лёгкий";
            case 2: return "умеренный";
            case 3: return "сильный";
            case 4: return "критический";
            case 5: return "аварийный";
            case 6: return "выключение";
            default: return "недоступен";
        }
    }

    private void appendLog(String phase, Snapshot s) {
        io.execute(() -> {
            synchronized(DiagnosticService.LOG_LOCK){try(FileOutputStream stream=openFileOutput(LOG_FILE,MODE_APPEND)){
                String row=System.currentTimeMillis()+","+phase+","+s.available+","+s.total+","+s.threshold+","+s.low+","+s.thermal+",\n";
                stream.write(row.getBytes(StandardCharsets.UTF_8));
            }catch(IOException e){android.util.Log.e("A52Optimizer","Activity log write failed",e);}}
        });
    }


    private void beginSession() {
        if(android.os.Build.VERSION.SDK_INT>=33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},53);return;
        }
        startDiagnosticSession();
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants){
        super.onRequestPermissionsResult(request,permissions,grants);
        if(request!=53)return;
        if(grants.length>0 && grants[0]==android.content.pm.PackageManager.PERMISSION_GRANTED)startDiagnosticSession();
        else render(capture(),"Уведомления не разрешены. Кнопки отметки лага требуют разрешения; диагностика не запущена.");
    }
    private void startDiagnosticSession() {
        try {
            startForegroundService(new Intent(this, DiagnosticService.class).putExtra("scenario", scenario.getSelectedItemPosition()==1?"agent":"chat"));
            render(capture(), "Сеанс запущен. Открой ChatGPT; вернись через 90 секунд.");
        } catch(RuntimeException e){render(capture(), "Запуск недоступен: "+e.getClass().getSimpleName());}
    }

    private void shareLog() {
        try { startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("text/csv")
            .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"A52Optimizer.csv"),52); }
        catch(RuntimeException e){render(capture(), "Сохранение недоступно: "+e.getClass().getSimpleName());}
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=52||result!=RESULT_OK||data==null||data.getData()==null)return;
        final android.net.Uri uri=data.getData();
        io.execute(() -> {
            String message;
            try(java.io.OutputStream output=getContentResolver().openOutputStream(uri,"w")){
                if(output==null)throw new IOException("destination unavailable");
                java.io.Writer writer=new java.io.OutputStreamWriter(output,StandardCharsets.UTF_8);
                synchronized(DiagnosticService.LOG_LOCK){
                    writer.write(CsvCompat.HEADER+"\n");
                    for(String name:new String[]{"measurements.csv","measurements_v2.csv","measurements_v3.csv"}){
                        java.io.File file=new java.io.File(getFilesDir(),name);
                        if(!file.exists())continue;
                        try(java.io.Reader reader=new java.io.InputStreamReader(new java.io.FileInputStream(file),StandardCharsets.UTF_8)){
                            CsvCompat.convert(reader,writer);
                        }
                    }
                    writer.flush();
                }
                message="CSV сохранён. Поделись им через файловый менеджер.";
            }catch(IOException|RuntimeException e){message="Экспорт не завершён: "+e.getClass().getSimpleName();}
            final String text=message; runOnUiThread(() -> {if(!isDestroyed())render(capture(),text);});
        });
    }

    /** Automatically summarizes lag marks on return; explicit button allows refresh. */
    private void analyzeLagMarks(boolean showEmpty) {
        io.execute(() -> {
            java.io.File file = new java.io.File(getFilesDir(), "measurements_v3.csv");
            if (!file.isFile()) {
                if (showEmpty) runOnUiThread(() -> {
                    if (!isDestroyed()) render(capture(), "Данных новой диагностики пока нет.");
                });
                return;
            }
            String report;
            synchronized (DiagnosticService.LOG_LOCK) {
                try (java.io.Reader reader = new java.io.InputStreamReader(
                        new java.io.FileInputStream(file), StandardCharsets.UTF_8)) {
                    report = LagCorrelation.analyze(reader);
                } catch (IOException | RuntimeException e) {
                    report = "Анализ журнала не выполнен: " + e.getClass().getSimpleName();
                }
            }
            if (!showEmpty && report.startsWith("Отметок зависания пока нет")) return;
            final String result = report;
            runOnUiThread(() -> { if (!isDestroyed()) render(capture(), result); });
        });
    }

    private void render(Snapshot s, String result) {
        String body = "A52 Optimizer · 0.6.9\n\nДоступно RAM: " + mib(s.available) +
                "\nВсего RAM: " + mib(s.total) +
                "\nПорог нехватки: " + mib(s.threshold) +
                "\nСистемный сигнал нехватки: " + (s.available<0?"НЕДОСТУПНО":s.low ? "ДА" : "НЕТ") +
                "\nТепловой статус Android: " + thermalLabel(s.thermal) +
                "\n\nКнопка открывает список приложений. " +
                "Автоматическая очистка и остановка приложений не выполняются. " +
                "Не останавливай ChatGPT, VPN, клавиатуру и системные приложения. " +
                "RAM Plus не равен физической RAM. " +
                "Выбери сценарий и запусти 90 секунд диагностики. " +
                "Открой ChatGPT после запуска теста. Измеряются системные показатели, не FPS ChatGPT.";
        android.content.SharedPreferences saved=getSharedPreferences("diagnostic",0);
        body += "\nСлужба: "+(saved.getBoolean("active",false)?"измерение":"не активна")+
            "\nПоследний результат: "+saved.getString("result","нет")+"; замеров: "+saved.getInt("samples",0)+
            "\nОшибка журнала: "+saved.getString("error","нет");
        if (result != null) body += "\n\n" + result;
        status.setText(body);
    }
}
