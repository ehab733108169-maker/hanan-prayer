package com.hanan.adhkar;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.audiofx.PresetReverb;
import android.os.Build;
import android.os.IBinder;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.util.Log;

import java.io.File;
import java.io.IOException;
import java.util.Locale;
import java.util.Set;

public class ReminderPlaybackService extends Service {
    private static final String CHANNEL = "hanan_playback";
    private TextToSpeech tts;
    private MediaPlayer player;
    private PresetReverb reverb;
    private boolean stopped;
    private int alarmId;

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) { stopSelf(startId); return START_NOT_STICKY; }
        alarmId = intent.getIntExtra("alarm_id", 1);
        String message = intent.getStringExtra("message");
        int adviceId = intent.getIntExtra("advice_id", -1);
        if (message == null || message.isEmpty()) { stopSelf(startId); return START_NOT_STICKY; }
        createChannel();
        Intent open = new Intent(this, MainActivity.class);
        if (adviceId >= 0) open.putExtra("advice_id", adviceId);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent content = PendingIntent.getActivity(this, alarmId, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("منبه حنان")
                .setContentText(message)
                .setContentIntent(content)
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(9000, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } else {
            startForeground(9000, notification);
        }
        play(message, startId);
        return START_NOT_STICKY;
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationChannel channel = new NotificationChannel(CHANNEL, "صوت تنبيه حنان",
                NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("تشغيل صوت التنبيهات أثناء عمل التطبيق في الخلفية");
        channel.enableVibration(false);
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(channel);
    }

    private void play(String message, int startId) {
        int recording = recordingIndex(alarmId);
        String path = recording < 0 ? null : getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE)
                .getString("audio_path_" + recording, null);
        if (path != null && new File(path).isFile()) {
            playFile(path, startId);
            return;
        }
        tts = new TextToSpeech(getApplicationContext(), status -> {
            if (status != TextToSpeech.SUCCESS) { stopPlayback(startId); return; }
            int language = tts.setLanguage(new Locale("ar"));
            boolean arabicAvailable = language != TextToSpeech.LANG_MISSING_DATA
                    && language != TextToSpeech.LANG_NOT_SUPPORTED;
            if (!arabicAvailable) tts.setLanguage(Locale.getDefault());
            setOfflineVoice();
            android.content.SharedPreferences prefs = getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE);
            tts.setSpeechRate(Math.max(0.5f, prefs.getInt("speech_speed", 78) / 100f));
            tts.setPitch(Math.max(0.5f, prefs.getInt("speech_pitch", 98) / 100f));
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String utteranceId) {}
                @Override public void onDone(String utteranceId) {
                    new android.os.Handler(getMainLooper()).post(() -> playFile(
                            new File(getCacheDir(), "hanan-reminder-" + alarmId + ".wav").getAbsolutePath(), startId));
                }
                @Override public void onError(String utteranceId) {
                    Log.w("HananPrayer", "Offline Arabic speech synthesis failed.");
                    stopPlayback(startId);
                }
            });
            File output = new File(getCacheDir(), "hanan-reminder-" + alarmId + ".wav");
            if (tts.synthesizeToFile(message, null, output, "hanan-render") != TextToSpeech.SUCCESS) {
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String utteranceId) {}
                    @Override public void onDone(String utteranceId) { stopPlayback(startId); }
                    @Override public void onError(String utteranceId) { stopPlayback(startId); }
                });
                tts.speak(message, TextToSpeech.QUEUE_FLUSH, null, "hanan-fallback");
            }
        });
        new android.os.Handler(getMainLooper()).postDelayed(() -> stopPlayback(startId), 90000);
    }

    private boolean setOfflineVoice() {
        if (Build.VERSION.SDK_INT < 21) return true;
        Set<Voice> voices = tts.getVoices();
        if (voices == null) return true;
        int preference = getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE).getInt("voice", 0);
        boolean female = preference == 1;
        Voice arabicFallback = null;
        Voice defaultFallback = null;
        for (Voice voice : voices) {
            if (voice.isNetworkConnectionRequired()) continue;
            if (defaultFallback == null) defaultFallback = voice;
            if (voice.getLocale().getLanguage().equals("ar")) {
                if (arabicFallback == null) arabicFallback = voice;
                String name = voice.getName().toLowerCase(Locale.ROOT);
                if (preference == 0 || name.contains(female ? "female" : "male")) {
                    tts.setVoice(voice);
                    return true;
                }
            }
        }
        if (arabicFallback != null) tts.setVoice(arabicFallback);
        else if (defaultFallback != null) tts.setVoice(defaultFallback);
        return true;
    }

    private void playFile(String path, int startId) {
        if (stopped) return;
        try {
            player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            player.setDataSource(path);
            player.setOnCompletionListener(mp -> stopPlayback(startId));
            player.setOnErrorListener((mp, what, extra) -> { stopPlayback(startId); return true; });
            player.setOnPreparedListener(mp -> {
                attachReverb(mp);
                mp.start();
            });
            player.prepareAsync();
        } catch (IOException | IllegalStateException error) {
            Log.e("HananPrayer", "Unable to play the reminder audio.", error);
            stopPlayback(startId);
        }
    }

    private void attachReverb(MediaPlayer mediaPlayer) {
        int level = getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE).getInt("echo", 70);
        if (level <= 0) return;
        try {
            reverb = new PresetReverb(0, mediaPlayer.getAudioSessionId());
            reverb.setPreset(PresetReverb.PRESET_LARGEHALL);
            reverb.setEnabled(true);
            mediaPlayer.attachAuxEffect(reverb.getId());
            mediaPlayer.setAuxEffectSendLevel(Math.max(0, Math.min(1, level / 100f)));
        } catch (RuntimeException error) {
            Log.w("HananPrayer", "The device does not support the selected reverb effect.", error);
            if (reverb != null) reverb.release();
            reverb = null;
        }
    }

    private int recordingIndex(int id) {
        int prayer = id >= 100 && id <= 105 ? id - 100 : id >= 200 && id <= 205 ? id - 200 : -1;
        if (prayer == 0) return 0;
        if (prayer == 2) return 1;
        if (prayer == 3) return 2;
        if (prayer == 4) return 3;
        if (prayer == 5) return 4;
        if (id == 310) return 10;
        if (id == 311) return 11;
        if (id == 400) return 12;
        return -1;
    }

    private void stopPlayback(int startId) {
        if (stopped) return;
        stopped = true;
        if (player != null) {
            player.setOnCompletionListener(null);
            player.release();
            player = null;
        }
        if (reverb != null) { reverb.release(); reverb = null; }
        if (tts != null) { tts.stop(); tts.shutdown(); tts = null; }
        stopForeground(true);
        stopSelf(startId);
    }

    @Override public void onDestroy() {
        if (!stopped) stopPlayback(0);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
