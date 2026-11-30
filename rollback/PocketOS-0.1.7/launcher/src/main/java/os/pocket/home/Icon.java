package os.pocket.home;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

final class Icon extends View {
    static final int PHONE = 1, MESSAGE = 2, USB = 3, MENU = 4, ARROW = 5, REFRESH = 6;
    private final int kind;
    private float box = 22;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    Icon(Context context, int kind, int color) {
        super(context);
        this.kind = kind;
        setInk(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.65f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    void setInk(int color) { paint.setColor(color); invalidate(); }

    /** Sets the drawn size in dp and the stroke width in 24-unit icon space. */
    void setBox(float dp, float stroke) { box = dp; paint.setStrokeWidth(stroke); invalidate(); }

    @Override public CharSequence getAccessibilityClassName() {
        return isClickable() ? android.widget.Button.class.getName() : super.getAccessibilityClassName();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float dp = getResources().getDisplayMetrics().density;
        float size = Math.min(Math.min(getWidth(), getHeight()), dp * box);
        canvas.save();
        canvas.translate((getWidth() - size) / 2, (getHeight() - size) / 2);
        canvas.scale(size / 24, size / 24);
        path.reset();
        switch (kind) {
            case PHONE:
                path.moveTo(6, 3); path.lineTo(9, 3); path.lineTo(10.3f, 7.3f); path.lineTo(8, 9.5f);
                path.cubicTo(9.2f, 12.4f, 11.6f, 14.8f, 14.5f, 16); path.lineTo(16.7f, 13.7f);
                path.lineTo(21, 15); path.lineTo(21, 18); path.quadTo(21, 21, 18, 21);
                path.cubicTo(10, 20.4f, 3.6f, 14, 3, 6); path.quadTo(3, 3, 6, 3); path.close();
                break;
            case MESSAGE:
                path.moveTo(20.5f, 6); path.quadTo(20.5f, 4, 18.5f, 4); path.lineTo(5.5f, 4);
                path.quadTo(3.5f, 4, 3.5f, 6); path.lineTo(3.5f, 19.5f); path.lineTo(8, 16);
                path.lineTo(18.5f, 16); path.quadTo(20.5f, 16, 20.5f, 14); path.close();
                canvas.drawLine(7.5f, 8.5f, 16.5f, 8.5f, paint);
                canvas.drawLine(7.5f, 12, 13, 12, paint);
                break;
            case USB:
                path.moveTo(12, 18.5f); path.lineTo(12, 3); path.moveTo(8.5f, 6.5f); path.lineTo(12, 3); path.lineTo(15.5f, 6.5f);
                path.moveTo(12, 16); path.lineTo(6.5f, 12); path.lineTo(6.5f, 9.8f);
                path.moveTo(12, 14); path.lineTo(17.5f, 10.5f); path.lineTo(17.5f, 8.5f);
                canvas.drawCircle(12, 20, 1.5f, paint); canvas.drawCircle(6.5f, 8.4f, 1.3f, paint);
                canvas.drawRect(16.2f, 5.9f, 18.8f, 8.5f, paint);
                break;
            case MENU:
                canvas.drawCircle(5, 12, 1, paint); canvas.drawCircle(12, 12, 1, paint); canvas.drawCircle(19, 12, 1, paint);
                break;
            case ARROW:
                path.moveTo(9.5f, 6); path.lineTo(15.5f, 12); path.lineTo(9.5f, 18);
                break;
            case REFRESH:
                canvas.drawArc(4.5f, 4.5f, 19.5f, 19.5f, 36, 295, false, paint);
                path.moveTo(19, 4); path.lineTo(19, 8.5f); path.lineTo(14.5f, 8.5f);
                break;
            default: break;
        }
        canvas.drawPath(path, paint);
        canvas.restore();
    }
}
