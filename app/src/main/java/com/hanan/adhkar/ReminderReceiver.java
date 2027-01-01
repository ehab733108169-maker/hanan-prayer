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
        int adviceId = intent.getIntExtra("advice_id", -1);
        Intent open = new Intent(context, MainActivity.class);
        if (adviceId >= 0) open.putExtra("advice_id", adviceId);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent content = PendingIntent.getActivity(context, id, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder builder = new Notification.Builder(context, "hanan_reminders")
                    .setSmallIcon(android.R.drawable.ic_lock_idle_alarm).setContentTitle(title)
                    .setContentText(message).setStyle(new Notification.BigTextStyle().bigText(message))
                    .setContentIntent(content).setAutoCancel(true);
            ((NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE)).notify(id, builder.build());
        } else {
            Notification.Builder builder = new Notification.Builder(context).setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                    .setContentTitle(title).setContentText(message).setContentIntent(content).setAutoCancel(true);
            ((NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE)).notify(id, builder.build());
        }
        android.content.SharedPreferences prefs = context.getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE);
        int vibrationLevel = prefs.getBoolean("vibration_enabled", true) ? prefs.getInt("vibration", 45) : 0;
        Vibrator vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
        if (vibrationLevel > 0 && vibrator != null && vibrator.hasVibrator()) {
            if (Build.VERSION.SDK_INT >= 26) vibrator.vibrate(VibrationEffect.createOneShot(80, Math.min(255, vibrationLevel * 2)));
            else vibrator.vibrate(80);
        }
        Intent playback = new Intent(context, ReminderPlaybackService.class);
        playback.putExtra("title", title);
        playback.putExtra("message", message);
        playback.putExtra("alarm_id", id);
        playback.putExtra("advice_id", adviceId);
        try {
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(playback);
            else context.startService(playback);
        } catch (IllegalStateException | SecurityException error) {
            android.util.Log.e("HananPrayer", "Unable to start background reminder audio service.", error);
        }
        ReminderScheduler.schedule(context);
    }
}
