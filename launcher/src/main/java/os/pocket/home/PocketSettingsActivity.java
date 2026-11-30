package os.pocket.home;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

public final class PocketSettingsActivity extends Activity {
    private static final int CAPTURE_PERMISSION = 10;
    private static final int AUTOMATION_PERMISSION = 11;
    private static final int WALLPAPER_PERMISSION = 12;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable captureTimeout = () -> finishCapture("Couldn’t get an accurate fix. Try again near a window or outdoors.");
    private LinearLayout body;
    private Typeface plex;
    private boolean lockScreen;
    private boolean themeBusy;
    private boolean pendingDark;
    private boolean dark;
    private int capturePlace = -1;
    private LocationListener capture;
    private String feedback;

    @Override protected void onCreate(Bundle saved) {
        String mode = getSharedPreferences("controls", MODE_PRIVATE).getString("appearance", "system");
        int night = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        dark = "dark".equals(mode) || ("system".equals(mode) && night == Configuration.UI_MODE_NIGHT_YES);
        setTheme(dark ? R.style.PocketDark : R.style.PocketTheme);
        super.onCreate(saved);
        lockScreen = getIntent().getBooleanExtra("lock_screen", false);
        if (saved != null) {
            capturePlace = saved.getInt("capture_place", -1);
            pendingDark = saved.getBoolean("pending_dark");
        }
        setTitle(lockScreen ? "Lock screen" : "Trusted places");
        plex = getResources().getFont(R.font.plex_mono_medium);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(24), dp(16), dp(24), dp(24));
        scroll.addView(body);
        setContentView(scroll);
    }

    @Override protected void onResume() {
        super.onResume();
        render();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putInt("capture_place", capturePlace);
        out.putBoolean("pending_dark", pendingDark);
        super.onSaveInstanceState(out);
    }

    @Override protected void onStop() {
        if (capture != null) stopCapture();
        super.onStop();
    }

    private void render() {
        body.removeAllViews();
        Button back = button("Back", this::finish);
        back.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        TextView title = text(lockScreen ? "Lock screen" : "Trusted places", 28);
        title.setTypeface(plex);
        title.setAccessibilityHeading(true);
        title.setPadding(0, dp(14), 0, dp(16));
        if (lockScreen) renderLockScreen();
        else renderPlaces();
        if (feedback != null) {
            TextView message = text(feedback, 14);
            message.setPadding(0, dp(16), 0, 0);
            message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        }
    }

    private void renderLockScreen() {
        text("A PocketOS wallpaper for Samsung’s lock screen. Samsung keeps the clock, battery and network indicators, notifications, and unlock controls.", 15);
        heading("Wallpaper");
        Button darkTheme = button("Apply dark", () -> chooseTheme(true));
        Button lightTheme = button("Apply light", () -> chooseTheme(false));
        darkTheme.setEnabled(!themeBusy);
        lightTheme.setEnabled(!themeBusy);
        if (LockTheme.hasTheme(this)) {
            button("Restore previous wallpaper", () -> changeTheme(null)).setEnabled(!themeBusy);
        }
        heading("Native clock and status");
        button("Samsung lock-screen settings", () -> open(new Intent().setClassName("com.android.settings",
            "com.android.settings.Settings$LockscreenSettingsActivity")));
        button("Samsung status bar settings", () -> open(new Intent().setClassName("com.android.settings",
            "com.android.settings.Settings$StatusBarActivity")));
        text("Choose Clock style and Show battery percentage in Samsung settings. Swipe down on the lock screen for hotspot status.", 14);
    }

    private void renderPlaces() {
        text("The hotspot turns off at a trusted place and starts once after you leave. The PocketOS switch overrides automation until the next crossing.", 15);
        boolean hasPlace = false;
        for (int place = 0; place < TrustedPlaces.NAMES.length; place++) {
            final int index = place;
            boolean saved = TrustedPlaces.registered(this, place);
            hasPlace |= saved;
            heading(TrustedPlaces.NAMES[place]);
            text(saved ? "Saved on this phone" : "No location saved", 14);
            button(saved ? "Update from current location" : "Use current location", () -> confirmCapture(index))
                .setEnabled(capture == null);
            if (saved) {
                button("Forget " + TrustedPlaces.NAMES[place], () -> new AlertDialog.Builder(this)
                    .setMessage("Forget " + TrustedPlaces.NAMES[index] + " and pause automation?")
                    .setNegativeButton("Cancel", null).setPositiveButton("Forget", (dialog, which) -> {
                        TrustedPlaces.forget(this, index);
                        feedback = null;
                        render();
                    }).show()).setEnabled(capture == null);
            }
        }
        heading("Automation");
        Switch automatic = new Switch(this);
        automatic.setText("Automatic hotspot");
        automatic.setTextSize(16);
        automatic.setMinHeight(dp(48));
        automatic.setChecked(TrustedPlaces.enabled(this));
        automatic.setEnabled(hasPlace && capture == null);
        automatic.setOnCheckedChangeListener((view, enabled) -> {
            feedback = null;
            if (enabled) requestAutomation();
            else {
                TrustedPlaces.disable(this);
                render();
            }
        });
        body.addView(automatic, new LinearLayout.LayoutParams(-1, -2));
        if (TrustedPlaces.enabled(this)) {
            String status = !TrustedPlaces.ready(this) ? "Paused. Check Location and background permission."
                : !TrustedPlaces.prefs(this).getBoolean("registration_ok", false)
                    ? "Monitoring unavailable. Turn automation off and on to reconnect."
                    : TrustedPlaces.prefs(this).getString("last_request", "Watching for a trusted-place crossing.");
            text(status, 14);
        }
        if (!location().isLocationEnabled()) {
            button("Open Android Location settings", () -> open(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)));
        }
        text("Android delivers crossings in the background. Positioning may use Wi-Fi or mobile networks according to Android’s Location settings. PocketOS keeps saved places on this phone.", 14)
            .setPadding(0, dp(10), 0, 0);
    }

    private void confirmCapture(int index) {
        if (!location().isLocationEnabled()) {
            feedback = "Turn on Android Location, then try again.";
            render();
            return;
        }
        new AlertDialog.Builder(this).setTitle("Save " + TrustedPlaces.NAMES[index])
            .setMessage("Use your current position. Saving pauses automation so you can review your places before turning it on.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Use location", (dialog, which) -> {
                capturePlace = index;
                if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                    captureLocation();
                } else {
                    requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, CAPTURE_PERMISSION);
                }
            }).show();
    }

    private LocationManager location() { return getSystemService(LocationManager.class); }

    private void captureLocation() {
        if (capturePlace < 0 || capture != null) return;
        feedback = "Finding your location…";
        render();
        try {
            Location last = location().getLastKnownLocation(LocationManager.GPS_PROVIDER);
            if (usable(last)) {
                savePlace(last);
                return;
            }
            // A short, user-initiated foreground fix only. No GPS subscription from a background component.
            capture = new LocationListener() {
                @Override public void onLocationChanged(Location fix) {
                    if (capture == this && usable(fix)) savePlace(fix);
                }
                @Override public void onProviderDisabled(String provider) { finishCapture("Android Location is off."); }
                @Override public void onProviderEnabled(String provider) { }
                @Override public void onStatusChanged(String provider, int status, Bundle extras) { }
            };
            location().requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, capture, Looper.getMainLooper());
            handler.postDelayed(captureTimeout, 40_000);
            render();
        } catch (RuntimeException unavailable) {
            finishCapture("Location is unavailable. Check Android Location and try again.");
        }
    }

    private static boolean usable(Location fix) {
        if (fix == null || !fix.hasAccuracy() || fix.getAccuracy() > 60) return false;
        long age = SystemClock.elapsedRealtimeNanos() - fix.getElapsedRealtimeNanos();
        return age >= 0 && age <= 45_000_000_000L;
    }

    private void savePlace(Location fix) {
        int index = capturePlace;
        TrustedPlaces.store(this, index, fix);
        finishCapture(TrustedPlaces.NAMES[index] + " saved.");
    }

    private void stopCapture() {
        handler.removeCallbacks(captureTimeout);
        if (capture != null) location().removeUpdates(capture);
        capture = null;
        capturePlace = -1;
        feedback = null;
    }

    private void finishCapture(String message) {
        stopCapture();
        feedback = message;
        render();
    }

    private void requestAutomation() {
        if (!TrustedPlaces.rootEnabled(this)) {
            feedback = TetherControl.supportedDevice() ? "Enable hotspot control from the PocketOS dashboard first."
                : "Automatic hotspot is available on the supported Galaxy A20 firmware.";
        } else if (!location().isLocationEnabled()) {
            feedback = "Turn on Android Location first.";
        } else if (!TrustedPlaces.locationAllowed(this)) {
            new AlertDialog.Builder(this).setTitle("Allow background location")
                .setMessage("Choose Allow all the time so Android can detect a crossing while PocketOS and the screen are closed.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Continue", (dialog, which) -> requestPermissions(
                    new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_BACKGROUND_LOCATION},
                    AUTOMATION_PERMISSION)).show();
        } else {
            enableAutomation();
            return;
        }
        render();
    }

    private void enableAutomation() {
        if (!TrustedPlaces.enable(this)) {
            TrustedPlaces.disable(this);
            feedback = "Couldn’t start monitoring. Check Location permissions and hotspot control.";
        }
        render();
    }

    private void chooseTheme(boolean useDark) {
        if (LockTheme.needsStorage(this)
            && checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            pendingDark = useDark;
            new AlertDialog.Builder(this).setTitle("Preserve your wallpaper")
                .setMessage("Allow storage access so PocketOS can save a private copy of the current lock wallpaper and restore it later.")
                .setNegativeButton("Cancel", null).setPositiveButton("Continue", (dialog, which) ->
                    requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, WALLPAPER_PERMISSION)).show();
        } else {
            changeTheme(useDark);
        }
    }

    private void changeTheme(Boolean useDark) {
        themeBusy = true;
        feedback = useDark == null ? "Restoring wallpaper…" : "Applying wallpaper…";
        render();
        new Thread(() -> {
            String message;
            try {
                if (useDark == null) message = LockTheme.restore(getApplicationContext())
                    ? "Previous wallpaper restored." : "The current wallpaper was kept.";
                else {
                    LockTheme.apply(getApplicationContext(), useDark);
                    message = "Wallpaper applied. Lock your phone to see it.";
                }
            } catch (Exception failure) {
                message = useDark == null ? "Couldn’t restore the previous wallpaper."
                    : "Couldn’t apply the wallpaper and save its rollback.";
            }
            String result = message;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                themeBusy = false;
                feedback = result;
                render();
            });
        }, "PocketOS lock wallpaper").start();
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request == CAPTURE_PERMISSION) {
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                captureLocation();
            } else {
                finishCapture("Location permission is needed to save your current position.");
            }
        } else if (request == AUTOMATION_PERMISSION) {
            if (TrustedPlaces.locationAllowed(this)) enableAutomation();
            else {
                feedback = "Set PocketOS Location permission to Allow all the time, then turn automation on.";
                render();
            }
        } else if (request == WALLPAPER_PERMISSION
            && checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) {
            changeTheme(pendingDark);
        }
    }

    private void open(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            feedback = "Open Settings to find these controls.";
            render();
        }
    }

    private void heading(String label) {
        TextView heading = text(label, 16);
        heading.setTypeface(plex);
        heading.setAccessibilityHeading(true);
        heading.setPadding(0, dp(24), 0, dp(6));
    }

    private TextView text(String label, int size) {
        TextView view = new TextView(this);
        view.setText(label);
        view.setTextSize(size);
        view.setTextColor(dark ? 0xffe3e5e7 : 0xff1c1f22);
        body.addView(view, new LinearLayout.LayoutParams(-1, -2));
        return view;
    }

    private Button button(String label, Runnable action) {
        Button button = new Button(this, null, android.R.attr.borderlessButtonStyle);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextColor(dark ? 0xff8ee6a8 : 0xff1d7044);
        button.setMinHeight(dp(48));
        button.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        button.setPadding(0, 0, 0, 0);
        button.setOnClickListener(view -> action.run());
        body.addView(button, new LinearLayout.LayoutParams(-1, -2));
        return button;
    }

    private int dp(int units) {
        return Math.round(units * getResources().getDisplayMetrics().density);
    }
}
