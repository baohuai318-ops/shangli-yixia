package org.unione.app;

import android.app.Activity;
import android.os.Bundle;
import android.os.SystemClock;
import java.lang.ref.WeakReference;

/** Receives a single pending browser response in the school process. */
public final class AttendanceCallback extends Activity {
    private static WeakReference<AttendanceActivity> owner = new WeakReference<>(null);
    private static AttendanceOAuth.Attempt pending;

    static void begin(AttendanceActivity activity, AttendanceOAuth.Attempt attempt) {
        owner = new WeakReference<>(activity);
        pending = attempt;
    }

    static void cancel(AttendanceActivity activity) {
        if (owner.get() == activity) {
            owner.clear();
            pending = null;
        }
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        AttendanceActivity activity = owner.get();
        if (activity != null && pending != null && !activity.isFinishing() && !activity.isDestroyed()) {
            AttendanceOAuth.Attempt attempt = pending;
            try {
                String form = attempt.take(getIntent().getDataString(), SystemClock.elapsedRealtime());
                cancel(activity);
                activity.exchangeAccount(attempt, form);
            } catch (Exception invalid) {
                if (!attempt.valid(SystemClock.elapsedRealtime())) {
                    cancel(activity);
                    activity.accountFailed();
                }
            }
        }
        finish();
    }
}
