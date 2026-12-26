package de.carlos.s1;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/** Pantalla "Rutas": avisos de salida configurables, sus condiciones y los ajustes de la app. */
public class RoutesActivity extends Activity {
    private static final String[] DAYS = { "L", "M", "X", "J", "V", "S", "D" };
    private static final int REQ_LOCATION = 2, REQ_BACKGROUND = 3, REQ_PICK = 4;
    private static final int MIN_RADIUS = 100;

    /** Quien recibe el lugar elegido en el mapa. */
    private interface PickResult { void accept(double lat, double lon, int radius); }

    private LinearLayout root;
    private Runnable pendingLocationAction;
    private PickResult pendingPick;

    @Override protected void attachBaseContext(Context base) { super.attachBaseContext(Ui.wrap(base)); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.window(this);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(16), dp(20), dp(32));
        ScrollView scroll = Ui.scroll(this);
        scroll.addView(root);
        Ui.insets(scroll);
        setContentView(scroll);
        // En el mismo sitio que "Rutas" en la pantalla principal: vuelve al mapa
        Button map = Ui.button(this, "Mapa", this::finish);
        map.setTextSize(13);
        map.setMinHeight(dp(40));
        map.setMinimumHeight(dp(40));
        Ui.actionBar(this, map);
    }

    @Override protected void onResume() {
        super.onResume();
        render();
    }

    // ---------- Lista de rutas ----------

    private void render() {
        root.removeAllViews();
        text("Mis trenes", 28, true);
        Schedule.Next n = Schedule.nextStart(this);
        text(n == null ? "Sin avisos programados" : "Pr\u00f3ximo aviso: "
            + DateTimeFormatter.ofPattern("EEEE HH:mm", Locale.forLanguageTag("es")).format(n.at)
            + " \u00b7 " + n.trip.name, 14, false);

        List<Trip> trips = Trip.all(this);
        for (Trip t : trips) root.addView(card(t, trips));
        root.addView(Ui.button(this, "+ A\u00f1adir ruta", () -> edit(null)), margins(12));

        LinearLayout cond = section("Condiciones", "cond", null);
        check(cond, "No avisar en festivos de Baviera", "holidays");
        check(cond, "Solo avisar si estoy en Alemania", "germany");

        String[] names = { "Seguir al sistema", "Claro", "Oscuro" };
        LinearLayout look = section("Apariencia", "look", names[Ui.theme(this)]);
        RadioGroup group = new RadioGroup(this);
        int[] ids = new int[3];
        for (int k = 0; k < 3; k++) {
            RadioButton r = new RadioButton(this);
            r.setText(names[k]);
            r.setId(View.generateViewId());
            r.setMinHeight(dp(44));
            ids[k] = r.getId();
            group.addView(r);
        }
        group.check(ids[Ui.theme(this)]);
        group.setOnCheckedChangeListener((g, id) -> {
            for (int k = 0; k < 3; k++) if (ids[k] == id) Ui.setTheme(this, k);
            recreate();
        });
        look.addView(group);
    }

    private View card(Trip t, List<Trip> all) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(12), dp(16), dp(12));
        c.setBackground(Ui.card(this, 16));
        c.setLayoutParams(margins(14));

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = new TextView(this);
        name.setText(t.name);
        name.setTextSize(20);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        Switch on = new Switch(this);
        on.setChecked(t.enabled);
        on.setContentDescription("Activar " + t.name);
        on.setOnCheckedChangeListener((v, checked) -> {
            t.enabled = checked;
            Trip.saveAll(this, all);
            Schedule.next(this);
        });
        head.addView(on);
        c.addView(head);

        TextView sum = new TextView(this);
        sum.setText(t.summary() + (t.walk > 0 ? "\nA pie: " + t.walk + " min" : ""));
        sum.setTextSize(14);
        c.addView(sum);

        LinearLayout row = new LinearLayout(this);
        row.addView(weighted("Ver ahora", () -> startForegroundService(
            new Intent(this, TrainService.class).putExtra(TrainService.EXTRA_TRIP, t.id))));
        row.addView(weighted("Editar", () -> edit(t)));
        c.addView(row, margins(8));
        return c;
    }

    // ---------- Editor de rutas ----------

    private void edit(Trip existing) {
        Trip t = existing != null ? existing : new Trip();
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), dp(8), dp(20), 0);

        EditText name = field(form, "Nombre (p. ej. Trabajo, Cole)", t.name, InputType.TYPE_CLASS_TEXT);
        EditText station = field(form, "Estaci\u00f3n de salida", t.station, InputType.TYPE_CLASS_TEXT);
        EditText lines = field(form, "L\u00edneas (vac\u00edo = todas; p. ej. S1, S8)", t.lines, InputType.TYPE_CLASS_TEXT);
        EditText dest = field(form, "Destinos (A, B o !excluir; vac\u00edo = todos)", t.dest, InputType.TYPE_CLASS_TEXT);
        EditText walk = field(form, "Minutos a pie hasta la estaci\u00f3n", t.walk == 0 ? "" : String.valueOf(t.walk),
            InputType.TYPE_CLASS_NUMBER);

        LocalTime[] time = { t.start, t.end };
        String[] prefix = { "Desde ", "Hasta " };
        LinearLayout times = new LinearLayout(this);
        for (int k = 0; k < 2; k++) {
            int idx = k;
            Button btn = Ui.button(this, prefix[k] + time[k], null);
            btn.setOnClickListener(v -> new TimePickerDialog(this, (p, h, m) -> {
                time[idx] = LocalTime.of(h, m);
                btn.setText(prefix[idx] + time[idx]);
            }, time[idx].getHour(), time[idx].getMinute(), true).show());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            lp.setMargins(dp(3), dp(8), dp(3), 0);
            times.addView(btn, lp);
        }
        form.addView(times);

        LinearLayout dayRow = new LinearLayout(this);
        ToggleButton[] toggles = new ToggleButton[7];
        for (int k = 0; k < 7; k++) {
            ToggleButton d = new ToggleButton(this);
            d.setTextOn(DAYS[k] + "\u2713");
            d.setTextOff(DAYS[k]);
            d.setChecked((t.days & (1 << k)) != 0);
            Ui.styleDay(d);
            toggles[k] = d;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            lp.setMargins(dp(2), dp(8), dp(2), 0);
            dayRow.addView(d, lp);
        }
        form.addView(dayRow);

        // --- Condici\u00f3n de ubicaci\u00f3n ---
        double[] place = { t.lat, t.lon };
        EditText[] radiusRef = new EditText[1];
        TextView placeTitle = new TextView(this);
        placeTitle.setText("Ubicaci\u00f3n (opcional)");
        placeTitle.setTextSize(16);
        placeTitle.setTypeface(Typeface.DEFAULT_BOLD);
        placeTitle.setPadding(0, dp(18), 0, 0);
        form.addView(placeTitle);
        TextView placeInfo = new TextView(this);
        placeInfo.setTextSize(13);
        form.addView(placeInfo);
        Runnable refresh = () -> placeInfo.setText(Double.isNaN(place[0])
            ? "Sin restricci\u00f3n: el aviso salta est\u00e9s donde est\u00e9s."
            : String.format(Locale.US, "Solo avisar cerca de %.5f, %.5f", place[0], place[1]));
        refresh.run();

        Button map = Ui.button(this, "Elegir en el mapa", () -> {
            pendingPick = (la, lo, r) -> {
                place[0] = la;
                place[1] = lo;
                radiusRef[0].setText(String.valueOf(r));
                refresh.run();
            };
            Intent i = new Intent(this, PlacePickerActivity.class)
                .putExtra(PlacePickerActivity.RADIUS, Math.max(MIN_RADIUS, parseInt(radiusRef[0].getText().toString())));
            if (!Double.isNaN(place[0]))
                i.putExtra(PlacePickerActivity.LAT, place[0]).putExtra(PlacePickerActivity.LON, place[1]);
            startActivityForResult(i, REQ_PICK);
        });
        Ui.stylePrimary(map);
        form.addView(map, margins(8));

        LinearLayout placeRow = new LinearLayout(this);
        // Texto corto y de una sola línea para que no se deforme; este botón ocupa el doble que "Quitar"
        Button here = weighted("Usar ubi actual", () -> withLocationPermission(() -> {
            toast("Buscando ubicación...");
            Place.locate(this, loc -> {
                if (loc == null) { toast("No se pudo obtener la ubicación. Activa el GPS."); return; }
                place[0] = loc.getLatitude();
                place[1] = loc.getLongitude();
                refresh.run();
            });
        }));
        here.setContentDescription("Usar mi ubicación actual");
        Button clear = weighted("Quitar", () -> { place[0] = Double.NaN; place[1] = Double.NaN; refresh.run(); });
        for (Button bt : new Button[] { here, clear }) {
            bt.setTextSize(13);
            bt.setMaxLines(1);
            bt.setSingleLine(true);
            bt.setMinHeight(dp(40));
            bt.setMinimumHeight(dp(40));
            bt.setPadding(dp(6), dp(4), dp(6), dp(4));
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) bt.getLayoutParams();
            lp.topMargin = 0;
            lp.bottomMargin = 0;
            lp.weight = bt == here ? 2 : 1;
        }
        placeRow.addView(here);
        placeRow.addView(clear);
        placeRow.setGravity(Gravity.CENTER_VERTICAL);
        form.addView(placeRow, margins(4));
        radiusRef[0] = field(form, "Radio en metros (m\u00ednimo " + MIN_RADIUS + ")", String.valueOf(t.radius),
            InputType.TYPE_CLASS_NUMBER);

        AlertDialog.Builder b = new AlertDialog.Builder(this)
            .setTitle(existing == null ? "Nueva ruta" : "Editar ruta")
            .setView(scrollOf(form))
            .setPositiveButton("Guardar", null)
            .setNegativeButton("Cancelar", null);
        if (existing != null) b.setNeutralButton("Borrar", null);
        AlertDialog dlg = b.show();

        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            int days = 0;
            for (int k = 0; k < 7; k++) if (toggles[k].isChecked()) days |= 1 << k;
            if (station.getText().toString().isBlank()) { toast("Falta la estaci\u00f3n"); return; }
            if (!time[0].isBefore(time[1])) { toast("La hora de inicio debe ser anterior al fin"); return; }
            if (days == 0) { toast("Elige al menos un d\u00eda"); return; }
            t.station = station.getText().toString().trim();
            t.name = name.getText().toString().trim().isEmpty() ? t.station : name.getText().toString().trim();
            t.lines = lines.getText().toString().trim().toUpperCase();
            t.dest = dest.getText().toString().trim();
            t.walk = parseInt(walk.getText().toString());
            t.start = time[0];
            t.end = time[1];
            t.days = days;
            t.lat = place[0];
            t.lon = place[1];
            t.radius = Math.max(MIN_RADIUS, parseInt(radiusRef[0].getText().toString()));
            List<Trip> all = Trip.all(this);
            boolean replaced = false;
            for (int k = 0; k < all.size(); k++)
                if (all.get(k).id.equals(t.id)) { all.set(k, t); replaced = true; }
            if (!replaced) all.add(t);
            Trip.saveAll(this, all);
            Schedule.next(this);
            dlg.dismiss();
            render();
        });
        if (existing != null)
            dlg.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v ->
                new AlertDialog.Builder(this)
                    .setMessage("\u00bfBorrar la ruta \"" + t.name + "\"?")
                    .setPositiveButton("Borrar", (d, w) -> {
                        List<Trip> all = Trip.all(this);
                        all.removeIf(x -> x.id.equals(t.id));
                        Trip.saveAll(this, all);
                        Schedule.next(this);
                        dlg.dismiss();
                        render();
                    })
                    .setNegativeButton("Cancelar", null)
                    .show());
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code != REQ_PICK) return;
        PickResult cb = pendingPick;
        pendingPick = null;
        if (cb != null && result == RESULT_OK && data != null)
            cb.accept(data.getDoubleExtra(PlacePickerActivity.LAT, Double.NaN),
                data.getDoubleExtra(PlacePickerActivity.LON, Double.NaN),
                data.getIntExtra(PlacePickerActivity.RADIUS, 300));
    }

    // ---------- Permisos de ubicaci\u00f3n ----------

    /** Ejecuta la acci\u00f3n cuando hay permiso de ubicaci\u00f3n precisa y pide el de segundo plano despu\u00e9s. */
    private void withLocationPermission(Runnable action) {
        if (Place.hasFine(this)) {
            action.run();
            askBackgroundLocation();
            return;
        }
        pendingLocationAction = action;
        requestPermissions(new String[] { Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION }, REQ_LOCATION);
    }

    /** Sin este permiso el aviso autom\u00e1tico de primera hora no puede mirar d\u00f3nde est\u00e1s. */
    private void askBackgroundLocation() {
        if (Place.hasBackground(this)) return;
        new AlertDialog.Builder(this)
            .setTitle("Ubicaci\u00f3n en segundo plano")
            .setMessage("Para comprobar d\u00f3nde est\u00e1s cuando salta el aviso autom\u00e1tico, elige "
                + "\u00abPermitir todo el tiempo\u00bb y ubicaci\u00f3n precisa en la pantalla de permisos.")
            .setPositiveButton("Continuar", (d, w) -> requestPermissions(
                new String[] { Manifest.permission.ACCESS_BACKGROUND_LOCATION }, REQ_BACKGROUND))
            .setNegativeButton("Ahora no", null)
            .show();
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (code != REQ_LOCATION) return;
        Runnable action = pendingLocationAction;
        pendingLocationAction = null;
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            if (action != null) action.run();
            askBackgroundLocation();
        } else {
            toast("Hace falta el permiso de ubicaci\u00f3n precisa para esta condici\u00f3n");
        }
    }

    // ---------- Utilidades de UI ----------

    private EditText field(LinearLayout form, String label, String value, int inputType) {
        TextView l = new TextView(this);
        l.setText(label);
        l.setTextSize(13);
        l.setPadding(0, dp(10), 0, 0);
        form.addView(l);
        EditText e = new EditText(this);
        e.setSingleLine();
        e.setInputType(inputType);
        e.setText(value);
        e.setContentDescription(label);
        form.addView(e);
        return e;
    }

    private void check(LinearLayout parent, String label, String key) {
        CheckBox c = new CheckBox(this);
        c.setText(label);
        c.setMinHeight(dp(44));
        c.setChecked(Trip.prefs(this).getBoolean(key, true));
        c.setOnCheckedChangeListener((v, on) -> {
            Trip.prefs(this).edit().putBoolean(key, on).apply();
            Schedule.next(this);
            render();
        });
        parent.addView(c);
    }

    /** Secciones abiertas; es estático para que se conserve al repintar o recrear la pantalla. */
    private static final java.util.Set<String> OPEN = new java.util.HashSet<>();

    /**
     * Sección plegable (cerrada por defecto). Devuelve el contenedor donde añadir el contenido.
     * summary: valor actual que se ve en la cabecera aunque esté cerrada (puede ser null).
     */
    private LinearLayout section(String title, String key, String summary) {
        boolean open = OPEN.contains(key);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setVisibility(open ? View.VISIBLE : View.GONE);
        String label = title + (summary == null ? "" : " · " + summary);
        Button head = Ui.button(this, (open ? "▾ " : "▸ ") + label, null);
        Ui.styleQuiet(head);
        head.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        head.setTextSize(16);
        head.setTypeface(Typeface.DEFAULT_BOLD);
        head.setContentDescription(label + (open ? ". Desplegado" : ". Plegado"));
        head.setOnClickListener(v -> {
            boolean now = box.getVisibility() != View.VISIBLE;
            if (now) OPEN.add(key); else OPEN.remove(key);
            box.setVisibility(now ? View.VISIBLE : View.GONE);
            head.setText((now ? "▾ " : "▸ ") + label);
            head.setContentDescription(label + (now ? ". Desplegado" : ". Plegado"));
        });
        root.addView(head, margins(12));
        root.addView(box);
        return box;
    }

    private void text(String s, int size, boolean bold) {
        TextView v = new TextView(this);
        v.setText(s);
        v.setTextSize(size);
        if (bold) v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setPadding(0, dp(bold ? 16 : 4), 0, 0);
        root.addView(v);
    }

    private Button weighted(String s, Runnable action) {
        Button v = Ui.button(this, s, action);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.setMargins(dp(3), dp(4), dp(3), dp(2));
        v.setLayoutParams(lp);
        return v;
    }

    private LinearLayout.LayoutParams margins(int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(topDp);
        return lp;
    }

    private ScrollView scrollOf(View v) {
        ScrollView s = Ui.scroll(this);
        s.addView(v);
        return s;
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    private int dp(int v) { return Ui.px(this, v); }

    private static int parseInt(String s) {
        try { return Math.max(0, Integer.parseInt(s.trim())); }
        catch (NumberFormatException e) { return 0; }
    }
}
