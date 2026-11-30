package os.pocket.home;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.TrafficStats;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.os.Bundle;
import android.provider.Settings;
import android.provider.Telephony;
import android.text.Layout;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.format.Formatter;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.DisplayCutout;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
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
    private Panel.Tones tones;
    private float keyLabelPx;
    private Typeface plex;
    private String wifiBands;
    private Icon refresh;
    private Panel.Rocker hotspotSwitch;
    private TextView wordmark, hotspotStatus, batteryValue, dataValue, feedback, statusBattery;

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
        setTheme(dark ? R.style.PocketDark : R.style.PocketTheme);
        super.onCreate(savedState);
        statusMode = preferences.getInt("status_bar", STATUS_HIDDEN);
        // Graphite switch plate (dark) and pale stone plate (light); one signal green marks "on".
        tones = dark
            ? new Panel.Tones(tone("1E2022"), tone("111213"), tone("2E3135"), tone("3D4146"), tone("151617"),
                tone("191B1D"), tone("E3E5E7"), tone("969CA1"), tone("8EE6A8"), tone("0F2A19"))
            : new Panel.Tones(tone("D8DADB"), tone("ABB0B4"), tone("E9EBEC"), tone("F8F9F9"), tone("A3A8AC"),
                tone("C6C9CC"), tone("1C1F22"), tone("555B60"), tone("1D7044"), tone("FFFFFF"));
        plex = getResources().getFont(R.font.plex_mono_medium);
        wifiBands = readWifiBands();
        setContentView(createWindowContent());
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

    private View createWindowContent() {
        View dashboard = createScreen();
        if (statusMode == STATUS_SAMSUNG) return dashboard;

        WindowManager.LayoutParams attributes = getWindow().getAttributes();
        attributes.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        getWindow().setAttributes(attributes);
        hideStatusBar();

        LinearLayout window = column();
        window.setBackgroundColor(tones.plate);
        LinearLayout top = statusMode == STATUS_POCKETOS ? createStatusBar() : column();
        int statusHeightId = getResources().getIdentifier("status_bar_height", "dimen", "android");
        int statusHeight = statusHeightId == 0 ? dp(24) : getResources().getDimensionPixelSize(statusHeightId);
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
        clock.setTextColor(tones.ink);
        clock.setIncludeFontPadding(false);
        clock.setMaxLines(1);
        bar.addView(clock, weight());
        statusBattery = plexLabel("—", 12, tones.ink);
        statusBattery.setGravity(Gravity.END);
        bar.addView(statusBattery, weight());
        return bar;
    }

    private View createScreen() {
        Configuration config = getResources().getConfiguration();
        float fontScale = Math.max(1f, config.fontScale);
        // Short screens and large text trade the open plate for scrollable, tighter spacing.
        boolean compact = config.screenHeightDp / fontScale < 600;
        int side = config.screenWidthDp < 340 ? 16 : 24;
        int top = Math.max(compact ? 40 : 64, Math.min(120, Math.round(config.screenHeightDp * 0.155f / fontScale)));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(tones.plate);
        LinearLayout content = column();
        content.setPadding(dp(side), 0, dp(side), dp(compact ? 16 : 24));
        scroll.addView(content);

        FrameLayout head = new FrameLayout(this);
        Icon menu = new Icon(this, Icon.MENU, tones.muted);
        menu.setContentDescription("PocketOS options");
        menu.setBackground(touch(tones.ink, 24));
        menu.setFocusable(true);
        menu.setOnClickListener(this::showOptions);
        FrameLayout.LayoutParams menuLayout = new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.END | Gravity.TOP);
        menuLayout.topMargin = dp(8);
        menuLayout.setMarginEnd(-dp(12));
        head.addView(menu, menuLayout);
        content.addView(head, new LinearLayout.LayoutParams(-1, dp(top)));

        wordmark = plexLabel("PocketOS_", 30, tones.ink);
        wordmark.setLetterSpacing(-0.01f);
        wordmark.setContentDescription("PocketOS");
        wordmark.setAccessibilityHeading(true);
        wordmark.setGravity(Gravity.CENTER);
        wordmark.setMaxLines(1);
        wordmark.setAutoSizeTextTypeUniformWithConfiguration(16, 30, 1, TypedValue.COMPLEX_UNIT_SP);
        content.addView(wordmark, new LinearLayout.LayoutParams(-1, -2));

        addSpacer(content, compact ? 32 : 48, 1f);

        // Hotspot: an engraved label, the rocker, then one readout line.
        content.addView(engraving("Hotspot"));
        hotspotSwitch = new Panel.Rocker(this, tones, plex);
        hotspotSwitch.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        hotspotSwitch.setOnClickListener(v -> {
            int touched = hotspotSwitch.takeTouchedSide();
            // A tap on the half already pressed in leaves the hotspot as it is, like a physical rocker.
            if (touched == Panel.NONE || (touched == Panel.ON) != hotspotSwitch.isChecked()) toggleHotspot();
        });
        add(content, hotspotSwitch, 10);
        hotspotStatus = plexLabel("", 13, tones.muted);
        hotspotStatus.setGravity(Gravity.CENTER);
        hotspotStatus.setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED);
        hotspotStatus.setLineSpacing(dp(3), 1f);
        add(content, hotspotStatus, 12);
        feedback = label("", 14, false, tones.ink);
        feedback.setGravity(Gravity.CENTER);
        feedback.setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED);
        feedback.setLineSpacing(dp(3), 1f);
        feedback.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        feedback.setVisibility(View.GONE);
        add(content, feedback, 8);

        // The refresh control sits between the readings so both have equal space.
        boolean stack = config.screenWidthDp / config.fontScale < 230;
        LinearLayout readings = stack ? column() : row();
        readings.setGravity(stack ? Gravity.CENTER_HORIZONTAL : Gravity.TOP);
        batteryValue = addReading(readings, "Battery", null);
        refresh = new Icon(this, Icon.REFRESH, tones.muted);
        refresh.setBox(20, 1.8f);
        refresh.setContentDescription("Refresh readings");
        refresh.setBackground(touch(tones.ink, 24));
        refresh.setFocusable(true);
        refresh.setOnClickListener(v -> {
            showUsage();
            if (directEnabled()) runControl(TetherControl.Action.STATUS);
        });
        LinearLayout.LayoutParams refreshLayout = new LinearLayout.LayoutParams(dp(48), dp(48));
        if (stack) {
            dataValue = addReading(readings, "Mobile data", "since boot");
            refreshLayout.topMargin = dp(8);
        } else {
            refreshLayout.gravity = Gravity.CENTER_VERTICAL;
        }
        readings.addView(refresh, refreshLayout);
        if (!stack) dataValue = addReading(readings, "Mobile data", "since boot");
        add(content, readings, compact ? 28 : 40);

        addSpacer(content, compact ? 32 : 40, 1.6f);

        // Compact shortcut faces sit on the plate with separate, larger touch targets.
        LinearLayout shortcuts = row();
        Paint probe = new Paint();
        probe.setTypeface(plex);
        probe.setLetterSpacing(0.06f);
        keyLabelPx = 12 * getResources().getDisplayMetrics().scaledDensity;
        probe.setTextSize(keyLabelPx);
        float keyInner = dp((config.screenWidthDp - 2 * side) / 3 - 8);
        float longest = probe.measureText("MESSAGES");
        if (longest > keyInner) keyLabelPx = Math.max(dp(10), keyLabelPx * keyInner / longest);
        addKey(shortcuts, "Calls", "Calls", Icon.PHONE, () -> launch(new Intent(Intent.ACTION_DIAL)));
        addKey(shortcuts, "Messages", "Messages", Icon.MESSAGE, this::openMessages);
        addKey(shortcuts, "USB", "USB tethering", Icon.USB, this::openTetherSettings);
        content.addView(shortcuts, new LinearLayout.LayoutParams(-1, -2));
        return scroll;
    }

    private void addSpacer(LinearLayout parent, int minimum, float share) {
        View space = new View(this);
        space.setMinimumHeight(dp(minimum));
        parent.addView(space, new LinearLayout.LayoutParams(-1, 0, share));
    }

    private TextView engraving(String text) {
        TextView view = plexLabel(text, 11, tones.muted);
        view.setAllCaps(true);
        view.setGravity(Gravity.CENTER);
        view.setLetterSpacing(0.09f);
        return view;
    }

    private TextView addReading(LinearLayout group, String title, String note) {
        LinearLayout box = column();
        box.setScreenReaderFocusable(true);
        box.addView(engraving(title));
        TextView value = plexLabel("—", 26, tones.ink);
        value.setGravity(Gravity.CENTER);
        value.setFontFeatureSettings("tnum");
        value.setLetterSpacing(-0.01f);
        Paint.FontMetrics metrics = value.getPaint().getFontMetrics();
        value.setMinHeight((int) Math.ceil(metrics.descent - metrics.ascent));
        value.setMaxLines(1);
        value.setAutoSizeTextTypeUniformWithConfiguration(16, 26, 1, TypedValue.COMPLEX_UNIT_SP);
        add(box, value, 8);
        if (note != null) {
            TextView caption = label(note, 13, false, tones.muted);
            caption.setGravity(Gravity.CENTER);
            add(box, caption, 4);
        }
        if (group.getOrientation() == LinearLayout.VERTICAL) {
            add(group, box, group.getChildCount() == 0 ? 0 : 16);
        } else {
            group.addView(box, weight());
        }
        return value;
    }

    private void addKey(LinearLayout shortcuts, String title, String name, int icon, Runnable action) {
        Panel.Key key = new Panel.Key(this);
        key.setGravity(Gravity.CENTER);
        key.setMinimumHeight(dp(72));
        key.setPadding(dp(4), dp(4), dp(4), dp(4));
        key.setBackground(touch(tones.ink, 12));
        key.setContentDescription(name);
        key.setOnClickListener(v -> action.run());
        Icon mark = new Icon(this, icon, tones.ink);
        mark.setBox(22, 1.6f);
        mark.setBackground(shape(tones.face, 10));
        mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        key.addView(mark, new LinearLayout.LayoutParams(dp(44), dp(44)));
        TextView text = engraving(title);
        text.setGravity(Gravity.CENTER);
        text.setLetterSpacing(0.06f);
        // One shared engraving size for all keys, sized so the longest label stays whole at large text.
        text.setMaxLines(1);
        text.setTextSize(TypedValue.COMPLEX_UNIT_PX, keyLabelPx);
        text.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams textLayout = new LinearLayout.LayoutParams(-1, -2);
        textLayout.topMargin = dp(8);
        key.addView(text, textLayout);
        shortcuts.addView(key, new LinearLayout.LayoutParams(0, -2, 1));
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
        else if (ap == AP_ON) status = "Devices " + (clients >= 0 ? Integer.toString(clients) : "—")
            + " · Traffic " + (hotspotBytes >= 0 ? Formatter.formatShortFileSize(this, hotspotBytes) : "—");
        else status = wifiBands.isEmpty() ? "Off" : wifiBands;
        hotspotStatus.setText(status);
        // Settled readouts are engraved in Plex; sentences about progress or problems stay in the system face.
        boolean readout = supported && requested == null && (ap == AP_ON || ap == AP_OFF);
        hotspotStatus.setTypeface(readout ? plex : Typeface.create("sans-serif", Typeface.NORMAL));
        hotspotStatus.setTextSize(readout ? 13 : 14);
        // The rocker mirrors the state Android reports; requests never move it ahead of the device.
        boolean on = ap == AP_ON || ap == AP_ENABLING;
        hotspotSwitch.setChecked(on);
        boolean settled = supported && requested == null && (ap == AP_ON || ap == AP_OFF);
        String detail = settled ? wifiBands : status;
        hotspotSwitch.setContentDescription(detail.isEmpty() ? "Mobile hotspot" : "Mobile hotspot, " + detail);
        boolean canChange = supported && !changing && requested == null;
        hotspotSwitch.setEnabled(canChange);
        hotspotSwitch.setAlpha(canChange ? 1f : 0.55f);
        refresh.setEnabled(!busy);
        refresh.setAlpha(busy ? 0.5f : 1f);
        // The wordmark's cursor doubles as a quiet hotspot indicator.
        SpannableString mark = new SpannableString("PocketOS_");
        mark.setSpan(new ForegroundColorSpan(ap == AP_ON ? tones.accent : tones.muted), 8, 9, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        wordmark.setText(mark);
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
        batteryValue.setText(charge);
        if (statusBattery != null) statusBattery.setText(charge);
    }

    private void showUsage() {
        long rx = TrafficStats.getMobileRxBytes();
        long tx = TrafficStats.getMobileTxBytes();
        dataValue.setText(rx < 0 || tx < 0 ? "—" : Formatter.formatShortFileSize(this, rx + tx));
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
        TextView body = label(text.toString(), 13, false, tones.ink);
        body.setPadding(dp(24), dp(16), dp(24), dp(16));
        body.setTextIsSelectable(true);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(body);
        new AlertDialog.Builder(this).setTitle("Font license").setView(scroll)
            .setPositiveButton("Close", null).show();
    }

    private void showFeedback(String message) {
        feedback.setText(message);
        feedback.setVisibility(message == null ? View.GONE : View.VISIBLE);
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

    private void add(LinearLayout parent, View child, int space) {
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, -2);
        layout.topMargin = dp(space);
        parent.addView(child, layout);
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

    private RippleDrawable touch(int foreground, int radius) {
        ColorStateList ripple = ColorStateList.valueOf((foreground & 0x00FFFFFF) | 0x30000000);
        return new RippleDrawable(ripple, null, shape(Color.WHITE, radius));
    }

    private GradientDrawable shape(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    private static int tone(String value) { return Color.parseColor("#" + value); }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

}
