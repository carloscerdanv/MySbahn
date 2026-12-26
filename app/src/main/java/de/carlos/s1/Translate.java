package de.carlos.s1;

import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/** Traduccion aleman -> espanol en el movil con ML Kit. Todas las llamadas, en el hilo principal. */
final class Translate {
    private static final Map<String, String> CACHE = new HashMap<>();
    private static Translator translator;

    private Translate() {}

    static boolean has(String s) { return s.isBlank() || CACHE.containsKey(s); }

    static String get(String s) {
        String t = CACHE.get(s);
        return t == null ? s : t;
    }

    private static Translator translator() {
        if (translator == null)
            translator = Translation.getClient(new TranslatorOptions.Builder()
                .setSourceLanguage(TranslateLanguage.GERMAN)
                .setTargetLanguage(TranslateLanguage.SPANISH)
                .build());
        return translator;
    }

    /**
     * Traduce los textos que aun no esten en cache. Descarga el modelo la primera vez (solo con wifi).
     * El callback recibe null si todo fue bien o un mensaje de error.
     */
    static void run(Collection<String> texts, Consumer<String> done) {
        Deque<String> todo = new ArrayDeque<>();
        for (String t : texts) if (!has(t) && !todo.contains(t)) todo.add(t);
        if (todo.isEmpty()) { done.accept(null); return; }
        Translator t;
        try {
            t = translator();
        } catch (RuntimeException e) {
            done.accept("La traducci\u00f3n no est\u00e1 disponible en este m\u00f3vil");
            return;
        }
        t.downloadModelIfNeeded(new DownloadConditions.Builder().requireWifi().build())
            .addOnSuccessListener(v -> next(t, todo, done))
            .addOnFailureListener(e -> done.accept("No se pudo descargar el modelo de traducci\u00f3n. "
                + "Con\u00e9ctate a una wifi e int\u00e9ntalo de nuevo."));
    }

    private static void next(Translator t, Deque<String> todo, Consumer<String> done) {
        String s = todo.poll();
        if (s == null) { done.accept(null); return; }
        t.translate(s)
            .addOnSuccessListener(r -> { CACHE.put(s, r); next(t, todo, done); })
            .addOnFailureListener(e -> done.accept("Error al traducir los avisos"));
    }
}
