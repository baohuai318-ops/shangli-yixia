package org.unione.app;

/** Coordinates are in the source window, clipped to the portion visible at the tap. */
final class CardMotion {
    private final int width, height;
    private final float dx, dy, insetX, insetY, startScale;
    float open, scale, tx, ty, alpha;
    int clipX, clipY;

    static CardMotion from(int[] bounds, int width, int height) {
        if (bounds == null || bounds.length != 6 || width <= 0 || height <= 0
                || bounds[4] != width || bounds[5] != height
                || bounds[0] < 0 || bounds[1] < 0 || bounds[2] > width || bounds[3] > height
                || bounds[0] >= bounds[2] || bounds[1] >= bounds[3]) return null;
        return new CardMotion(bounds, width, height);
    }

    private CardMotion(int[] b, int width, int height) {
        this.width = width;
        this.height = height;
        dx = (b[0] + b[2] - width) * .5f;
        dy = (b[1] + b[3] - height) * .5f;
        insetX = (width - (b[2] - b[0])) * .5f;
        insetY = (height - (b[3] - b[1])) * .5f;
        // Never stretch text to the aspect ratio of a narrow timetable cell.
        startScale = Math.max(.9f, Math.max((b[2]-b[0])/(float)width, (b[3]-b[1])/(float)height));
    }

    void seek(float fraction) {
        open = Math.max(0f, Math.min(1f, fraction));
        float remaining = 1f - open;
        scale = 1f - (1f - startScale) * remaining;
        tx = dx * remaining;
        ty = dy * remaining;
        clipX = Math.round((insetX * remaining - width * .5f * (1f - scale)) / scale);
        clipY = Math.round((insetY * remaining - height * .5f * (1f - scale)) / scale);
        alpha = Math.min(1f, open * 4f);
    }
}
