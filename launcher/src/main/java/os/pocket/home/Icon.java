package os.pocket.home;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;
import android.widget.Button;

final class Icon extends View {
    static final int MARK = 0, MENU = 1, ANTENNA = 2, PHONE = 3, MESSAGE = 4, USB = 5, REFRESH = 6;
    private final int kind;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private float box = 24;

    Icon(Context context, int kind, int color) {
        super(context);
        this.kind = kind;
        paint.setColor(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.65f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    void setInk(int color) { paint.setColor(color); invalidate(); }
    void setBox(float dp, float stroke) { box = dp; paint.setStrokeWidth(stroke); invalidate(); }

    @Override public CharSequence getAccessibilityClassName() {
        return isClickable() ? Button.class.getName() : super.getAccessibilityClassName();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float size = Math.min(Math.min(getWidth(), getHeight()), getResources().getDisplayMetrics().density * box);
        canvas.save();
        canvas.translate((getWidth() - size) / 2, (getHeight() - size) / 2);
        canvas.scale(size / 24, size / 24);
        path.reset();
        switch (kind) {
            case MARK:
                path.moveTo(4, 20); path.lineTo(4, 4); path.lineTo(13, 4); path.lineTo(17, 8);
                path.lineTo(17, 13); path.lineTo(9, 13);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawRect(17, 17, 20, 20, paint);
                paint.setStyle(Paint.Style.STROKE);
                break;
            case MENU:
                canvas.drawLine(4, 8, 20, 8, paint);
                canvas.drawLine(4, 16, 20, 16, paint);
                float stem = paint.getStrokeWidth();
                paint.setStrokeWidth(2.5f);
                canvas.drawLine(8, 5, 8, 11, paint);
                canvas.drawLine(16, 13, 16, 19, paint);
                paint.setStrokeWidth(stem);
                break;
            case ANTENNA:
                arc(canvas, 10.57f, 8.5f, 5, 135.57f, 88.86f);
                arc(canvas, 13.43f, 8.5f, 5, -44.43f, 88.86f);
                arc(canvas, 10.22f, 8.5f, 9, 133.76f, 92.48f);
                arc(canvas, 13.78f, 8.5f, 9, -46.24f, 92.48f);
                canvas.drawLine(12, 10, 12, 21, paint);
                canvas.drawLine(9, 21, 15, 21, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(12, 8, 2, paint);
                paint.setStyle(Paint.Style.STROKE);
                break;
            case PHONE:
                path.moveTo(7, 3); path.lineTo(11, 8); path.lineTo(8, 11); path.cubicTo(9, 13, 11, 15, 13, 16);
                path.lineTo(16, 13); path.lineTo(21, 17); path.lineTo(20, 20);
                path.cubicTo(19.5f, 21, 18.5f, 21.5f, 17, 21); path.cubicTo(10, 19, 5, 14, 3, 7);
                path.cubicTo(2.5f, 5.5f, 3, 4.5f, 4, 4); path.close();
                break;
            case MESSAGE:
                path.moveTo(4, 4); path.lineTo(20, 4); path.lineTo(21, 5); path.lineTo(21, 16);
                path.lineTo(13, 16); path.lineTo(8, 20); path.lineTo(8, 16); path.lineTo(3, 16);
                path.lineTo(3, 5); path.close();
                canvas.drawLine(7, 9, 17, 9, paint);
                canvas.drawLine(7, 12, 14, 12, paint);
                break;
            case USB:
                canvas.drawRect(16, 7, 21, 13, paint);
                path.moveTo(16, 5); path.lineTo(11, 5); path.lineTo(8, 8); path.lineTo(8, 12);
                path.lineTo(11, 15); path.lineTo(16, 15); path.close();
                path.moveTo(8, 10); path.lineTo(6, 10); path.cubicTo(4.34f, 10, 3, 11.34f, 3, 13);
                path.lineTo(3, 19);
                canvas.drawLine(18.5f, 9.4f, 18.5f, 10.6f, paint);
                break;
            case REFRESH:
                arc(canvas, 12.27f, 10.36f, 7, 221, 128);
                arc(canvas, 11.73f, 13.64f, 7, 41, 128);
                path.moveTo(7, 5); path.lineTo(4, 8);
                path.moveTo(4, 3); path.lineTo(4, 8); path.lineTo(9, 8);
                path.moveTo(17, 19); path.lineTo(20, 16);
                path.moveTo(20, 21); path.lineTo(20, 16); path.lineTo(15, 16);
                break;
            default: break;
        }
        canvas.drawPath(path, paint);
        canvas.restore();
    }

    private void arc(Canvas canvas, float cx, float cy, float radius, float start, float sweep) {
        canvas.drawArc(cx - radius, cy - radius, cx + radius, cy + radius, start, sweep, false, paint);
    }
}
