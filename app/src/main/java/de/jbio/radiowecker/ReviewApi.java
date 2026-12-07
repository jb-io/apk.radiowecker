package de.jbio.radiowecker;

import android.content.Context;
import android.util.Log;

public class ReviewApi {

    private static final String TAG = ReviewApi.class.getSimpleName();

    public static void askForReview(Context context) {
        Log.d(TAG, "askForReview called - no-op");
        // No-op: in-app reviews require Google Play Services.
    }
}
