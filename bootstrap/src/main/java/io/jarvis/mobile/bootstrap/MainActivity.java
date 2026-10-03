package io.jarvis.mobile.bootstrap;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(48, 72, 48, 48);
        root.setBackgroundColor(Color.rgb(18, 18, 18));

        TextView title = new TextView(this);
        title.setText("Jarvis Bootstrap");
        title.setTextColor(Color.WHITE);
        title.setTextSize(26f);
        root.addView(title);

        TextView status = new TextView(this);
        status.setText(
            "APK pipeline OK\n\n" +
            "Android: " + Build.VERSION.RELEASE +
            "\nDevice: " + Build.MANUFACTURER + " " + Build.MODEL
        );
        status.setTextColor(Color.LTGRAY);
        status.setTextSize(17f);
        status.setPadding(0, 40, 0, 40);
        root.addView(
            status,
            new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        );

        Button settings = new Button(this);
        settings.setText("Open Android settings");
        settings.setOnClickListener(v ->
            startActivity(new Intent(Settings.ACTION_SETTINGS))
        );
        root.addView(settings);

        Button accessibility = new Button(this);
        accessibility.setText("Open Accessibility");
        accessibility.setOnClickListener(v ->
            startActivity(
                new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            )
        );
        root.addView(accessibility);

        setContentView(root);
    }
}
