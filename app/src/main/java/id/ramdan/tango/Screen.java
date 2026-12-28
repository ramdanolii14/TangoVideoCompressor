package id.ramdan.tango;

import android.app.Activity;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.Build;
import android.view.*;
import android.widget.*;
import static android.view.ViewGroup.LayoutParams.*;

abstract class Screen extends Activity {
    static final int F = MATCH_PARENT, W = WRAP_CONTENT;
    static final String[] palettes = {"Grafit", "Baja", "Batu", "Kabut"};
    static final int[] accents = {0xff19191b,0xff35495a,0xff5d5149,0xff545264};
    static final int[] lights = {0xfff7f7f8,0xfff1f5f8,0xfff8f5f2,0xfff5f4f8};
    static final int[] highlights = {0xfff4f4f5,0xffbed6e9,0xffe7d2bf,0xffd4cee6};
    int bg, text, muted, card, soft, line, accent, onAccent, palette;
    boolean dark;
    SharedPreferences prefs;
    LinearLayout body, root;
    ScrollView scroll;
    private FrameLayout pages;
    private ScrollView departing;
    private static final android.view.animation.Interpolator EASE =
            new android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f);

    int dp(float n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    void base(int direction) {
        dark = prefs.getBoolean("dark", false);
        palette = prefs.getInt("palette", 0);
        bg = dark ? 0xff101012 : lights[palette];
        card = dark ? 0xff1c1c20 : Color.WHITE;
        text = dark ? 0xfff5f5f6 : 0xff151518;
        muted = dark ? 0xffb2b2ba : 0xff606068;
        line = dark ? 0xff343438 : 0xffe6e6e9;
        soft = dark ? 0xff2c2c31 : 0xffefeff2;
        accent = dark ? highlights[palette] : accents[palette];
        onAccent = dark ? 0xff16161a : Color.WHITE;
        Window window = getWindow();
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        window.setNavigationBarContrastEnforced(false);
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false);
        window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | (dark ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR));
        if (root == null) {
            root = column();
            root.setOnApplyWindowInsetsListener((v, insets) -> {
                v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                        insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
                return insets.consumeSystemWindowInsets();
            });
            pages = new FrameLayout(this);
            root.addView(pages, new LinearLayout.LayoutParams(F, 0, 1));
            setContentView(root);
        }
        root.setBackgroundColor(bg);
        root.removeViews(1, root.getChildCount() - 1);
        if (departing != null) {
            departing.animate().cancel();
            pages.removeView(departing);
            departing = null;
        }
        boolean animate = direction != 0 && scroll != null && scroll.isLaidOut()
                && android.animation.ValueAnimator.areAnimatorsEnabled();
        if (scroll != null) {
            scroll.animate().cancel();
            if (animate) departing = scroll;
            else pages.removeView(scroll);
        }
        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        body = column();
        int side = Math.max(20, (getResources().getConfiguration().screenWidthDp - 560) / 2);
        pad(body, side, 12, side, 24);
        scroll.addView(body, new FrameLayout.LayoutParams(F, W));
        scroll.setBackgroundColor(bg);
        pages.addView(scroll, new FrameLayout.LayoutParams(F, F));
        if (animate) {
            ScrollView old = departing;
            old.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            old.animate().translationX(-direction * dp(22)).alpha(0f).setDuration(145)
                    .setInterpolator(EASE).withEndAction(() -> {
                        pages.removeView(old);
                        if (departing == old) departing = null;
                    }).start();
            scroll.setTranslationX(direction * dp(36));
            scroll.setAlpha(0f);
            scroll.animate().translationX(0).alpha(1f).setDuration(235).setInterpolator(EASE).start();
        }
    }

    LinearLayout column() {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        return v;
    }

    LinearLayout row() {
        LinearLayout v = new LinearLayout(this);
        v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }

    void pad(View v, int l, int t, int r, int b) { v.setPadding(dp(l), dp(t), dp(r), dp(b)); }

    <T extends View> T add(LinearLayout parent, T child, int width, int height) {
        parent.addView(child, new LinearLayout.LayoutParams(width > 0 ? dp(width) : width,
                height > 0 ? dp(height) : height, width == 0 ? 1 : 0));
        return child;
    }

    void space(LinearLayout parent, int size) {
        boolean vertical = parent.getOrientation() == LinearLayout.VERTICAL;
        add(parent, new Space(this), vertical ? 1 : size, vertical ? size : 1);
    }

    void gap(int n) { space(body, n); }
    void divider(LinearLayout container) {
        View v = new View(this);
        v.setBackgroundColor(line);
        container.addView(v, new LinearLayout.LayoutParams(F, 1));
    }

    GradientDrawable shape(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    void action(View v, int color, int radius, Runnable click) {
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x36898990),shape(color, radius),
                shape(Color.WHITE, radius)));
        v.setOnClickListener(view -> click.run());
        v.setFocusable(true);
    }

    TextView label(String value, int size, int color, int weight) {
        TextView v = new TextView(this);
        v.setText(value);
        v.setTextColor(color);
        v.setTextSize(size);
        v.setTypeface(Typeface.create(Typeface.DEFAULT, weight, false));
        v.setLetterSpacing(size >= 22 ? -.035f : -.008f);
        v.setIncludeFontPadding(false);
        v.setLineSpacing(dp(2), 1);
        return v;
    }

    void hint(String msg) {
        TextView v = add(body, label(msg, 14, muted, 400), F, W);
        v.setLineSpacing(dp(4), 1);
    }

    TextView button(String title, boolean primary, Runnable click) {
        TextView b = label(title, 16, primary ? onAccent : text, 600);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(54));
        pad(b, 14, 12, 14, 12);
        action(b, primary ? accent : soft, 18, click);
        return b;
    }

    LinearLayout icon(int index, int color, int fill, int size) {
        LinearLayout v = row();
        v.setGravity(Gravity.CENTER);
        add(v, new Artwork(this, index, color), size, size);
        v.setBackground(shape(fill, 32));
        return v;
    }

    void iconButton(LinearLayout parent, int index, String description, Runnable click) {
        LinearLayout v = add(parent, icon(index, text, card, 22), 48, 48);
        v.setContentDescription(description);
        action(v, card, 24, click);
    }

    LinearLayout panel() {
        LinearLayout p = add(body, column(), F, W);
        p.setBackground(shape(card, 22));
        pad(p, 16, 4, 16, 4);
        return p;
    }

    void section(String title) {
        gap(24);
        add(body, label(title, 19, text, 650), F, W);
        gap(12);
    }

    LinearLayout item(LinearLayout parent, String title, String value, Runnable click) {
        LinearLayout r = add(parent, row(), F, W);
        r.setMinimumHeight(dp(56));
        pad(r, 0, 12, 0, 12);
        add(r, label(title, 15, text, 500), 0, W);
        if (value != null) {
            TextView end = add(r, label(value, 14, muted, 500), W, W);
            end.setMaxWidth(dp(146));
            end.setGravity(Gravity.END);
        }
        if (click != null) {
            space(r, 5);
            add(r, new Artwork(this, 6, muted), 17, 17);
            action(r, Color.TRANSPARENT, 12, click);
        }
        return r;
    }

    void toggle(LinearLayout panel, String title, boolean enabled, Runnable click) {
        LinearLayout r = item(panel, title, null, null);
        Switch s = add(r, new Switch(this), W, W);
        s.setChecked(enabled);
        GradientDrawable track = shape(enabled ? accent : muted, 15);
        track.setSize(dp(46), dp(26));
        s.setTrackDrawable(track);
        GradientDrawable thumb = shape(enabled ? onAccent : card, 12);
        thumb.setSize(dp(20), dp(20));
        s.setThumbDrawable(new InsetDrawable(thumb, dp(3)));
        s.setSwitchMinWidth(dp(46));
        s.setThumbTintList(ColorStateList.valueOf(enabled ? onAccent : card));
        s.setContentDescription(title);
        s.setOnClickListener(v -> click.run());
        r.setOnClickListener(v -> s.performClick());
    }

    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }
}
