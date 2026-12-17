package com.wizaaa.photodrift;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.function.Consumer;

/** The two collections live on the first shelf. The rest of the menu scrolls with it. */
@android.annotation.SuppressLint("ViewConstructor") // Requires a live dialog and is never inflated.
final class PhotoMenu extends ScrollView {
    private static final int INSET = 10;
    private static final int TILE_RADIUS = ContinuousCorner.CARD - INSET;
    record UndoItem(Bitmap image, String title) {}
    enum Action { UNDO, FAVORITES, TRASH, PICK, ALBUMS, DATES, REFRESH, APPEARANCE }

    private final LinearLayout rows;
    private final Dialog dialog;
    private final Consumer<Action> selected;
    private final int ink, accent;

    static void show(Activity activity, View anchor, int favorites, int queued,
                     boolean inFavorites, boolean inTrash, UndoItem undo, Consumer<Action> selected) {
        PhotoMenu menu = new PhotoMenu(activity, selected);
        menu.collections(favorites, queued, inFavorites, inTrash);
        if (undo != null) menu.undoRow(undo);
        menu.row(Action.PICK, "选择照片", R.drawable.ic_photo);
        menu.row(Action.ALBUMS, "按相册整理", R.drawable.ic_album);
        menu.row(Action.DATES, "按时间整理", R.drawable.ic_calendar);
        menu.row(Action.REFRESH, "刷新相册", R.drawable.ic_refresh);
        menu.divider();
        menu.row(Action.APPEARANCE, "外观", R.drawable.ic_appearance);
        int width = Math.min(menu.dp(292), activity.getWindowManager().getCurrentWindowMetrics()
                .getBounds().width() - menu.dp(24));
        menu.rows.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        PhotoSheet.show(activity, menu.dialog, menu, menu.rows.getMeasuredHeight(), anchor, width);
    }

    private PhotoMenu(Activity activity, Consumer<Action> selected) {
        super(activity);
        this.selected = selected;
        dialog = PhotoSheet.create(activity);
        ink = activity.getColor(R.color.ink);
        accent = AppAppearance.accent(activity);
        setVerticalScrollBarEnabled(false);
        setVerticalFadingEdgeEnabled(true);
        setFadingEdgeLength(dp(14));
        rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(dp(INSET), dp(INSET), dp(INSET), dp(INSET));
        addView(rows);
    }

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    private void collections(int favorites, int queued, boolean inFavorites, boolean inTrash) {
        LinearLayout pair = new LinearLayout(getContext());
        boolean stacked = getResources().getConfiguration().fontScale > 1.4f
                || getResources().getConfiguration().screenWidthDp < 300;
        if (stacked) pair.setOrientation(LinearLayout.VERTICAL);
        View first = tile(Action.FAVORITES, "收藏夹", favorites, R.drawable.ic_favorite, accent, inFavorites);
        View second = tile(Action.TRASH, "待回收", queued, R.drawable.ic_trash, getContext().getColor(R.color.recycle), inTrash);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(stacked ? -1 : 0, -2, stacked ? 0 : 1);
        pair.addView(first, new LinearLayout.LayoutParams(lp));
        if (stacked) lp.topMargin = dp(8);
        else lp.setMarginStart(dp(8));
        pair.addView(second, lp);
        LinearLayout.LayoutParams shelf = new LinearLayout.LayoutParams(-1, -2);
        shelf.bottomMargin = dp(6);
        rows.addView(pair, shelf);
    }

    private View tile(Action action, String title, int count, int icon, int tint, boolean active) {
        LinearLayout tile = new LinearLayout(getContext());
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER_VERTICAL);
        tile.setPadding(dp(13), dp(12), dp(13), dp(12));
        tile.setFocusable(true);
        tile.setId(action == Action.FAVORITES ? R.id.menu_favorites : R.id.menu_trash);
        tile.setContentDescription(active ? "返回整理" : title + " " + count + " 张");
        tile.setBackground(ripple(tint, (tint & 0xffffff) | 0x18000000));
        tile.setOnClickListener(v -> select(action));

        TextView number = new TextView(getContext());
        number.setText(String.format(java.util.Locale.getDefault(), "%d", count));
        number.setFontFeatureSettings("tnum");
        number.setTextSize(18);
        number.setTypeface(Typeface.DEFAULT_BOLD);
        number.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        number.setTextColor(tint);
        number.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        number.setCompoundDrawablesRelative(icon(active ? R.drawable.ic_back : icon, tint, 22), null, null, null);
        tile.addView(number, new LinearLayout.LayoutParams(-1, -2));
        TextView name = new TextView(getContext());
        name.setText(active ? "返回整理" : title);
        name.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        name.setTextSize(15);
        name.setTextColor(ink);
        name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        name.setPadding(0, dp(6), 0, 0);
        tile.addView(name);
        return tile;
    }

    private void undoRow(UndoItem item) {
        LinearLayout row = new LinearLayout(getContext());
        row.setId(R.id.menu_undo);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(9), dp(9), dp(14), dp(9));
        row.setBackground(ripple(accent, (ink & 0xffffff) | 0x0b000000));
        row.setFocusable(true);
        row.setContentDescription(item.title);
        row.setOnClickListener(v -> select(Action.UNDO));
        if (item.image != null && !item.image.isRecycled()) {
            RoundedFrame mask = new RoundedFrame(getContext(), 10);
            ImageView image = new ImageView(getContext());
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setImageBitmap(item.image);
            mask.addView(image, new RoundedFrame.LayoutParams(-1, -1));
            row.addView(mask, new LinearLayout.LayoutParams(dp(36), dp(36)));
        }
        TextView title = new TextView(getContext());
        title.setText(item.title);
        title.setTextSize(15);
        title.setTextColor(ink);
        title.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setPadding(dp(11), 0, 0, 0);
        title.setMinHeight(dp(36));
        title.setCompoundDrawablesRelative(null, null, icon(R.drawable.ic_restore, accent, 20), null);
        row.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(6);
        rows.addView(row, lp);
    }

    private void row(Action action, String label, int drawable) {
        Button row = new Button(getContext());
        row.setStateListAnimator(null);
        row.setAllCaps(false);
        row.setText(label);
        row.setTextSize(16);
        row.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        row.setTextColor(ink);
        row.setMinHeight(dp(48));
        row.setCompoundDrawablePadding(dp(15));
        row.setCompoundDrawablesRelative(icon(drawable, ink, 21), null, null, null);
        row.setBackground(ripple(accent, Color.TRANSPARENT));
        row.setPadding(dp(14), dp(10), dp(14), dp(10));
        row.setOnClickListener(v -> select(action));
        rows.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    private void select(Action action) {
        if (action != Action.APPEARANCE && action != Action.DATES && action != Action.ALBUMS) dialog.dismiss();
        selected.accept(action);
    }

    private Drawable icon(int id, int tint, int size) {
        Drawable icon = getContext().getDrawable(id).mutate();
        icon.setTint(tint);
        icon.setBounds(0, 0, dp(size), dp(size));
        return icon;
    }

    private Drawable ripple(int tint, int fill) {
        return new RippleDrawable(ColorStateList.valueOf((tint & 0xffffff) | 0x20000000),
                new ContinuousCornerDrawable(fill, dp(TILE_RADIUS)), new ContinuousCornerDrawable(Color.WHITE, dp(TILE_RADIUS)));
    }

    private void divider() {
        View divider = new View(getContext());
        divider.setBackgroundColor((ink & 0xffffff) | 0x20000000);
        LinearLayout.LayoutParams line = new LinearLayout.LayoutParams(-1, Math.max(1, dp(1)));
        line.setMargins(dp(14), dp(6), dp(14), dp(6));
        rows.addView(divider, line);
    }

    // Driven by the popup's clock so interrupted openings freeze all rows together.
    void reveal(float seconds) {
        for (int i = 0; i < rows.getChildCount(); i++) {
            View item = rows.getChildAt(i);
            float t = seconds - .025f - i*.016f;
            item.setAlpha(PlatterMotion.ease(t/.135f));
            item.setTranslationY(dp(i == 0 ? 12 : 18) * (1-PlatterMotion.settle(t, .29f, 545, .83f)));
        }
    }
}
