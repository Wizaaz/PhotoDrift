package com.wizaaa.photodrift;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.FloatPropertyCompat;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

final class PhotoActionButton extends LinearLayout {
    private static final ArgbEvaluator TINT = new ArgbEvaluator();
    private static final FloatPropertyCompat<PhotoActionButton> HIGHLIGHT =
            new FloatPropertyCompat<>("highlight") {
                @Override public float getValue(PhotoActionButton button) { return button.highlight; }
                @Override public void setValue(PhotoActionButton button, float value) {
                    button.applyHighlight(value);
                }
            };

    final String direction;
    private final ImageView icon;
    private final TextView label;
    private final SpringAnimation highlightSpring, iconX, iconY;
    private final int ink, activeInk;
    private int displayedIconTint, displayedLabelTint;
    private float highlight, targetHighlight, dragProgress;

    PhotoActionButton(Context context, int drawable, String caption, String direction, boolean compact) {
        super(context);
        this.direction = direction;
        int neutral = context.getColor(R.color.ink);
        int recycle = context.getColor(R.color.recycle);
        boolean back = caption.equals("返回整理");
        boolean destructive = !compact && caption.contains("回收");
        ink = compact ? context.getColor(R.color.secondary_ink)
                : back ? neutral : destructive ? recycle : AppAppearance.onSurface(context);
        activeInk = compact ? AppAppearance.accent(context) : ink;
        displayedIconTint = displayedLabelTint = ink;
        int fill = compact || back ? Color.TRANSPARENT
                : destructive ? context.getColor(R.color.block_surface) : AppAppearance.surface(context);
        ContinuousCornerDrawable plate = new ContinuousCornerDrawable(fill, dp(100));
        RippleDrawable ripple = new RippleDrawable(ColorStateList.valueOf((ink & 0xFFFFFF) | (compact ? 0 : 0x19000000)),
                plate, new ContinuousCornerDrawable(Color.WHITE, dp(100)));
        int inset = dp(compact ? 2 : 0);
        ripple.setLayerInset(0, inset, 0, inset, 0);
        ripple.setLayerInset(1, inset, 0, inset, 0);
        setBackground(ripple);

        setOrientation(compact ? VERTICAL : HORIZONTAL);
        setGravity(Gravity.CENTER);
        setClickable(true);
        setFocusable(true);
        setPadding(dp(compact ? 4 : 10), 0, dp(compact ? 4 : 10), 0);
        setContentDescription(caption);
        setTooltipText(caption);

        icon = new ImageView(context);
        icon.setImageResource(drawable);
        icon.setImageTintList(ColorStateList.valueOf(ink));
        icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        int iconSize = dp(compact ? 28 : 20);
        addView(icon, new LayoutParams(iconSize, iconSize));

        String text = back ? "返回" : caption.equals("撤回这张") ? "撤回" : caption;
        if (caption.matches("回收\\d+张")) text = caption.substring(0, caption.length() - 1);
        float fontScale = getResources().getConfiguration().fontScale;
        if (!compact && (text.length() > 2 || fontScale > 1.3f)) icon.setVisibility(GONE);
        label = new TextView(context);
        label.setText(text);
        label.setTextColor(ink);
        label.setTextSize(compact ? 10 : 14);
        if (compact) {
            label.setIncludeFontPadding(false);
            label.setLineHeight(Math.round(label.getTextSize() * 1.45f));
        }
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        label.setMaxLines(compact ? 1 : 2);
        label.setGravity(Gravity.CENTER);
        label.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LayoutParams labelParams = compact ? new LayoutParams(-2, -2) : new LayoutParams(0, -2, 1);
        if (compact) labelParams.topMargin = dp(2);
        else if (icon.getVisibility() == VISIBLE) labelParams.setMarginStart(dp(7));
        addView(label, labelParams);

        highlightSpring = direction.isEmpty() ? null : new SpringAnimation(this, HIGHLIGHT)
                .setMinimumVisibleChange(.001f)
                .setSpring(new SpringForce(0));
        iconX = iconSpring(DynamicAnimation.SCALE_X);
        iconY = iconSpring(DynamicAnimation.SCALE_Y);
    }

    void feedback(float progress) {
        dragProgress = Math.max(0, Math.min(1, progress));
        updateHighlight(dragProgress > 0);
    }

    @Override public boolean performClick() {
        if (isEnabled() && getParent() instanceof ActionDock dock) dock.select(this);
        return super.performClick();
    }

    @Override public void setSelected(boolean selected) {
        super.setSelected(selected);
        if (icon != null) applyHighlight(highlight);
    }

    @Override public void setPressed(boolean pressed) {
        boolean changed = pressed != isPressed();
        super.setPressed(pressed);
        if (changed && highlightSpring != null && getParent() instanceof ActionDock dock) {
            dock.press(this, pressed);
        }
        updateHighlight(false);
    }

    private void updateHighlight(boolean followDrag) {
        if (highlightSpring == null) return;
        float next = isEnabled() ? (isPressed() ? 1 : dragProgress) : 0;
        if (next == targetHighlight) return;
        targetHighlight = next;
        if (ValueAnimator.areAnimatorsEnabled()) {
            highlightSpring.getSpring().setStiffness(followDrag ? 1024 : 311)
                    .setDampingRatio(followDrag ? .9f : .593f);
            highlightSpring.animateToFinalPosition(next);
        }
        else {
            highlightSpring.cancel();
            applyHighlight(next);
        }
    }

    private void applyHighlight(float value) {
        highlight = value;
        if (getParent() instanceof ActionDock dock && dock.paintsSelection()) return;
        float amount = Math.max(0, Math.min(1, value));
        paintLens(amount, amount);
    }

    void paintLens(float tintAmount, float liftAmount) {
        int iconTint = (int) TINT.evaluate(tintAmount, ink, activeInk);
        int labelTint = (int) TINT.evaluate(tintAmount * .85f, ink, activeInk);
        if (iconTint != displayedIconTint) {
            displayedIconTint = iconTint;
            icon.setImageTintList(ColorStateList.valueOf(iconTint));
        }
        if (labelTint != displayedLabelTint) {
            displayedLabelTint = labelTint;
            label.setTextColor(labelTint);
        }
        float magnification = 1 + .16f * liftAmount;
        if (!iconX.isRunning()) icon.setScaleX(magnification);
        if (!iconY.isRunning()) icon.setScaleY(magnification);
        label.setScaleX(magnification);
        label.setScaleY(magnification);
    }

    void confirm() {
        if (!ValueAnimator.areAnimatorsEnabled() || icon.getVisibility() != VISIBLE) return;
        iconX.cancel();
        iconY.cancel();
        icon.setScaleX(.84f);
        icon.setScaleY(.84f);
        iconX.start();
        iconY.start();
    }

    private SpringAnimation iconSpring(DynamicAnimation.ViewProperty property) {
        return new SpringAnimation(icon, property, 1)
                .setSpring(new SpringForce(1).setStiffness(750).setDampingRatio(.68f));
    }

    @Override protected void onDetachedFromWindow() {
        iconX.cancel();
        iconY.cancel();
        icon.setScaleX(1);
        icon.setScaleY(1);
        if (highlightSpring != null) {
            highlightSpring.cancel();
            targetHighlight = dragProgress = 0;
            applyHighlight(0);
        }
        super.onDetachedFromWindow();
    }

    @Override public CharSequence getAccessibilityClassName() { return "android.widget.Button"; }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
