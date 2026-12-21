package dev.evyrx.NotifLock;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * Material 3 Expressive building blocks drawn with plain framework views: large rounded shapes,
 * tonal containers, pill buttons, a button group whose selected segment becomes a pill, a switch
 * with a check in its thumb, an extended FAB and rounded dialogs. All colors come from {@link Theme}.
 */
final class Ui {
    private Ui() {}

    static final int REGULAR = 0, MEDIUM = 1, BOLD = 2;
    static final int FILLED = 0, TONAL = 1, TEXT = 2;

    static int dp(Context c, float value) {
        return Math.round(value * c.getResources().getDisplayMetrics().density);
    }

    // ------------------------------------------------------------------ shapes and text

    static GradientDrawable shape(Context c, int color, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(c, radiusDp));
        return d;
    }

    /** Rounded background with a ripple that is clipped to the same shape. */
    static Drawable ripple(Context c, int color, float radiusDp, int rippleColor) {
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), shape(c, color, radiusDp),
                shape(c, Color.WHITE, radiusDp));
    }

    static TextView text(Context c, CharSequence s, float sp, int color, int weight) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(weight == MEDIUM ? Typeface.create("sans-serif-medium", Typeface.NORMAL)
                : weight == BOLD ? Typeface.create("sans-serif", Typeface.BOLD)
                : Typeface.create("sans-serif", Typeface.NORMAL));
        t.setIncludeFontPadding(false);
        t.setLineSpacing(0f, 1.15f);
        return t;
    }

    static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout rowLayout(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    /** Layout params in dp; use ViewGroup.LayoutParams.MATCH_PARENT / WRAP_CONTENT (negative) as is. */
    static LinearLayout.LayoutParams params(Context c, int width, int height) {
        return new LinearLayout.LayoutParams(size(c, width), size(c, height));
    }

    static LinearLayout.LayoutParams params(Context c, int width, int height,
                                            int left, int top, int right, int bottom) {
        LinearLayout.LayoutParams p = params(c, width, height);
        p.setMargins(dp(c, left), dp(c, top), dp(c, right), dp(c, bottom));
        return p;
    }

    private static int size(Context c, int value) {
        return value < 0 ? value : dp(c, value);
    }

    static LinearLayout.LayoutParams weighted(Context c) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    static void padding(View v, float left, float top, float right, float bottom) {
        Context c = v.getContext();
        v.setPadding(dp(c, left), dp(c, top), dp(c, right), dp(c, bottom));
    }

    /** A view shrinks slightly while pressed and springs back; touches still reach the click listener. */
    @SuppressLint("ClickableViewAccessibility")
    static void pressable(View v) {
        v.setOnTouchListener((view, e) -> {
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                view.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90).start();
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                view.animate().scaleX(1f).scaleY(1f).setDuration(260)
                        .setInterpolator(new OvershootInterpolator(2.5f)).start();
            }
            return false;
        });
    }

    // ------------------------------------------------------------------ containers

    /** A rounded tonal container; children are clipped to its corners. */
    static LinearLayout card(Context c, int color, float radiusDp) {
        LinearLayout l = column(c);
        l.setBackground(shape(c, color, radiusDp));
        l.setClipToOutline(true);
        return l;
    }

    static View divider(Context c) {
        View v = new View(c);
        LinearLayout.LayoutParams p = params(c, ViewGroup.LayoutParams.MATCH_PARENT, 1, 20, 0, 20, 0);
        p.height = Math.max(1, dp(c, 0.5f));
        v.setLayoutParams(p);
        v.setBackgroundColor(Theme.alpha(Theme.outline, 0x40));
        return v;
    }

    static TextView sectionTitle(Context c, CharSequence title) {
        TextView t = text(c, title, 14, Theme.primary, MEDIUM);
        t.setLayoutParams(params(c, ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 20, 24, 20, 10));
        return t;
    }

    /**
     * A list row: title, optional subtitle, optional trailing view. With a click listener it shows a
     * ripple; the card that holds it clips the ripple to its corners.
     */
    static LinearLayout row(Context c, CharSequence title, CharSequence subtitle, View trailing,
                            View.OnClickListener onClick) {
        LinearLayout r = rowLayout(c);
        padding(r, 20, 14, 20, 14);
        r.setMinimumHeight(dp(c, 64));
        LinearLayout texts = column(c);
        texts.addView(text(c, title, 16, Theme.onSurface, REGULAR));
        if (subtitle != null && subtitle.length() > 0) {
            TextView s = text(c, subtitle, 13, Theme.onSurfaceVariant, REGULAR);
            s.setPadding(0, dp(c, 3), 0, 0);
            texts.addView(s);
        }
        r.addView(texts, weighted(c));
        if (trailing != null) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            p.setMarginStart(dp(c, 16));
            r.addView(trailing, p);
        }
        if (onClick != null) {
            r.setBackground(new RippleDrawable(
                    ColorStateList.valueOf(Theme.alpha(Theme.onSurface, 0x1F)), null,
                    new ColorDrawable(Color.WHITE)));
            r.setOnClickListener(onClick);
        }
        return r;
    }

    // ------------------------------------------------------------------ buttons

    static TextView button(Context c, CharSequence label, int kind, View.OnClickListener onClick) {
        int bg = kind == FILLED ? Theme.primary : kind == TONAL ? Theme.secondaryContainer : Color.TRANSPARENT;
        int fg = kind == FILLED ? Theme.onPrimary : kind == TONAL ? Theme.onSecondaryContainer : Theme.primary;
        TextView b = text(c, label, 15, fg, MEDIUM);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(c, 48));
        padding(b, 24, 0, 24, 0);
        b.setBackground(ripple(c, bg, 24, Theme.alpha(fg, 0x30)));
        b.setClickable(true);
        b.setOnClickListener(onClick);
        pressable(b);
        return b;
    }

    /** A 48 dp round icon button; a background color of 0 means transparent. */
    static ImageView iconButton(Context c, int icon, int tint, int background, View.OnClickListener onClick) {
        ImageView v = new ImageView(c);
        v.setImageDrawable(Icons.of(icon, tint));
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        padding(v, 12, 12, 12, 12);
        v.setBackground(ripple(c, background == 0 ? Color.TRANSPARENT : background, 24,
                Theme.alpha(tint, 0x30)));
        v.setClickable(true);
        v.setOnClickListener(onClick);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(c, 48), dp(c, 48)));
        pressable(v);
        return v;
    }

    /** An extended floating action button: a rounded square with an icon and a label. */
    static LinearLayout fab(Context c, int icon, CharSequence label, View.OnClickListener onClick) {
        LinearLayout f = rowLayout(c);
        f.setGravity(Gravity.CENTER);
        f.setMinimumHeight(dp(c, 64));
        padding(f, 22, 0, 26, 0);
        f.setBackground(ripple(c, Theme.primaryContainer, 22, Theme.alpha(Theme.onPrimaryContainer, 0x30)));
        f.setElevation(dp(c, 6));
        ImageView i = new ImageView(c);
        i.setImageDrawable(Icons.of(icon, Theme.onPrimaryContainer));
        f.addView(i, new LinearLayout.LayoutParams(dp(c, 24), dp(c, 24)));
        TextView t = text(c, label, 16, Theme.onPrimaryContainer, MEDIUM);
        t.setPadding(dp(c, 12), 0, 0, 0);
        f.addView(t);
        f.setClickable(true);
        f.setOnClickListener(onClick);
        pressable(f);
        return f;
    }

    /**
     * A button group. The selected segment is a primary-colored pill; the others are tonal with
     * small inner corners.
     */
    static LinearLayout segmented(Context c, String[] labels, int selected, IntConsumer onSelect) {
        LinearLayout group = new LinearLayout(c);
        group.setOrientation(LinearLayout.HORIZONTAL);
        TextView[] items = new TextView[labels.length];
        int[] current = {selected};
        Runnable paint = () -> {
            float big = dp(c, 24), small = dp(c, 8);
            for (int i = 0; i < items.length; i++) {
                boolean on = current[0] == i;
                GradientDrawable g = new GradientDrawable();
                g.setColor(on ? Theme.primary : Theme.secondaryContainer);
                if (on) {
                    g.setCornerRadius(big);
                } else {
                    float left = i == 0 ? big : small, right = i == items.length - 1 ? big : small;
                    g.setCornerRadii(new float[] {left, left, right, right, right, right, left, left});
                }
                items[i].setBackground(g);
                items[i].setTextColor(on ? Theme.onPrimary : Theme.onSecondaryContainer);
            }
        };
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            TextView t = text(c, labels[i], 14, Theme.onSecondaryContainer, MEDIUM);
            t.setGravity(Gravity.CENTER);
            t.setSingleLine(true);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(c, 48), 1f);
            p.setMargins(dp(c, 1), 0, dp(c, 1), 0);
            t.setOnClickListener(v -> {
                if (current[0] == index) return;
                current[0] = index;
                paint.run();
                onSelect.accept(index);
            });
            pressable(t);
            items[i] = t;
            group.addView(t, p);
        }
        paint.run();
        return group;
    }

    // ------------------------------------------------------------------ input

    /** A rounded search field with a leading icon; the callback receives the text on every change. */
    static LinearLayout searchField(Context c, CharSequence hint, Consumer<String> onChange) {
        LinearLayout box = rowLayout(c);
        box.setBackground(shape(c, Theme.surfaceContainerHigh, 28));
        padding(box, 18, 0, 18, 0);
        ImageView icon = new ImageView(c);
        icon.setImageDrawable(Icons.of(Icons.SEARCH, Theme.onSurfaceVariant));
        box.addView(icon, new LinearLayout.LayoutParams(dp(c, 22), dp(c, 22)));
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setBackground(null);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        e.setTextColor(Theme.onSurface);
        e.setHintTextColor(Theme.onSurfaceVariant);
        e.setHighlightColor(Theme.alpha(Theme.primary, 0x55));
        e.setPadding(dp(c, 12), dp(c, 16), 0, dp(c, 16));
        e.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int d) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int d) {}
            @Override public void afterTextChanged(Editable s) { onChange.accept(s.toString()); }
        });
        box.addView(e, weighted(c));
        return box;
    }

    /** A rounded single-line text field. */
    static EditText input(Context c, CharSequence hint) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setBackground(shape(c, Theme.surfaceContainerHigh, 16));
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        e.setTextColor(Theme.onSurface);
        e.setHintTextColor(Theme.onSurfaceVariant);
        e.setHighlightColor(Theme.alpha(Theme.primary, 0x55));
        padding(e, 16, 14, 16, 14);
        return e;
    }

    // ------------------------------------------------------------------ dialog

    /** A scroll view that never grows taller than a given height. */
    static final class MaxHeightScrollView extends ScrollView {
        private final int maxHeight;

        MaxHeightScrollView(Context c, int maxHeight) {
            super(c);
            this.maxHeight = maxHeight;
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(maxHeight, MeasureSpec.AT_MOST));
        }
    }

    /**
     * Shows a rounded dialog. Either button label may be null. The positive action runs, then the
     * dialog closes; the negative button only closes it.
     */
    static Dialog dialog(Activity a, CharSequence title, View body, CharSequence positive,
                         Runnable onPositive, CharSequence negative) {
        Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = column(a);
        box.setBackground(shape(a, Theme.surfaceContainerHigh, 28));
        padding(box, 24, 24, 24, 16);
        TextView t = text(a, title, 24, Theme.onSurface, REGULAR);
        t.setPadding(0, 0, 0, dp(a, 16));
        box.addView(t);
        if (body != null) {
            int maxHeight = (int) (a.getResources().getDisplayMetrics().heightPixels * 0.55f);
            MaxHeightScrollView scroll = new MaxHeightScrollView(a, maxHeight);
            scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
            scroll.addView(body);
            box.addView(scroll, params(a, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        if (positive != null || negative != null) {
            LinearLayout buttons = rowLayout(a);
            buttons.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            if (negative != null) {
                buttons.addView(button(a, negative, TEXT, v -> d.dismiss()));
            }
            if (positive != null) {
                buttons.addView(button(a, positive, TEXT, v -> {
                    if (onPositive != null) onPositive.run();
                    d.dismiss();
                }));
            }
            box.addView(buttons, params(a, ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 16, 0, 0));
        }
        d.setContentView(box);
        Window w = d.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        int width = Math.min(a.getResources().getDisplayMetrics().widthPixels - dp(a, 48), dp(a, 560));
        w.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        d.setOnShowListener(x -> {
            box.setAlpha(0f);
            box.setScaleX(0.92f);
            box.setScaleY(0.92f);
            box.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220)
                    .setInterpolator(new DecelerateInterpolator()).start();
        });
        d.show();
        return d;
    }

    // ------------------------------------------------------------------ switch

    /** A Material 3 switch: pill track, growing thumb, check mark when on. */
    static final class ToggleSwitch extends View {
        interface OnChange {
            void onChange(boolean checked);
        }

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float density;
        private final RectF trackRect = new RectF();
        private final RectF strokeRect = new RectF();
        private final android.graphics.Path checkPath = new android.graphics.Path();
        private boolean checked;
        private float progress;
        private ValueAnimator animator;
        private OnChange listener;

        ToggleSwitch(Context c, boolean checked) {
            super(c);
            density = c.getResources().getDisplayMetrics().density;
            this.checked = checked;
            this.progress = checked ? 1f : 0f;
            setClickable(true);
            setOnClickListener(v -> {
                setChecked(!this.checked, true);
                if (listener != null) listener.onChange(this.checked);
            });
        }

        void setOnChange(OnChange l) {
            listener = l;
        }

        boolean isChecked() {
            return checked;
        }

        void setChecked(boolean value, boolean animate) {
            checked = value;
            if (animator != null) animator.cancel();
            float target = value ? 1f : 0f;
            if (!animate) {
                progress = target;
                invalidate();
                return;
            }
            animator = ValueAnimator.ofFloat(progress, target);
            animator.setDuration(220);
            animator.setInterpolator(new DecelerateInterpolator());
            animator.addUpdateListener(a -> {
                progress = (Float) a.getAnimatedValue();
                invalidate();
            });
            animator.start();
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            setMeasuredDimension(Math.round(52 * density), Math.round(32 * density));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float p = Math.max(0f, Math.min(1f, progress));
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Theme.mix(Theme.surfaceContainerHigh, Theme.primary, p));
            trackRect.set(0, 0, w, h);
            canvas.drawRoundRect(trackRect, h / 2f, h / 2f, paint);
            if (p < 1f) {
                float s = 2f * density;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(s);
                paint.setColor(Theme.alpha(Theme.outline, Math.round(255 * (1f - p))));
                strokeRect.set(s / 2, s / 2, w - s / 2, h - s / 2);
                canvas.drawRoundRect(strokeRect, h / 2f - s / 2, h / 2f - s / 2, paint);
            }
            float radius = (8f + 4f * p) * density;
            float cx = 16f * density + (w - 32f * density) * p;
            float cy = h / 2f;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Theme.mix(Theme.outline, Theme.onPrimary, p));
            canvas.drawCircle(cx, cy, radius, paint);
            if (p > 0.4f) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2f * density);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeJoin(Paint.Join.ROUND);
                paint.setColor(Theme.alpha(Theme.primary, Math.round(255 * p)));
                checkPath.rewind();
                checkPath.moveTo(cx - 4f * density, cy);
                checkPath.lineTo(cx - 1f * density, cy + 3f * density);
                checkPath.lineTo(cx + 4f * density, cy - 3f * density);
                canvas.drawPath(checkPath, paint);
            }
        }
    }

    /** A plain drawable for an app icon placeholder. */
    static Drawable placeholder(Context c) {
        return shape(c, Theme.secondaryContainer, 12);
    }
}
