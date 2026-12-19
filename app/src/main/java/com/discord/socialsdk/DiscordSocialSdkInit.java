package com.discord.socialsdk;

import android.app.Activity;
import android.content.Context;
import com.discord.org.webrtc.ContextUtils;

/**
 * SDK initializer that leaves native loading to Nullstrap's verified downloader.
 * The method signatures are used by the Discord SDK's Java and native code.
 */
public final class DiscordSocialSdkInit {
    private static Activity engineActivity;

    public static Context getApplicationContext() {
        return engineActivity.getApplicationContext();
    }

    public static void setEngineActivity(Activity activity) {
        engineActivity = activity;
        Context context = activity.getApplicationContext();
        ContextUtils.initialize(context);
        nativeSetContext(context);
    }

    public static Activity getEngineActivity() {
        return engineActivity;
    }

    private static native void nativeSetContext(Context context);
}
