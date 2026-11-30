package os.pocket.home;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.net.TrafficStats;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Bundle;
import android.provider.Settings;
import android.provider.Telephony;
import android.text.format.Formatter;
import android.view.DisplayCutout;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextClock;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private static final String AP_CHANGED = "android.net.wifi.WIFI_AP_STATE_CHANGED";
    private static final String SETTINGS_PACKAGE = "com.android.settings";
    private static final int AP_DISABLING = 10;
    private static final int AP_OFF = 11;
    private static final int AP_ENABLING = 12;
    private static final int AP_ON = 13;
    private static final int AP_FAILED = 14;
    private static final int UNKNOWN = -1;
    private static final int STATUS_HIDDEN = 0;
    private static final int STATUS_POCKETOS = 1;
    private static final int STATUS_SAMSUNG = 2;

    private SharedPreferences preferences;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private boolean busy;
    private TetherControl.Action pending, queued;
    private int generation;
    private int ap = UNKNOWN;
    private int clients = UNKNOWN;
    private int statusMode;
    private long hotspotBytes = UNKNOWN;
    private ObjectDashboard dashboard;
    private int paper, ink;
    private Typeface plex;
    private String wifiBands;
    private TextView statusBattery;

    private final BroadcastReceiver readings = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_BATTERY_CHANGED.equals(intent.getAction())) {
                showBattery(intent);
            } else if (AP_CHANGED.equals(intent.getAction())) {
                int newState = intent.getIntExtra("wifi_state", UNKNOWN);
                if (newState < AP_DISABLING || newState > AP_FAILED) return;
                if (newState != ap) {
                    clients = UNKNOWN;
                    hotspotBytes = UNKNOWN;
                }
                ap = newState;
                renderHotspot();
                showUsage();
            }
        }
    };

    @Override public void onCreate(Bundle savedState) {
        preferences = getSharedPreferences("controls", MODE_PRIVATE);
        String appearance = preferences.getString("appearance", "system");
        boolean systemDark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
            == Configuration.UI_MODE_NIGHT_YES;
        boolean dark = "dark".equals(appearance) || ("system".equals(appearance) && systemDark);
        setTheme(dark ? R.style.ObjectDark : R.style.ObjectLight);
        super.onCreate(savedState);
        statusMode = preferences.getInt("status_bar", STATUS_HIDDEN);
        paper = dark ? 0xff000000 : 0xfff1eee7;
        ink = dark ? 0xfff1ebe1 : 0xff161512;
        plex = getResources().getFont(R.font.plex_mono_medium);
        wifiBands = readWifiBands();
        setContentView(createWindowContent(dark));
        showUsage();
        renderHotspot();
    }

    @Override protected void onStart() {
        super.onStart();
        registerReceiver(readings, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        registerReceiver(readings, new IntentFilter(AP_CHANGED));
        int currentAp = readHotspotState();
        if (currentAp != UNKNOWN && currentAp != ap) {
            ap = currentAp;
            clients = UNKNOWN;
            hotspotBytes = UNKNOWN;
            renderHotspot();
        }
        showUsage();
        if (directEnabled() && !busy) runControl(TetherControl.Action.STATUS);
    }

    @Override protected void onStop() {
        unregisterReceiver(readings);
        super.onStop();
    }

    @Override protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && statusMode != STATUS_SAMSUNG) hideStatusBar();
    }

    private void hideStatusBar() {
        View decor = getWindow().getDecorView();
        decor.setSystemUiVisibility(decor.getSystemUiVisibility()
            | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    private View createWindowContent(boolean dark) {
        int statusHeightId = getResources().getIdentifier("status_bar_height", "dimen", "android");
        int statusHeight = statusHeightId == 0 ? dp(24) : getResources().getDimensionPixelSize(statusHeightId);
        dashboard = new ObjectDashboard(this, dark, statusHeight, this::showOptions, this::toggleHotspot, () -> {
            showUsage();
            if (directEnabled()) runControl(TetherControl.Action.STATUS);
        }, () -> launch(new Intent(Intent.ACTION_DIAL)), this::openMessages, this::openTetherSettings);
        if (statusMode == STATUS_SAMSUNG) return dashboard;

        WindowManager.LayoutParams attributes = getWindow().getAttributes();
        attributes.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        getWindow().setAttributes(attributes);
        hideStatusBar();

        LinearLayout window = column();
        window.setBackgroundColor(paper);
        LinearLayout top = statusMode == STATUS_POCKETOS ? createStatusBar() : column();
        top.setMinimumHeight(statusHeight);
        window.addView(top, new LinearLayout.LayoutParams(-1, -2));
        window.addView(dashboard, new LinearLayout.LayoutParams(-1, 0, 1));
        window.setOnApplyWindowInsetsListener((view, insets) -> {
            DisplayCutout cutout = insets.getDisplayCutout();
            int insetTop = Math.max(statusHeight, insets.getStableInsetTop());
            if (cutout != null) insetTop = Math.max(insetTop, cutout.getSafeInsetTop());
            int left = cutout == null ? 0 : cutout.getSafeInsetLeft();
            int right = cutout == null ? 0 : cutout.getSafeInsetRight();
            // Keep the dashboard at the same inset while Samsung's status bar is hidden or revealed.
            top.setMinimumHeight(insetTop);
            dashboard.setTopInset(insetTop);
            view.setPadding(left, 0, right, 0);
            return insets;
        });
        return window;
    }

    private LinearLayout createStatusBar() {
        LinearLayout bar = row();
        bar.setPadding(dp(24), 0, dp(24), 0);
        TextClock clock = new TextClock(this);
        clock.setTypeface(plex);
        clock.setTextSize(12);
        clock.setTextColor(ink);
        clock.setIncludeFontPadding(false);
        clock.setMaxLines(1);
        bar.addView(clock, weight());
        statusBattery = plexLabel("—", 12, ink);
        statusBattery.setGravity(Gravity.END);
        bar.addView(statusBattery, weight());
        return bar;
    }

    private TextView plexLabel(String value, int size, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextColor(color);
        view.setTextSize(size);
        view.setTypeface(plex);
        view.setIncludeFontPadding(false);
        return view;
    }

    private void showOptions(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add("Trusted places").setOnMenuItemClickListener(item -> {
            launch(new Intent(this, PocketSettingsActivity.class));
            return true;
        });
        menu.getMenu().add("Lock screen").setOnMenuItemClickListener(item -> {
            launch(new Intent(this, PocketSettingsActivity.class).putExtra("lock_screen", true));
            return true;
        });
        menu.getMenu().add("Appearance").setOnMenuItemClickListener(item -> {
            String current = preferences.getString("appearance", "system");
            String[] values = {"system", "light", "dark"};
            int selected = "dark".equals(current) ? 2 : "light".equals(current) ? 1 : 0;
            new AlertDialog.Builder(this).setTitle("Appearance")
                .setSingleChoiceItems(new String[]{"Follow system", "Light", "Dark"}, selected, (dialog, which) -> {
                    preferences.edit().putString("appearance", values[which]).apply();
                    dialog.dismiss();
                    if (!current.equals(values[which])) recreate();
                }).setNegativeButton("Cancel", null).show();
            return true;
        });
        menu.getMenu().add("Status bar").setOnMenuItemClickListener(item -> {
            new AlertDialog.Builder(this).setTitle("Status bar")
                .setSingleChoiceItems(new String[]{"Hidden", "PocketOS", "Samsung"}, statusMode, (dialog, which) -> {
                    preferences.edit().putInt("status_bar", which).apply();
                    dialog.dismiss();
                    if (which != statusMode) recreate();
                }).setNegativeButton("Cancel", null).show();
            return true;
        });
        menu.getMenu().add("Navigation bar").setOnMenuItemClickListener(item -> {
            Intent navigation = new Intent().setClassName(SETTINGS_PACKAGE,
                SETTINGS_PACKAGE + ".Settings$NavigationBarSettingsActivity");
            if (!tryLaunch(navigation)) launch(new Intent(Settings.ACTION_DISPLAY_SETTINGS));
            return true;
        });
        if (directEnabled()) {
            menu.getMenu().add("Disable hotspot control")
                .setEnabled(!busy).setOnMenuItemClickListener(item -> {
                    preferences.edit().putBoolean("direct", false).apply();
                    TrustedPlaces.disable(this);
                    clients = UNKNOWN;
                    hotspotBytes = UNKNOWN;
                    showFeedback("You can revoke the PocketOS grant in Magisk.");
                    renderHotspot();
                    showUsage();
                    return true;
                });
        }
        menu.getMenu().add("Power settings").setOnMenuItemClickListener(item -> {
            launch(new Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS));
            return true;
        });
        menu.getMenu().add("Choose home app").setOnMenuItemClickListener(item -> {
            launch(new Intent(Settings.ACTION_HOME_SETTINGS));
            return true;
        });
        menu.getMenu().add("Font license").setOnMenuItemClickListener(item -> {
            showFontLicense();
            return true;
        });
        menu.show();
    }

    private void toggleHotspot() {
        TrustedPlaces.manualOverride(this);
        TetherControl.Action action = ap == AP_ON ? TetherControl.Action.OFF : TetherControl.Action.ON;
        if (busy && pending == TetherControl.Action.STATUS) {
            // A background status check is running; send the request once it reports the current state.
            queued = action;
            renderHotspot();
            return;
        }
        requestHotspot(action);
    }

    /** The on/off request in flight or waiting behind a status check, or null. */
    private TetherControl.Action target() {
        if (queued != null) return queued;
        return busy && pending != TetherControl.Action.STATUS ? pending : null;
    }

    private void requestHotspot(TetherControl.Action action) {
        if (directEnabled()) {
            runControl(action);
            return;
        }
        new AlertDialog.Builder(this).setTitle("Allow hotspot control")
            .setMessage("Approve PocketOS in Magisk to switch the hotspot and read its client count.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Continue", (dialog, which) -> runControl(action)).show();
    }

    private boolean directEnabled() { return TetherControl.supportedDevice() && preferences.getBoolean("direct", false); }

    private int readHotspotState() {
        WifiManager wifi = getApplicationContext().getSystemService(WifiManager.class);
        if (wifi == null) return UNKNOWN;
        try {
            int state = (Integer) WifiManager.class.getMethod("getWifiApState").invoke(wifi);
            return state >= AP_DISABLING && state <= AP_FAILED ? state : UNKNOWN;
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            return UNKNOWN;
        }
    }

    private String readWifiBands() {
        WifiManager wifi = getApplicationContext().getSystemService(WifiManager.class);
        if (wifi == null) return "";
        try {
            return wifi.is5GHzBandSupported() ? "5 GHz Wi-Fi supported" : "2.4 GHz Wi-Fi";
        } catch (RuntimeException unavailable) {
            return "";
        }
    }

    private void renderHotspot() {
        boolean supported = TetherControl.supportedDevice();
        boolean changing = ap == AP_ENABLING || ap == AP_DISABLING;
        TetherControl.Action requested = target();
        String status;
        if (!supported) status = "Direct control unavailable on this device";
        else if (requested == TetherControl.Action.ON) status = "Turning on…";
        else if (requested == TetherControl.Action.OFF) status = "Turning off…";
        else if (ap == AP_ENABLING) status = "Starting…";
        else if (ap == AP_DISABLING) status = "Stopping…";
        else if (ap == AP_FAILED) status = "Couldn’t start hotspot";
        else if (ap == UNKNOWN) status = "Status unavailable";
        else status = ap == AP_ON ? "On" : "Off";
        boolean settled = supported && requested == null && (ap == AP_ON || ap == AP_OFF);
        boolean canChange = supported && !changing && requested == null;
        dashboard.showHotspot(ap == AP_ON, canChange, status, settled ? wifiBands : status, busy);
        dashboard.showClients(ap == AP_ON ? clients : UNKNOWN);
        dashboard.showTraffic(ap == AP_ON && hotspotBytes >= 0
            ? Formatter.formatShortFileSize(this, hotspotBytes) : "\u2013");
    }

    private void runControl(TetherControl.Action action) {
        if (!TetherControl.supportedDevice() || busy) return;
        busy = true;
        pending = action;
        int request = ++generation;
        showFeedback(null);
        renderHotspot();
        String apk = getApplicationInfo().sourceDir;
        worker.execute(() -> {
            try {
                TetherControl.Reply reply = TetherControl.run(apk, action);
                runOnUiThread(() -> {
                    if (isDestroyed() || request != generation) return;
                    busy = false;
                    pending = null;
                    preferences.edit().putBoolean("direct", true).apply();
                    if (reply.state != UNKNOWN) {
                        ap = reply.state;
                        clients = reply.clients;
                        hotspotBytes = reply.hotspotBytes;
                    }
                    if (action != TetherControl.Action.STATUS && reply.result != 0 && ap != AP_FAILED) {
                        showFeedback(action == TetherControl.Action.ON ? "Couldn’t turn the hotspot on." : "Couldn’t turn the hotspot off.");
                    }
                    TetherControl.Action next = queued;
                    queued = null;
                    boolean settled = next == TetherControl.Action.ON ? ap == AP_ON || ap == AP_ENABLING
                        : ap == AP_OFF || ap == AP_DISABLING;
                    if (next != null && !settled) {
                        runControl(next);
                    } else {
                        renderHotspot();
                    }
                    showUsage();
                });
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } catch (Exception unavailable) {
                runOnUiThread(() -> {
                    if (isDestroyed() || request != generation) return;
                    busy = false;
                    pending = null;
                    queued = null;
                    preferences.edit().putBoolean("direct", false).apply();
                    clients = UNKNOWN;
                    hotspotBytes = UNKNOWN;
                    renderHotspot();
                    showUsage();
                    showFeedback("Hotspot control needs a working PocketOS grant in Magisk.");
                });
            }
        });
    }

    private void openMessages() {
        String smsPackage = Telephony.Sms.getDefaultSmsPackage(this);
        if (smsPackage != null) {
            Intent messaging = getPackageManager().getLaunchIntentForPackage(smsPackage);
            if (messaging != null && tryLaunch(messaging)) return;
        }
        Intent app = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING);
        if (!tryLaunch(app)) launch(new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")));
    }

    private void openTetherSettings() {
        Intent samsung = new Intent().setClassName(SETTINGS_PACKAGE, SETTINGS_PACKAGE + ".Settings$TetherSettingsActivity");
        Intent tether = new Intent("android.settings.TETHER_SETTINGS");
        if (tryLaunch(samsung) || tryLaunch(tether)) return;
        showFeedback("Open Connections, then Mobile Hotspot and Tethering.");
        launch(new Intent(Settings.ACTION_WIRELESS_SETTINGS));
    }

    private void launch(Intent intent) {
        if (!tryLaunch(intent)) showFeedback("This action is unavailable on your device.");
    }

    private boolean tryLaunch(Intent intent) {
        try { startActivity(intent); return true; }
        catch (ActivityNotFoundException | SecurityException unavailable) { return false; }
    }

    private void showBattery(Intent reading) {
        int level = reading.getIntExtra(BatteryManager.EXTRA_LEVEL, UNKNOWN);
        int scale = reading.getIntExtra(BatteryManager.EXTRA_SCALE, UNKNOWN);
        String charge = level >= 0 && scale > 0 ? Math.round(100f * level / scale) + "%" : "—";
        dashboard.showBattery(charge);
        if (statusBattery != null) statusBattery.setText(charge);
    }

    private void showUsage() {
        long rx = TrafficStats.getMobileRxBytes();
        long tx = TrafficStats.getMobileTxBytes();
        dashboard.showMobile(rx < 0 || tx < 0 ? "—" : Formatter.formatShortFileSize(this, rx + tx));
    }

    private void showFontLicense() {
        StringBuilder text = new StringBuilder();
        try (InputStream in = getResources().openRawResource(R.raw.font_license)) {
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            // Reflow the license's hard-wrapped lines into paragraphs for a narrow screen.
            boolean open = false, ruled = false;
            for (String line; (line = reader.readLine()) != null; ) {
                line = line.trim();
                if (line.isEmpty()) { text.append(open ? "\n\n" : ""); open = false; continue; }
                boolean rule = line.startsWith("-");
                if (open) text.append(rule || ruled || line.matches("^\\d+\\).*") ? "\n" : " ");
                ruled = rule;
                text.append(line);
                open = true;
            }
        } catch (IOException unavailable) {
            text.append("IBM Plex Mono is licensed under the SIL Open Font License, Version 1.1.");
        }
        for (int license : new int[]{R.raw.instrument_sans_license, R.raw.instrument_serif_license}) {
            try (InputStream in = getResources().openRawResource(license);
                    BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                text.append("\n\n");
                for (String line; (line = reader.readLine()) != null; ) text.append(line).append('\n');
            } catch (IOException unavailable) {
                text.append("\nInstrument Sans and Instrument Serif use the SIL Open Font License 1.1.");
            }
        }
        TextView body = label(text.toString(), 13, false, ink);
        body.setPadding(dp(24), dp(16), dp(24), dp(16));
        body.setTextIsSelectable(true);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(body);
        new AlertDialog.Builder(this).setTitle("Font license").setView(scroll)
            .setPositiveButton("Close", null).show();
    }

    private void showFeedback(String message) {
        dashboard.showFeedback(message);
    }

    private TextView label(String value, int size, boolean strong, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextColor(color);
        view.setTextSize(size);
        view.setTypeface(Typeface.create(strong ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        view.setIncludeFontPadding(false);
        return view;
    }

    private LinearLayout row() {
        LinearLayout view = new LinearLayout(this);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setOrientation(LinearLayout.HORIZONTAL);
        return view;
    }

    private LinearLayout column() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }

    private LinearLayout.LayoutParams weight() { return new LinearLayout.LayoutParams(0, -2, 1); }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

}
