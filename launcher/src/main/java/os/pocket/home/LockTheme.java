package os.pocket.home;

import android.app.WallpaperManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.ParcelFileDescriptor;
import android.util.AtomicFile;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

/** Changes only native keyguard wallpaper. SystemUI still draws and handles the lock screen. */
final class LockTheme {
    private static final String APPLIED = "applied";
    private static final String ORIGINAL_SHARED = "original_shared";

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("lock_theme", Context.MODE_PRIVATE);
    }

    private static AtomicFile backup(Context context) {
        return new AtomicFile(new File(context.getFilesDir(), "original_lock_wallpaper"));
    }

    static boolean hasTheme(Context context) {
        return prefs(context).contains(APPLIED);
    }

    static synchronized boolean needsStorage(Context context) {
        int id = WallpaperManager.getInstance(context).getWallpaperId(WallpaperManager.FLAG_LOCK);
        return id >= 0 && id != prefs(context).getInt(APPLIED, -1);
    }

    static synchronized void apply(Context context, boolean dark) throws IOException {
        WallpaperManager wallpaper = WallpaperManager.getInstance(context);
        SharedPreferences settings = prefs(context);
        int current = wallpaper.getWallpaperId(WallpaperManager.FLAG_LOCK);
        boolean switching = current >= 0 && current == settings.getInt(APPLIED, -1);
        if (!switching) saveOriginal(context, wallpaper, current);
        Bitmap plate = Bitmap.createBitmap(720, 1560, Bitmap.Config.ARGB_8888);
        int id;
        try {
            Canvas canvas = new Canvas(plate);
            canvas.drawColor(Color.parseColor(dark ? "#111213" : "#E9EBEC"));
            Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
            ink.setColor(Color.parseColor(dark ? "#969CA1" : "#555B60"));
            ink.setTypeface(context.getResources().getFont(R.font.plex_mono_medium));
            ink.setTextSize(30);
            canvas.drawText("PocketOS_", 78, 210, ink);
            id = wallpaper.setBitmap(plate, null, false, WallpaperManager.FLAG_LOCK);
        } finally {
            plate.recycle();
        }
        if (id <= 0) throw new IOException("Lock wallpaper was rejected");
        if (!settings.edit().putInt(APPLIED, id).putBoolean("dark", dark).commit()) {
            throw new IOException("Couldn’t record wallpaper change");
        }
    }

    private static void saveOriginal(Context context, WallpaperManager wallpaper, int current) throws IOException {
        AtomicFile saved = backup(context);
        if (current >= 0) {
            ParcelFileDescriptor descriptor = wallpaper.getWallpaperFile(WallpaperManager.FLAG_LOCK);
            if (descriptor == null) throw new IOException("The current lock wallpaper could not be saved");
            try (InputStream input = new ParcelFileDescriptor.AutoCloseInputStream(descriptor)) {
                FileOutputStream output = saved.startWrite();
                try {
                    byte[] buffer = new byte[8192];
                    for (int count; (count = input.read(buffer)) != -1;) output.write(buffer, 0, count);
                    if (output.getChannel().size() == 0) throw new IOException("Empty wallpaper");
                    saved.finishWrite(output);
                } catch (IOException failure) {
                    saved.failWrite(output);
                    throw failure;
                }
            }
        } else {
            saved.delete();
        }
        if (!prefs(context).edit().remove(APPLIED).putBoolean(ORIGINAL_SHARED, current < 0).commit()) {
            throw new IOException("Couldn’t record the original wallpaper");
        }
    }

    // If Samsung or the user applied another wallpaper, leave it intact.
    static synchronized boolean restore(Context context) throws IOException {
        WallpaperManager wallpaper = WallpaperManager.getInstance(context);
        SharedPreferences settings = prefs(context);
        boolean ours = hasTheme(context)
            && wallpaper.getWallpaperId(WallpaperManager.FLAG_LOCK) == settings.getInt(APPLIED, -1);
        AtomicFile saved = backup(context);
        if (ours) {
            if (settings.getBoolean(ORIGINAL_SHARED, false)) {
                wallpaper.clear(WallpaperManager.FLAG_LOCK);
            } else {
                try (FileInputStream input = saved.openRead()) {
                    int id = wallpaper.setStream(input, null, false, WallpaperManager.FLAG_LOCK);
                    if (id <= 0) throw new IOException("Restore was rejected");
                }
            }
        }
        settings.edit().clear().apply();
        saved.delete();
        return ours;
    }
}
