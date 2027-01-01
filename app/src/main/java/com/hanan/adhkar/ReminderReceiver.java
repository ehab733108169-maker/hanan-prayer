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
        if (Build.VERSION.SDK_INT >= 26) {
            Intent open = new Intent(context, MainActivity.class);
            PendingIntent content = PendingIntent.getActivity(context, id, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder builder = new Notification.Builder(context, "hanan_reminders")
                    .setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setContentTitle(title)
                    .setContentText(message).setStyle(new Notification.BigTextStyle().bigText(message))
                    .setContentIntent(content).setAutoCancel(true);
            ((NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE)).notify(id, builder.build());
        } else {
            Notification.Builder builder = new Notification.Builder(context).setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                    .setContentTitle(title).setContentText(message).setAutoCancel(true);
            ((NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE)).notify(id, builder.build());
        }
        int vibrationLevel = context.getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE).getInt("vibration", 45);
        Vibrator vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
        if (vibrationLevel > 0 && vibrator != null && vibrator.hasVibrator()) {
            if (Build.VERSION.SDK_INT >= 26) vibrator.vibrate(VibrationEffect.createOneShot(80, Math.min(255, vibrationLevel * 2)));
            else vibrator.vibrate(80);
        }
        int audioResource = prayerAudio(id);
        if (audioResource == 0) {
            ReminderScheduler.schedule(context);
            return;
        }
        PendingResult result = goAsync();
        int volume = context.getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE)
                .getInt("voice_volume", 100);
        RecordedAudio.play(context, audioResource, volume, () -> {
            ReminderScheduler.schedule(context);
            result.finish();
        });
    }

    private static int prayerAudio(int alarmId) {
        switch (alarmId) {
            case 100: return R.raw.voice_fajr;
            case 102: return R.raw.voice_dhuhr;
            case 103: return R.raw.voice_asr;
            case 104: return R.raw.voice_maghrib;
            case 105: return R.raw.voice_isha;
            default: return 0;
        }
    }
}
