package de.carlos.s1;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Insets;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.ToggleButton;

/** Tema (sistema / claro / oscuro) y componentes visuales comunes. */
final class Ui {
    static final int SYSTEM = 0, LIGHT = 1, DARK = 2;

    private Ui() {}

    // ---------- Tema ----------

    /** El oscuro es el modo por defecto. */
    static int theme(Context c) { return Trip.prefs(c).getInt("theme", DARK); }

    static void setTheme(Context c, int t) { Trip.prefs(c).edit().putInt("theme", t).apply(); }

    /** Cada Activity la llama en attachBaseContext para forzar claro u oscuro solo dentro de la app. */
    static Context wrap(Context base) {
        int t = theme(base);
        if (t == SYSTEM) return base;
        Configuration cfg = new Configuration(base.getResources().getConfiguration());
        cfg.uiMode = (cfg.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)
            | (t == DARK ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO);
        return base.createConfigurationContext(cfg);
    }

    static boolean dark(Context c) {
        return (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
            == Configuration.UI_MODE_NIGHT_YES;
    }

    static int bg(Context c) { return dark(c) ? 0xFF121212 : 0xFFF2F2F2; }
    static int surface(Context c) { return dark(c) ? 0xFF1E1E1E : 0xFFFFFFFF; }
    static int stroke(Context c) { return dark(c) ? 0xFF8A8F98 : 0xFF666666; }
    static int accent(Context c) { return dark(c) ? 0xFF7DB8FF : 0xFF0B57B8; }
    static int onAccent(Context c) { return dark(c) ? 0xFF06223F : 0xFFFFFFFF; }
    static int text(Context c) { return dark(c) ? 0xFFF2F2F2 : 0xFF1A1A1A; }
    static int muted(Context c) { return dark(c) ? 0xFFC2C2C2 : 0xFF4D4D4D; }

    static int px(Context c, float dp) { return Math.round(dp * c.getResources().getDisplayMetrics().density); }

    /** Fondo de la ventana segun el tema elegido. */
    static void window(Activity a) { a.getWindow().setBackgroundDrawable(new ColorDrawable(bg(a))); }

    /** Deja espacio para las barras del sistema (pantalla de borde a borde). */
    static void insets(View root) {
        root.setOnApplyWindowInsetsListener((v, in) -> {
            Insets bars = in.getInsets(WindowInsets.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return in;
        });
    }

    // ---------- Botones ----------

    private static GradientDrawable shape(Context c, int fill, int stroke, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(px(c, radiusDp));
        g.setColor(fill);
        g.setStroke(px(c, 1.5f), stroke);
        return g;
    }

    /** Gris claro con borde visible sobre el fondo: se distingue bien en ambos temas. */
    static void style(Button b) {
        Context c = b.getContext();
        boolean d = dark(c);
        int fill = d ? 0xFF3C4048 : 0xFFE1E4E9;
        int press = d ? 0x66FFFFFF : 0x33000000;
        int line = d ? 0xFFA7ADB8 : 0xFF5F6670;
        b.setAllCaps(false);
        b.setTextColor(d ? 0xFFFFFFFF : 0xFF1A1A1A);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(press), shape(c, fill, line, 12), null));
        b.setStateListAnimator(null);
        b.setMinHeight(px(c, 44));
        b.setMinimumHeight(px(c, 44));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(px(c, 12), px(c, 6), px(c, 12), px(c, 6));
    }

    /** Igual que style() pero más oscuro y con borde suave: para botones de poca importancia (secciones plegables). */
    static void styleQuiet(Button b) {
        Context c = b.getContext();
        style(b);
        boolean d = dark(c);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(d ? 0x44FFFFFF : 0x22000000),
            shape(c, d ? 0xFF25282D : 0xFFECEEF1, d ? 0xFF6B717B : 0xFF7B828C, 12), null));
    }

    static void stylePrimary(Button b) {
        Context c = b.getContext();
        style(b);
        b.setTextColor(onAccent(c));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x44000000),
            shape(c, accent(c), accent(c), 12), null));
    }

    static Button button(Context c, CharSequence text, Runnable action) {
        Button b = new Button(c);
        b.setText(text);
        if (action != null) b.setOnClickListener(v -> action.run());
        style(b);
        return b;
    }

    /** Boton cuadrado con icono (mismo estilo que los botones de texto). */
    static ImageButton iconButton(Context c, int drawable, String description, Runnable action) {
        ImageButton b = new ImageButton(c);
        b.setImageResource(drawable);
        b.setColorFilter(dark(c) ? 0xFFFFFFFF : 0xFF1A1A1A);
        b.setContentDescription(description);
        b.setOnClickListener(v -> action.run());
        boolean d = dark(c);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(d ? 0x66FFFFFF : 0x33000000),
            shape(c, d ? 0xFF3C4048 : 0xFFE1E4E9, d ? 0xFFA7ADB8 : 0xFF5F6670, 12), null));
        b.setMinimumHeight(px(c, 40));
        b.setMinimumWidth(px(c, 40));
        return b;
    }

    /** Pone los botones a la derecha de la barra superior, junto al título de la app. */
    static void actionBar(Activity a, View... buttons) {
        android.app.ActionBar bar = a.getActionBar();
        if (bar == null) return;
        android.widget.LinearLayout box = new android.widget.LinearLayout(a);
        box.setGravity(android.view.Gravity.CENTER_VERTICAL);
        for (View v : buttons) {
            android.widget.LinearLayout.LayoutParams lp = v instanceof ImageButton
                ? new android.widget.LinearLayout.LayoutParams(px(a, 40), px(a, 40))
                : new android.widget.LinearLayout.LayoutParams(-2, px(a, 40));
            lp.setMargins(px(a, 4), 0, px(a, 4), 0);
            box.addView(v, lp);
        }
        bar.setDisplayShowCustomEnabled(true);
        bar.setCustomView(box, new android.app.ActionBar.LayoutParams(-2, -2,
            android.view.Gravity.END | android.view.Gravity.CENTER_VERTICAL));
    }

    /** Color oficial de la línea S (gris azulado si no es una línea S). */
    static int lineColor(String line) {
        return TrainService.COLORS.getOrDefault(line.trim().toUpperCase(), 0xFF6B7380);
    }

    /** Círculo (píldora) con el color de la línea y su nombre; el texto se adapta al color de fondo. */
    static TextView lineChip(Context c, String line) {
        int color = lineColor(line);
        TextView t = new TextView(c);
        t.setText(line);
        t.setTextSize(13);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setGravity(android.view.Gravity.CENTER);
        t.setTextColor(android.graphics.Color.luminance(color) > 0.5f ? 0xFF000000 : 0xFFFFFFFF);
        t.setMinWidth(px(c, 30));
        t.setMinHeight(px(c, 30));
        t.setPadding(px(c, 8), 0, px(c, 8), 0);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(px(c, 15));
        g.setColor(color);
        g.setStroke(px(c, 1.5f), dark(c) ? 0x99FFFFFF : 0x99000000);
        t.setBackground(g);
        t.setContentDescription("Línea " + line);
        return t;
    }

    /** Boton de dia de la semana: relleno con el color de acento cuando esta activo. */
    static void styleDay(ToggleButton t) {
        Context c = t.getContext();
        t.setAllCaps(false);
        t.setStateListAnimator(null);
        android.graphics.drawable.StateListDrawable sl = new android.graphics.drawable.StateListDrawable();
        sl.addState(new int[] { android.R.attr.state_checked }, shape(c, accent(c), accent(c), 10));
        sl.addState(new int[0], shape(c, dark(c) ? 0xFF3C4048 : 0xFFE1E4E9,
            dark(c) ? 0xFFA7ADB8 : 0xFF5F6670, 10));
        t.setBackground(sl);
        t.setTextColor(new ColorStateList(
            new int[][] { { android.R.attr.state_checked }, new int[0] },
            new int[] { onAccent(c), dark(c) ? 0xFFFFFFFF : 0xFF1A1A1A }));
        t.setMinHeight(px(c, 44));
        t.setMinimumHeight(px(c, 44));
        t.setMinWidth(0);
        t.setMinimumWidth(0);
        t.setPadding(0, 0, 0, 0);
    }

    // ---------- Tarjetas y scroll ----------

    static Drawable card(Context c, int radiusDp) {
        return shape(c, surface(c), dark(c) ? 0xFF5A5F68 : 0xFF9AA0A8, radiusDp);
    }

    /** Barra fina, redonda, semitransparente y que desaparece sola; sin hueco reservado. */
    static void thinScrollbar(View v) {
        Context c = v.getContext();
        GradientDrawable thumb = new GradientDrawable();
        thumb.setCornerRadius(px(c, 2));
        thumb.setColor(dark(c) ? 0xAAC8CCD2 : 0xAA555B66);
        thumb.setSize(px(c, 3), px(c, 24));
        v.setVerticalScrollbarThumbDrawable(thumb);
        v.setVerticalScrollbarTrackDrawable(null);
        v.setScrollBarStyle(View.SCROLLBARS_INSIDE_OVERLAY);
        v.setScrollbarFadingEnabled(true);
        v.setScrollBarDefaultDelayBeforeFade(600);
        v.setScrollBarFadeDuration(250);
        v.setOverScrollMode(View.OVER_SCROLL_NEVER);
    }

    static ScrollView scroll(Context c) {
        ScrollView s = new ScrollView(c);
        thinScrollbar(s);
        return s;
    }
}
