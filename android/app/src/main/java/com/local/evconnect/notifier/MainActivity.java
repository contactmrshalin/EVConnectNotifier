package com.local.evconnect.notifier;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.content.res.ColorStateList;
import android.widget.ImageView;

import android.widget.ImageButton;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final int NOTIFICATION_REQUEST = 100;
    private final java.util.concurrent.ExecutorService executor = Executors.newSingleThreadExecutor();
    private EditText email;
    private EditText password;
    private Button startTime;
    private Button endTime;

    private EditText interval;
    private EditText duration;
    private TextView status;

    private TextView sessionStatus;
    private LinearLayout credentials;
    private Button signIn;
    private Button start;
    private Button changeAccount;
    private int sessionGeneration;

    private static final int INK = AppUi.INK;
    private static final int GREEN = AppUi.GREEN;

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        getWindow().setStatusBarColor(AppUi.BACKGROUND);
        getWindow().setNavigationBarColor(AppUi.BACKGROUND);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        SharedPreferences preferences = SecureStore.preferences(this);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);

        scroll.setBackgroundColor(AppUi.BACKGROUND);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);

        layout.setPadding(dp(20), dp(12), dp(20), dp(28));
        scroll.addView(layout);
        setContentView(scroll);

        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        ImageButton back = AppUi.icon(this, android.R.drawable.ic_media_previous, "Back to chargers");
        back.setOnClickListener(view -> {
            startActivity(new Intent(this, ChargerActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));
            finish();
        });

        toolbar.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        TextView title = AppUi.text(this, "Settings", 23, INK, true);
        title.setPadding(dp(14), 0, 0, 0);
        toolbar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        layout.addView(toolbar);
        LinearLayout account = AppUi.section(this, layout, "Account", "EV Connect session");
        sessionStatus = new TextView(this);
        sessionStatus.setTextSize(13);
        sessionStatus.setTextColor(INK);
        sessionStatus.setLineSpacing(dp(3), 1);
        sessionStatus.setPadding(dp(14), dp(14), dp(14), dp(14));
        sessionStatus.setBackground(AppUi.surface(this, Color.WHITE, AppUi.LINE));
        account.addView(sessionStatus);
        changeAccount = new Button(this);
        changeAccount.setText("Change account");
        styleButton(changeAccount, false);

        account.addView(changeAccount);
        changeAccount.setOnClickListener(view -> {
            boolean visible = credentials.getVisibility() == View.VISIBLE;
            credentials.setVisibility(visible ? View.GONE : View.VISIBLE);
            changeAccount.setText(visible ? "Change account" : "Keep saved account");
            password.setText("");
        });
        credentials = new LinearLayout(this);
        credentials.setOrientation(LinearLayout.VERTICAL);

        account.addView(credentials);
        label(credentials, "Email");
        email = new EditText(this);
        email.setHint("Email");
        email.setSingleLine(true);
        email.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        email.setText(preferences.getString("email", ""));

        styleInput(email);
        credentials.addView(email);

        label(credentials, "Password");
        password = new EditText(this);
        password.setHint("Password (not saved)");
        password.setSingleLine(true);
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);

        styleInput(password);
        credentials.addView(password);

        LinearLayout schedule = AppUi.section(this, layout, "Daily schedule", "Pacific time");
        LinearLayout times = new LinearLayout(this);
        startTime = timeButton(times, "From", preferences.getString("start", "11:00"));
        endTime = timeButton(times, "Until", preferences.getString("end", "14:00"));
        LinearLayout.LayoutParams startParams = new LinearLayout.LayoutParams(0, -2, 1);
        startParams.topMargin = dp(8);
        startParams.setMarginEnd(dp(5));
        startTime.setLayoutParams(startParams);
        LinearLayout.LayoutParams endParams = new LinearLayout.LayoutParams(0, -2, 1);
        endParams.topMargin = dp(8);
        endParams.setMarginStart(dp(5));
        endTime.setLayoutParams(endParams);
        schedule.addView(times);
        label(schedule, "Check interval / minutes");
        interval = numberInput(schedule, preferences.getInt("intervalMinutes", 5));
        label(schedule, "Run duration / minutes");
        duration = numberInput(schedule, preferences.getInt("durationMinutes", 0));
        TextView durationNote = AppUi.text(this, "0 = until stopped", 12, AppUi.MUTED, false);
        durationNote.setPadding(0, dp(8), 0, 0);
        schedule.addView(durationNote);
        LinearLayout alerts = AppUi.section(this, layout, "Notifications", "Charger availability alerts");

        Button alertSettings = new Button(this);
        alertSettings.setText("Availability alert settings");

        styleButton(alertSettings, false);

        alerts.addView(alertSettings);
        alertSettings.setOnClickListener(view -> startActivity(new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())
            .putExtra(Settings.EXTRA_CHANNEL_ID, MonitorService.ALERT_CHANNEL)));
        MonitorService.createChannels(this);

        signIn = new Button(this);
        signIn.setText("Sign in and start");
        styleButton(signIn, true);
        credentials.addView(signIn);
        signIn.setOnClickListener(view -> {
            if (!notificationsAllowed() || !saveTimes()) return;
            String address = email.getText().toString().trim();
            String secret = password.getText().toString();
            if (address.isEmpty() || secret.isEmpty()) {
                status.setText("Enter your EV Connect email and password.");
                return;
            }
            signIn.setEnabled(false);

            sessionGeneration++;
            status.setText("Signing in...");
            executor.execute(() -> {
                try {
                    EvConnectClient.login(this, address, secret);
                    runOnUiThread(() -> {
                        password.setText("");
                        signIn.setEnabled(true);

                        renderSession(EvConnectClient.sessionState(this), "Signed in. No password needed to restart monitoring.");
                        startMonitor();
                    });
                } catch (Exception error) {
                    runOnUiThread(() -> {
                        signIn.setEnabled(true);
                        status.setText("Sign-in failed: " + error.getMessage());
                    });
                }
            });
        });

        LinearLayout monitor = AppUi.section(this, layout, "Monitoring", "");
        status = AppUi.text(this, "", 14, INK, true);
        status.setPadding(dp(14), dp(14), dp(14), dp(14));
        status.setBackground(AppUi.surface(this, Color.WHITE, AppUi.LINE));
        monitor.addView(status);
        start = new Button(this);
        start.setText("Apply settings and start");
        styleButton(start, true);
        monitor.addView(start);
        start.setOnClickListener(view -> {
            if (notificationsAllowed() && saveTimes()) startMonitor();
        });
        Button stop = new Button(this);
        stop.setText("Stop monitoring");

        styleButton(stop, false);

        monitor.addView(stop);
        stop.setOnClickListener(view -> {
            stopService(new Intent(this, MonitorService.class));
            preferences.edit().putBoolean("running", false).apply();
            status.setText("Monitoring stopped");
        });

        TextView systemNote = AppUi.text(this,
            "Android may delay background checks. Restart monitoring after a reboot. Alerts follow your notification and Do Not Disturb settings.",
            12, AppUi.MUTED, false);
        systemNote.setPadding(0, dp(16), 0, 0);
        monitor.addView(systemNote);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTIFICATION_REQUEST);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (status == null) return;
        SharedPreferences preferences = SecureStore.preferences(this);
        String error = preferences.getString("lastError", "");
        status.setText(!error.isEmpty() ? error : preferences.getBoolean("running", false)
                ? "Monitoring active" : "Monitoring stopped");

        verifySession();
    }

    private void verifySession() {
        int generation = ++sessionGeneration;
        executor.execute(() -> {
            EvConnectClient.SessionState saved = EvConnectClient.sessionState(this);
            runOnUiThread(() -> {
                if (generation != sessionGeneration || isDestroyed()) return;
                renderSession(saved, saved.canResume ? "Checking saved session..." : "Sign in to connect your account.");
                if (saved.canResume) start.setEnabled(false);
            });
            if (!saved.canResume) return;
            String message;
            try {
                EvConnectClient.locations(this);
                message = "Connected. No password needed.\n" + SecureStore.preferences(this).getString("email", "");
            } catch (Exception error) {
                if (EvConnectClient.isAuthenticationFailure(error)) {
                    SecureStore.preferences(this).edit().putBoolean("loginRequired", true).commit();
                    message = "Saved session was rejected. Please sign in again.";
                } else {
                    message = "Session saved; could not verify online. You can retry without entering a password.";
                }
            }
            EvConnectClient.SessionState current = EvConnectClient.sessionState(this);
            String result = message;
            runOnUiThread(() -> {
                if (generation == sessionGeneration && !isDestroyed()) renderSession(current, result);
            });
        });
    }

    private void renderSession(EvConnectClient.SessionState session, String message) {

        sessionStatus.setBackground(AppUi.surface(this, session.canResume ? AppUi.MINT : Color.WHITE, AppUi.LINE));
        sessionStatus.setText(message + "\n\nAccess token: " + session.accessStatus
                + "\nRefresh token: " + session.refreshStatus);
        credentials.setVisibility(session.canResume ? View.GONE : View.VISIBLE);
        changeAccount.setVisibility(session.canResume ? View.VISIBLE : View.GONE);
        changeAccount.setText("Change account");
        start.setEnabled(session.canResume);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable surface(int color) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(8));
        return background;
    }

    private void styleButton(Button button, boolean primary) {

        AppUi.button(button, primary);
    }

    private void styleInput(EditText input) {

        AppUi.input(input);
    }

    private void label(LinearLayout layout, String text) {
        TextView label = new TextView(this);
        label.setText(text);

        label.setTextColor(INK);

        label.setTextSize(13);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        label.setPadding(0, dp(20), 0, dp(8));
        layout.addView(label);
    }

    private Button timeButton(LinearLayout layout, String caption, String value) {
        Button button = new Button(this);
        button.setTag(value);
        button.setText(caption + ": " + value);

        styleButton(button, false);
        layout.addView(button);
        button.setOnClickListener(view -> {
            LocalTime time = LocalTime.parse((String) button.getTag());
            new TimePickerDialog(this, (picker, hour, minute) -> {
                String selected = LocalTime.of(hour, minute).format(DateTimeFormatter.ofPattern("HH:mm"));
                button.setTag(selected);
                button.setText(caption + ": " + selected);
            }, time.getHour(), time.getMinute(), true).show();
        });
        return button;
    }

    private EditText numberInput(LinearLayout layout, int value) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setText(Integer.toString(value));

        styleInput(input);
        layout.addView(input);
        return input;
    }

    private boolean saveTimes() {
        try {
            int intervalMinutes = Integer.parseInt(interval.getText().toString().trim());
            int durationMinutes = Integer.parseInt(duration.getText().toString().trim());
            if (intervalMinutes < 1 || intervalMinutes > 60 || durationMinutes < 0 || durationMinutes > 1440) {
                status.setText("Use an interval of 1-60 minutes and a duration of 0-1440 minutes.");
                return false;
            }
            boolean saved = SecureStore.preferences(this).edit().putString("start", (String) startTime.getTag())
                    .putString("end", (String) endTime.getTag())
                    .putInt("intervalMinutes", intervalMinutes).putInt("durationMinutes", durationMinutes).commit();
            if (!saved) status.setText("Could not save settings.");
            return saved;
        } catch (NumberFormatException error) {
            status.setText("Enter whole numbers for interval and duration.");
            return false;
        }
    }

    private boolean notificationsAllowed() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTIFICATION_REQUEST);
            status.setText("Allow notifications, then tap Start again.");
            return false;
        }

        NotificationManager manager = getSystemService(NotificationManager.class);
        if (!manager.areNotificationsEnabled()
                || manager.getNotificationChannel(MonitorService.ALERT_CHANNEL).getImportance() == NotificationManager.IMPORTANCE_NONE) {
            status.setText("Enable notifications and charger availability alerts in Android settings first.");
            return false;
        }
        return true;
    }

    private void startMonitor() {

        if (!EvConnectClient.sessionState(this).canResume) {
            status.setText("Sign in first.");
            return;
        }
        startForegroundService(new Intent(this, MonitorService.class));
        status.setText("Monitoring started");
    }

    @Override protected void onDestroy() {
        executor.shutdown();
        super.onDestroy();
    }
}