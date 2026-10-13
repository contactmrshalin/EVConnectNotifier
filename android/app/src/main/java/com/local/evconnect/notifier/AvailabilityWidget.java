package com.local.evconnect.notifier;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import android.os.Bundle;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;
import java.util.List;

public final class AvailabilityWidget extends AppWidgetProvider {
    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        update(context, manager, ids);
    }

    @Override public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int id, Bundle options) {
        update(context, manager, new int[]{id});
    }

    @Override public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (ChargerSnapshot.CHANGED.equals(intent.getAction())) {
            AppWidgetManager manager = AppWidgetManager.getInstance(context);
            update(context, manager, manager.getAppWidgetIds(new ComponentName(context, AvailabilityWidget.class)));
        }
    }

    private static void update(Context context, AppWidgetManager manager, int[] ids) {
        List<EvConnectClient.Port> ports = ChargerSnapshot.read(context);
        SharedPreferences preferences = SecureStore.preferences(context);
        boolean hasData = preferences.getLong("chargersUpdated", 0) > 0;
        int count = 0;
        for (EvConnectClient.Port port : ports) if (port.available) count++;
        StringBuilder details = new StringBuilder();
        for (int index = 0; index < Math.min(3, ports.size()); index++) {
            if (index > 0) details.append('\n');
            EvConnectClient.Port port = ports.get(index);
            details.append(port.available ? "Available: " : "Unavailable: ").append(port.label);
        }
        String error = preferences.getString("availabilityError", "");
        boolean signedIn = EvConnectClient.sessionState(context).canResume;
        String state = !signedIn ? "Sign in from Settings" : !error.isEmpty() ? "Refresh failed / Last known"
                : preferences.getBoolean("running", false) ? "Monitoring on" : "Monitoring paused / Last known";
        PendingIntent open = PendingIntent.getActivity(context, 20,
                new Intent(context, ChargerActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent settings = PendingIntent.getActivity(context, 21, new Intent(context, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        for (int id : ids) {
            RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.availability_widget);

            int height = manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 160);
            views.setViewVisibility(R.id.widget_ports, height < 160 ? View.GONE : View.VISIBLE);
            views.setTextViewTextSize(R.id.widget_count, TypedValue.COMPLEX_UNIT_SP, height < 160 ? 18 : 22);
            if (height < 140) {
                int padding = Math.round(8 * context.getResources().getDisplayMetrics().density);
                views.setViewPadding(R.id.widget_root, padding, padding, padding, padding);
            }
            views.setTextViewText(R.id.widget_count, hasData ? count + " of " + ports.size() + " available" : "Not checked yet");
            views.setTextViewText(R.id.widget_ports, details.length() == 0
                    ? hasData ? "No chargers returned" : "No charger data yet" : details.toString());
            views.setTextViewText(R.id.widget_updated, ChargerSnapshot.updated(context));
            views.setTextViewText(R.id.widget_state, state);
            views.setOnClickPendingIntent(R.id.widget_root, open);
            views.setOnClickPendingIntent(R.id.widget_refresh, open);
            views.setOnClickPendingIntent(R.id.widget_settings, settings);
            manager.updateAppWidget(id, views);
        }
    }
}