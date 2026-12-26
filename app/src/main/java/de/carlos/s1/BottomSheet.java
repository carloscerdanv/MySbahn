package de.carlos.s1;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;

/**
 * Hoja inferior con dos posiciones (solo cabecera y completa).
 * Se arrastra desde la cabecera o desde la lista: al desplazar hacia arriba la hoja sube primero
 * y, cuando est\u00e1 arriba del todo, la lista empieza a moverse. Al llegar la lista al principio,
 * seguir tirando hacia abajo la baja.
 */
final class BottomSheet extends FrameLayout {
    static final int PEEK = 0, FULL = 1;

    interface Listener { void onState(int state); }

    private final View header;
    private final ScrollView scroller;
    private final int slop, flingPx;
    private Listener listener;
    private int state = PEEK;
    private boolean laidOut, dragging, startedInHeader;
    private float downRawY, startTy;
    private VelocityTracker velocity;

    BottomSheet(Context c, View header, ScrollView scroller) {
        super(c);
        this.header = header;
        this.scroller = scroller;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        flingPx = Ui.px(c, 450);

        GradientDrawable bg = new GradientDrawable();
        float r = Ui.px(c, 22);
        bg.setCornerRadii(new float[] { r, r, r, r, 0, 0, 0, 0 });
        bg.setColor(Ui.bg(c));
        bg.setStroke(Ui.px(c, 1.5f), Ui.stroke(c));
        setBackground(bg);
        setElevation(Ui.px(c, 10));
        setClickable(true); // consume los toques para que no lleguen al mapa de debajo

        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(header, new LinearLayout.LayoutParams(-1, -2));
        col.addView(scroller, new LinearLayout.LayoutParams(-1, 0, 1));
        addView(col, new LayoutParams(-1, -1));

        addOnLayoutChangeListener((v, l, t, rr, b, ol, ot, or, ob) -> {
            if (getHeight() <= 0) return;
            if (!laidOut) { laidOut = true; setTranslationY(yFor(state)); }
            else if (!dragging) setTranslationY(yFor(state));
        });
        // Si el texto de estado pasa de 1 a 2 líneas, la cabecera crece: recolocar la posición baja
        header.addOnLayoutChangeListener((v, l, t, rr, b, ol, ot, or, ob) -> {
            if (laidOut && !dragging && state == PEEK && (b - t) != (ob - ot)) setTranslationY(yFor(PEEK));
        });
    }

    void setListener(Listener l) { listener = l; }

    int state() { return state; }

    private float yFor(int s) {
        int h = getHeight();
        if (s == FULL) return 0;
        return Math.max(0, h - header.getHeight());
    }

    void setState(int s, boolean animate) {
        state = s;
        animate().cancel();
        if (!laidOut || !animate) setTranslationY(yFor(s));
        else animate().translationY(yFor(s)).setDuration(220).setInterpolator(new DecelerateInterpolator()).start();
        if (listener != null) listener.onState(s);
    }

    // ---------- Gestos ----------

    private boolean shouldDrag(float dy) {
        if (Math.abs(dy) < slop) return false;
        if (startedInHeader) return true;
        if (dy < 0) return getTranslationY() > yFor(FULL) + 1;      // arriba: la hoja sube antes que la lista
        return !scroller.canScrollVertically(-1);                    // abajo: solo si la lista est\u00e1 al principio
    }

    private void begin(MotionEvent e) {
        dragging = true;
        animate().cancel();
        startTy = getTranslationY();
        downRawY = e.getRawY();
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        track(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downRawY = e.getRawY();
                dragging = false;
                startedInHeader = e.getY() < header.getBottom();
                break;
            case MotionEvent.ACTION_MOVE:
                if (!dragging && shouldDrag(e.getRawY() - downRawY)) { begin(e); return true; }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                recycle();
                break;
        }
        return false;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        track(e);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downRawY = e.getRawY();
                dragging = false;
                startedInHeader = e.getY() < header.getBottom();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!dragging && shouldDrag(e.getRawY() - downRawY)) begin(e);
                if (dragging) {
                    float ty = startTy + (e.getRawY() - downRawY);
                    setTranslationY(Math.max(yFor(FULL), Math.min(yFor(PEEK), ty)));
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (dragging) {
                    velocity.computeCurrentVelocity(1000);
                    settle(velocity.getYVelocity());
                }
                dragging = false;
                recycle();
                return true;
        }
        return true;
    }

    private void settle(float vy) {
        float y = getTranslationY();
        int target;
        if (vy < -flingPx) target = FULL;        // lanzada hacia arriba: completa
        else if (vy > flingPx) target = PEEK;    // lanzada hacia abajo: solo cabecera
        else target = y < yFor(PEEK) / 2 ? FULL : PEEK; // si no, la posición más cercana
        setState(target, true);
    }

    private void track(MotionEvent e) {
        if (velocity == null) velocity = VelocityTracker.obtain();
        velocity.addMovement(e);
    }

    private void recycle() {
        if (velocity != null) { velocity.recycle(); velocity = null; }
    }
}
