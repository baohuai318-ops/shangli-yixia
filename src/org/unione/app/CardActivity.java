package org.unione.app;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.ActivityOptions;
import android.content.Intent;
import android.graphics.Outline;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.animation.PathInterpolator;
import android.window.BackEvent;
import android.window.OnBackAnimationCallback;
import android.window.OnBackInvokedDispatcher;

/** Only card routes opt into a translucent window. The actual caller is visible behind it. */
abstract class CardActivity extends Activity {
    private static final String ORIGIN = "org.unione.app.CARD_ORIGIN";
    private View panel;
    private CardMotion motion;
    private ValueAnimator animation;
    private Runnable unregister;
    private boolean closing;

    static void launch(Activity owner, View card, Intent intent, int request) {
        View decor = owner.getWindow().getDecorView();
        Rect rect = new Rect();
        if (ValueAnimator.areAnimatorsEnabled() && card.isAttachedToWindow() && card.getGlobalVisibleRect(rect)) {
            intent.putExtra(ORIGIN, new int[]{rect.left, rect.top, rect.right, rect.bottom,
                    decor.getWidth(), decor.getHeight()});
        }
        Bundle options = ActivityOptions.makeCustomAnimation(owner, 0, 0).toBundle();
        if (request < 0) owner.startActivity(intent, options);
        else owner.startActivityForResult(intent, request, options);
    }

    @Override protected void onPostCreate(Bundle saved) {
        super.onPostCreate(saved);
        // Never animate from an old window after rotation or process restoration.
        if (saved != null || isFinishing() || !getIntent().hasExtra(ORIGIN)) return;
        panel = findViewById(android.R.id.content);
        panel.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v, int l, int t, int r, int b,
                                                  int oldL, int oldT, int oldR, int oldB) {
                if (motion != null) {
                    // The IME or multi-window mode may change the available area mid-motion.
                    if (r-l != oldR-oldL || b-t != oldB-oldT) {
                        panel.removeOnLayoutChangeListener(this);
                        stopAnimation();
                        draw(1f);
                        motion = null;
                        if (closing) finish();
                    }
                    return;
                }
                motion = CardMotion.from(getIntent().getIntArrayExtra(ORIGIN), r-l, b-t);
                if (motion == null || !ValueAnimator.areAnimatorsEnabled() || isFinishing()) {
                    panel.removeOnLayoutChangeListener(this);
                    motion = null;
                    return;
                }
                float radius = 16 * getResources().getDisplayMetrics().density;
                panel.setOutlineProvider(new ViewOutlineProvider() {
                    @Override public void getOutline(View view, Outline outline) {
                        if (motion == null) return;
                        int x = motion.clipX, y = motion.clipY;
                        outline.setRoundRect(x, y, view.getWidth()-x, view.getHeight()-y,
                                radius * (1f-motion.open) / motion.scale);
                    }
                });
                draw(0f);
                animateTo(1f);
            }
        });
        if (Build.VERSION.SDK_INT >= 34) unregister = Predictive.register(this);
        else if (Build.VERSION.SDK_INT >= 33) unregister = Back33.register(this);
    }

    private void draw(float fraction) {
        motion.seek(fraction);
        panel.setTranslationX(motion.tx);
        panel.setTranslationY(motion.ty);
        panel.setScaleX(motion.scale);
        panel.setScaleY(motion.scale);
        panel.setAlpha(motion.alpha);
        panel.setClipToOutline(motion.open < 1f);
        panel.invalidateOutline();
    }

    private void stopAnimation() {
        ValueAnimator previous = animation;
        animation = null;
        if (previous != null) previous.cancel();
    }

    private void animateTo(float target) {
        stopAnimation();
        float distance = Math.abs(motion.open - target);
        if (distance < .001f || !ValueAnimator.areAnimatorsEnabled()) {
            draw(target);
            if (closing) finish();
            return;
        }
        animation = ValueAnimator.ofFloat(motion.open, target);
        animation.setDuration(Math.round((closing ? 230 : 290) * Math.sqrt(distance)));
        animation.setInterpolator(new PathInterpolator(.2f, 0f, 0f, 1f));
        animation.addUpdateListener(a -> draw((float)a.getAnimatedValue()));
        animation.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator ended) {
                if (animation != ended) return; // cancel() also triggers onAnimationEnd
                animation = null;
                if (closing) finish();
            }
        });
        animation.start();
    }

    // Direct finish() calls (e.g. submission results) retain their original timing.
    protected final void returnToCard() {
        if (closing || isFinishing()) return;
        if (motion == null || !ValueAnimator.areAnimatorsEnabled()) {
            finish();
            return;
        }
        closing = true;
        animateTo(0f);
    }

    @Override public void onBackPressed() {
        if (motion != null) returnToCard();
        else super.onBackPressed();
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        return closing || super.dispatchTouchEvent(event);
    }

    @Override protected void onDestroy() {
        stopAnimation();
        if (unregister != null) unregister.run();
        super.onDestroy();
    }

    private static final class Back33 {
        static Runnable register(CardActivity page) {
            android.window.OnBackInvokedCallback callback=page::returnToCard;
            android.window.OnBackInvokedDispatcher dispatcher=page.getOnBackInvokedDispatcher();
            dispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,callback);
            return ()->dispatcher.unregisterOnBackInvokedCallback(callback);
        }
    }

    // Keep API 34 types out of classes loaded by Android 9–13.
    private static final class Predictive implements OnBackAnimationCallback {
        private final CardActivity page;
        private float start;
        private boolean tracking;

        private Predictive(CardActivity page) { this.page = page; }

        static Runnable register(CardActivity page) {
            Predictive callback = new Predictive(page);
            OnBackInvokedDispatcher dispatcher = page.getOnBackInvokedDispatcher();
            dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback);
            return () -> dispatcher.unregisterOnBackInvokedCallback(callback);
        }

        @Override public void onBackStarted(BackEvent event) {
            tracking = page.motion != null && !page.closing && ValueAnimator.areAnimatorsEnabled();
            if (!tracking) return;
            page.stopAnimation();
            start = page.motion.open;
        }

        @Override public void onBackProgressed(BackEvent event) {
            if (tracking && page.motion != null && !page.closing)
                page.draw(start * (1f - event.getProgress()));
        }

        @Override public void onBackCancelled() {
            if (tracking && page.motion != null && !page.closing) page.animateTo(1f);
            tracking = false;
        }

        @Override public void onBackInvoked() {
            tracking = false;
            page.returnToCard();
        }
    }
}
