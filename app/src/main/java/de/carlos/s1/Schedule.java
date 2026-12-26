package de.carlos.s1;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.telephony.TelephonyManager;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

final class Schedule {
    static final ZoneId ZONE = ZoneId.of("Europe/Berlin");

    /** Proximo aviso programado. */
    static final class Next {
        final ZonedDateTime at;
        final Trip trip;
        Next(ZonedDateTime at, Trip trip) { this.at = at; this.trip = trip; }
    }

    private Schedule() {}

    /** La ruta esta activada, toca ese dia de la semana y (si se pide) no es festivo. */
    static boolean runsOn(Context c, Trip t, LocalDate d) {
        if (!t.enabled || !t.runsOn(d.getDayOfWeek())) return false;
        return !Trip.prefs(c).getBoolean("holidays", true) || !Holidays.isHoliday(d);
    }

    /** Si el pais de la red movil no se conoce (wifi, modo avion) no se bloquea nada. */
    static boolean allowedHere(Context c) {
        if (!Trip.prefs(c).getBoolean("germany", true)) return true;
        TelephonyManager tm = c.getSystemService(TelephonyManager.class);
        String iso = tm == null ? "" : tm.getNetworkCountryIso();
        return iso == null || iso.isEmpty() || "de".equalsIgnoreCase(iso);
    }

    /** Ruta cuya franja esta activa ahora y cumple todas las condiciones, o null. */
    static Trip active(Context c) {
        if (!allowedHere(c)) return null;
        ZonedDateTime now = ZonedDateTime.now(ZONE);
        for (Trip t : Trip.all(c))
            if (runsOn(c, t, now.toLocalDate()) && t.contains(now.toLocalTime())) return t;
        return null;
    }

    /** Fin de la franja de la ruta en millis, o 0 si ahora estamos fuera de ella. */
    static long windowEnd(Trip t) {
        ZonedDateTime now = ZonedDateTime.now(ZONE);
        return t.contains(now.toLocalTime()) ? now.with(t.end).toInstant().toEpochMilli() : 0;
    }

    /** Siguiente inicio de franja entre todas las rutas (busca hasta 8 dias). */
    static Next nextStart(Context c) {
        ZonedDateTime now = ZonedDateTime.now(ZONE);
        List<Trip> trips = Trip.all(c);
        for (int i = 0; i < 8; i++) {
            LocalDate day = now.toLocalDate().plusDays(i);
            Next best = null;
            for (Trip t : trips) {
                if (!runsOn(c, t, day)) continue;
                ZonedDateTime start = ZonedDateTime.of(day, t.start, ZONE);
                if (start.isAfter(now) && (best == null || start.isBefore(best.at)))
                    best = new Next(start, t);
            }
            if (best != null) return best;
        }
        return null;
    }

    /** Cada cuánto se vuelve a comprobar la ubicación si al empezar la franja no estaba en el lugar. */
    private static final long RETRY_MS = 10 * 60_000L;

    /** Instante del siguiente reintento de ubicación dentro de la franja activa, o MAX_VALUE. */
    private static long retryAt(Context c) {
        if (TrainService.running) return Long.MAX_VALUE;
        Trip t = active(c);
        if (t == null || !t.hasPlace()) return Long.MAX_VALUE;
        long at = System.currentTimeMillis() + RETRY_MS;
        return at < windowEnd(t) ? at : Long.MAX_VALUE;
    }

    /** (Re)programa la alarma del proximo aviso; la cancela si no hay ninguno. */
    static void next(Context c) {
        PendingIntent pi = PendingIntent.getBroadcast(c, 0,
            new Intent(c, AlarmReceiver.class), PendingIntent.FLAG_IMMUTABLE);
        AlarmManager am = c.getSystemService(AlarmManager.class);
        Next n = nextStart(c);
        long at = Math.min(n == null ? Long.MAX_VALUE : n.at.toInstant().toEpochMilli(), retryAt(c));
        if (at == Long.MAX_VALUE) { am.cancel(pi); return; }
        am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
    }
}
