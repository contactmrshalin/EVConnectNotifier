package com.local.evconnect.notifier;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

final class ChargerSnapshot {
    static final String CHANGED = "com.local.evconnect.notifier.AVAILABILITY_CHANGED";

    static void save(Context context, List<EvConnectClient.Port> ports) throws Exception {
        JSONArray data = new JSONArray();
        for (EvConnectClient.Port port : ports) {
            data.put(new JSONObject().put("id", port.id).put("label", port.label).put("available", port.available)
                    .put("chargingSince", port.chargingSince));
        }
        if (!SecureStore.preferences(context).edit().putString("chargers", data.toString())
                .putLong("chargersUpdated", System.currentTimeMillis()).remove("availabilityError").commit()) {
            throw new IllegalStateException("Could not save charger availability.");
        }
        changed(context);
    }

    static List<EvConnectClient.Port> read(Context context) {
        List<EvConnectClient.Port> ports = new ArrayList<>();
        try {
            JSONArray data = new JSONArray(SecureStore.preferences(context).getString("chargers", "[]"));
            for (int index = 0; index < data.length(); index++) {
                JSONObject port = data.getJSONObject(index);
                ports.add(new EvConnectClient.Port(port.getString("id"), port.getString("label"), port.getBoolean("available"), port.optLong("chargingSince", 0)));
            }
        } catch (Exception error) {
            ports.clear();
        }
        ports.sort(Comparator.comparing((EvConnectClient.Port port) -> !port.available)
                .thenComparing(port -> port.chargingSince == 0 ? Long.MAX_VALUE : port.chargingSince)
                .thenComparing(port -> port.label, String.CASE_INSENSITIVE_ORDER));
        return ports;
    }

    static String duration(long since) {
        long minutes = Math.max(0, (System.currentTimeMillis() - since) / 60000L);
        String elapsed = minutes >= 60 ? (minutes / 60) + "h " + (minutes % 60) + "m" : minutes + "m";
        return elapsed + " (since " + DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date(since)) + ")";
    }

    static String updated(Context context) {
        SharedPreferences preferences = SecureStore.preferences(context);
        long time = preferences.getLong("chargersUpdated", 0);
        if (time == 0) return "Not checked yet";
        long ageMinutes = Math.max(0, (System.currentTimeMillis() - time) / 60000L);
        String age = ageMinutes < 1 ? "just now" : ageMinutes + " min ago";
        return "Updated " + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(new Date(time))
                + " (" + age + ")";
    }

    static void failed(Context context, Exception error) {
        SharedPreferences.Editor editor = SecureStore.preferences(context).edit()
                .putString("availabilityError", error.getMessage() == null ? "Check failed" : error.getMessage());
        if (EvConnectClient.isAuthenticationFailure(error)) editor.putBoolean("loginRequired", true);
        editor.apply();
        changed(context);
    }

    static void changed(Context context) {
        context.sendBroadcast(new Intent(CHANGED).setPackage(context.getPackageName()));
    }

    private ChargerSnapshot() { }
}