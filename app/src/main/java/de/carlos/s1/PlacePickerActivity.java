package de.carlos.s1;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.*;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

/** Elegir un lugar y un radio sobre un mapa de OpenStreetMap (Leaflet incluido en la app). */
public class PlacePickerActivity extends Activity {
    static final String LAT = "lat", LON = "lon", RADIUS = "radius";
    static final int MIN_RADIUS = 100, MAX_RADIUS = 2000;
    /** Servidor ficticio: shouldInterceptRequest sirve aqui los archivos de assets/map. */
    private static final String HOST = "appassets.s1";
    private static final String UA = "S1-MySbahn/1.5 (app personal)";
    private static final int REQ_LOCATION = 7;

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private WebView web;
    private EditText query;
    private TextView info, radiusLabel, warn;
    private Button ok;
    private double lat = Double.NaN, lon = Double.NaN;
    private int radius = 300;

    @Override protected void attachBaseContext(Context base) { super.attachBaseContext(Ui.wrap(base)); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.window(this);
        Intent in = getIntent();
        if (in.hasExtra(LAT) && in.hasExtra(LON)) {
            lat = in.getDoubleExtra(LAT, Double.NaN);
            lon = in.getDoubleExtra(LON, Double.NaN);
        }
        radius = clamp(in.getIntExtra(RADIUS, 300));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        Ui.insets(root);
        int p = Ui.px(this, 12);

        TextView title = new TextView(this);
        title.setText("Elegir lugar");
        title.setTextSize(20);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        title.setPadding(p, Ui.px(this, 8), p, 0);
        root.addView(title);
        TextView hint = new TextView(this);
        hint.setText("Toca el mapa para marcar el lugar o arrastra el punto. Despu\u00e9s ajusta el radio.");
        hint.setTextSize(13);
        hint.setPadding(p, 0, p, Ui.px(this, 4));
        root.addView(hint);

        LinearLayout search = new LinearLayout(this);
        search.setGravity(Gravity.CENTER_VERTICAL);
        search.setPadding(p, 0, p, Ui.px(this, 4));
        query = new EditText(this);
        query.setSingleLine();
        query.setHint("Buscar direcci\u00f3n o lugar");
        query.setContentDescription("Buscar direcci\u00f3n o lugar");
        query.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        query.setOnEditorActionListener((v, a, e) -> { search(); return true; });
        search.addView(query, new LinearLayout.LayoutParams(0, -2, 1));
        search.addView(Ui.button(this, "Buscar", this::search));
        root.addView(search);

        web = new WebView(this);
        setupWebView();
        root.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));

        radiusLabel = new TextView(this);
        radiusLabel.setTextSize(15);
        radiusLabel.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        radiusLabel.setPadding(p, p, p, 0);
        root.addView(radiusLabel);
        SeekBar seek = new SeekBar(this);
        seek.setMin(MIN_RADIUS);
        seek.setMax(MAX_RADIUS);
        seek.setProgress(radius);
        seek.setContentDescription("Radio en metros");
        seek.setPadding(p * 2, Ui.px(this, 4), p * 2, Ui.px(this, 4));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int v, boolean user) {
                radius = clamp(Math.round(v / 10f) * 10);
                refresh();
                js("setRadius(" + radius + ",false)");
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) { js("setRadius(" + radius + ",true)"); }
        });
        root.addView(seek);
        warn = new TextView(this);
        warn.setText("\u26a0 Con menos de 150 m puede fallar dentro de edificios: el GPS pierde precisi\u00f3n.");
        warn.setTextSize(12);
        warn.setPadding(p, 0, p, 0);
        root.addView(warn);
        info = new TextView(this);
        info.setTextSize(12);
        info.setPadding(p, 0, p, Ui.px(this, 4));
        root.addView(info);

        LinearLayout row = new LinearLayout(this);
        row.setPadding(Ui.px(this, 8), 0, Ui.px(this, 8), Ui.px(this, 8));
        row.addView(weighted(Ui.button(this, "Mi ubicaci\u00f3n", this::myLocation)));
        row.addView(weighted(Ui.button(this, "Cancelar", this::finish)));
        ok = Ui.button(this, "Aceptar", this::accept);
        Ui.stylePrimary(ok);
        row.addView(weighted(ok));
        root.addView(row);

        setContentView(root);
        refresh();
    }

    private Button weighted(Button b) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.setMargins(Ui.px(this, 3), 0, Ui.px(this, 3), 0);
        b.setLayoutParams(lp);
        return b;
    }

    private void setupWebView() {
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        // OpenStreetMap exige identificar la aplicacion en las peticiones de teselas
        s.setUserAgentString(s.getUserAgentString() + " " + UA);
        web.addJavascriptInterface(new Bridge(), "Android");
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if (!HOST.equals(u.getHost())) return null;
                String path = String.valueOf(u.getPath());
                String mime;
                switch (path) {
                    case "/picker.html": mime = "text/html"; break;
                    case "/leaflet.js": mime = "application/javascript"; break;
                    case "/leaflet.css": mime = "text/css"; break;
                    default: return notFound();
                }
                try {
                    return new WebResourceResponse(mime, "utf-8", getAssets().open("map" + path));
                } catch (IOException e) {
                    return notFound();
                }
            }

            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                // Los enlaces de atribucion de Leaflet/OSM se abren en el navegador
                if (!HOST.equals(r.getUrl().getHost()))
                    startActivity(new Intent(Intent.ACTION_VIEW, r.getUrl()));
                return true;
            }

            @Override public void onPageFinished(WebView v, String url) { js("setRadius(" + radius + ",false)"); }
        });
        StringBuilder u = new StringBuilder("https://" + HOST + "/picker.html?r=" + radius
            + "&dark=" + (Ui.dark(this) ? 1 : 0));
        if (!Double.isNaN(lat)) u.append(String.format(Locale.US, "&lat=%.6f&lon=%.6f", lat, lon));
        web.loadUrl(u.toString());
    }

    private static WebResourceResponse notFound() {
        return new WebResourceResponse("text/plain", "utf-8", 404, "Not found", null, null);
    }

    private static int clamp(int r) { return Math.max(MIN_RADIUS, Math.min(MAX_RADIUS, r)); }

    private void js(String code) {
        if (web != null) web.evaluateJavascript(code, null);
    }

    private void refresh() {
        boolean has = !Double.isNaN(lat) && !Double.isNaN(lon);
        info.setText(has ? String.format(Locale.US, "Lugar: %.5f, %.5f", lat, lon)
            : "A\u00fan no has marcado ning\u00fan lugar");
        radiusLabel.setText("Radio: " + radius + " m");
        warn.setVisibility(radius < 150 ? View.VISIBLE : View.GONE);
        ok.setEnabled(has);
        ok.setAlpha(has ? 1f : 0.45f);
    }

    private void accept() {
        if (Double.isNaN(lat) || Double.isNaN(lon)) return;
        setResult(RESULT_OK, new Intent().putExtra(LAT, lat).putExtra(LON, lon).putExtra(RADIUS, radius));
        finish();
    }

    // ---------- Buscar direccion (Nominatim de OpenStreetMap) ----------

    private void search() {
        String q = query.getText().toString().trim();
        if (q.isEmpty()) return;
        toast("Buscando...");
        io.execute(() -> {
            try {
                String url = "https://nominatim.openstreetmap.org/search?format=jsonv2&limit=1&accept-language=es&q="
                    + URLEncoder.encode(q, "UTF-8");
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setRequestProperty("User-Agent", UA);
                c.setConnectTimeout(15_000);
                c.setReadTimeout(15_000);
                String body;
                try {
                    if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
                    body = new String(c.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                } finally { c.disconnect(); }
                JSONArray a = new JSONArray(body);
                if (a.length() == 0) { runOnUiThread(() -> toast("Sin resultados para \u00ab" + q + "\u00bb")); return; }
                JSONObject o = a.getJSONObject(0);
                double la = o.getDouble("lat"), lo = o.getDouble("lon");
                runOnUiThread(() -> goTo(la, lo));
            } catch (Exception e) {
                runOnUiThread(() -> toast("No se pudo buscar. Revisa la conexi\u00f3n."));
            }
        });
    }

    private void goTo(double la, double lo) {
        js(String.format(Locale.US, "goTo(%.6f,%.6f,16)", la, lo));
    }

    // ---------- Mi ubicacion ----------

    private void myLocation() {
        if (!Place.hasFine(this)) {
            requestPermissions(new String[] { Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION }, REQ_LOCATION);
            return;
        }
        toast("Buscando ubicaci\u00f3n...");
        Place.locate(this, loc -> {
            if (loc == null) toast("No se pudo obtener la ubicaci\u00f3n. Activa el GPS.");
            else goTo(loc.getLatitude(), loc.getLongitude());
        });
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (code != REQ_LOCATION) return;
        if (Place.hasFine(this)) myLocation();
        else toast("Hace falta el permiso de ubicaci\u00f3n precisa para usar tu posici\u00f3n");
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    @Override protected void onResume() { super.onResume(); web.onResume(); }

    @Override protected void onPause() { web.onPause(); super.onPause(); }

    @Override protected void onDestroy() {
        io.shutdownNow();
        web.destroy();
        super.onDestroy();
    }

    /** Llamado desde el JavaScript del mapa cuando se marca o arrastra el punto. */
    private final class Bridge {
        @JavascriptInterface public void picked(double la, double lo) {
            runOnUiThread(() -> { lat = la; lon = lo; refresh(); });
        }
    }
}
