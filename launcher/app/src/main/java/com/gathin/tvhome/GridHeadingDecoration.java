package com.gathin.tvhome;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

/**
 * grid_layout "# Title": room above the row the title starts, and the title drawn there. Only the room changes, so
 * the tiles keep their cells and Up/Down still move one row.
 */
final class GridHeadingDecoration extends RecyclerView.ItemDecoration {

    private final AppAdapter adapter;
    private final int columns;
    private final int room;
    /** rtl_app_grid: a row starts on the right, so its title is drawn from the right edge of that cell. */
    private final boolean rtl;
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);

    GridHeadingDecoration(Context ctx, AppAdapter adapter, int columns, float density, boolean rtl) {
        this.adapter = adapter;
        this.rtl = rtl;
        this.columns = columns;
        this.room = Math.round(52 * density);
        text.setColor(0xCCFFFFFF);
        text.setTextSize(24 * density);
        text.setLetterSpacing(0.04f);
        text.setTextAlign(rtl ? Paint.Align.RIGHT : Paint.Align.LEFT);
        try {
            text.setTypeface(ctx.getResources().getFont(R.font.outfit_medium));
        } catch (Resources.NotFoundException e) {
            // The system font stands in when the bundled one cannot be read.
            text.setTypeface(null);
        }
    }

    private String headingAt(int position) {
        if (position == RecyclerView.NO_POSITION || position >= adapter.appCount()) return null;
        return adapter.headingForRow(position / columns);
    }

    @Override
    public void getItemOffsets(@NonNull Rect out, @NonNull View view, @NonNull RecyclerView parent,
                               @NonNull RecyclerView.State state) {
        // Every cell of the row gets the room, so the row stays level.
        if (headingAt(parent.getChildAdapterPosition(view)) != null) out.top = room;
    }

    @Override
    public void onDraw(@NonNull Canvas c, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            int position = parent.getChildAdapterPosition(child);
            if (position == RecyclerView.NO_POSITION || position % columns != 0) continue;
            String title = headingAt(position);
            if (title == null) continue;
            View card = child.findViewById(R.id.card);
            float edge = card == null ? (rtl ? child.getWidth() : 0) : rtl ? card.getRight() : card.getLeft();
            float x = child.getLeft() + child.getTranslationX() + edge;
            float y = child.getTop() + child.getTranslationY() - room * 0.32f;
            text.setAlpha(Math.round(0xCC * child.getAlpha()));
            c.drawText(title, x, y, text);
        }
    }
}
