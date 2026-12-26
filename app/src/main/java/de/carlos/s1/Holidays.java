package de.carlos.s1;

import java.time.LocalDate;

/** Festivos oficiales de Baviera (los nacionales + los propios de Baviera). */
final class Holidays {
    private Holidays() {}

    static boolean isHoliday(LocalDate d) {
        LocalDate easter = easter(d.getYear());
        // Viernes Santo, Lunes de Pascua, Ascension, Lunes de Pentecostes, Corpus Christi
        for (int offset : new int[] { -2, 1, 39, 50, 60 })
            if (d.equals(easter.plusDays(offset))) return true;
        int m = d.getMonthValue(), n = d.getDayOfMonth();
        return (m == 1 && (n == 1 || n == 6))        // Ano Nuevo, Reyes
            || (m == 5 && n == 1)                    // Dia del Trabajo
            || (m == 8 && n == 15)                   // Asuncion (Munich y municipios catolicos)
            || (m == 10 && n == 3)                   // Unidad Alemana
            || (m == 11 && n == 1)                   // Todos los Santos
            || (m == 12 && (n == 25 || n == 26));    // Navidad
    }

    /** Domingo de Pascua (algoritmo anonimo gregoriano). */
    static LocalDate easter(int y) {
        int a = y % 19, b = y / 100, c = y % 100, d = b / 4, e = b % 4;
        int f = (b + 8) / 25, g = (b - f + 1) / 3;
        int h = (19 * a + b - d - g + 15) % 30;
        int i = c / 4, k = c % 4;
        int l = (32 + 2 * e + 2 * i - h - k) % 7;
        int m = (a + 11 * h + 22 * l) / 451;
        int month = (h + l - 7 * m + 114) / 31;
        int day = (h + l - 7 * m + 114) % 31 + 1;
        return LocalDate.of(y, month, day);
    }
}
