package os.pocket.home;

import android.os.Build;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;

final class TetherControl {
    enum Action { STATUS, ON, OFF }

    static final class Reply {
        int state = -1;
        int clients = -1;
        int result = -1;
        long hotspotBytes = -1;
    }

    private static final Pattern APK_PATH = Pattern.compile("/data/app/[A-Za-z0-9_.~=/+-]+/base\\.apk");
    private static final ReentrantLock CONTROL = new ReentrantLock();

    static boolean supportedDevice() {
        return Build.VERSION.SDK_INT == 29 && "SM-A205F".equals(Build.MODEL)
            && "A205FXXU7BTD3".equals(Build.VERSION.INCREMENTAL);
    }

    static Reply run(String apkPath, Action action) throws Exception {
        CONTROL.lockInterruptibly();
        try {
            return run(apkPath, action.name().toLowerCase(java.util.Locale.ROOT), 50);
        } finally {
            CONTROL.unlock();
        }
    }

    static boolean runAutomatic(String apkPath, boolean turnOn, BooleanSupplier claim) throws Exception {
        if (!CONTROL.tryLock()) return false;
        try {
            return claim.getAsBoolean()
                && run(apkPath, turnOn ? "auto-on" : "auto-off", 6).result == 0;
        } finally {
            CONTROL.unlock();
        }
    }

    private static Reply run(String apkPath, String verb, int timeoutSeconds) throws Exception {
        if (!APK_PATH.matcher(apkPath).matches()) throw new IllegalArgumentException("Unexpected APK location");
        String su = new File("/sbin/su").canExecute() ? "/sbin/su" : "su";
        Process process = new ProcessBuilder(su, "-c", "CLASSPATH='" + apkPath
            + "' /system/bin/app_process /system/bin os.pocket.home.TetherHelper " + verb)
            .redirectErrorStream(true).start();
        try {
            if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) throw new IllegalStateException("Request timed out");
            if (process.exitValue() != 0) throw new IllegalStateException("Root operation unavailable");
            Reply reply = new Reply();
            try (BufferedReader input = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                for (String line; (line = input.readLine()) != null;) {
                    if (line.matches("STATE=1[0-4]")) reply.state = Integer.parseInt(line.substring(6));
                    if (line.matches("CLIENTS=[0-9]{1,3}")) reply.clients = Integer.parseInt(line.substring(8));
                    if (line.matches("HOTSPOT_BYTES=[0-9]{1,19}")) reply.hotspotBytes = Long.parseLong(line.substring(14));
                    if (line.equals("RESULT=0")) reply.result = 0;
                }
            }
            return reply;
        } finally {
            process.destroy();
        }
    }
}
