package com.dedsec.applauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;

final class ButterflyWidget extends View {
    private final Drawable butterfly;
    private final long epoch = SystemClock.uptimeMillis();

    ButterflyWidget(Context context, int ink) {
        super(context);
        butterfly = context.getDrawable(R.drawable.dedsec_butterfly).mutate();
        butterfly.setTint(ink);
        setContentDescription("DedSec butterfly");
    }

    @Override protected void onDraw(Canvas canvas) {
        float time = (SystemClock.uptimeMillis() - epoch) / 1000f;
        int size = Math.round(Math.min(getHeight() * .87f, getWidth() * .65f));
        float travel = (getWidth() - size) * .28f;
        canvas.save();
        canvas.translate(getWidth() * .5f + travel * (float)Math.sin(time), getHeight() * .5f);
        canvas.scale(.95f + .05f * (float)Math.cos(time * 4), 1);
        butterfly.setBounds(-size / 2, -size / 2, size / 2, size / 2);
        butterfly.draw(canvas);
        canvas.restore();
        if (isShown() && getWindowVisibility() == VISIBLE) postInvalidateDelayed(65);
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE) invalidate();
    }
}
