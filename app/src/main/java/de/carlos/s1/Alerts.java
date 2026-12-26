package de.carlos.s1;

import android.text.Html;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Avisos oficiales (obras, interrupciones, cambios) del servicio de MVG/S-Bahn. */
final class Alerts {
    static final class Item {
        String title = "", description = "", type = "", linkText = "", url = "";
        long from, to;
        final Set<String> lines = new LinkedHashSet<>();

        boolean affects(Set<String> mine) {
            for (String l : lines) if (mine.contains(l.toUpperCase())) return true;
            return false;
        }

        /** Afecta a alguna línea S (S1, S2...). */
        boolean isSbahn() {
            for (String l : lines) if (l.trim().toUpperCase().matches("S\\d+")) return true;
            return false;
        }

        boolean ongoing(long now) { return from <= now && now <= to; }

        boolean isIncident() { return "INCIDENT".equals(type); }

        /** El texto viene en HTML; se pasa a texto plano. */
        String plainText() {
            return Html.fromHtml(description, Html.FROM_HTML_MODE_COMPACT).toString().trim();
        }
    }

    private Alerts() {}

    /** Avisos vigentes ahora, primero los que estan en curso. */
    static List<Item> fetch() throws IOException, JSONException {
        JSONArray a = new JSONArray(TrainService.get(TrainService.API + "messages"));
        long now = System.currentTimeMillis();
        List<Item> out = new ArrayList<>();
        for (int k = 0; k < a.length(); k++) {
            JSONObject o = a.getJSONObject(k);
            long published = o.optLong("publication", o.optLong("validFrom"));
            long validTo = o.has("validTo") ? o.optLong("validTo") : Long.MAX_VALUE;
            if (published > now || validTo < now) continue;

            Item it = new Item();
            it.title = o.optString("title");
            it.description = o.optString("description");
            it.type = o.optString("type");
            JSONArray inc = o.optJSONArray("incidentDurations");
            if (inc != null && inc.length() > 0) {
                it.from = inc.getJSONObject(0).optLong("from", published);
                it.to = inc.getJSONObject(0).optLong("to", validTo);
            } else {
                it.from = o.optLong("validFrom", published);
                it.to = validTo;
            }
            JSONArray lines = o.optJSONArray("lines");
            for (int j = 0; lines != null && j < lines.length(); j++)
                it.lines.add(lines.getJSONObject(j).optString("label"));
            JSONArray links = o.optJSONArray("links");
            if (links != null && links.length() > 0) {
                it.url = links.getJSONObject(0).optString("url");
                it.linkText = links.getJSONObject(0).optString("text", "M\u00e1s informaci\u00f3n");
            }
            out.add(it);
        }
        out.sort(Comparator.comparingInt((Item i) -> i.ongoing(now) ? 0 : 1)
            .thenComparingLong(i -> i.from));
        return out;
    }
}
