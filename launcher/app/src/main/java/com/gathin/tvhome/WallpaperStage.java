package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Bitmap;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

/** A full-screen wallpaper with a second picture above it, so a change can fade in (wallpaper_crossfade_ms). */
final class WallpaperStage extends FrameLayout {
    private final ImageView back;
    private final ImageView front;
    /** The picture fading in on the front, until it moves to the back. */
    private Bitmap fading;

    WallpaperStage(Context context) {
        super(context);
        back = picture(context);
        front = picture(context);
        front.setAlpha(0f);
        setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        setFocusable(false);
    }

    private ImageView picture(Context context) {
        ImageView view = new ImageView(context);
        view.setScaleType(ImageView.ScaleType.CENTER_CROP);
        addView(view);
        return view;
    }

    /** Fading this view (the idle cover) fades each picture on its own, without a full-screen offscreen layer. */
    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }

    /** Shows a picture, faded in over the current one for fadeMs; at once when 0 or nothing is shown yet. */
    void show(Bitmap bitmap, long fadeMs) {
        settle();
        if (fadeMs <= 0 || back.getDrawable() == null) {
            back.setImageBitmap(bitmap);
            return;
        }
        fading = bitmap;
        front.setImageBitmap(bitmap);
        front.animate().alpha(1f).setDuration(fadeMs).withEndAction(this::settle).start();
    }

    /** Ends a fade at once: its picture goes to the back and the front is empty again. */
    private void settle() {
        front.animate().cancel();
        if (fading != null) back.setImageBitmap(fading);
        fading = null;
        front.setImageDrawable(null);
        front.setAlpha(0f);
    }

    void clear() {
        settle();
        back.setImageDrawable(null);
    }
}
