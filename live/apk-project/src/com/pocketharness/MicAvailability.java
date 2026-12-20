package com.pocketharness.live;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioRecordingConfiguration;
import android.os.Build;
import android.os.PowerManager;

/** Checks the current capture only. No other app's recordings are inspected. */
final class MicAvailability {
    private MicAvailability(){}
    static boolean busy(Context context,AudioRecord capture){
        try {
            if(context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)
                return true;
            PowerManager power=context.getSystemService(PowerManager.class);
            KeyguardManager lock=context.getSystemService(KeyguardManager.class);
            AudioManager audio=context.getSystemService(AudioManager.class);
            if(power==null || !power.isInteractive() || lock==null || lock.isKeyguardLocked()
                    || audio==null || audio.getMode()!=AudioManager.MODE_NORMAL || audio.isMicrophoneMute())
                return true;
            if(capture!=null && Build.VERSION.SDK_INT>=29){
                AudioRecordingConfiguration config=capture.getActiveRecordingConfiguration();
                return config!=null && config.isClientSilenced();
            }
            return false;
        } catch(RuntimeException unavailable) {
            return true;
        }
    }
}
