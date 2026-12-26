package de.carlos.s1;

import android.content.Context;
import android.content.SharedPreferences;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Una ruta configurable: estacion, lineas, destinos, franja horaria y dias. */
final class Trip {
    static final int WEEKDAYS = 0b0011111, ALL = 0b1111111;
    private static final String[] DAY_LETTERS = { "L", "M", "X", "J", "V", "S", "D" };

    String id = UUID.randomUUID().toString().substring(0, 8);
    String name = "", station = "", lines = "", dest = "";
    LocalTime start = LocalTime.of(7, 0), end = LocalTime.of(9, 0);
    int days = WEEKDAYS;   // bit 0 = lunes ... bit 6 = domingo
    int walk;              // minutos a pie hasta la estacion
    boolean enabled = true;
    double lat = Double.NaN, lon = Double.NaN; // lugar en el que hay que estar (NaN = sin restriccion)
    int radius = 300;      // metros alrededor del lugar

    // ---------- Persistencia ----------

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("s1", Context.MODE_PRIVATE);
    }

    static List<Trip> all(Context c) {
        String json = prefs(c).getString("routes", null);
        if (json != null) {
            try {
                JSONArray a = new JSONArray(json);
                List<Trip> list = new ArrayList<>();
                for (int k = 0; k < a.length(); k++) list.add(fromJson(a.getJSONObject(k)));
                return list;
            } catch (JSONException ignored) { /* cae a los valores por defecto */ }
        }
        return defaults(c);
    }

    static void saveAll(Context c, List<Trip> list) {
        JSONArray a = new JSONArray();
        try {
            for (Trip t : list) a.put(t.toJson());
        } catch (JSONException e) { throw new IllegalStateException(e); }
        prefs(c).edit().putString("routes", a.toString()).apply();
    }

    static Trip find(Context c, String id) {
        for (Trip t : all(c)) if (t.id.equals(id)) return t;
        return null;
    }

    /** S1 Hackerbruecke -> Unterschleissheim por la manana y vuelta por la tarde. Migra la config v1. */
    private static List<Trip> defaults(Context c) {
        String[][] d = {
            { "ida", "Ida", "Hackerbrücke", "S1", "Freising, Flughafen, Neufahrn, Unterschlei", "06:30", "09:30" },
            { "vuelta", "Vuelta", "Unterschleißheim", "S1", "!Freising, !Flughafen, !Neufahrn", "16:00", "19:00" },
        };
        SharedPreferences p = prefs(c);
        List<Trip> list = new ArrayList<>();
        for (int k = 0; k < d.length; k++) {
            Trip t = new Trip();
            t.id = d[k][0];
            t.name = d[k][1];
            t.station = p.getString("station" + k, d[k][2]).trim();
            t.lines = p.getString("line" + k, d[k][3]).trim().toUpperCase();
            t.dest = p.getString("dest" + k, d[k][4]);
            t.start = time(p.getString("start" + k, d[k][5]), d[k][5]);
            t.end = time(p.getString("end" + k, d[k][6]), d[k][6]);
            t.days = p.getBoolean("weekend", false) ? ALL : WEEKDAYS;
            list.add(t);
        }
        return list;
    }

    private JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject().put("id", id).put("name", name).put("station", station)
            .put("lines", lines).put("dest", dest).put("start", start.toString())
            .put("end", end.toString()).put("days", days).put("walk", walk)
            .put("enabled", enabled).put("radius", radius);
        if (hasPlace()) o.put("lat", lat).put("lon", lon);
        return o;
    }

    private static Trip fromJson(JSONObject o) {
        Trip t = new Trip();
        t.id = o.optString("id", t.id);
        t.name = o.optString("name");
        t.station = o.optString("station");
        t.lines = o.optString("lines");
        t.dest = o.optString("dest");
        t.start = time(o.optString("start"), "07:00");
        t.end = time(o.optString("end"), "09:00");
        t.days = o.optInt("days", WEEKDAYS);
        t.walk = o.optInt("walk");
        t.enabled = o.optBoolean("enabled", true);
        t.radius = o.optInt("radius", 300);
        if (o.has("lat") && o.has("lon")) { t.lat = o.optDouble("lat"); t.lon = o.optDouble("lon"); }
        return t;
    }

    static LocalTime time(String s, String fallback) {
        try { return LocalTime.parse(s.trim()); }
        catch (Exception e) { return LocalTime.parse(fallback); }
    }

    // ---------- Reglas ----------

    boolean hasPlace() { return !Double.isNaN(lat) && !Double.isNaN(lon); }

    boolean runsOn(DayOfWeek d) { return (days & (1 << (d.getValue() - 1))) != 0; }

    boolean contains(LocalTime t) { return !t.isBefore(start) && t.isBefore(end); }

    /** Lineas vacias = todas. Acepta "S1", "S1, S8" o "S1 S8". */
    boolean wantsLine(String label) {
        if (lines.isBlank()) return true;
        for (String l : lines.trim().split("[,;\\s]+"))
            if (l.equalsIgnoreCase(label)) return true;
        return false;
    }

    /** True si la ruta filtra una unica linea (entonces no hace falta repetirla en cada fila). */
    boolean singleLine() {
        return !lines.isBlank() && lines.trim().split("[,;\\s]+").length == 1;
    }

    /** Primera linea configurada (para el icono cuando no hay trenes). */
    String firstLine() {
        return lines.isBlank() ? "S" : lines.trim().split("[,;\\s]+")[0].toUpperCase();
    }

    /** "A, B" = solo esos destinos; "!A" = excluirlos; vacio = todos. */
    boolean wants(String destination) {
        String d = destination.toLowerCase();
        boolean hasInclude = false, included = false;
        for (String raw : dest.split(",")) {
            String p = raw.trim().toLowerCase();
            if (p.startsWith("!")) {
                if (p.length() > 1 && d.contains(p.substring(1).trim())) return false;
            } else if (!p.isEmpty()) {
                hasInclude = true;
                if (d.contains(p)) included = true;
            }
        }
        return !hasInclude || included;
    }

    String daysText() {
        if (days == ALL) return "Todos los días";
        if (days == WEEKDAYS) return "L–V";
        StringBuilder sb = new StringBuilder();
        for (int k = 0; k < 7; k++)
            if ((days & (1 << k)) != 0) sb.append(sb.length() > 0 ? " " : "").append(DAY_LETTERS[k]);
        return sb.toString();
    }

    String summary() {
        return station + " · " + (lines.isBlank() ? "todas las líneas" : lines) + "\n"
            + start + "–" + end + " · " + daysText()
            + (hasPlace() ? "\nSolo si estoy a ≤ " + radius + " m del lugar guardado" : "");
    }
}
