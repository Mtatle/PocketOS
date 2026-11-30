package os.pocket.home;

import android.os.Binder;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.ResultReceiver;
import android.os.SystemClock;
import android.system.Os;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Entry point for an opt-in, one-shot Magisk app_process. No persistent service. */
public final class TetherHelper {
    private static final String CALLING_PACKAGE = "root";
    private static final String WIFI_MANAGER = "android.net.wifi.IWifiManager";
    private static final int WIFI = 0;
    private static final int AP_OFF = 11;
    private static final int AP_ON = 13;
    private static final int AP_FAILED = 14;

    public static void main(String[] args) {
        if (!TetherControl.supportedDevice() || Os.geteuid() != 0 || args.length != 1) {
            System.exit(2);
        }
        try {
            switch (args[0]) {
                case "status": status(); break;
                case "on": change(true, true); break;
                case "off": change(false, true); break;
                case "auto-on": change(true, false); break;
                case "auto-off": change(false, false); break;
                default: System.exit(2);
            }
        } catch (Exception | LinkageError failure) {
            // Never return Android messages that may include network or carrier details.
            System.out.println("ERROR=" + failure.getClass().getSimpleName());
            System.exit(1);
        }
        System.exit(0);
    }

    private static Object binder(String service, String api) throws Exception {
        Method getService = Class.forName("android.os.ServiceManager").getMethod("getService", String.class);
        IBinder binder = (IBinder) getService.invoke(null, service);
        if (binder == null) throw new IllegalStateException();
        return Class.forName(api + "$Stub").getMethod("asInterface", IBinder.class).invoke(null, binder);
    }

    private static int wifiState() throws Exception {
        return (Integer) Class.forName(WIFI_MANAGER).getMethod("getWifiApEnabledState")
            .invoke(binder("wifi", WIFI_MANAGER));
    }

    private static void change(boolean enable, boolean waitForState) throws Exception {
        int target = enable ? AP_ON : AP_OFF;
        int state = wifiState();
        if (state == target) {
            System.out.println("RESULT=0");
            if (waitForState) status(state);
            return;
        }
        if (state != AP_OFF && state != AP_ON && state != AP_FAILED) {
            System.out.println("RESULT=-1");
            status(state);
            return;
        }
        String api = "android.net.IConnectivityManager";
        Class<?> type = Class.forName(api);
        Object connectivity = binder("connectivity", api);
        int requestResult = 0;
        if (!enable) {
            type.getMethod("stopTethering", int.class, String.class).invoke(connectivity, WIFI, CALLING_PACKAGE);
        } else {
            CountDownLatch completed = new CountDownLatch(1);
            AtomicInteger result = new AtomicInteger(-1);
            ResultReceiver callback = new ResultReceiver(null) {
                @Override protected void onReceiveResult(int code, Bundle data) {
                    result.set(code);
                    completed.countDown();
                }
            };
            // Keep the system provisioning UI and entitlement path enabled.
            type.getMethod("startTethering", int.class, ResultReceiver.class, boolean.class, String.class)
                .invoke(connectivity, WIFI, callback, true, CALLING_PACKAGE);
            if (waitForState) completed.await(12, TimeUnit.SECONDS);
            requestResult = result.get();
        }
        if (!waitForState) {
            // A provisioning callback can arrive later. This reports submission, never the AP state.
            System.out.println("RESULT=" + (requestResult > 0 ? requestResult : 0));
            return;
        }
        state = wifiState();
        if (requestResult <= 0) {
            long deadline = SystemClock.elapsedRealtime() + 5000;
            while (state != target && state != AP_FAILED && SystemClock.elapsedRealtime() < deadline) {
                Thread.sleep(200);
                state = wifiState();
            }
        }
        System.out.println("RESULT=" + (state == target ? 0 : requestResult > 0 ? requestResult : -1));
        status(state);
    }

    private static void status() throws Exception { status(wifiState()); }

    private static void status(int state) throws Exception {
        System.out.println("STATE=" + state);
        if (state == AP_OFF) {
            System.out.println("CLIENTS=0");
        } else if (state == AP_ON) {
            long rx = readHotspotCounter("rx_bytes");
            long tx = readHotspotCounter("tx_bytes");
            if (rx >= 0 && tx >= 0 && rx <= Long.MAX_VALUE - tx) {
                System.out.println("HOTSPOT_BYTES=" + (rx + tx));
            }
            try {
                int clients = readStationCount();
                if (clients >= 0) System.out.println("CLIENTS=" + clients);
            } catch (ReflectiveOperationException | LinkageError unsupported) {
                // Samsung may expose a different client callback. Keep the state usable.
            }
        }
    }

    private static long readHotspotCounter(String file) {
        try (BufferedReader input = new BufferedReader(new FileReader("/sys/class/net/swlan0/statistics/" + file))) {
            return Long.parseLong(input.readLine());
        } catch (IOException | NumberFormatException unavailable) {
            return -1;
        }
    }

    private static int readStationCount() throws Exception {
        String descriptor = "android.net.wifi.ISoftApCallback";
        Class<?> callbackType = Class.forName(descriptor);
        Class<?> callbackStub = Class.forName(descriptor + "$Stub");
        Field transaction = callbackStub.getDeclaredField("TRANSACTION_onNumClientsChanged");
        transaction.setAccessible(true);
        int countTransaction = transaction.getInt(null);
        CountDownLatch received = new CountDownLatch(1);
        AtomicInteger clients = new AtomicInteger(-1);
        Binder receiver = new Binder() {
            @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags)
                throws RemoteException {
                if (code != countTransaction) return super.onTransact(code, data, reply, flags);
                data.enforceInterface(descriptor);
                clients.set(data.readInt());
                received.countDown();
                return true;
            }
        };
        receiver.attachInterface(null, descriptor);
        Object callback = callbackStub.getMethod("asInterface", IBinder.class).invoke(null, receiver);
        Object wifi = binder("wifi", WIFI_MANAGER);
        Class<?> wifiType = Class.forName(WIFI_MANAGER);
        int id = android.os.Process.myPid();
        Method unregister = wifiType.getMethod("unregisterSoftApCallback", int.class);
        wifiType.getMethod("registerSoftApCallback", IBinder.class, callbackType, int.class)
            .invoke(wifi, receiver, callback, id);
        try {
            received.await(2, TimeUnit.SECONDS);
            return clients.get();
        } finally {
            unregister.invoke(wifi, id);
        }
    }
}
