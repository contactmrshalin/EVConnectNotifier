package com.local.evconnect.notifier;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import android.widget.EditText;
import android.widget.ImageView;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.text.Editable;
import android.text.TextWatcher;
import android.graphics.drawable.ColorDrawable;
import java.util.Locale;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class ChargerActivity extends Activity {

    private static final int INK = AppUi.INK;
    private static final int GREEN = AppUi.GREEN;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<EvConnectClient.Port> ports = new ArrayList<>();
    private TextView summary;

    private TextView unavailableCount;
    private TextView totalCount;
    private TextView listHeading;
    private TextView monitoring;
    private RadioGroup filters;
    private int selectedFilter;
    private String query = "";
    private TextView updated;
    private TextView state;
    private TextView empty;
    private ImageButton refresh;
    private boolean refreshing;
    private final BaseAdapter adapter = new BaseAdapter() {
        @Override public int getCount() { return ports.size(); }
        @Override public Object getItem(int position) { return ports.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override public View getView(int position, View recycled, ViewGroup parent) {
            EvConnectClient.Port port = ports.get(position);
            LinearLayout row;
            RowViews views;
            if (recycled instanceof LinearLayout) {
                row = (LinearLayout) recycled;
                views = (RowViews) row.getTag();
            } else {
                row = new LinearLayout(ChargerActivity.this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(14), dp(16), dp(14), dp(16));
                row.setBackgroundColor(Color.WHITE);
                ImageView charging = new ImageView(ChargerActivity.this);

                charging.setImageResource(R.drawable.ic_ev_station);
                charging.setPadding(dp(10), dp(10), dp(10), dp(10));
                row.addView(charging, new LinearLayout.LayoutParams(dp(44), dp(44)));
                LinearLayout content = new LinearLayout(ChargerActivity.this);
                content.setOrientation(LinearLayout.VERTICAL);
                content.setPadding(dp(14), 0, 0, 0);
                TextView name = AppUi.text(ChargerActivity.this, "", 15, INK, true);
                TextView availability = AppUi.text(ChargerActivity.this, "", 12, GREEN, true);
                availability.setPadding(0, dp(7), 0, 0);
                content.addView(name);
                content.addView(availability);
                row.addView(content, new LinearLayout.LayoutParams(0, -2, 1));
                views = new RowViews(charging, name, availability);
                row.setTag(views);
            }
            views.name.setText(port.label);
            views.availability.setText(port.available ? "Available"
                    : port.chargingSince > 0 ? "Charging for " + ChargerSnapshot.duration(port.chargingSince) : "Unavailable");
            views.availability.setTextColor(port.available ? GREEN : AppUi.MUTED);
            views.charging.setImageTintList(ColorStateList.valueOf(port.available ? GREEN : AppUi.MUTED));
            views.charging.setBackground(AppUi.surface(ChargerActivity.this,
                    port.available ? AppUi.MINT : AppUi.BACKGROUND, Color.TRANSPARENT));
            return row;
        }
    };

    private static final class RowViews {
        final ImageView charging;
        final TextView name;
        final TextView availability;

        RowViews(ImageView charging, TextView name, TextView availability) {
            this.charging = charging;
            this.name = name;
            this.availability = availability;
        }
    }
    private final BroadcastReceiver changes = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { render(); }
    };
    private final Runnable clock = new Runnable() {
        @Override public void run() {
            render();
            handler.postDelayed(this, 60000L);
        }
    };

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        getWindow().setStatusBarColor(AppUi.BACKGROUND);
        getWindow().setNavigationBarColor(AppUi.BACKGROUND);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(12), dp(20), dp(8));
        root.setBackgroundColor(AppUi.BACKGROUND);
        setContentView(root);

        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_ev_station);
        logo.setImageTintList(ColorStateList.valueOf(GREEN));
        logo.setContentDescription("EV Connect");
        LinearLayout.LayoutParams logoParams = new LinearLayout.LayoutParams(dp(30), dp(30));
        logoParams.setMarginEnd(dp(10));
        toolbar.addView(logo, logoParams);
        LinearLayout brand = new LinearLayout(this);
        brand.setOrientation(LinearLayout.VERTICAL);
        TextView title = AppUi.text(this, "EV Connect", 23, INK, true);
        brand.addView(title);
        TextView subtitle = AppUi.text(this, "Charger monitor", 12, AppUi.MUTED, false);
        subtitle.setPadding(0, dp(4), 0, 0);
        brand.addView(subtitle);
        toolbar.addView(brand, new LinearLayout.LayoutParams(0, -2, 1));
        refresh = icon(android.R.drawable.ic_popup_sync, "Refresh availability");
        refresh.setOnClickListener(view -> refresh());
        toolbar.addView(refresh);
        ImageButton settings = icon(android.R.drawable.ic_menu_preferences, "Settings");
        settings.setOnClickListener(view -> openSettings());
        toolbar.addView(settings);
        root.addView(toolbar);

        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        statusRow.setPadding(0, dp(24), 0, dp(12));
        TextView heading = AppUi.text(this, "Availability", 18, INK, true);
        statusRow.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        monitoring = AppUi.badge(this, "Paused", false);
        statusRow.addView(monitoring);
        root.addView(statusRow);
        LinearLayout metrics = new LinearLayout(this);
        summary = metric(metrics, "Available", GREEN);
        unavailableCount = metric(metrics, "Unavailable", AppUi.MUTED);
        totalCount = metric(metrics, "Total", INK);
        root.addView(metrics);
        updated = AppUi.text(this, "Not checked yet", 11, AppUi.MUTED, false);
        updated.setPadding(0, dp(12), 0, dp(8));
        root.addView(updated);
        state = AppUi.text(this, "", 13, AppUi.MUTED, false);
        state.setPadding(0, 0, 0, dp(12));
        root.addView(state);

        LinearLayout listToolbar = new LinearLayout(this);
        listToolbar.setGravity(Gravity.CENTER_VERTICAL);
        listHeading = AppUi.text(this, "Chargers", 18, INK, true);
        listToolbar.addView(listHeading, new LinearLayout.LayoutParams(0, -2, 1));
        ImageButton widget = icon(android.R.drawable.ic_input_add, "Add home-screen widget");
        widget.setOnClickListener(view -> {
            AppWidgetManager manager = getSystemService(AppWidgetManager.class);
            if (manager.isRequestPinAppWidgetSupported()) {
                manager.requestPinAppWidget(new ComponentName(this, AvailabilityWidget.class), null, null);
            } else {
                state.setText("Add EV Connect from your launcher's widget picker.");
            }
        });
        listToolbar.addView(widget);
        root.addView(listToolbar);

        EditText search = new EditText(this);
        search.setHint("Search chargers or locations");
        search.setSingleLine(true);
        search.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        AppUi.input(search);
        root.addView(search);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence value, int start, int before, int count) {
                query = value.toString().trim().toLowerCase(Locale.ROOT);
                render();
            }
            @Override public void afterTextChanged(Editable value) { }
        });
        filters = new RadioGroup(this);
        filters.setOrientation(LinearLayout.HORIZONTAL);
        filters.setPadding(0, dp(10), 0, dp(12));
        for (int index = 0; index < 4; index++) {
            RadioButton filter = new RadioButton(this);
            filter.setId(index + 100);
            filter.setButtonDrawable((android.graphics.drawable.Drawable) null);
            filter.setText(new String[]{"All", "Available", "Unavailable", "Charging"}[index]);
            filter.setTextSize(12);
            filter.setGravity(Gravity.CENTER);
            filter.setPadding(dp(4), dp(12), dp(4), dp(12));
            filter.setMinHeight(dp(48));
            filter.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            filters.addView(filter, new RadioGroup.LayoutParams(0, -2, 1));
        }
        root.addView(filters);
        filters.check(100);
        filters.setOnCheckedChangeListener((group, checked) -> {
            selectedFilter = checked - 100;
            render();
        });

        ListView list = new ListView(this);
        list.setDivider(new ColorDrawable(AppUi.LINE));
        list.setDividerHeight(dp(1));
        list.setSelector(new ColorDrawable(Color.TRANSPARENT));
        list.setAdapter(adapter);
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        empty = AppUi.text(this, "No charger data yet", 15, AppUi.MUTED, false);
        empty.setPadding(dp(20), dp(24), dp(20), dp(24));
        empty.setGravity(Gravity.CENTER);
        root.addView(empty, new LinearLayout.LayoutParams(-1, 0, 1));
        list.setEmptyView(empty);
    }

    @Override protected void onStart() {
        super.onStart();
        IntentFilter filter = new IntentFilter(ChargerSnapshot.CHANGED);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(changes, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(changes, filter);
        handler.post(clock);
    }

    @Override protected void onResume() {
        super.onResume();
        render();
        refresh();
    }

    private void refresh() {
        if (refreshing) return;
        if (!EvConnectClient.sessionState(this).canResume) {
            state.setText("Sign in from Settings to check availability.");
            return;
        }
        refreshing = true;
        refresh.setEnabled(false);

        render();
        executor.execute(() -> {
            try {
                EvConnectClient.locations(this);
            } catch (Exception error) {
                ChargerSnapshot.failed(this, error);
            }
            runOnUiThread(() -> {
                refreshing = false;
                if (isDestroyed()) return;
                refresh.setEnabled(true);
                render();
            });
        });
    }

    private void render() {

        List<EvConnectClient.Port> all = ChargerSnapshot.read(this);
        ports.clear();
        int available = 0;
        for (EvConnectClient.Port port : all) {
            if (port.available) available++;
            boolean matches = selectedFilter == 0 || (selectedFilter == 1 ? port.available
                    : selectedFilter == 2 ? !port.available : port.chargingSince > 0);
            if (matches && port.label.toLowerCase(Locale.ROOT).contains(query)) ports.add(port);
        }
        boolean hasData = SecureStore.preferences(this).getLong("chargersUpdated", 0) > 0;
        summary.setText(hasData ? Integer.toString(available) : "--");
        unavailableCount.setText(hasData ? Integer.toString(all.size() - available) : "--");
        totalCount.setText(hasData ? Integer.toString(all.size()) : "--");
        listHeading.setText("Chargers" + (hasData ? " (" + ports.size() + ")" : ""));
        updated.setText(ChargerSnapshot.updated(this));
        String error = SecureStore.preferences(this).getString("availabilityError", "");
        boolean running = SecureStore.preferences(this).getBoolean("running", false);
        monitoring.setText(running ? "Monitoring on" : "Paused");
        monitoring.setTextColor(running ? GREEN : AppUi.MUTED);
        monitoring.setBackground(AppUi.surface(this, running ? AppUi.MINT : AppUi.LINE, Color.TRANSPARENT));
        state.setTextColor(!error.isEmpty() ? AppUi.AMBER : AppUi.MUTED);
        if (!EvConnectClient.sessionState(this).canResume) state.setText("Sign in from Settings to check availability.");
        else if (refreshing) state.setText("Checking availability...");
        else if (!error.isEmpty()) state.setText("Refresh failed. Last known availability shown.\n" + error);
        else state.setText(running ? "Checks every " + SecureStore.preferences(this).getInt("intervalMinutes", 5) + " min during your daily window"
                : "Last known availability. Background checks are paused.");
        empty.setText(!hasData ? "No charger data yet. Sign in from Settings."
                : all.isEmpty() ? "No chargers returned for this account." : "No chargers match this view.");
        for (int index = 0; index < filters.getChildCount(); index++) {
            RadioButton filter = (RadioButton) filters.getChildAt(index);
            filter.setTextColor(index == selectedFilter ? Color.WHITE : AppUi.MUTED);
            filter.setBackground(AppUi.surface(this, index == selectedFilter ? GREEN : Color.TRANSPARENT, Color.TRANSPARENT));
        }
        adapter.notifyDataSetChanged();
    }

    private void openSettings() { startActivity(new Intent(this, MainActivity.class)); }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private TextView metric(LinearLayout parent, String caption, int color) {
        LinearLayout metric = new LinearLayout(this);
        metric.setOrientation(LinearLayout.VERTICAL);
        TextView value = AppUi.text(this, "--", 30, color, true);
        value.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        metric.addView(value);
        TextView label = AppUi.text(this, caption, 12, AppUi.MUTED, false);
        label.setPadding(0, dp(6), 0, 0);
        metric.addView(label);
        parent.addView(metric, new LinearLayout.LayoutParams(0, -2, 1));
        return value;
    }

    private ImageButton icon(int resource, String description) {

        return AppUi.icon(this, resource, description);
    }

    @Override protected void onStop() {
        handler.removeCallbacks(clock);
        unregisterReceiver(changes);
        super.onStop();
    }

    @Override protected void onDestroy() {
        executor.shutdown();
        super.onDestroy();
    }
}