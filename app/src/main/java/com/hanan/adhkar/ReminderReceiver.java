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
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;

import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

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
        final String spoken = message;
        final PendingResult result = goAsync();
        final AtomicBoolean finished = new AtomicBoolean(false);
        final TextToSpeech[] engine = new TextToSpeech[1];
        Runnable finish = () -> {
            if (!finished.compareAndSet(false, true)) return;
            if (engine[0] != null) engine[0].shutdown();
            result.finish();
            ReminderScheduler.schedule(context);
        };
        engine[0] = new TextToSpeech(context.getApplicationContext(), status -> {
            if (status != TextToSpeech.SUCCESS) { finish.run(); return; }
            int language = engine[0].setLanguage(new Locale("ar"));
            if (language == TextToSpeech.LANG_MISSING_DATA || language == TextToSpeech.LANG_NOT_SUPPORTED) {
                finish.run();
                return;
            }
            if (Build.VERSION.SDK_INT >= 21) {
                Set<Voice> voices = engine[0].getVoices();
                Voice offlineArabic = null;
                int preference = context.getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE).getInt("voice", 0);
                boolean female = preference == 1;
                if (voices != null) {
                    for (Voice voice : voices) {
                        if (!voice.isNetworkConnectionRequired() && voice.getLocale().getLanguage().equals("ar")) {
                            if (offlineArabic == null) offlineArabic = voice;
                            String name = voice.getName().toLowerCase(Locale.ROOT);
                            if (preference == 0 || name.contains(female ? "female" : "male")) {
                                offlineArabic = voice;
                                break;
                            }
                        }
                    }
                }
                if (offlineArabic == null) { finish.run(); return; }
                engine[0].setVoice(offlineArabic);
            }
            float speed = Math.max(0.5f, context.getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE)
                    .getInt("speech_speed", 100) / 100f);
            engine[0].setSpeechRate(speed);
            engine[0].setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String utteranceId) {}
                @Override public void onDone(String utteranceId) { finish.run(); }
                @Override public void onError(String utteranceId) { finish.run(); }
            });
            engine[0].speak(spoken, TextToSpeech.QUEUE_FLUSH, null, "hanan-alarm");
            new android.os.Handler(context.getMainLooper()).postDelayed(finish, 20000);
        });
        ReminderScheduler.schedule(context);
    }
}
