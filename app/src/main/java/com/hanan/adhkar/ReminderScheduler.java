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
        int cityIndex = context.getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE).getInt("city", 0);
        cityIndex = Math.max(0, Math.min(PrayerTimes.CITIES.length - 1, cityIndex));
        PrayerTimes.City city = PrayerTimes.CITIES[cityIndex];
        for (int dayOffset = 0; dayOffset <= 3; dayOffset++) {
            Calendar day = (Calendar) now.clone();
            day.add(Calendar.DAY_OF_YEAR, dayOffset);
            int[] prayerTimes = PrayerTimes.calculate(city, day);
            for (int i = 0; i < prayerTimes.length; i++) {
                if (i == 1) continue;
                if (enabled(context, "alarm_prayer_" + i, enabled(context, "alarm_prayers", true))) {
                    long at = atMinute(day, prayerTimes[i]);
                    String message = "يا حنان حياتي حان الآن موعد صلاة " + PrayerTimes.NAMES[i];
                    scheduleOne(context, alarms, at, now, "حان وقت الصلاة", message, 100 + i);
                }
                if (enabled(context, "alarm_before_" + i, enabled(context, "alarm_before", true))) {
                    long at = atMinute(day, prayerTimes[i] - 10);
                    scheduleOne(context, alarms, at, now, "اقترب وقت الصلاة", beforeMessage(i), 200 + i);
                }
            }
            if (enabled(context, "alarm_sunrise", true)) {
                long at = atMinute(day, prayerTimes[1] - 20);
                scheduleOne(context, alarms, at, now, "أذكار قبل الشروق",
                        "يا حنان حياتي حان وقت أذكار قبل الشروق", 302);
            }
            if (enabled(context, "alarm_sunset", true)) {
                long at = atMinute(day, prayerTimes[4] - 20);
                scheduleOne(context, alarms, at, now, "أذكار قبل الغروب",
                        "يا حنان حياتي حان وقت أذكار قبل الغروب", 303);
            }
            Calendar morning = (Calendar) day.clone();
            morning.set(Calendar.HOUR_OF_DAY, 6); morning.set(Calendar.MINUTE, 0);
            Calendar evening = (Calendar) day.clone();
            evening.set(Calendar.HOUR_OF_DAY, 17); evening.set(Calendar.MINUTE, 0);
            Calendar night = (Calendar) day.clone();
            night.set(Calendar.HOUR_OF_DAY, 2); night.set(Calendar.MINUTE, 0);
            Calendar sleep = (Calendar) day.clone();
            sleep.set(Calendar.HOUR_OF_DAY, 22); sleep.set(Calendar.MINUTE, 30);
            if (enabled(context, "alarm_morning", enabled(context, "alarm_morning_evening", true))
                    ) {
                scheduleOne(context, alarms, morning.getTimeInMillis(), now, "أذكار الصباح",
                        "يا حنان حياتي حان وقت أذكار الصباح", 300);
            }
            if (enabled(context, "alarm_evening", enabled(context, "alarm_morning_evening", true))
                    ) {
                scheduleOne(context, alarms, evening.getTimeInMillis(), now, "أذكار المساء",
                        "يا حنان حياتي حان وقت أذكار المساء", 301);
            }
            if (enabled(context, "alarm_night", true)) {
                scheduleOne(context, alarms, night.getTimeInMillis(), now, "قيام الليل",
                        "يا حنان حياتي حان وقت قيام الليل", 304);
            }
            if (enabled(context, "alarm_sleep", true)) {
                scheduleOne(context, alarms, sleep.getTimeInMillis(), now, "أذكار النوم",
                        "يا حنان حياتي حان وقت أذكار النوم", 305);
            }
        }
        if (enabled(context, "alarm_hourly", true)) {
            Calendar hour = (Calendar) now.clone();
            hour.add(Calendar.HOUR_OF_DAY, 1);
            hour.set(Calendar.MINUTE, 0); hour.set(Calendar.SECOND, 0); hour.set(Calendar.MILLISECOND, 0);
            int index = hour.get(Calendar.HOUR_OF_DAY) % 4;
            String[] messages = {"يا حنان حياتي سبحان الله وبحمده", "يا حنان حياتي لا إله إلا الله، جددي إيمانك",
                    "يا حنان حياتي استغفري الله، فالاستغفار راحة للقلب",
                    "يا حنان حياتي صلي على النبي، اللهم صل وسلم على محمد"};
            scheduleOne(context, alarms, hour.getTimeInMillis(), now, "تذكير الذكر", messages[index], 400 + index);
        }
    }

    private static void scheduleOne(Context context, AlarmManager alarms, long at, Calendar now,
                                    String title, String message, int alarmId) {
        if (at <= now.getTimeInMillis()) return;
        Intent intent = new Intent(context, ReminderReceiver.class);
        intent.putExtra("title", title);
        intent.putExtra("message", message);
        intent.putExtra("alarm_id", alarmId);
        int requestCode = alarmId * 1000 + (int) (at / 86_400_000L);
        PendingIntent pending = PendingIntent.getBroadcast(context, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT
                        | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        try {
            if (Build.VERSION.SDK_INT >= 23) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending);
            else alarms.setExact(AlarmManager.RTC_WAKEUP, at, pending);
        } catch (SecurityException deniedExactAlarm) {
            if (Build.VERSION.SDK_INT >= 23) alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending);
            else alarms.set(AlarmManager.RTC_WAKEUP, at, pending);
        }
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
            case 0: return "يا حنان حياتي اقترب وقت الفجر، استعدي للصلاة، الصلاة خير من النوم";
            case 2: return "يا حنان حياتي اقترب وقت الظهر، اتركي ما بيدك واستعدي للصلاة";
            case 3: return "يا حنان حياتي اقترب وقت العصر، حافظي على صلاتك بارك الله فيك";
            case 4: return "يا حنان حياتي اقترب وقت المغرب، استعدي لصلاة المغرب";
            default: return "يا حنان حياتي اقترب وقت العشاء، لا تنامي قبل أن تصلي العشاء";
        }
    }

    private ReminderScheduler() {}
}
