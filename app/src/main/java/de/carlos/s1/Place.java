package de.carlos.s1;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Comprobacion de "estoy cerca del lugar de la ruta". */
final class Place {
    private static final long TIMEOUT_MS = 8_000;
    private static final long MAX_AGE_MS = 15 * 60_000;

    private Place() {}

    static boolean hasFine(Context c) {
        return c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
            == PackageManager.PERMISSION_GRANTED;
    }

    static boolean hasBackground(Context c) {
        return c.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            == PackageManager.PERMISSION_GRANTED;
    }

    /** Entrega la ubicacion actual (o una reciente) o null si no se pudo obtener. Siempre en el hilo principal. */
    static void locate(Context c, Consumer<Location> cb) {
        LocationManager lm = c.getSystemService(LocationManager.class);
        String provider = lm == null || !hasFine(c) ? null : provider(lm);
        if (provider == null) { cb.accept(null); return; }

        Handler h = new Handler(Looper.getMainLooper());
        CancellationSignal cancel = new CancellationSignal();
        AtomicBoolean done = new AtomicBoolean();
        Consumer<Location> once = loc -> {
            if (!done.compareAndSet(false, true)) return;
            h.removeCallbacksAndMessages(null);
            cancel.cancel();
            cb.accept(loc != null ? loc : lastKnown(lm));
        };
        lm.getCurrentLocation(provider, cancel, c.getMainExecutor(), once);
        h.postDelayed(() -> once.accept(null), TIMEOUT_MS);
    }

    /**
     * True si la ruta no tiene lugar o estoy dentro del radio. Si no se puede saber
     * donde estoy (sin permiso, sin senal) se avisa igualmente para no perder el tren.
     */
    static void isInside(Context c, Trip t, Consumer<Boolean> cb) {
        if (!t.hasPlace()) { cb.accept(true); return; }
        locate(c, loc -> {
            if (loc == null) { cb.accept(true); return; }
            float[] d = new float[1];
            Location.distanceBetween(loc.getLatitude(), loc.getLongitude(), t.lat, t.lon, d);
            // Una ubicacion imprecisa (red movil) se compensa hasta 300 m
            float slack = loc.hasAccuracy() ? Math.min(loc.getAccuracy(), 300f) : 0f;
            cb.accept(d[0] - slack <= t.radius);
        });
    }

    private static String provider(LocationManager lm) {
        for (String p : new String[] { LocationManager.FUSED_PROVIDER, LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER })
            if (lm.hasProvider(p) && lm.isProviderEnabled(p)) return p;
        return null;
    }

    private static Location lastKnown(LocationManager lm) {
        Location best = null;
        long now = System.currentTimeMillis();
        for (String p : lm.getProviders(true)) {
            try {
                Location l = lm.getLastKnownLocation(p);
                if (l != null && now - l.getTime() < MAX_AGE_MS && (best == null || l.getTime() > best.getTime()))
                    best = l;
            } catch (SecurityException ignored) { /* sin permiso */ }
        }
        return best;
    }
}
