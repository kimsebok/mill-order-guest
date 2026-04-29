package com.example.orderguest;

import android.content.Context;
import android.media.MediaPlayer;
import android.util.SparseArray;

public class SoundManager {
    private static SoundManager instance;
    private final Context context;
    private final SparseArray<MediaPlayer> soundPool;

    // 사운드 타입 상수
    public static final int SOUND_BUTTON = 0;      // num_btn_sound.mp3
    public static final int SOUND_CONFIRM = 1;     // confirm_sound.mp3
    public static final int SOUND_CANCEL = 2;      // cancel_sound.mp3
    public static final int SOUND_ERROR = 3;       // error_sound.mp3
    public static final int SOUND_ORDER_COMPLETE = 4; // order_completed.mp3

    private SoundManager(Context context) {
        this.context = context.getApplicationContext();
        this.soundPool = new SparseArray<>();
        initializeSounds();
    }

    public static synchronized SoundManager getInstance(Context context) {
        if (instance == null) {
            instance = new SoundManager(context);
        }
        return instance;
    }

    private void initializeSounds() {
        // 각 사운드 초기화
        loadSound(SOUND_BUTTON, R.raw.num_btn_sound);
        loadSound(SOUND_CONFIRM, R.raw.cancel_sound);
        loadSound(SOUND_CANCEL, R.raw.confirm_sound);
        loadSound(SOUND_ERROR, R.raw.error_sound);
        loadSound(SOUND_ORDER_COMPLETE, R.raw.order_completed);
    }

    private void loadSound(int soundId, int resourceId) {
        MediaPlayer mediaPlayer = MediaPlayer.create(context, resourceId);
        if (mediaPlayer != null) {
            soundPool.put(soundId, mediaPlayer);
        }
    }

    public void playSound(int soundId) {
        MediaPlayer mediaPlayer = soundPool.get(soundId);
        if (mediaPlayer != null) {
            mediaPlayer.seekTo(0);
            mediaPlayer.start();
        }
    }

    public void release() {
        for (int i = 0; i < soundPool.size(); i++) {
            MediaPlayer mediaPlayer = soundPool.valueAt(i);
            if (mediaPlayer != null) {
                mediaPlayer.release();
            }
        }
        soundPool.clear();
        instance = null;
    }
}
