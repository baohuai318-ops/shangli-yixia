package org.unione.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/**
 * Decorative, resolution-independent editorial illustrations for the service cards.
 * Artwork is deliberately not interactive and never depicts a usable payment code.
 * Each composition is designed in an 80x80 coordinate space.
 */
public final class FeatureArt extends View {
    public enum Kind { CARD, PAYMENT, DORM, SPORTS, BOOKS, STUDY, EXAM }
    private static final int INK = 0xFF4C5863;
    private static final int PAPER = 0xFFFFFFFF;
    private static final int ROSE = 0xFFA8334D;
    private static final int ROSE_LIGHT = 0xFFF5DFE4;
    private static final int GREEN = 0xFF367E74;
    private static final int GREEN_LIGHT = 0xFFE0EFEB;
    private static final int BLUE = 0xFF52718F;
    private static final int BLUE_LIGHT = 0xFFE4EDF5;
    private static final int OCHRE = 0xFF9B713F;
    private static final int OCHRE_LIGHT = 0xFFF2E9DC;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF box = new RectF();
    private final Kind kind;
    private final int preferredDp;

    public FeatureArt(Context context, Kind kind) {
        this(context, kind, 76);
    }

    public FeatureArt(Context context, Kind kind, int preferredDp) {
        super(context);
        this.kind = kind == null ? Kind.BOOKS : kind;
        this.preferredDp = Math.max(56, Math.min(88, preferredDp));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setClickable(false);
        setFocusable(false);
        setWillNotDraw(false);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
    }

    private int dp(float n) {
        return Math.round(n * getResources().getDisplayMetrics().density);
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int size = dp(preferredDp);
        setMeasuredDimension(resolveSize(size + getPaddingLeft() + getPaddingRight(), widthSpec),
                resolveSize(size + getPaddingTop() + getPaddingBottom(), heightSpec));
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth() - getPaddingLeft() - getPaddingRight();
        float h = getHeight() - getPaddingTop() - getPaddingBottom();
        float size = Math.min(w, h);
        if (size <= 0) return;
        canvas.save();
        canvas.translate(getPaddingLeft() + (w - size) / 2f, getPaddingTop() + (h - size) / 2f);
        canvas.scale(size / 80f, size / 80f);
        switch (kind) {
            case CARD, PAYMENT -> card(canvas);
            case DORM -> dorm(canvas);
            case SPORTS -> sports(canvas);
            case EXAM -> exam(canvas);
            default -> books(canvas);
        }
        canvas.restore();
    }

    private void stroke(int color, float width) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(width);
        p.setColor(color);
    }

    private void fill(int color) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
    }

    private void oval(Canvas c, float l, float t, float r, float b, int color) {
        fill(color);
        c.drawOval(l, t, r, b, p);
    }

    private void rounded(Canvas c, float l, float t, float r, float b, float radius, int color, boolean outline) {
        if (outline) stroke(color, 1.65f);
        else fill(color);
        c.drawRoundRect(l, t, r, b, radius, radius, p);
    }

    private void line(Canvas c, int color, float width, float... v) {
        if (v.length < 4) return;
        stroke(color, width);
        path.reset();
        path.moveTo(v[0], v[1]);
        for (int i = 2; i < v.length; i += 2) path.lineTo(v[i], v[i + 1]);
        c.drawPath(path, p);
    }

    private void arc(Canvas c, float l, float t, float r, float b, float start, float sweep,
                     int color, float width) {
        stroke(color, width);
        box.set(l, t, r, b);
        c.drawArc(box, start, sweep, false, p);
    }

    private void dot(Canvas c, float x, float y, float radius, int color) {
        fill(color);
        c.drawCircle(x, y, radius, p);
    }

    private void card(Canvas c) {
        // Offset card stack and fine contactless detail, not a QR/payment token.
        oval(c, 8, 9, 70, 71, ROSE_LIGHT);
        c.save();
        c.rotate(-13, 41, 40);
        rounded(c, 17, 22, 65, 53, 5, PAPER, false);
        rounded(c, 17, 22, 65, 53, 5, INK, true);
        c.restore();

        c.save();
        c.rotate(10, 40, 42);
        rounded(c, 10, 26, 63, 60, 5, PAPER, false);
        rounded(c, 10, 26, 63, 60, 5, INK, true);
        rounded(c, 16, 35, 29, 46, 2.5f, ROSE_LIGHT, false);
        rounded(c, 16, 35, 29, 46, 2.5f, ROSE, true);
        line(c, ROSE, 1.1f, 22.5f, 35, 22.5f, 46);
        line(c, ROSE, 1.1f, 17, 40.5f, 29, 40.5f);
        line(c, INK, 1.5f, 17, 52, 28, 52);
        line(c, INK, 1.5f, 32, 52, 40, 52);
        line(c, ROSE, 1.5f, 46, 40, 47, 38, 46, 36);
        arc(c, 44, 32, 54, 44, -60, 120, ROSE, 1.3f);
        arc(c, 42, 29, 58, 47, -60, 120, ROSE, 1.3f);
        c.restore();
        dot(c, 69, 18, 1.5f, ROSE);
        line(c, ROSE, 1.3f, 66, 13, 66, 9);
    }

    private void dorm(Canvas c) {
        oval(c, 7, 8, 70, 71, GREEN_LIGHT);
        // Dorm building in quiet architectural line work, with a separate utility plug.
        rounded(c, 15, 22, 49, 63, 3f, PAPER, false);
        rounded(c, 15, 22, 49, 63, 3f, INK, true);
        line(c, INK, 1.6f, 12, 63, 54, 63);
        line(c, INK, 1.4f, 20, 17, 44, 17, 44, 22);
        line(c, INK, 1.4f, 20, 17, 20, 22);
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 2; col++) {
                float x = 22 + col * 13, y = 29 + row * 8;
                rounded(c, x, y, x + 7, y + 4.5f, 1.1f, row == 1 ? GREEN_LIGHT : PAPER, false);
                rounded(c, x, y, x + 7, y + 4.5f, 1.1f, row == 1 ? GREEN : INK, true);
            }
        }
        rounded(c, 29, 55, 36, 63, 1, INK, true);
        // Cable curls away from the building into a small socket.
        stroke(GREEN, 1.9f);
        path.reset();
        path.moveTo(49, 58);
        path.cubicTo(62, 62, 69, 55, 60, 48);
        path.cubicTo(55, 44, 60, 40, 64, 43);
        c.drawPath(path, p);
        c.save();
        c.rotate(-20, 63, 35);
        rounded(c, 56, 29, 70, 42, 3.4f, PAPER, false);
        rounded(c, 56, 29, 70, 42, 3.4f, GREEN, true);
        line(c, GREEN, 1.9f, 60, 29, 60, 24);
        line(c, GREEN, 1.9f, 66, 29, 66, 24);
        c.restore();
        dot(c, 54, 15, 1.4f, GREEN);
    }

    private void sports(Canvas c) {
        oval(c, 9, 8, 70, 72, ROSE_LIGHT);
        // An athletic shoe, drawn as an editorial cutaway rather than a button glyph.
        path.reset();
        path.moveTo(17, 45);
        path.cubicTo(20, 40, 25, 39, 29, 33);
        path.lineTo(37, 22);
        path.cubicTo(40, 20, 43, 22, 45, 28);
        path.cubicTo(48, 38, 55, 42, 62, 44);
        path.cubicTo(68, 46, 71, 50, 70, 55);
        path.lineTo(69, 59);
        path.cubicTo(60, 62, 47, 62, 37, 59);
        path.lineTo(18, 55);
        path.cubicTo(14, 53, 14, 48, 17, 45);
        path.close();
        fill(PAPER);
        c.drawPath(path, p);
        stroke(INK, 1.9f);
        c.drawPath(path, p);
        stroke(ROSE, 1.6f);
        path.reset();
        path.moveTo(18, 49);
        path.cubicTo(28, 52, 34, 53, 42, 55);
        path.cubicTo(52, 58, 62, 57, 70, 55);
        c.drawPath(path, p);
        line(c, INK, 1.4f, 29, 38, 42, 43);
        line(c, INK, 1.4f, 33, 33, 46, 38);
        line(c, INK, 1.4f, 36, 28, 45, 32);
        line(c, ROSE, 1.4f, 25, 43, 36, 46, 44, 48);
        line(c, ROSE, 1.5f, 11, 30, 21, 30);
        line(c, ROSE, 1.5f, 9, 36, 17, 36);
        line(c, INK, 1.15f, 23, 66, 48, 66);
        line(c, INK, 1.15f, 53, 66, 63, 66);
    }

    private void books(Canvas c) {
        oval(c, 9, 8, 71, 70, BLUE_LIGHT);
        // Book block slightly visible below an open volume.
        rounded(c, 14, 47, 67, 64, 3.5f, PAPER, false);
        rounded(c, 14, 47, 67, 64, 3.5f, INK, true);
        line(c, BLUE, 1.2f, 21, 59, 62, 59);
        path.reset();
        path.moveTo(40, 27);
        path.cubicTo(32, 21, 21, 19, 12, 22);
        path.lineTo(12, 49);
        path.cubicTo(23, 46, 32, 48, 40, 54);
        path.cubicTo(49, 48, 58, 46, 68, 49);
        path.lineTo(68, 22);
        path.cubicTo(58, 19, 48, 21, 40, 27);
        path.close();
        fill(PAPER);
        c.drawPath(path, p);
        stroke(INK, 1.8f);
        c.drawPath(path, p);
        line(c, BLUE, 1.65f, 40, 27, 40, 54);
        for (int dy = 0; dy <= 12; dy += 6) {
            line(c, BLUE, 1.15f, 19, 29 + dy, 27, 29 + dy, 33, 31 + dy);
            line(c, BLUE, 1.15f, 47, 31 + dy, 53, 29 + dy, 61, 29 + dy);
        }
        // Slim bookmark against the negative space.
        path.reset();
        path.moveTo(53, 21);
        path.lineTo(53, 34);
        path.lineTo(56, 31);
        path.lineTo(59, 34);
        path.lineTo(59, 20);
        fill(BLUE);
        c.drawPath(path, p);
        dot(c, 68, 13, 1.4f, BLUE);
    }

    private void exam(Canvas c) {
        oval(c, 9, 8, 71, 70, OCHRE_LIGHT);
        c.save();
        c.rotate(-7, 36, 41);
        rounded(c, 15, 18, 56, 65, 5f, PAPER, false);
        rounded(c, 15, 18, 56, 65, 5f, INK, true);
        rounded(c, 27, 14, 45, 22, 3f, OCHRE_LIGHT, false);
        rounded(c, 27, 14, 45, 22, 3f, OCHRE, true);
        for (int y = 31; y <= 52; y += 10) {
            if (y == 31) line(c, OCHRE, 1.6f, 23, y + 2, 26, y + 5, 31, y - 1);
            else rounded(c, 23, y, 29, y + 6, 1.3f, INK, true);
            line(c, INK, 1.4f, 35, y + 3, 48, y + 3);
        }
        c.restore();

        c.save();
        c.rotate(29, 60, 43);
        rounded(c, 56, 24, 64, 57, 1.6f, PAPER, false);
        rounded(c, 56, 24, 64, 57, 1.6f, INK, true);
        rounded(c, 56, 24, 64, 32, 1.4f, OCHRE, false);
        line(c, OCHRE, 1.4f, 60, 35, 60, 54);
        path.reset();
        path.moveTo(56, 57);
        path.lineTo(60, 65);
        path.lineTo(64, 57);
        path.close();
        fill(PAPER);
        c.drawPath(path, p);
        stroke(INK, 1.65f);
        c.drawPath(path, p);
        c.restore();
    }
}
