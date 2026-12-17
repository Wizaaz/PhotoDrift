package com.wizaaa.photodrift;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.animation.LinearInterpolator;
import android.widget.TextView;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Preserve the real label for accessibility and layout. Only moving numbers are redrawn. */
final class RollingDate extends TextView {
    private static final Pattern DATE = Pattern.compile("([0-9]+)年([0-9]+)月([0-9]+)日");
    private static final String[] UNIT = {"年", "月", "日"};
    private final String[] before = new String[3], after = new String[3];
    private final float[] oldWidth = new float[3], newWidth = new float[3], unitWidth = new float[3];
    private final float[][] digits = {new float[5], new float[3], new float[3]};
    private ValueAnimator roll;
    private long timestamp;
    private float phase = 1;
    private int direction;

    RollingDate(Context context) { super(context); }

    void showDate(String text, long time, boolean animate) {
        String previous = getText().toString();
        if (previous.equals(text) && time == timestamp) return;
        stop();
        direction = time > timestamp ? -1 : 1;
        timestamp = time;
        setText(text);
        if (!animate || previous.equals(text) || !isLaidOut() || !ValueAnimator.areAnimatorsEnabled()) return;
        Matcher from = DATE.matcher(previous), to = DATE.matcher(text);
        if (!from.matches() || !to.matches()) return;
        Paint paint = getPaint();
        for (int i = 0; i < UNIT.length; i++) {
            before[i] = from.group(i + 1);
            after[i] = to.group(i + 1);
            oldWidth[i] = paint.measureText(before[i]);
            newWidth[i] = paint.measureText(after[i]);
            unitWidth[i] = paint.measureText(UNIT[i]);
            if (before[i].length() == after[i].length() && after[i].length() < digits[i].length) {
                for (int j = 1; j <= after[i].length(); j++)
                    digits[i][j] = paint.measureText(after[i], 0, j);
            }
        }
        phase = 0;
        roll = ValueAnimator.ofFloat(0, 1);
        roll.setDuration(360);
        roll.setInterpolator(new LinearInterpolator());
        roll.addUpdateListener(a -> {
            phase = (float) a.getAnimatedValue();
            invalidate();
        });
        roll.start();
    }

    @Override protected void onDraw(Canvas canvas) {
        if (phase >= 1 || getLayout() == null || getLineCount() != 1 || getLayout().getEllipsisCount(0) > 0
                || getLayoutDirection() == LAYOUT_DIRECTION_RTL) {
            super.onDraw(canvas);
            return;
        }
        Paint paint = getPaint();
        int original = paint.getColor();
        paint.setColor(getCurrentTextColor());
        int alpha = paint.getAlpha();
        float x = getCompoundPaddingLeft();
        float baseline = getBaseline();
        float travel = (paint.descent() - paint.ascent()) * .68f;
        int save = canvas.save();
        canvas.clipRect(0, baseline + paint.ascent(), getWidth(), baseline + paint.descent());
        for (int i = 0; i < UNIT.length; i++) {
            float t = PlatterMotion.ease((phase - i * .115f) / .77f);
            float width = PlatterMotion.mix(oldWidth[i], newWidth[i], t);
            if (before[i].equals(after[i])) {
                canvas.drawText(after[i], x, baseline, paint);
            } else if (before[i].length() == after[i].length() && after[i].length() < digits[i].length) {
                // Keep matching digits still, especially the leading digits of a year.
                for (int j = 0; j < after[i].length(); j++) {
                    float left = x + digits[i][j];
                    if (before[i].charAt(j) == after[i].charAt(j)) {
                        canvas.drawText(after[i], j, j + 1, left, baseline, paint);
                    } else {
                        paint.setAlpha(Math.round(alpha * (1 - t)));
                        canvas.drawText(before[i], j, j + 1, left, baseline + direction * t * travel, paint);
                        paint.setAlpha(Math.round(alpha * t));
                        canvas.drawText(after[i], j, j + 1, left, baseline - direction * (1 - t) * travel, paint);
                        paint.setAlpha(alpha);
                    }
                }
            } else {
                paint.setAlpha(Math.round(alpha * (1 - t)));
                canvas.drawText(before[i], x + (width - oldWidth[i]) / 2,
                        baseline + direction * t * travel, paint);
                paint.setAlpha(Math.round(alpha * t));
                canvas.drawText(after[i], x + (width - newWidth[i]) / 2,
                        baseline - direction * (1 - t) * travel, paint);
                paint.setAlpha(alpha);
            }
            x += width;
            canvas.drawText(UNIT[i], x, baseline, paint);
            x += unitWidth[i];
        }
        paint.setColor(original);
        canvas.restoreToCount(save);
    }

    private void stop() {
        if (roll != null) roll.cancel();
        roll = null;
        phase = 1;
    }

    @Override protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }
}
