package os.pocket.home;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.Switch;

/** Switch-plate parts drawn from flat solids: a rocker for the hotspot and keys for shortcuts. */
final class Panel {
    private Panel() {}

    /** Solid tones shared by the plate parts. */
    static final class Tones {
        final int plate, seam, face, edge, lip, sunk, ink, muted, accent, onAccent;

        Tones(int plate, int seam, int face, int edge, int lip, int sunk, int ink, int muted, int accent, int onAccent) {
            this.plate = plate; this.seam = seam; this.face = face; this.edge = edge; this.lip = lip;
            this.sunk = sunk; this.ink = ink; this.muted = muted; this.accent = accent; this.onAccent = onAccent;
        }
    }

    static final int NONE = -1, OFF = 0, ON = 1;

    /**
     * Two-position rocker. The pressed-in half shows the state Android reports; ON lights in the accent tone.
     * It reports itself to accessibility services as a single switch.
     */
    static final class Rocker extends View {
        private final Tones tones;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF shape = new RectF();
        private final float dp;
        private boolean checked;
        private int held = NONE, touched = NONE;

        Rocker(Context context, Tones tones, Typeface face) {
            super(context);
            this.tones = tones;
            dp = getResources().getDisplayMetrics().density;
            text.setTypeface(face);
            text.setTextSize(15 * getResources().getDisplayMetrics().scaledDensity);
            text.setLetterSpacing(0.14f);
            text.setTextAlign(Paint.Align.CENTER);
            setClickable(true);
            setFocusable(true);
        }

        boolean isChecked() { return checked; }

        void setChecked(boolean value) {
            if (value == checked) return;
            checked = value;
            invalidate();
            ViewParent parent = getParent();
            if (parent != null) {
                parent.notifySubtreeAccessibilityStateChanged(this, this, AccessibilityEvent.CONTENT_CHANGE_TYPE_UNDEFINED);
            }
        }

        /** The half touched by the last tap, or NONE for keyboard and accessibility clicks. Clears on read. */
        int takeTouchedSide() {
            int side = touched;
            touched = NONE;
            return side;
        }

        private int sideAt(float x) {
            float w = getWidth();
            return x < w * 0.46f ? ON : x > w * 0.54f ? OFF : NONE;
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            if (!isEnabled()) return super.onTouchEvent(event);
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    held = sideAt(event.getX());
                    touched = held;
                    invalidate();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    held = NONE;
                    invalidate();
                    break;
                default: break;
            }
            return super.onTouchEvent(event);
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            Paint.FontMetrics metrics = text.getFontMetrics();
            int height = Math.max(Math.round(68 * dp), Math.round(metrics.descent - metrics.ascent + 40 * dp));
            setMeasuredDimension(width, resolveSize(height, heightSpec));
        }

        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight(), inset = 3 * dp, gap = 3 * dp;
            fill.setColor(tones.seam);
            shape.set(0, 0, w, h);
            canvas.drawRoundRect(shape, 7 * dp, 7 * dp, fill);
            float half = (w - 2 * inset - gap) / 2;
            drawHalf(canvas, ON, inset, inset, inset + half, h - inset);
            drawHalf(canvas, OFF, inset + half + gap, inset, w - inset, h - inset);
            if (isFocused() && !isInTouchMode()) {
                fill.setStyle(Paint.Style.STROKE);
                fill.setStrokeWidth(2 * dp);
                fill.setColor(tones.accent);
                shape.set(dp, dp, w - dp, h - dp);
                canvas.drawRoundRect(shape, 6 * dp, 6 * dp, fill);
                fill.setStyle(Paint.Style.FILL);
            }
        }

        private void drawHalf(Canvas canvas, int side, float l, float t, float r, float b) {
            boolean current = (side == ON) == checked;
            boolean down = current || held == side;
            boolean lit = side == ON && checked;
            float lip = 3 * dp, radius = 4 * dp;
            float top;
            if (down) {
                top = t + lip;
                fill.setColor(lit ? tones.accent : tones.sunk);
                shape.set(l, top, r, b);
                canvas.drawRoundRect(shape, radius, radius, fill);
            } else {
                top = t;
                fill.setColor(tones.lip);
                shape.set(l, t, r, b);
                canvas.drawRoundRect(shape, radius, radius, fill);
                fill.setColor(tones.edge);
                shape.set(l, t, r, b - lip);
                canvas.drawRoundRect(shape, radius, radius, fill);
                fill.setColor(tones.face);
                shape.set(l, t + dp, r, b - lip);
                canvas.drawRoundRect(shape, radius, radius, fill);
            }
            float bottom = down ? b : b - lip;
            float cx = (l + r) / 2, cy = (top + bottom) / 2;
            text.setColor(lit ? tones.onAccent : current ? tones.ink : tones.muted);
            Paint.FontMetrics metrics = text.getFontMetrics();
            float baseline = cy + 3 * dp - (metrics.ascent + metrics.descent) / 2;
            canvas.drawText(side == ON ? "ON" : "OFF", cx, baseline, text);
            // Indicator mark above the label: lit when the hotspot is on, recessed otherwise.
            if (side == ON) {
                fill.setColor(lit ? tones.onAccent : tones.seam);
                float mark = baseline + metrics.ascent - 7 * dp;
                shape.set(cx - 7 * dp, mark - 3 * dp, cx + 7 * dp, mark);
                canvas.drawRoundRect(shape, 1.5f * dp, 1.5f * dp, fill);
            }
        }

        @Override public CharSequence getAccessibilityClassName() { return Switch.class.getName(); }

        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setCheckable(true);
            info.setChecked(checked);
        }

        @Override public void onInitializeAccessibilityEvent(AccessibilityEvent event) {
            super.onInitializeAccessibilityEvent(event);
            event.setChecked(checked);
        }
    }

    /** A raised key face with a solid lower lip; pressed, it sinks flush with the plate. */
    static final class KeyFace extends Drawable {
        private final Tones tones;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF shape = new RectF();
        private final float dp;
        private boolean pressed, focused;

        KeyFace(Tones tones, float density) {
            this.tones = tones;
            dp = density;
        }

        float lip() { return 3 * dp; }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            float radius = 4 * dp;
            if (pressed) {
                paint.setColor(tones.sunk);
                shape.set(b.left, b.top + lip(), b.right, b.bottom);
                canvas.drawRoundRect(shape, radius, radius, paint);
            } else {
                paint.setColor(tones.lip);
                shape.set(b);
                canvas.drawRoundRect(shape, radius, radius, paint);
                paint.setColor(tones.edge);
                shape.set(b.left, b.top, b.right, b.bottom - lip());
                canvas.drawRoundRect(shape, radius, radius, paint);
                paint.setColor(tones.face);
                shape.set(b.left, b.top + dp, b.right, b.bottom - lip());
                canvas.drawRoundRect(shape, radius, radius, paint);
            }
            if (focused) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2 * dp);
                paint.setColor(tones.accent);
                shape.set(b.left + dp, b.top + dp, b.right - dp, b.bottom - dp);
                canvas.drawRoundRect(shape, radius, radius, paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }

        @Override public boolean isStateful() { return true; }

        @Override protected boolean onStateChange(int[] state) {
            boolean nextPressed = false, nextFocused = false;
            for (int value : state) {
                if (value == android.R.attr.state_pressed) nextPressed = true;
                if (value == android.R.attr.state_focused) nextFocused = true;
            }
            if (nextPressed == pressed && nextFocused == focused) return false;
            pressed = nextPressed;
            focused = nextFocused;
            invalidateSelf();
            return true;
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
        @SuppressWarnings("deprecation") @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** A shortcut key: its engraving sinks with the face while pressed. */
    static final class Key extends LinearLayout {
        private final float travel;

        Key(Context context, KeyFace face) {
            super(context);
            travel = face.lip();
            setOrientation(VERTICAL);
            setBackground(face);
            setClickable(true);
            setFocusable(true);
        }

        @Override public void setPressed(boolean pressed) {
            super.setPressed(pressed);
            for (int i = 0; i < getChildCount(); i++) getChildAt(i).setTranslationY(pressed ? travel : 0);
        }

        @Override public CharSequence getAccessibilityClassName() { return android.widget.Button.class.getName(); }
    }
}
