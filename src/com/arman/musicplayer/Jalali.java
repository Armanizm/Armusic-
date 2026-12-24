package com.arman.musicplayer;

/** v22.0: Solar Hijri (Jalali) dates for the Persian UI. English keeps the Gregorian format it had. */
final class Jalali {
    private Jalali() {}
    static final String[] MONTHS = {"فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور",
            "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند"};
    /** Calendar.DAY_OF_WEEK 1..7 (Sunday first). */
    static final String[] DAYS = {"یک‌شنبه", "دوشنبه", "سه‌شنبه", "چهارشنبه", "پنج‌شنبه", "جمعه", "شنبه"};

    /** Pure: Gregorian y/m/d (m 1..12) -> {jy, jm (1..12), jd}. Standard arithmetic conversion. */
    static int[] fromGregorian(int gy, int gm, int gd) {
        int[] gdm = {0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334};
        int gy2 = gm > 2 ? gy + 1 : gy;
        long days = 355666L + 365L * gy + (gy2 + 3) / 4 - (gy2 + 99) / 100 + (gy2 + 399) / 400 + gd + gdm[gm - 1];
        long jy = -1595 + 33 * (days / 12053);
        days %= 12053;
        jy += 4 * (days / 1461);
        days %= 1461;
        if (days > 365) { jy += (days - 1) / 365; days = (days - 1) % 365; }
        int jm, jd;
        if (days < 186) { jm = 1 + (int) (days / 31); jd = 1 + (int) (days % 31); }
        else { jm = 7 + (int) ((days - 186) / 30); jd = 1 + (int) ((days - 186) % 30); }
        return new int[]{(int) jy, jm, jd};
    }
    static int[] of(long ms) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.setTimeInMillis(ms);
        return fromGregorian(c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH) + 1, c.get(java.util.Calendar.DAY_OF_MONTH));
    }
    /** "۲۰ آذر ۱۴۰۵" */
    /** "24 آذر" (v24.3, for names like a playlist's) */
    static String dayMonth(long ms) { int[] j = of(ms); return Tr.faDigits(j[2] + " " + MONTHS[j[1] - 1]); }
    static String date(long ms) { int[] j = of(ms); return Tr.faDigits(j[2] + " " + MONTHS[j[1] - 1] + " " + j[0]); }
    /** "۲۰ آذر ۱۴۰۵، ۱۸:۴۵" */
    static String dateTime(long ms) {
        return date(ms) + "، " + Tr.faDigits(new java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(new java.util.Date(ms)));
    }
    static String weekday(long ms) {
        java.util.Calendar c = java.util.Calendar.getInstance(); c.setTimeInMillis(ms);
        return DAYS[c.get(java.util.Calendar.DAY_OF_WEEK) - 1];
    }
    /** The app's date: Jalali in Persian, "d MMM yyyy" in English. */
    static String show(long ms) {
        return Tr.on ? date(ms) : new java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.US).format(new java.util.Date(ms));
    }
}
