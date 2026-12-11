package com.local.evconnect.notifier;

import android.content.Context;
import android.util.Base64;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

final class EvConnectClient {
    private static final String BASE_URL = "https://ops.evconnect.com";
    private static final String AUTH_PATH = "/mobile/rest/v6/auth";
    private static final String LOCATIONS_PATH = "/mobile/rest/v6/users/current/locations";

    static final class Port {
        final String id;
        final String label;
        final boolean available;
        final long chargingSince;

        Port(String id, String label, boolean available, long chargingSince) {
            this.id = id;
            this.label = label;
            this.available = available;
            this.chargingSince = chargingSince;
        }
    }

    private static final class Unauthorized extends Exception {
        Unauthorized(String message) { super(message); }
    }

    private static JSONObject request(String method, String path, JSONObject body, String token) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(BASE_URL + path).openConnection();
        connection.setRequestMethod(method);
        connection.setConnectTimeout(30000);
        connection.setReadTimeout(30000);
        connection.setRequestProperty("Accept", "application/json, text/plain, */*");
        connection.setRequestProperty("Accept-Language", "en-US");
        connection.setRequestProperty("Referer", BASE_URL + "/driver-portal");
        connection.setRequestProperty("X-Evc-Network-Id", "ev-connect");
        connection.setRequestProperty("X-Platform", "web");
        connection.setRequestProperty("mobile-app-version", "6.1.4");
        if (token != null && !token.isEmpty()) connection.setRequestProperty("EVC-API-TOKEN", token);
        if (body != null) {
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json;charset=UTF-8");
            connection.setRequestProperty("Origin", BASE_URL);
        }
        try {
            if (body != null) {
                try (java.io.OutputStream output = connection.getOutputStream()) {
                    output.write(body.toString().getBytes(StandardCharsets.UTF_8));
                }
            }
            int status = connection.getResponseCode();
            InputStream stream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
            String text;
            try (InputStream input = stream) {
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                if (input != null) {
                    byte[] buffer = new byte[4096];
                    int count;
                    while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                }
                text = output.toString(StandardCharsets.UTF_8.name());
            }

                JSONObject result = text.isEmpty() ? new JSONObject() : text.trim().startsWith("[")
                    ? new JSONObject().put("locations", new JSONArray(text)) : new JSONObject(text);
            if (status == 401 || status == 403) throw new Unauthorized(result.optString("message", "Session expired. Sign in again."));
            if (status >= 400) throw new IllegalStateException(result.optString("message", "EV Connect HTTP " + status));
            return result;
        } finally {
            connection.disconnect();
        }
    }

    private static JSONObject claims(String token) {
        try {
            String[] parts = token.split("\\.");
            if (parts.length != 3) return null;
            return new JSONObject(new String(Base64.decode(parts[1], Base64.URL_SAFE | Base64.NO_WRAP), StandardCharsets.UTF_8));
        } catch (Exception ignored) {
            return null;
        }
    }

    private static void findTokens(Object node, JSONObject result) throws Exception {
        if (node instanceof String) {
            String token = (String) node;
            JSONObject payload = claims(token);
            if (payload == null) return;
            if (payload.has("userRole") || payload.has("refreshTokenInfoId")) result.put("apiToken", token);
            else if (payload.has("createdTimeMillis")) result.put("refreshToken", token);
        } else if (node instanceof JSONObject) {
            JSONObject object = (JSONObject) node;
            for (java.util.Iterator<String> keys = object.keys(); keys.hasNext(); ) {
                findTokens(object.get(keys.next()), result);
            }
        } else if (node instanceof JSONArray) {
            JSONArray array = (JSONArray) node;
            for (int index = 0; index < array.length(); index++) findTokens(array.get(index), result);
        }
    }

    private static JSONObject tokenPair(JSONObject response) throws Exception {
        JSONObject result = new JSONObject();
        findTokens(response, result);
        if (result.optString("apiToken").isEmpty()) throw new IllegalStateException("No API token returned.");
        return result;
    }

    static synchronized void login(Context context, String email, String password) throws Exception {
        JSONObject body = new JSONObject().put("email", email).put("password", password).put("networkId", "ev-connect");
        JSONObject session = tokenPair(request("POST", AUTH_PATH, body, null));
        SecureStore.saveSession(context, session);

        SecureStore.preferences(context).edit().remove("availableIds").remove("hasBaseline").remove("loginRequired")

            .remove("chargers").remove("chargersUpdated").remove("availabilityError")
            .putString("email", email).commit();
        ChargerSnapshot.changed(context);
    }

    static final class SessionState {
        final String accessStatus;
        final String refreshStatus;
        final boolean canResume;

        SessionState(String accessStatus, String refreshStatus, boolean canResume) {
            this.accessStatus = accessStatus;
            this.refreshStatus = refreshStatus;
            this.canResume = canResume;
        }
    }

    private static String tokenStatus(String token) {
        if (token.isEmpty()) return "Not saved";
        JSONObject payload = claims(token);
        if (payload == null || payload.optLong("exp") <= 0) return "Saved; expiry unknown";
        return payload.optLong("exp") <= System.currentTimeMillis() / 1000L ? "Expired" : "Not expired";
    }

    static SessionState sessionState(Context context) {
        try {
            JSONObject session = SecureStore.session(context);
            String access = tokenStatus(session.optString("apiToken"));
            String refresh = tokenStatus(session.optString("refreshToken"));
            boolean usable = (!access.equals("Not saved") && !access.equals("Expired"))
                    || (!refresh.equals("Not saved") && !refresh.equals("Expired"));
            return new SessionState(access, refresh, usable
                    && !SecureStore.preferences(context).getBoolean("loginRequired", false));
        } catch (Exception error) {
            return new SessionState("Unreadable", "Unreadable", false);
        }
    }

    static boolean isAuthenticationFailure(Exception error) {
        return error instanceof Unauthorized;
    }

    private static JSONObject refresh(Context context, JSONObject session) throws Exception {
        String refreshToken = session.optString("refreshToken");
        if (refreshToken.isEmpty()) throw new Unauthorized("Session expired. Sign in again.");
        JSONObject next = tokenPair(request("PUT", AUTH_PATH, new JSONObject().put("token", refreshToken), null));
        if (next.optString("refreshToken").isEmpty()) next.put("refreshToken", refreshToken);
        SecureStore.saveSession(context, next);
        return next;
    }

    static synchronized List<Port> locations(Context context) throws Exception {

        try {
            List<Port> ports = fetchLocations(context);
            ChargerSnapshot.save(context, ports);
            return ports;
        } catch (Exception error) {
            ChargerSnapshot.failed(context, error);
            throw error;
        }
    }

    private static List<Port> fetchLocations(Context context) throws Exception {
        JSONObject session = SecureStore.session(context);
        if (session.length() == 0) throw new IllegalStateException("Sign in first.");
        JSONObject payload = claims(session.optString("apiToken"));

        long secondsRemaining = payload == null || payload.optLong("exp") <= 0 ? Long.MAX_VALUE
            : payload.optLong("exp") - System.currentTimeMillis() / 1000L;
        boolean canRefresh = !session.optString("refreshToken").isEmpty()
            && !tokenStatus(session.optString("refreshToken")).equals("Expired");
        if (session.optString("apiToken").isEmpty() || secondsRemaining <= 0
            || (secondsRemaining < 300 && canRefresh)) {
            session = refresh(context, session);
        }
        JSONObject response;
        try {
            response = request("GET", LOCATIONS_PATH, null, session.optString("apiToken"));
        } catch (Unauthorized error) {
            session = refresh(context, session);
            response = request("GET", LOCATIONS_PATH, null, session.optString("apiToken"));
        }
        JSONArray locations = response.optJSONArray("locations");
        if (locations == null) locations = response.optJSONArray("data");
        if (locations == null) locations = response.optJSONArray("content");
        if (locations == null) locations = response.optJSONArray("results");
        if (locations == null) throw new IllegalStateException("Unexpected locations response.");
        List<Port> ports = new ArrayList<>();
        for (int locationIndex = 0; locationIndex < locations.length(); locationIndex++) {
            JSONObject location = locations.optJSONObject(locationIndex);
            if (location == null) continue;
            String name = location.optString("locationName", location.optString("organizationName", "Unknown location"));
            JSONArray stations = location.optJSONArray("ports");
            if (stations == null) continue;
            for (int stationIndex = 0; stationIndex < stations.length(); stationIndex++) {
                JSONObject station = stations.optJSONObject(stationIndex);
                if (station == null) continue;
                String qr = station.optString("qrCode");
                String stationId = station.optString("portId");
                String prefix = qr.isEmpty() ? "Station " + stationId : "QR " + qr;
                JSONArray connectors = station.optJSONArray("connectors");
                int count = connectors == null || connectors.length() == 0 ? 1 : connectors.length();
                for (int index = 0; index < count; index++) {
                    JSONObject connector = connectors == null ? null : connectors.optJSONObject(index);
                    String connectorStatus = connector == null ? "" : connector.optString("connectorStatus");
                    String serviceStatus = connector == null ? "" : connector.optString("serviceStatus");
                    String suffix = count > 1 && connector != null && !connector.optString("connectorName").isEmpty()
                            ? " (" + connector.optString("connectorName") + ")" : "";
                    boolean available = !connectorStatus.isEmpty() || !serviceStatus.isEmpty()
                            ? (connectorStatus.isEmpty() || available(connectorStatus))
                                && (serviceStatus.isEmpty() || available(serviceStatus))
                            : available(station.optString("status"));
                    String id = connector == null ? "" : connector.optString("externalId");
                    if (id.isEmpty()) id = stationId + ":" + (connector == null ? index : connector.optString("connectorId", String.valueOf(index)));
                    String status = serviceStatus.isEmpty() ? connectorStatus : serviceStatus;
                    long since = isCharging(status) ? reportedAt(connector, station) : 0;
                    ports.add(new Port(id, prefix + suffix + " - " + name, available, since));
                }
            }
        }
        return ports;
    }

    private static boolean isCharging(String status) {
        switch (status.trim().toUpperCase(Locale.US).replace(' ', '_')) {
            case "CHARGING": case "IN_USE": case "INUSE": case "OCCUPIED": return true;
            default: return false;
        }
    }

    // serviceStatusReportedAt may be epoch seconds, epoch milliseconds, or ISO-8601.
    private static long reportedAt(JSONObject... nodes) {
        for (JSONObject node : nodes) {
            if (node == null || !node.has("serviceStatusReportedAt")) continue;
            Object value = node.opt("serviceStatusReportedAt");
            if (value instanceof Number) {
                long number = ((Number) value).longValue();
                if (number > 0) return number < 100000000000L ? number * 1000L : number;
            } else if (value instanceof String) {
                String text = ((String) value).trim();
                try {
                    long number = Long.parseLong(text);
                    if (number > 0) return number < 100000000000L ? number * 1000L : number;
                } catch (NumberFormatException ignored) { }
                try {
                    return java.time.Instant.parse(text).toEpochMilli();
                } catch (Exception ignored) { }
                try {
                    return java.time.OffsetDateTime.parse(text).toInstant().toEpochMilli();
                } catch (Exception ignored) { }
            }
        }
        return 0;
    }

    private static boolean available(String status) {
        switch (status.trim().toUpperCase(Locale.US).replace(' ', '_')) {
            case "AVAILABLE": case "READY": case "IDLE": case "OPERATIVE": return true;
            default: return false;
        }
    }

    private EvConnectClient() { }
}