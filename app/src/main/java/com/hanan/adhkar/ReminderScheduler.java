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
        long nextAt = Long.MAX_VALUE;
        String nextMessage = null;
        String nextTitle = "تذكير حنان";
        int nextId = 0;
        for (int dayOffset = 0; dayOffset <= 2; dayOffset++) {
            Calendar day = (Calendar) now.clone();
            day.add(Calendar.DAY_OF_YEAR, dayOffset);
            int[] prayerTimes = PrayerTimes.calculate(city, day);
            for (int i = 0; i < prayerTimes.length; i++) {
                if (i == 1) continue;
                if (enabled(context, "alarm_prayer_" + i, enabled(context, "alarm_prayers", true))) {
                    long at = atMinute(day, prayerTimes[i]);
                    if (at > now.getTimeInMillis() && at < nextAt) {
                        nextAt = at;
                        nextTitle = "حان وقت الصلاة";
                        nextMessage = "حان الآن وقت صلاة " + PrayerTimes.NAMES[i] + " يا حنان، قومي إلى الصلاة";
                        nextId = 100 + i;
                    }
                }
                if (enabled(context, "alarm_before_" + i, enabled(context, "alarm_before", true))) {
                    long at = atMinute(day, prayerTimes[i] - 10);
                    if (at > now.getTimeInMillis() && at < nextAt) {
                        nextAt = at;
                        nextTitle = "اقترب وقت الصلاة";
                        nextMessage = beforeMessage(i);
                        nextId = 200 + i;
                    }
                }
            }
            if (enabled(context, "alarm_sunrise", true)) {
                long at = atMinute(day, prayerTimes[1] - 20);
                if (at > now.getTimeInMillis() && at < nextAt) {
                    nextAt = at;
                    nextTitle = "وقت الذكر قبل الشروق";
                    nextMessage = "يا حنان، قبل طلوع الشمس وقت ذكر عظيم، سبحي وهللي واذكري الله حتى تطلع الشمس";
                    nextId = 310;
                }
            }
            Calendar morning = (Calendar) day.clone();
            morning.set(Calendar.HOUR_OF_DAY, 6); morning.set(Calendar.MINUTE, 0);
            Calendar evening = (Calendar) day.clone();
            evening.set(Calendar.HOUR_OF_DAY, 17); evening.set(Calendar.MINUTE, 0);
            if (enabled(context, "alarm_morning", enabled(context, "alarm_morning_evening", true))
                    && morning.getTimeInMillis() > now.getTimeInMillis() && morning.getTimeInMillis() < nextAt) {
                nextAt = morning.getTimeInMillis(); nextTitle = "أذكار الصباح";
                nextMessage = "صباحك نور يا حنان، لا تنسي أذكار الصباح"; nextId = 320;
            }
            if (enabled(context, "alarm_evening", enabled(context, "alarm_morning_evening", true))
                    && evening.getTimeInMillis() > now.getTimeInMillis() && evening.getTimeInMillis() < nextAt) {
                nextAt = evening.getTimeInMillis(); nextTitle = "أذكار المساء";
                nextMessage = "مساءك نور يا حنان، لا تنسي أذكار المساء"; nextId = 321;
            }
        }
        if (enabled(context, "alarm_hourly", true)) {
            Calendar hour = (Calendar) now.clone();
            hour.add(Calendar.HOUR_OF_DAY, 1);
            hour.set(Calendar.MINUTE, 0); hour.set(Calendar.SECOND, 0); hour.set(Calendar.MILLISECOND, 0);
            if (hour.getTimeInMillis() < nextAt) {
                int index = hour.get(Calendar.HOUR_OF_DAY) % 4;
                String[] messages = {"سبحان الله وبحمده يا حنان", "لا إله إلا الله، جددي إيمانك يا حنان",
                        "استغفري الله يا حنان، فالاستغفار راحة للقلب", "صلي على النبي يا حنان، اللهم صل وسلم على محمد"};
                nextAt = hour.getTimeInMillis();
                nextTitle = "تذكير الذكر";
                nextMessage = messages[index];
                nextId = 400 + index;
            }
        }
        Intent intent = new Intent(context, ReminderReceiver.class);
        intent.putExtra("title", nextTitle);
        intent.putExtra("message", nextMessage);
        intent.putExtra("alarm_id", nextId);
        PendingIntent pending = PendingIntent.getBroadcast(context, 52, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0));
        alarms.cancel(pending);
        if (nextMessage == null || nextAt == Long.MAX_VALUE) return;
        try {
            if (Build.VERSION.SDK_INT >= 23) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextAt, pending);
            else alarms.setExact(AlarmManager.RTC_WAKEUP, nextAt, pending);
        } catch (SecurityException deniedExactAlarm) {
            if (Build.VERSION.SDK_INT >= 23) alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextAt, pending);
            else alarms.set(AlarmManager.RTC_WAKEUP, nextAt, pending);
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
            case 0: return "يا حنان، اقترب وقت الفجر، استعدي للصلاة، الصلاة خير من النوم";
            case 2: return "يا حنان، اقترب وقت الظهر، اتركي ما بيدك واستعدي للصلاة";
            case 3: return "يا حنان، اقترب وقت العصر، حافظي على صلاتك بارك الله فيك";
            case 4: return "يا حنان، اقترب وقت المغرب، استعدي لصلاة المغرب";
            default: return "يا حنان، اقترب وقت العشاء، لا تنامي قبل أن تصلي العشاء";
        }
    }

    private ReminderScheduler() {}
}
