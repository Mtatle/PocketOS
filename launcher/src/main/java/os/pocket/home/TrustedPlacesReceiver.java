package os.pocket.home;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.location.LocationManager;

public final class TrustedPlacesReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            TrustedPlaces.restore(context);
            return;
        }
        String token = intent.getStringExtra(TrustedPlaces.REGISTRATION);
        if (token == null) return;
        if (TrustedPlaces.FENCE.equals(action) && intent.hasExtra(LocationManager.KEY_PROXIMITY_ENTERING)) {
            TrustedPlaces.onFence(context, token, intent.getIntExtra(TrustedPlaces.EVENT, -1),
                intent.getBooleanExtra(LocationManager.KEY_PROXIMITY_ENTERING, false));
        } else if (TrustedPlaces.SETTLE.equals(action)) {
            PendingResult result = goAsync();
            new Thread(() -> {
                try {
                    TrustedPlaces.act(context, token);
                } finally {
                    result.finish();
                }
            }, "PocketOS hotspot transition").start();
        }
    }
}
