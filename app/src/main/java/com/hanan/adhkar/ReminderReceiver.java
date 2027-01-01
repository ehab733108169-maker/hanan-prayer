package com.hanan.adhkar;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;

public class ReminderReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        String message = intent.getStringExtra("message");
        if (message == null || message.isEmpty()) return;
        String title = intent.getStringExtra("title");
        int id = intent.getIntExtra("alarm_id", 1);
        Intent service = new Intent(context, ReminderForegroundService.class);
        service.putExtra("title", title);
        service.putExtra("message", message);
        service.putExtra("alarm_id", id);
        if (Build.VERSION.SDK_INT >= 26) {
            context.startForegroundService(service);
        } else {
            context.startService(service);
        }
    }

    static int audioForAlarm(int alarmId) {
        switch (alarmId) {
            case 100: return R.raw.voice_fajr;
            case 102: return R.raw.voice_dhuhr;
            case 103: return R.raw.voice_asr;
            case 104: return R.raw.voice_maghrib;
            case 105: return R.raw.voice_isha;
            case 300: return R.raw.voice_morning;
            case 301: return R.raw.voice_evening;
            case 302: return R.raw.voice_sunrise;
            case 303: return R.raw.voice_sunset;
            case 304: return R.raw.voice_night;
            case 305: return R.raw.voice_sleep;
            case 200: return R.raw.voice_before_fajr;
            case 202: return R.raw.voice_before_dhuhr;
            case 203: return R.raw.voice_before_asr;
            case 204: return R.raw.voice_before_maghrib;
            case 205: return R.raw.voice_before_isha;
            case 310: return R.raw.voice_sunrise;
            case 320: return R.raw.voice_morning;
            case 321: return R.raw.voice_evening;
            case 400: return R.raw.voice_hourly_0;
            case 401: return R.raw.voice_hourly_1;
            case 402: return R.raw.voice_hourly_2;
            case 403: return R.raw.voice_hourly_3;
            default: return 0;
        }
    }
}
