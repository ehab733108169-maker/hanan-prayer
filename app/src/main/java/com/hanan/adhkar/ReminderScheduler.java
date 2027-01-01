package com.hanan.adhkar;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.Calendar;

final class ReminderScheduler {
    static void schedule(Context context) {
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarms == null) return;
        Calendar now = Calendar.getInstance();
        PrayerTimes.City city = selectedCity(context);
        for (int i : new int[]{0, 2, 3, 4, 5}) {
            final int prayer = i;
            schedulePrayer(context, city, now, 100 + i, "alarm_prayer_" + i, 0, prayer,
                    "حان وقت الصلاة", "حان الآن وقت صلاة " + PrayerTimes.NAMES[i] + " يا حنان، قومي إلى الصلاة",
                    adviceForPrayer(prayer));
            schedulePrayer(context, city, now, 200 + i, "alarm_before_" + i, -10, prayer,
                    "اقترب وقت الصلاة", beforeMessage(i), adviceForPrayer(prayer));
        }
        schedulePrayer(context, city, now, 310, "alarm_sunrise", -20, 1,
                "وقت الذكر قبل الشروق",
                "يا حنان، قبل طلوع الشمس وقت ذكر عظيم، سبحي وهللي واذكري الله حتى تطلع الشمس", 1);
        schedulePrayer(context, city, now, 311, "alarm_sunset", -10, 4,
                "قبل الغروب",
                "يا حنان، هذا وقت إجابة، ارفعي يديك وادعي، ولا تنسي الدعاء لزوجك بالرحمة والمغفرة", 5);
        scheduleDaily(context, now, 320, "alarm_morning", 6, 0, "أذكار الصباح",
                "صباحك نور يا حنان، لا تنسي أذكار الصباح", 1);
        scheduleDaily(context, now, 321, "alarm_evening", 17, 0, "أذكار المساء",
                "مساءك نور يا حنان، لا تنسي أذكار المساء", 4);
        scheduleHourly(context, now);
        schedulePrayer(context, city, now, 500, "alarm_night_before_fajr", -45, 0,
                "قبل الفجر", "يا حنان، هذا وقت الاستغفار، استغفري وادعي لنفسك ولمن تحبين", 0);
        schedulePrayer(context, city, now, 501, "alarm_night_after_fajr", 20, 0,
                "بعد الفجر", "يا حنان، لا تنامي عن ذكر الله، قولي أذكار الصباح وسبحي حتى تطلع الشمس", 0);
        schedulePrayer(context, city, now, 502, "alarm_night_dhuha", 20, 1,
                "وقت الضحى", "يا حنان، صلي ركعتي الضحى، فهي صدقة عن كل مفصل", 2);
        schedulePrayer(context, city, now, 503, "alarm_night_before_noon", -15, 2,
                "قبل الظهر", "يا حنان، جددي وضوءك واستعدي للصلاة، وادعي بما في قلبك", 2);
        schedulePrayer(context, city, now, 504, "alarm_night_after_asr", 15, 3,
                "بعد العصر", "يا حنان، هذا وقت أذكار المساء، حصني نفسك وأولادك", -1);
        schedulePrayer(context, city, now, 505, "alarm_night_before_sunset", -20, 4,
                "قبل المغرب", "يا حنان، هذا وقت إجابة، ارفعي يديك وادعي، ولا تنسي الدعاء لزوجك بالرحمة والمغفرة", 5);
        schedulePrayer(context, city, now, 506, "alarm_night_after_sunset", 15, 4,
                "بعد المغرب", "يا حنان، صلي ركعتين واقرئي ما تيسر من القرآن", -1);
        schedulePrayer(context, city, now, 507, "alarm_night_after_isha", 10, 5,
                "بعد العشاء", "يا حنان، اختمي يومك بالوتر وأذكار النوم، ونامي على طهارة", -1);
        scheduleThirdNight(context, city, now);
        scheduleFriday(context, now);
    }

    static PrayerTimes.City selectedCity(Context context) {
        android.content.SharedPreferences prefs = context.getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE);
        if (prefs.getBoolean("gps_enabled", false)) return new PrayerTimes.City(
                "موقعي", prefs.getFloat("gps_lat", 15.3694f), prefs.getFloat("gps_lon", 44.191f));
        int cityIndex = prefs.getInt("city", 0);
        cityIndex = Math.max(0, Math.min(PrayerTimes.CITIES.length - 1, cityIndex));
        return PrayerTimes.CITIES[cityIndex];
    }

    private static void schedulePrayer(Context context, PrayerTimes.City city, Calendar now, int id,
                                       String key, int offset, int prayer, String title, String message,
                                       int adviceId) {
        if (!enabled(context, key, true)) { cancel(context, id); return; }
        long next = Long.MAX_VALUE;
        int method = context.getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE).getInt("calc_method", 0);
        for (int dayOffset = 0; dayOffset < 9; dayOffset++) {
            Calendar day = (Calendar) now.clone();
            day.add(Calendar.DAY_OF_YEAR, dayOffset);
            long at = atMinute(day, PrayerTimes.calculate(city, day, method)[prayer] + offset);
            if (at > now.getTimeInMillis() && at < next) next = at;
        }
        scheduleAt(context, id, next, title, message, adviceId);
    }

    private static void scheduleDaily(Context context, Calendar now, int id, String key, int hour,
                                      int minute, String title, String message, int adviceId) {
        if (!enabled(context, key, true)) { cancel(context, id); return; }
        long next = Long.MAX_VALUE;
        for (int dayOffset = 0; dayOffset < 9; dayOffset++) {
            Calendar day = (Calendar) now.clone();
            day.add(Calendar.DAY_OF_YEAR, dayOffset);
            day.set(Calendar.HOUR_OF_DAY, hour);
            day.set(Calendar.MINUTE, minute);
            day.set(Calendar.SECOND, 0);
            day.set(Calendar.MILLISECOND, 0);
            if (day.getTimeInMillis() > now.getTimeInMillis()) { next = day.getTimeInMillis(); break; }
        }
        scheduleAt(context, id, next, title, message, adviceId);
    }

    private static void scheduleHourly(Context context, Calendar now) {
        int id = 400;
        if (!enabled(context, "alarm_hourly", true)) { cancel(context, id); return; }
        Calendar next = (Calendar) now.clone();
        next.add(Calendar.HOUR_OF_DAY, 1);
        next.set(Calendar.MINUTE, 0);
        next.set(Calendar.SECOND, 0);
        next.set(Calendar.MILLISECOND, 0);
        String[] messages = {"سبحان الله وبحمده يا حنان", "لا إله إلا الله، جددي إيمانك يا حنان",
                "استغفري الله يا حنان، فالاستغفار راحة للقلب", "صلي على النبي يا حنان، اللهم صل وسلم على محمد"};
        String message = messages[next.get(Calendar.HOUR_OF_DAY) % messages.length];
        scheduleAt(context, id, next.getTimeInMillis(), "تذكير الذكر", message, 10);
    }

    private static void scheduleThirdNight(Context context, PrayerTimes.City city, Calendar now) {
        int id = 508;
        if (!enabled(context, "alarm_night_third", true)) { cancel(context, id); return; }
        long next = Long.MAX_VALUE;
        int method = context.getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE).getInt("calc_method", 0);
        for (int d = 0; d < 9; d++) {
            Calendar evening = (Calendar) now.clone();
            evening.add(Calendar.DAY_OF_YEAR, d);
            int[] today = PrayerTimes.calculate(city, evening, method);
            Calendar tomorrow = (Calendar) evening.clone();
            tomorrow.add(Calendar.DAY_OF_YEAR, 1);
            int fajr = PrayerTimes.calculate(city, tomorrow, method)[0];
            long maghribAt = atMinute(evening, today[4]);
            long fajrAt = atMinute(tomorrow, fajr);
            long at = fajrAt - (fajrAt - maghribAt) / 3;
            if (at > now.getTimeInMillis() && at < next) next = at;
        }
        scheduleAt(context, id, next, "الثلث الأخير من الليل",
                "يا حنان، ربك ينادي: هل من داعٍ فأستجيب له، قومي وادعي", 8);
    }

    private static void scheduleFriday(Context context, Calendar now) {
        int id = 550;
        if (!enabled(context, "alarm_friday", true)) { cancel(context, id); return; }
        Calendar friday = (Calendar) now.clone();
        int days = (Calendar.FRIDAY - friday.get(Calendar.DAY_OF_WEEK) + 7) % 7;
        friday.add(Calendar.DAY_OF_YEAR, days);
        friday.set(Calendar.HOUR_OF_DAY, 9);
        friday.set(Calendar.MINUTE, 0);
        friday.set(Calendar.SECOND, 0);
        friday.set(Calendar.MILLISECOND, 0);
        if (friday.getTimeInMillis() <= now.getTimeInMillis()) friday.add(Calendar.DAY_OF_YEAR, 7);
        scheduleAt(context, id, friday.getTimeInMillis(), "يوم الجمعة",
                "يا حنان، أكثري من الصلاة على النبي، واقرئي سورة الكهف، وتصدقي ولو بالقليل", 9);
    }

    private static void scheduleAt(Context context, int id, long at, String title, String message, int adviceId) {
        if (at == Long.MAX_VALUE) { cancel(context, id); return; }
        Intent intent = new Intent(context, ReminderReceiver.class);
        intent.putExtra("title", title);
        intent.putExtra("message", message);
        intent.putExtra("alarm_id", id);
        intent.putExtra("advice_id", adviceId);
        PendingIntent pending = PendingIntent.getBroadcast(context, id, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        try {
            if (Build.VERSION.SDK_INT >= 23) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending);
            else alarms.setExact(AlarmManager.RTC_WAKEUP, at, pending);
        } catch (SecurityException denied) {
            if (Build.VERSION.SDK_INT >= 23) alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending);
            else alarms.set(AlarmManager.RTC_WAKEUP, at, pending);
        }
    }

    private static void cancel(Context context, int id) {
        Intent intent = new Intent(context, ReminderReceiver.class);
        PendingIntent pending = PendingIntent.getBroadcast(context, id, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        ((AlarmManager) context.getSystemService(Context.ALARM_SERVICE)).cancel(pending);
    }

    static boolean enabled(Context context, String key, boolean fallback) {
        return context.getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE).getBoolean(key, fallback);
    }

    private static long atMinute(Calendar day, int minute) {
        Calendar at = (Calendar) day.clone();
        at.set(Calendar.HOUR_OF_DAY, Math.floorMod(minute, 1440) / 60);
        at.set(Calendar.MINUTE, Math.floorMod(minute, 1440) % 60);
        at.set(Calendar.SECOND, 0);
        at.set(Calendar.MILLISECOND, 0);
        if (minute < 0) at.add(Calendar.DAY_OF_YEAR, -1);
        else if (minute >= 1440) at.add(Calendar.DAY_OF_YEAR, minute / 1440);
        return at.getTimeInMillis();
    }

    private static String beforeMessage(int prayer) {
        switch (prayer) {
            case 0: return "يا حنان، اقترب وقت الفجر، استعدي للصلاة، الصلاة خير من النوم";
            case 2: return "يا حنان، اقترب وقت الظهر، اتركي ما بيدك واستعدي للصلاة";
            case 3: return "يا حنان، اقترب وقت العصر، حافظي على صلاتك بارك الله فيك";
            case 4: return "يا حنان، اقترب وقت المغرب، استعدي لصلاة المغرب";
            default: return "يا حنان، اقترب وقت العشاء، لا تنامي قبل أن تصلي العشاء";
        }
    }

    private static int adviceForPrayer(int prayer) {
        switch (prayer) {
            case 0: return 0;
            case 2: return 3;
            case 3: return 4;
            case 4: return 5;
            default: return 7;
        }
    }

    private ReminderScheduler() {}
}
