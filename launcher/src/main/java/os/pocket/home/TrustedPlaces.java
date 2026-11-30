package os.pocket.home;

import android.Manifest;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.os.SystemClock;

import java.util.UUID;

/** State belongs to the device. Android owns location sampling and sends fence transitions. */
final class TrustedPlaces {
    static final String[] NAMES = {"Home", "Kayan"};
    static final int ARRIVAL_METRES = 200;
    static final int DEPARTURE_METRES = 350;
    static final String FENCE = "os.pocket.home.FENCE";
    static final String SETTLE = "os.pocket.home.SETTLE";
    static final String REGISTRATION = "registration";
    static final String EVENT = "event";
    private static final String ENABLED = "enabled";
    private static final String VISITS = "visits";
    private static final String ZONE = "zone";
    private static final String PENDING = "pending";
    private static final int TRUSTED = 1;
    private static final int AWAY = 2;
    private static final int ALARM_ID = 20;

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("trusted_places", Context.MODE_PRIVATE);
    }

    static boolean registered(Context context, int place) {
        return prefs(context).contains("latitude_" + place);
    }

    static boolean enabled(Context context) { return prefs(context).getBoolean(ENABLED, false); }

    static boolean rootEnabled(Context context) {
        return TetherControl.supportedDevice()
            && context.getSharedPreferences("controls", Context.MODE_PRIVATE).getBoolean("direct", false);
    }

    static boolean locationAllowed(Context context) {
        return context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
            && context.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    static void store(Context context, int place, Location location) {
        disable(context);
        prefs(context).edit()
            .putLong("latitude_" + place, Double.doubleToLongBits(location.getLatitude()))
            .putLong("longitude_" + place, Double.doubleToLongBits(location.getLongitude())).apply();
    }

    static void forget(Context context, int place) {
        disable(context);
        prefs(context).edit().remove("latitude_" + place).remove("longitude_" + place).apply();
    }

    static boolean enable(Context context) {
        if (!rootEnabled(context) || !locationAllowed(context)
            || !context.getSystemService(LocationManager.class).isLocationEnabled()
            || (!registered(context, 0) && !registered(context, 1))) return false;
        prefs(context).edit().putBoolean(ENABLED, true).apply();
        return restore(context);
    }

    static synchronized void disable(Context context) {
        prefs(context).edit().remove(ENABLED).remove(VISITS).remove(ZONE).remove(PENDING)
            .remove(REGISTRATION).remove("registration_ok").remove("request").remove("last_request").apply();
        cancel(context);
    }

    private static long coordinate(Context context, String key) {
        return prefs(context).getLong(key, Double.doubleToLongBits(Double.NaN));
    }

    static synchronized boolean restore(Context context) {
        if (!enabled(context)) return false;
        cancel(context);
        SharedPreferences settings = prefs(context);
        String token = UUID.randomUUID().toString();
        settings.edit().putString(REGISTRATION, token).remove(VISITS).remove(PENDING)
            .remove("request").putBoolean("registration_ok", false).apply();
        if (!locationAllowed(context) || !rootEnabled(context)) return false;
        LocationManager location = context.getSystemService(LocationManager.class);
        try {
            for (int place = 0; place < NAMES.length; place++) {
                if (!registered(context, place)) continue;
                double latitude = Double.longBitsToDouble(coordinate(context, "latitude_" + place));
                double longitude = Double.longBitsToDouble(coordinate(context, "longitude_" + place));
                location.addProximityAlert(latitude, longitude, ARRIVAL_METRES, -1,
                    fenceIntent(context, place * 2, token, PendingIntent.FLAG_UPDATE_CURRENT));
                location.addProximityAlert(latitude, longitude, DEPARTURE_METRES, -1,
                    fenceIntent(context, place * 2 + 1, token, PendingIntent.FLAG_UPDATE_CURRENT));
            }
            settings.edit().putBoolean("registration_ok", true).apply();
            return true;
        } catch (RuntimeException rejected) {
            cancel(context);
            settings.edit().putBoolean("registration_ok", false).apply();
            return false;
        }
    }

    static synchronized void manualOverride(Context context) {
        if (!enabled(context)) return;
        SharedPreferences settings = prefs(context);
        SharedPreferences.Editor edit = settings.edit().remove(PENDING).remove("request");
        if (settings.getInt(VISITS, 0) != 0) edit.putInt(ZONE, TRUSTED);
        else if (settings.contains(PENDING)) edit.putInt(ZONE, AWAY);
        edit.apply();
        cancelAlarm(context);
    }

    static synchronized void onFence(Context context, String token, int event, boolean entering) {
        SharedPreferences settings = prefs(context);
        if (!ready(context) || !token.equals(settings.getString(REGISTRATION, ""))) return;
        int place = event / 2;
        if (event < 0 || place >= NAMES.length || !registered(context, place)) return;
        boolean inner = event % 2 == 0;
        if (inner != entering) return;
        int visits = settings.getInt(VISITS, 0);
        int bit = 1 << place;
        int next = entering ? visits | bit : visits & ~bit;
        if (visits == next) return;
        SharedPreferences.Editor edit = settings.edit().putInt(VISITS, next);
        if ((visits == 0) == (next == 0)) {
            edit.apply();
            return;
        }
        int zone = next == 0 ? AWAY : TRUSTED;
        int previousZone = settings.getInt(ZONE, 0);
        edit.remove(PENDING).remove("request");
        cancelAlarm(context);
        if (zone == previousZone || (previousZone == 0 && zone == AWAY)) {
            edit.apply();
            return;
        }
        String decision = UUID.randomUUID().toString();
        edit.putString(PENDING, decision).apply();
        PendingIntent settle = PendingIntent.getBroadcast(context, ALARM_ID,
            new Intent(context, TrustedPlacesReceiver.class).setAction(SETTLE).putExtra(REGISTRATION, decision),
            PendingIntent.FLAG_CANCEL_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        context.getSystemService(AlarmManager.class).setExactAndAllowWhileIdle(
            AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 25_000, settle);
    }

    static boolean ready(Context context) {
        return enabled(context) && rootEnabled(context) && locationAllowed(context)
            && context.getSystemService(LocationManager.class).isLocationEnabled();
    }

    static synchronized int decision(Context context, String token) {
        SharedPreferences settings = prefs(context);
        if (!ready(context) || !token.equals(settings.getString(PENDING, ""))) return 0;
        return settings.getInt(VISITS, 0) == 0 ? AWAY : TRUSTED;
    }

    static synchronized boolean claim(Context context, String token) {
        int zone = decision(context, token);
        return zone != 0 && prefs(context).edit().putInt(ZONE, zone)
            .remove(PENDING).putString("request", token).commit();
    }

    static void act(Context context, String token) {
        int zone = decision(context, token);
        if (zone == 0) return;
        boolean sent = false;
        try {
            sent = TetherControl.runAutomatic(context.getApplicationInfo().sourceDir, zone == AWAY,
                () -> claim(context, token));
        } catch (Exception failure) {
            // The next trusted-place transition is the next opportunity. Never retry on AP shutdown.
        }
        synchronized (TrustedPlaces.class) {
            SharedPreferences settings = prefs(context);
            if (token.equals(settings.getString("request", ""))) {
                settings.edit().putString("last_request", sent
                    ? (zone == AWAY ? "Hotspot on requested" : "Hotspot off requested")
                    : "Couldn’t send hotspot request").remove("request").apply();
            } else if (token.equals(settings.getString(PENDING, ""))) {
                settings.edit().putInt(ZONE, zone).remove(PENDING)
                    .putString("last_request", "Hotspot control was busy").apply();
            }
        }
    }

    private static PendingIntent fenceIntent(Context context, int event, String token, int flags) {
        // Android supplies KEY_PROXIMITY_ENTERING through the fill-in Intent on API 29.
        return PendingIntent.getBroadcast(context, event,
            new Intent(context, TrustedPlacesReceiver.class).setAction(FENCE)
                .putExtra(REGISTRATION, token).putExtra(EVENT, event), flags);
    }

    private static void cancelAlarm(Context context) {
        PendingIntent pending = PendingIntent.getBroadcast(context, ALARM_ID,
            new Intent(context, TrustedPlacesReceiver.class).setAction(SETTLE),
            PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
        if (pending == null) return;
        context.getSystemService(AlarmManager.class).cancel(pending);
        pending.cancel();
    }

    private static void cancel(Context context) {
        cancelAlarm(context);
        LocationManager location = context.getSystemService(LocationManager.class);
        for (int event = 0; event < NAMES.length * 2; event++) {
            PendingIntent fence = fenceIntent(context, event, "", PendingIntent.FLAG_NO_CREATE);
            if (fence == null) continue;
            try {
                location.removeProximityAlert(fence);
            } catch (RuntimeException denied) {
                // A revoked permission must not prevent cancelling the PendingIntent itself.
            }
            fence.cancel();
        }
    }
}
