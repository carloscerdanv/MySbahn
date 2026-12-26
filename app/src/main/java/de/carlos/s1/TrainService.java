package de.carlos.s1;

import android.app.*;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.Icon;
import android.os.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import org.json.*;

public class TrainService extends Service {
    static final String STOP = "stop";
    static final String EXTRA_TRIP = "trip";
    /** True mientras el servicio existe; evita relanzarlo desde los reintentos de ubicación. */
    static volatile boolean running;
    private static final String CHANNEL = "s1_live";
    static final String API = "https://www.mvg.de/api/bgw-pt/v3/";
    private static final int DEFAULT_COLOR = 0xFF16BAE7;
    /** Cada cuánto se consulta la API y se actualiza la notificación (antes 60 s: los minutos iban hasta 1 min tarde). */
    private static final long REFRESH_MS = 15_000;
    /** Colores oficiales de las lineas S de Munich. */
    static final Map<String, Integer> COLORS = Map.of(
        "S1", 0xFF16BAE7, "S2", 0xFF76B82A, "S3", 0xFF951B81, "S4", 0xFFE30613,
        "S6", 0xFF00A984, "S7", 0xFF943126, "S8", 0xFFFFCB00);

    private final Handler main = new Handler(Looper.getMainLooper());
    private HandlerThread thread;
    private Handler worker;
    private String tripId;
    private String cachedStation, cachedStop;
    private String badgeText = "S1";
    private long until;
    private volatile boolean stopped;

    @Override public void onCreate() {
        super.onCreate();
        running = true;
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.deleteNotificationChannel("s1"); // canal antiguo con sonido
        nm.createNotificationChannel(
            new NotificationChannel(CHANNEL, "Salidas en directo", NotificationManager.IMPORTANCE_LOW));
        thread = new HandlerThread("s1");
        thread.start();
        worker = new Handler(thread.getLooper());
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (i != null && STOP.equals(i.getAction())) { finish(); return START_NOT_STICKY; }
        // startForegroundService exige llamar a startForeground enseguida
        startForeground(1, build("Trenes", "Consultando...", "Consultando...", "Consultando...", DEFAULT_COLOR),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        String wanted = i == null ? null : i.getStringExtra(EXTRA_TRIP);
        if (wanted == null) {
            Trip a = Schedule.active(this);
            wanted = a != null ? a.id : Trip.prefs(this).getString("lastTrip", null);
        }
        Trip trip = wanted == null ? null : Trip.find(this, wanted);
        if (trip == null) { finish(); return START_NOT_STICKY; }
        tripId = trip.id;
        Trip.prefs(this).edit().putString("lastTrip", tripId).apply();
        until = Schedule.windowEnd(trip);
        // Arranque manual fuera de franja: 45 minutos
        if (until == 0) until = System.currentTimeMillis() + 45 * 60_000;
        stopped = false;
        worker.removeCallbacksAndMessages(null);
        worker.post(this::tick);
        return START_STICKY;
    }

    private void tick() {
        Trip trip = Trip.find(this, tripId);
        if (trip == null || System.currentTimeMillis() >= until) { main.post(this::finish); return; }
        String title, text, next, chip;
        badgeText = trip.firstLine();
        try {
            String origin = trip.station;
            if (!origin.equals(cachedStation)) {
                cachedStop = findStop(origin);
                cachedStation = origin;
            }
            JSONArray deps = new JSONArray(get(API + "departures?globalId=" + cachedStop
                + "&limit=80&transportTypes=SBAHN,UBAHN,TRAM,BUS,REGIONAL_BUS"));
            long now = System.currentTimeMillis();
            // Aunque no dé tiempo a llegar (tiempo a pie), el tren se sigue viendo hasta que salga:
            // la app no sabe si ya vas de camino y puede que tengas que correr
            long earliest = now - 30_000;
            StringBuilder lines = new StringBuilder();
            title = origin;
            next = null;
            chip = null;
            boolean hasFirst = false;
            int count = 0;
            // Trenes acoplados (p. ej. S1 a Freising y a Flughafen salen juntos y se separan en Neufahrn):
            // la API los da como dos salidas con la misma hora; se cuentan como un solo tren.
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (int k = 0; k < deps.length() && count < 3; k++) {
                JSONObject d = deps.getJSONObject(k);
                long planned = d.getLong("plannedDepartureTime");
                long real = d.optLong("realtimeDepartureTime", planned);
                String dest = d.optString("destination");
                String label = d.optString("label");
                if (!trip.wantsLine(label) || real < earliest || !trip.wants(dest)) continue;
                if (!seen.add(label + "|" + planned / 60_000)) continue;
                if (count == 0) badgeText = label;
                count++;
                long min = Math.max(0, (real - now) / 60_000);
                String hour = DateTimeFormatter.ofPattern("HH:mm")
                    .format(Instant.ofEpochMilli(planned).atZone(Schedule.ZONE));
                if (!trip.singleLine()) lines.append(label).append(" · ");
                if (d.optBoolean("cancelled")) {
                    lines.append("❌ ").append(hour).append(" CANCELADO");
                } else {
                    lines.append(min).append(" min · ").append(hour);
                    int delay = d.optInt("delayInMinutes");
                    if (delay > 0) lines.append(" (+").append(delay).append(")");
                    if (!hasFirst) {
                        hasFirst = true;
                        // Título sin minutos: la pastilla ya dice "Sig en N min" y la Now Bar la repite en el bloque
                        title = origin;
                        chip = "Sig en " + min + " min"; // pastilla de la barra de estado: el próximo tren
                    }
                    else if (next == null) next = " · luego " + min + " min";
                    // Sin destino: "16 min · 03:43 (+2) → Sal en 4 min"
                    if (trip.walk > 0) {
                        long leave = min - trip.walk;
                        lines.append(leave <= 0 ? " → ¡Sal ya!" : " → Sal en " + leave + " min");
                    }
                }
                lines.append('\n');
            }
            if (!hasFirst) { next = "Sin trenes"; chip = next; }
            else next = chip + (next == null ? " · sin más trenes" : next);
            text = count > 0 ? lines.toString().trim() : "No aparecen trenes " + trip.firstLine();
        } catch (Exception e) {
            title = trip.firstLine() + ": error al consultar";
            text = e instanceof IOException ? "Sin conexión o servidor no disponible. Reintentando..."
                : String.valueOf(e.getMessage());
            next = "Reintentando";
            chip = next;
        }
        if (stopped) return;
        getSystemService(NotificationManager.class).notify(1, build(title, next, chip, text, colorOf(badgeText)));
        worker.postDelayed(this::tick, REFRESH_MS);
    }

    private static String findStop(String name) throws IOException, JSONException {
        JSONArray places = new JSONArray(get(API + "locations?query=" + URLEncoder.encode(name, "UTF-8")));
        for (int k = 0; k < places.length(); k++)
            if ("STATION".equals(places.getJSONObject(k).optString("type")))
                return places.getJSONObject(k).getString("globalId");
        throw new IllegalArgumentException("Parada no encontrada: " + name);
    }

    static String get(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15_000);
        c.setReadTimeout(15_000);
        try {
            if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
            try (InputStream in = c.getInputStream()) {
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
        } finally { c.disconnect(); }
    }

    private static int colorOf(String line) {
        return COLORS.getOrDefault(line.toUpperCase(), DEFAULT_COLOR);
    }

    /**
     * title: línea grande y blanca ("7 min Hackerbrücke").
     * next: línea gris bajo el título ("Sig en 27 min", el tren siguiente).
     * chip: texto de la pastilla de la barra de estado ("Sig en 7 min", lo que queda al próximo tren).
     * details: lista completa que se ve al desplegar la notificación.
     */
    private Notification build(String title, String next, String chip, String details, int color) {
        PendingIntent stop = PendingIntent.getService(this, 1,
            new Intent(this, TrainService.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent open = PendingIntent.getActivity(this, 2,
            new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Bundle extras = new Bundle();
        // Notificación destacada (Live Update, Android 16): los dos extras están documentados en developer.android.com
        extras.putBoolean("android.requestPromotedOngoing", true);
        extras.putString("android.shortCriticalText", chip);
        // Nombre de la app que se muestra en la cabecera (permiso SUBSTITUTE_NOTIFICATION_APP_NAME, normal)
        extras.putString("android.substName", getString(R.string.app_name));
        return new Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_train)
            // Icono S1 (o de la línea que toque) como recurso PNG, no un bitmap con texto generado en tiempo de ejecución
            .setLargeIcon(Icon.createWithResource(this, lineIcon()))
            .setColor(color)
            .setContentTitle(title)
            .setContentText(next)
            .setContentIntent(open)
            .setStyle(new Notification.BigTextStyle().bigText(details))
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addExtras(extras)
            .addAction(new Notification.Action.Builder(null, "Parar", stop).build())
            .build();
    }

    /** ic_line_s1.png ... ic_line_s8.png; si la línea no tiene icono (p. ej. un bus), el de la app. */
    private int lineIcon() {
        int id = getResources().getIdentifier("ic_line_" + badgeText.toLowerCase(), "drawable", getPackageName());
        return id != 0 ? id : R.mipmap.ic_launcher;
    }

    private void finish() {
        stopped = true;
        worker.removeCallbacksAndMessages(null);
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override public void onDestroy() { running = false; stopped = true; thread.quitSafely(); }
    @Override public IBinder onBind(Intent i) { return null; }
}
