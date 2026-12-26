package de.carlos.s1;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.*;
import android.window.OnBackInvokedDispatcher;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Pantalla principal: el Live Map a pantalla completa y, encima, una hoja inferior con los avisos.
 * La hoja se amplía al arrastrarla o al desplazar la lista; los filtros quedan ocultos y
 * aparecen abajo al desplazar hacia arriba.
 */
public class MainActivity extends Activity {
    /** Solo el mapa (vista esquemática), sin la web de la S-Bahn alrededor. */
    private static final String MAP_URL = "https://s-bahn-muenchen-live.de/?mode=schematic&x=2465125&y=1952600&z=4.2";
    private static final DateTimeFormatter WHEN =
        DateTimeFormatter.ofPattern("EEE dd.MM. HH:mm", Locale.forLanguageTag("es"));

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Set<String> showOriginal = new HashSet<>();
    private List<Alerts.Item> items = new ArrayList<>();
    private WebView web;
    private BottomSheet sheet;
    private LinearLayout alertsBox, filterBar;
    private TextView alertsTitle, status;
    private ToggleButton onlyMine, translateOn;
    private boolean barShown;
    private boolean filtersOn; // por defecto, los filtros no se ven
    private Button filtersBtn;
    private int themeAtCreate;
    private boolean translating;
    private String translateError;
    private String loadError;

    @Override protected void attachBaseContext(Context base) { super.attachBaseContext(Ui.wrap(base)); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        themeAtCreate = Ui.theme(this);
        Ui.window(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        Ui.insets(root);

        // Un solo título (el de la barra superior); a su lado, Rutas y recargar el mapa
        Button routes = Ui.button(this, "Rutas", () -> startActivity(new Intent(this, RoutesActivity.class)));
        small(routes);
        ImageButton reload = Ui.iconButton(this, R.drawable.ic_refresh, "Recargar el mapa", () -> {
            web.stopLoading();
            web.loadUrl(MAP_URL);
        });
        Ui.actionBar(this, reload, routes);

        FrameLayout body = new FrameLayout(this);
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));

        // Mapa
        web = new WebView(this);
        web.setBackgroundColor(Ui.bg(this));
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.setWebViewClient(new WebViewClient());
        body.addView(web, new FrameLayout.LayoutParams(-1, -1));

        // Hoja de avisos: cabecera (siempre visible) + lista
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(16), dp(8), dp(12), dp(8));
        View handle = new View(this);
        GradientDrawable pill = new GradientDrawable();
        pill.setCornerRadius(dp(2));
        pill.setColor(Ui.muted(this));
        handle.setBackground(pill);
        handle.setContentDescription("Ampliar o reducir los avisos");
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(dp(44), dp(5));
        hp.gravity = Gravity.CENTER_HORIZONTAL;
        hp.bottomMargin = dp(6);
        header.addView(handle, hp);

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        alertsTitle = new TextView(this);
        alertsTitle.setText("Avisos");
        alertsTitle.setTextSize(18);
        alertsTitle.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(alertsTitle, new LinearLayout.LayoutParams(0, -2, 1));
        filtersBtn = Ui.button(this, "Filtros", () -> {
            filtersOn = !filtersOn;
            if (filtersOn && sheet.state() == BottomSheet.PEEK) sheet.setState(BottomSheet.FULL, true);
            syncBar();
        });
        small(filtersBtn);
        row.addView(filtersBtn, margins(0, 2));
        Button refresh = Ui.button(this, "Actualizar", () -> { translateError = null; loadAlerts(); });
        small(refresh);
        row.addView(refresh, margins(0, 2));
        header.addView(row);
        status = new TextView(this);
        status.setTextSize(12);
        status.setMaxLines(2);
        header.addView(status);

        alertsBox = new LinearLayout(this);
        alertsBox.setOrientation(LinearLayout.VERTICAL);
        // Hueco al final para que la barra de filtros no tape el último aviso
        alertsBox.setPadding(dp(16), dp(4), dp(16), dp(96));
        ScrollView sv = Ui.scroll(this);
        sv.addView(alertsBox);

        sheet = new BottomSheet(this, header, sv);
        body.addView(sheet, new FrameLayout.LayoutParams(-1, -1));
        View.OnClickListener toggle = v ->
            sheet.setState(sheet.state() == BottomSheet.PEEK ? BottomSheet.FULL : BottomSheet.PEEK, true);
        header.setOnClickListener(toggle);
        handle.setOnClickListener(toggle);

        // Filtros: ocultos por defecto; el botón Filtros los activa o desactiva (solo se ven con la hoja desplegada)
        SharedPreferences prefs = Trip.prefs(this);
        filterBar = new LinearLayout(this);
        filterBar.setGravity(Gravity.CENTER);
        filterBar.setPadding(dp(8), dp(8), dp(8), dp(8));
        filterBar.setBackground(Ui.card(this, 26));
        filterBar.setElevation(dp(16));
        onlyMine = chip("Solo mis líneas", prefs.getBoolean("alertsMine", true), on -> {
            prefs.edit().putBoolean("alertsMine", on).apply();
            renderAlerts();
        });
        translateOn = chip("En español", prefs.getBoolean("translate", true), on -> {
            prefs.edit().putBoolean("translate", on).apply();
            translateError = null;
            renderAlerts();
        });
        filterBar.addView(onlyMine, chipParams());
        filterBar.addView(translateOn, chipParams());
        FrameLayout.LayoutParams fp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        fp.setMargins(dp(12), 0, dp(12), dp(12));
        body.addView(filterBar, fp);
        filterBar.setAlpha(0);
        filterBar.setTranslationY(dp(140));
        filterBar.setVisibility(View.INVISIBLE);

        sheet.setListener(s -> syncBar());
        setContentView(root);

        // "Atrás": primero recoge la hoja, luego retrocede dentro del mapa y al final sale
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
            OnBackInvokedDispatcher.PRIORITY_DEFAULT, () -> {
                if (sheet.state() != BottomSheet.PEEK) sheet.setState(BottomSheet.PEEK, true);
                else if (web.canGoBack()) web.goBack();
                else finish();
            });

        web.loadUrl(MAP_URL);
        if (checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[] { "android.permission.POST_NOTIFICATIONS" }, 1);
        Schedule.next(this);
    }

    @Override protected void onResume() {
        super.onResume();
        if (Ui.theme(this) != themeAtCreate) { recreate(); return; } // el tema se cambió en Rutas
        web.onResume();
        loadAlerts();
    }

    @Override protected void onPause() {
        web.onPause();
        super.onPause();
    }

    @Override protected void onDestroy() {
        io.shutdownNow();
        web.destroy();
        super.onDestroy();
    }

    /** La barra solo se ve si está activada con "Filtros" y la hoja de avisos está desplegada. */
    private void syncBar() {
        filtersBtn.setText(filtersOn ? "✓ Filtros" : "Filtros");
        filtersBtn.setContentDescription(filtersOn ? "Filtros activados" : "Filtros desactivados");
        showBar(filtersOn && sheet.state() == BottomSheet.FULL);
    }

    private void showBar(boolean show) {
        if (show == barShown) return;
        barShown = show;
        filterBar.animate().cancel();
        if (show) {
            filterBar.setVisibility(View.VISIBLE);
            filterBar.animate().translationY(0).alpha(1).setDuration(180).start();
        } else {
            filterBar.animate().translationY(dp(140)).alpha(0).setDuration(160)
                .withEndAction(() -> { if (!barShown) filterBar.setVisibility(View.INVISIBLE); }).start();
        }
    }

    // ---------- Avisos ----------

    private void loadAlerts() {
        loadError = null;
        status.setText("Cargando avisos...");
        io.execute(() -> {
            try {
                List<Alerts.Item> result = Alerts.fetch();
                runOnUiThread(() -> { items = result; renderAlerts(); });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    loadError = "No se pudieron cargar los avisos. Revisa la conexión.";
                    status.setText(loadError);
                });
            }
        });
    }

    /** Líneas de las rutas activas; vacío si ninguna filtra línea. */
    private Set<String> myLines() {
        Set<String> out = new HashSet<>();
        for (Trip t : Trip.all(this)) {
            if (!t.enabled || t.lines.isBlank()) continue;
            for (String l : t.lines.trim().split("[,;\\s]+")) out.add(l.toUpperCase());
        }
        return out;
    }

    private void renderAlerts() {
        Set<String> mine = myLines();
        boolean filter = onlyMine.isChecked() && !mine.isEmpty();
        long now = System.currentTimeMillis();
        List<Alerts.Item> shown = new ArrayList<>();
        // Sin filtro de líneas, solo S-Bahn (se descartan buses, tranvías, U-Bahn...)
        for (Alerts.Item it : items) if (filter ? it.affects(mine) : it.isSbahn()) shown.add(it);

        alertsBox.removeAllViews();
        for (Alerts.Item it : shown) alertsBox.addView(card(it, now));
        alertsTitle.setText("Avisos (" + shown.size() + ")");

        String s = shown.isEmpty() ? (filter ? "Sin avisos para tus líneas" : "Sin avisos")
            : "Actualizado " + DateTimeFormatter.ofPattern("HH:mm").format(ZonedDateTime.now(Schedule.ZONE));
        if (translating) s = "Traduciendo al español... (la primera vez descarga el modelo, solo con wifi)";
        else if (translateError != null) s = translateError;
        status.setText(s);

        if (translateOn.isChecked()) translateMissing(shown);
    }

    private void translateMissing(List<Alerts.Item> shown) {
        if (translating || translateError != null) return;
        List<String> texts = new ArrayList<>();
        boolean missing = false;
        for (Alerts.Item it : shown) {
            texts.add(it.title);
            texts.add(it.plainText());
        }
        for (String t : texts) if (!Translate.has(t)) missing = true;
        if (!missing) return;
        translating = true;
        status.setText("Traduciendo al español... (la primera vez descarga el modelo, solo con wifi)");
        Translate.run(texts, err -> {
            translating = false;
            translateError = err;
            if (!isDestroyed()) renderAlerts();
        });
    }

    private View card(Alerts.Item it, long now) {
        String plain = it.plainText();
        boolean translated = translateOn.isChecked() && Translate.has(it.title) && Translate.has(plain)
            && !(it.title.isBlank() && plain.isBlank());
        boolean showTr = translated && !showOriginal.contains(it.title);

        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(12), dp(10), dp(12), dp(10));
        c.setBackground(Ui.card(this, 12));
        c.setLayoutParams(margins(8, 0));

        // El tipo va siempre en texto (no depende del color); las líneas, en círculos de su color
        StringBuilder tag = new StringBuilder(it.isIncident() ? "⚠ INTERRUPCIÓN" : "ℹ OBRAS / CAMBIOS");
        if (it.ongoing(now)) tag.append(" · EN CURSO");
        LinearLayout tagRow = new LinearLayout(this);
        tagRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView kind = new TextView(this);
        kind.setText(tag);
        kind.setTextSize(11);
        kind.setTypeface(Typeface.DEFAULT_BOLD);
        tagRow.addView(kind);
        for (String line : it.lines) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMarginStart(dp(8));
            tagRow.addView(Ui.lineChip(this, line), lp);
        }
        c.addView(tagRow);

        TextView title = new TextView(this);
        title.setText(showTr ? Translate.get(it.title) : it.title);
        title.setTextSize(15);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        c.addView(title);

        if (it.from > 0) {
            TextView when = new TextView(this);
            when.setTextSize(12);
            when.setText(WHEN.format(Instant.ofEpochMilli(it.from).atZone(Schedule.ZONE))
                + " – " + WHEN.format(Instant.ofEpochMilli(it.to).atZone(Schedule.ZONE)));
            c.addView(when);
        }

        TextView desc = new TextView(this);
        desc.setText(showTr ? Translate.get(plain) : plain);
        desc.setTextSize(13);
        desc.setMaxLines(3);
        desc.setEllipsize(android.text.TextUtils.TruncateAt.END);
        desc.setPadding(0, dp(4), 0, 0);
        c.addView(desc);
        c.setOnClickListener(v ->
            desc.setMaxLines(desc.getMaxLines() == Integer.MAX_VALUE ? 3 : Integer.MAX_VALUE));
        c.setContentDescription(title.getText() + ". Toca para ver el detalle.");

        if (translated) {
            TextView note = new TextView(this);
            note.setTextSize(11);
            note.setText(showTr ? "Traducción automática del alemán" : "Texto original en alemán");
            note.setPadding(0, dp(4), 0, 0);
            c.addView(note);
            Button toggle = Ui.button(this, showTr ? "Ver original" : "Ver traducción", () -> {
                if (!showOriginal.remove(it.title)) showOriginal.add(it.title);
                renderAlerts();
            });
            small(toggle);
            c.addView(toggle, margins(4, 0));
        }

        if (!it.url.isEmpty()) {
            Button more = Ui.button(this, it.linkText.isEmpty() ? "Más información" : it.linkText,
                () -> startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(it.url))));
            small(more);
            c.addView(more, margins(4, 0));
        }
        return c;
    }

    // ---------- Utilidades ----------

    /** Botón de dos estados; el activo lleva ✓ además del color, para no depender solo del color. */
    private ToggleButton chip(String label, boolean on, java.util.function.Consumer<Boolean> change) {
        ToggleButton t = new ToggleButton(this);
        t.setTextOn("✓ " + label);
        t.setTextOff(label);
        Ui.styleDay(t);
        t.setTextSize(13);
        t.setPadding(dp(10), 0, dp(10), 0);
        t.setChecked(on);
        t.setOnCheckedChangeListener((v, checked) -> change.accept(checked));
        return t;
    }

    private LinearLayout.LayoutParams chipParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(46), 1);
        lp.setMargins(dp(4), 0, dp(4), 0);
        return lp;
    }

    private void small(Button b) {
        b.setTextSize(13);
        b.setMinHeight(dp(40));
        b.setMinimumHeight(dp(40));
        b.setPadding(dp(10), dp(4), dp(10), dp(4));
    }

    private LinearLayout.LayoutParams margins(int topDp, int sideDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMargins(dp(sideDp), dp(topDp), dp(sideDp), 0);
        if (sideDp == 0) lp.width = -1;
        return lp;
    }

    private int dp(int v) { return Ui.px(this, v); }
}
