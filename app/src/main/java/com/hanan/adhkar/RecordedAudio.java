package com.hanan.adhkar;

import android.content.Context;
import android.media.MediaPlayer;

final class RecordedAudio {
    static void play(Context context, int resourceId, int volumePercent, int speedPercent, Runnable onFinished) {
        MediaPlayer player = MediaPlayer.create(context.getApplicationContext(), resourceId);
        if (player == null) {
            if (onFinished != null) onFinished.run();
            return;
        }
        float volume = Math.max(0, Math.min(100, volumePercent)) / 100f;
        player.setVolume(volume, volume);
        float speed = Math.max(50, Math.min(150, speedPercent)) / 100f;
        player.setPlaybackParams(player.getPlaybackParams().setSpeed(speed));
        player.setOnCompletionListener(completed -> {
            completed.release();
            if (onFinished != null) onFinished.run();
        });
        player.setOnErrorListener((failed, what, extra) -> {
            failed.release();
            if (onFinished != null) onFinished.run();
            return true;
        });
        player.start();
    }

    private RecordedAudio() {}
}
