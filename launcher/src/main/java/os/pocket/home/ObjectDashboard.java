package os.pocket.home;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.RelativeSizeSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Checkable;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Native layout of the approved 720 × 1560 Object prototype. */
final class ObjectDashboard extends ScrollView {
    private static final Pattern UNIT = Pattern.compile("\\p{L}+(?=\\p{Cf}*$)|%$");
    private static final String NO_READING = "–";
    private final int paper, ink, muted, rule;
    private final Typeface sans, serif;
    private final float typeScale;
    private final Sections sections;
    private final Dial dial;
    private final View refresh;
    private final TextView battery, mobile, clients, traffic, feedback;

    ObjectDashboard(Context context, boolean dark, int topInset, OnClickListener options,
            Runnable toggle, Runnable refreshAction, Runnable calls, Runnable messages, Runnable usb) {
        super(context);
        paper = dark ? Color.BLACK : 0xfff1eee7;
        ink = dark ? 0xfff1ebe1 : 0xff161512;
        muted = dark ? 0xffaaa39a : 0xff57534b;
        rule = dark ? 0xff4a453d : 0xff9c978f;
        sans = getResources().getFont(R.font.instrument_sans);
        serif = getResources().getFont(R.font.instrument_serif);
        // The approved artboard was matched at this A20's normal 1.1 font scale.
        typeScale = Math.max(1, getResources().getConfiguration().fontScale / 1.1f);
        setBackgroundColor(paper);
        setVerticalScrollBarEnabled(false);
        setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        setFillViewport(true);
        sections = new Sections(context, topInset);
        addView(sections, new FrameLayout.LayoutParams(-1, -2));

        FrameLayout header = new FrameLayout(context);
        LinearLayout signature = column();
        signature.setGravity(Gravity.CENTER_HORIZONTAL);
        Icon mark = icon(Icon.MARK, ink, 30);
        signature.addView(mark, new LinearLayout.LayoutParams(dp(30), dp(30)));
        TextView wordmark = text("PocketOS", 16, ink, true);
        wordmark.setLetterSpacing(.01f);
        wordmark.setAccessibilityHeading(true);
        add(signature, wordmark, 8, -2);
        header.addView(signature, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        Icon menu = icon(Icon.MENU, ink, 19);
        menu.setContentDescription("PocketOS options");
        menu.setOnClickListener(options);
        touch(menu);
        FrameLayout.LayoutParams menuSlot = new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.TOP | Gravity.END);
        menuSlot.setMarginEnd(-dp(14));
        header.setClipChildren(false);
        header.addView(menu, menuSlot);
        sections.addView(header);

        LinearLayout hotspot = column();
        hotspot.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView title = text("Hotspot", 61, ink, false);
        title.setTypeface(serif);
        title.setLetterSpacing(-.018f);
        title.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        // Match the prototype's serif baseline while keeping the circle on its own anchor.
        title.setTranslationY(-dp(9 * typeScale));
        title.setAccessibilityHeading(true);
        Paint.FontMetricsInt titleMetrics = title.getPaint().getFontMetricsInt();
        int titleHeight = Math.max(typePx(61), titleMetrics.descent - titleMetrics.ascent);
        hotspot.addView(title, new LinearLayout.LayoutParams(-1, titleHeight));
        dial = new Dial(context);
        dial.setOnClickListener(view -> toggle.run());
        LinearLayout.LayoutParams dialSlot = new LinearLayout.LayoutParams(-2, -2);
        dialSlot.topMargin = Math.max(0, typePx(61) + dp(22) - titleHeight);
        hotspot.addView(dial, dialSlot);
        feedback = text("", 14, ink, false);
        feedback.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        feedback.setVisibility(GONE);
        add(hotspot, feedback, 8);
        sections.addView(hotspot);

        LinearLayout telemetry = column();
        LinearLayout refreshButton = new LinearLayout(context);
        refreshButton.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        refreshButton.setMinimumHeight(dp(48));
        refreshButton.setMinimumWidth(dp(48));
        TextView refreshText = text("Refresh", 13, muted, false);
        refreshText.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        refreshButton.addView(refreshText);
        LinearLayout.LayoutParams refreshIcon = new LinearLayout.LayoutParams(dp(15), dp(15));
        refreshIcon.setMarginStart(dp(7));
        refreshButton.addView(icon(Icon.REFRESH, muted, 15), refreshIcon);
        refreshButton.setContentDescription("Refresh readings");
        refreshButton.setOnClickListener(view -> refreshAction.run());
        touch(refreshButton);
        refresh = refreshButton;
        LinearLayout.LayoutParams refreshSlot = new LinearLayout.LayoutParams(-2, -2);
        refreshSlot.gravity = Gravity.END;
        telemetry.addView(refresh, refreshSlot);
        addRule(telemetry);
        LinearLayout readings = column();
        readings.setPadding(0, dp(18), 0, dp(13));
        LinearLayout first = new LinearLayout(context);
        battery = reading(first, "Battery", null);
        mobile = reading(first, "Mobile data", "Since boot");
        add(readings, first, 0);
        LinearLayout second = new LinearLayout(context);
        clients = reading(second, "Devices", null);
        traffic = reading(second, "Hotspot traffic", null);
        add(readings, second, 19);
        add(telemetry, readings, 0);
        addRule(telemetry);
        sections.addView(telemetry);

        LinearLayout shortcuts = new LinearLayout(context);
        shortcuts.setBaselineAligned(false);
        shortcut(shortcuts, Icon.PHONE, "Calls", calls);
        shortcut(shortcuts, Icon.MESSAGE, "Messages", messages);
        shortcut(shortcuts, Icon.USB, "USB tethering", usb);
        sections.addView(shortcuts);
    }

    void setTopInset(int inset) {
        if (sections.inset == inset) return;
        sections.inset = inset;
        sections.requestLayout();
    }

    void showHotspot(boolean on, boolean enabled, String status, String detail, boolean busy) {
        dial.setChecked(on);
        dial.status.setText(status);
        dial.setContentDescription(detail.isEmpty() ? "Mobile hotspot" : "Mobile hotspot, " + detail);
        dial.setEnabled(enabled);
        refresh.setEnabled(!busy);
        refresh.setAlpha(busy ? .55f : 1);
    }

    void showBattery(String value) { showReading(battery, value); }
    void showMobile(String value) { showReading(mobile, value); }
    void showClients(int count) { showReading(clients, count < 0 ? NO_READING : Integer.toString(count)); }
    void showTraffic(String value) { showReading(traffic, value); }

    void showFeedback(String message) {
        feedback.setText(message);
        feedback.setVisibility(message == null ? GONE : VISIBLE);
    }

    private void showReading(TextView view, String value) {
        if ("—".equals(value)) value = NO_READING;
        SpannableString styled = new SpannableString(value);
        Matcher unit = UNIT.matcher(value);
        if (unit.find()) styled.setSpan(new RelativeSizeSpan(.53f), unit.start(), unit.end(),
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        view.setText(styled);
    }

    private TextView reading(LinearLayout row, String name, String note) {
        LinearLayout tile = column();
        tile.setScreenReaderFocusable(true);
        add(tile, text(name, 13, muted, false), 0);
        TextView value = text(NO_READING, 29, ink, false);
        value.setLetterSpacing(-.025f);
        value.setFontFeatureSettings("tnum");
        add(tile, value, 4);
        if (note != null) add(tile, text(note, 12, muted, false), 3);
        row.addView(tile, new LinearLayout.LayoutParams(0, -2, 1));
        return value;
    }

    private void shortcut(LinearLayout row, int glyph, String label, Runnable action) {
        LinearLayout key = column();
        key.setGravity(Gravity.CENTER);
        key.setMinimumHeight(dp(68));
        key.setPadding(dp(2), dp(5), dp(2), dp(5));
        key.setOnClickListener(view -> action.run());
        key.setContentDescription(label);
        touch(key);
        key.addView(icon(glyph, ink, 24), new LinearLayout.LayoutParams(dp(24), dp(24)));
        TextView caption = text(label, 14, ink, false);
        caption.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        add(key, caption, 9);
        row.addView(key, new LinearLayout.LayoutParams(0, -2, 1));
    }

    private void addRule(LinearLayout parent) {
        View line = new View(getContext());
        line.setBackgroundColor(rule);
        parent.addView(line, new LinearLayout.LayoutParams(-1, 1));
    }

    private TextView text(String value, int size, int color, boolean medium) {
        TextView result = new TextView(getContext());
        result.setText(value);
        result.setTextColor(color);
        result.setTextSize(TypedValue.COMPLEX_UNIT_PX, typePx(size));
        result.setGravity(Gravity.CENTER);
        result.setIncludeFontPadding(false);
        result.setTypeface(sans);
        if (medium) result.setFontVariationSettings("'wght' 550");
        return result;
    }

    private Icon icon(int glyph, int color, int size) {
        Icon icon = new Icon(getContext(), glyph, color);
        icon.setBox(size, 1.65f);
        icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        return icon;
    }

    private void touch(View view) {
        view.setFocusable(true);
        view.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        view.setBackground(new RippleDrawable(ColorStateList.valueOf((ink & 0xffffff) | 0x20000000),
            null, new android.graphics.drawable.ColorDrawable(Color.WHITE)));
    }

    private LinearLayout column() {
        LinearLayout view = new LinearLayout(getContext());
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }

    private void add(LinearLayout parent, View child, int margin) { add(parent, child, margin, -1); }

    private void add(LinearLayout parent, View child, int margin, int width) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(width, -2);
        params.topMargin = dp(margin);
        parent.addView(child, params);
    }

    private int dp(float size) { return Math.round(size * getResources().getDisplayMetrics().density); }
    private int typePx(int size) { return dp(size * typeScale); }

    private final class Dial extends LinearLayout implements Checkable {
        private final Icon antenna;
        private final TextView status;
        private boolean checked;

        Dial(Context context) {
            super(context);
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER_HORIZONTAL);
            setMinimumWidth(dp(86));
            setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
            touch(this);
            antenna = icon(Icon.ANTENNA, ink, 32);
            addView(antenna, new LinearLayout.LayoutParams(dp(86), dp(86)));
            status = text("Off", 16, muted, true);
            status.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            add(this, status, 9, -2);
            setChecked(false);
        }

        @Override public void setChecked(boolean on) {
            checked = on;
            GradientDrawable face = new GradientDrawable();
            face.setShape(GradientDrawable.OVAL);
            face.setColor(on ? ink : paper);
            face.setStroke(dp(1.2f), on ? ink : muted);
            antenna.setBackground(face);
            antenna.setInk(on ? paper : ink);
            status.setTextColor(on ? ink : muted);
        }

        @Override public boolean isChecked() { return checked; }
        @Override public void toggle() { setChecked(!checked); }
        @Override public CharSequence getAccessibilityClassName() { return Switch.class.getName(); }

        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setCheckable(true);
            info.setChecked(checked);
            info.setText(status.getText());
        }
    }

    /** Use the reference anchors at normal size, opening more room when text wraps. */
    private final class Sections extends ViewGroup {
        private final int[] anchors = {64, 204, 441, 744};
        private final int[] tops = new int[anchors.length];
        private final int[] gaps = {0, 24, 12, 22};
        private int inset;

        Sections(Context context, int inset) {
            super(context);
            this.inset = inset;
            setClipChildren(false);
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            int sectionWidth = Math.min(dp(328), Math.max(0, width - dp(28)));
            int sectionSpec = MeasureSpec.makeMeasureSpec(sectionWidth, MeasureSpec.EXACTLY);
            int wrap = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
            int bottom = 0;
            boolean shortScreen = getResources().getConfiguration().screenHeightDp < 650;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                child.measure(sectionSpec, wrap);
                int target = shortScreen ? dp(i == 0 ? 18 : 0) : dp(anchors[i]) - inset;
                tops[i] = Math.max(bottom + dp(gaps[i]), target);
                bottom = tops[i] + child.getMeasuredHeight();
            }
            setMeasuredDimension(width, resolveSize(bottom + dp(22), heightSpec));
        }

        @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                int x = (getWidth() - child.getMeasuredWidth()) / 2;
                child.layout(x, tops[i], x + child.getMeasuredWidth(), tops[i] + child.getMeasuredHeight());
            }
        }
    }
}
