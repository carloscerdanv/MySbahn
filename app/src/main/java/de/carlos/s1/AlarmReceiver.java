package de.carlos.s1;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class AlarmReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        Schedule.next(c);
        Trip t = Schedule.active(c);
        if (t == null || TrainService.running) return;
        if (!t.hasPlace()) { start(c, t); return; }

        // La comprobacion de ubicacion es asincrona: se mantiene vivo el receptor hasta tener respuesta
        PendingResult pending = goAsync();
        Place.isInside(c, t, inside -> {
            if (inside) start(c, t);
            pending.finish();
        });
    }

    private static void start(Context c, Trip t) {
        c.startForegroundService(new Intent(c, TrainService.class)
            .putExtra(TrainService.EXTRA_TRIP, t.id));
    }
}
