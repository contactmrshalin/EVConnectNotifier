package com.local.evconnect.notifier;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.os.Build;

import android.os.Handler;
import android.os.Looper;
import android.os.IBinder;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;

public final class MonitorService extends Service {
    private static final String STATUS_CHANNEL = "monitor";

    static final String ALERT_CHANNEL = "availability";
    private static final int STATUS_ID = 1;
    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor();
    private NotificationManager notifications;

    private ScheduledFuture<?> checkTask;

    private final Handler timer = new Handler(Looper.getMainLooper());
    private Runnable stopTask;

    static void createChannels(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(STATUS_CHANNEL, "Monitoring", NotificationManager.IMPORTANCE_LOW));
        NotificationChannel alerts = new NotificationChannel(ALERT_CHANNEL, "Charger availability", NotificationManager.IMPORTANCE_HIGH);
        alerts.enableVibration(true);
        alerts.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        manager.createNotificationChannel(alerts);
    }

    @Override public void onCreate() {
        super.onCreate();
        notifications = getSystemService(NotificationManager.class);

        createChannels(this);
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(STATUS_ID, statusNotification("Monitoring is active"), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(STATUS_ID, statusNotification("Monitoring is active"));
        }
        SecureStore.preferences(this).edit().putBoolean("running", true).apply();

        ChargerSnapshot.changed(this);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        SharedPreferences preferences = SecureStore.preferences(this);
        if (checkTask != null) checkTask.cancel(false);

        if (stopTask != null) timer.removeCallbacks(stopTask);
        int intervalMinutes = Math.max(1, Math.min(60, preferences.getInt("intervalMinutes", 5)));
        int durationMinutes = Math.max(0, Math.min(1440, preferences.getInt("durationMinutes", 0)));
        checkTask = executor.scheduleWithFixedDelay(this::check, 0, intervalMinutes, TimeUnit.MINUTES);

        stopTask = () -> stopSelf(startId);
        if (durationMinutes > 0) timer.postDelayed(stopTask, TimeUnit.MINUTES.toMillis(durationMinutes));
        return START_NOT_STICKY;
    }

    private Notification statusNotification(String message) {

        Intent open = new Intent(this, ChargerActivity.class);
        PendingIntent pending = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this, STATUS_CHANNEL)
                .setSmallIcon(android.R.drawable.ic_popup_sync)
                .setContentTitle("EV Connect Notifier")
                .setContentText(message)
                .setContentIntent(pending)
                .setOngoing(true)
                .build();
    }

    private boolean inSchedule(SharedPreferences preferences) {
        try {
            int now = LocalTime.now(ZoneId.of("America/Los_Angeles")).toSecondOfDay() / 60;
            int start = LocalTime.parse(preferences.getString("start", "11:00")).toSecondOfDay() / 60;
            int end = LocalTime.parse(preferences.getString("end", "14:00")).toSecondOfDay() / 60;
            return start <= end ? now >= start && now <= end : now >= start || now <= end;
        } catch (RuntimeException error) {
            return false;
        }
    }

    private void check() {
        SharedPreferences preferences = SecureStore.preferences(this);
        if (!inSchedule(preferences)) {
            notifications.notify(STATUS_ID, statusNotification("Waiting for Pacific-time window"));
            return;
        }
        try {
            List<EvConnectClient.Port> ports = EvConnectClient.locations(this);
            Set<String> previous = new HashSet<>();
            JSONArray saved = new JSONArray(preferences.getString("availableIds", "[]"));
            for (int index = 0; index < saved.length(); index++) previous.add(saved.getString(index));

            Set<String> current = new HashSet<>();
            List<String> newlyAvailable = new ArrayList<>();
            for (EvConnectClient.Port port : ports) {
                if (!port.available) continue;
                current.add(port.id);
                if (!previous.contains(port.id)) newlyAvailable.add(port.label);
            }
            JSONArray next = new JSONArray();
            for (String id : current) next.put(id);
            if (!preferences.edit().putString("availableIds", next.toString()).putBoolean("hasBaseline", true)
                    .putLong("lastCheck", System.currentTimeMillis()).putString("lastError", "").commit()) {
                throw new IllegalStateException("Could not save availability state.");
            }

            if (!newlyAvailable.isEmpty()) {
                alert(newlyAvailable);
            }
            notifications.notify(STATUS_ID, statusNotification(current.size() + " of " + ports.size() + " connectors available"));
        } catch (Exception error) {
            String message = error.getMessage() == null ? "Check failed" : error.getMessage();
            preferences.edit().putString("lastError", message).apply();
            notifications.notify(STATUS_ID, statusNotification(message));
        }
    }

    private void alert(List<String> labels) {
        String title = labels.size() == 1 ? "Charger available" : labels.size() + " chargers available";
        StringBuilder body = new StringBuilder();
        for (int index = 0; index < Math.min(5, labels.size()); index++) {
            if (index > 0) body.append('\n');
            body.append(labels.get(index));
        }

        PendingIntent open = PendingIntent.getActivity(this, 1, new Intent(this, ChargerActivity.class),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        notifications.notify(2, new Notification.Builder(this, ALERT_CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title).setContentText(body.toString())
                .setStyle(new Notification.BigTextStyle().bigText(body.toString()))
            .setContentIntent(open)
            .setCategory(Notification.CATEGORY_STATUS)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setDefaults(Notification.DEFAULT_SOUND | Notification.DEFAULT_VIBRATE)
                .setAutoCancel(true).build());
    }

    @Override public void onDestroy() {

        if (stopTask != null) timer.removeCallbacks(stopTask);
        executor.shutdownNow();
        SecureStore.preferences(this).edit().putBoolean("running", false).apply();

        ChargerSnapshot.changed(this);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}