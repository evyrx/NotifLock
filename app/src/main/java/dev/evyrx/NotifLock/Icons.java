package dev.evyrx.NotifLock;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;

/** Simple line icons drawn in code on a 24 x 24 grid, so they take any color without resources. */
final class Icons {
    private Icons() {}

    static final int BACK = 0, ADD = 1, CLOSE = 2, SEARCH = 3, CHECK = 4, CHEVRON = 5, BELL = 6,
            WARNING = 7, GEAR = 8, INFO = 9;

    private static final float DENSITY = Resources.getSystem().getDisplayMetrics().density;

    static Drawable of(int type, int color) {
        return new Icon(type, color, DENSITY);
    }

    private static final class Icon extends Drawable {
        private final int type;
        private final float density;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Icon(int type, int color, float density) {
            this.type = type;
            this.density = density;
            paint.setColor(color);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override
        public int getIntrinsicWidth() {
            return Math.round(24 * density);
        }

        @Override
        public int getIntrinsicHeight() {
            return Math.round(24 * density);
        }

        @Override
        public void draw(Canvas c) {
            float scale = getBounds().width() / 24f;
            c.save();
            c.translate(getBounds().left, getBounds().top);
            c.scale(scale, scale);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2f);
            switch (type) {
                case BACK:
                    c.drawLine(19, 12, 5, 12, paint);
                    c.drawLine(12, 5, 5, 12, paint);
                    c.drawLine(5, 12, 12, 19, paint);
                    break;
                case ADD:
                    c.drawLine(12, 5, 12, 19, paint);
                    c.drawLine(5, 12, 19, 12, paint);
                    break;
                case CLOSE:
                    c.drawLine(6, 6, 18, 18, paint);
                    c.drawLine(18, 6, 6, 18, paint);
                    break;
                case SEARCH:
                    c.drawCircle(10.5f, 10.5f, 6.5f, paint);
                    c.drawLine(15.5f, 15.5f, 20, 20, paint);
                    break;
                case CHECK: {
                    Path p = new Path();
                    p.moveTo(5, 12.5f);
                    p.lineTo(10, 17.5f);
                    p.lineTo(19, 7);
                    c.drawPath(p, paint);
                    break;
                }
                case CHEVRON: {
                    Path p = new Path();
                    p.moveTo(9, 5);
                    p.lineTo(16, 12);
                    p.lineTo(9, 19);
                    c.drawPath(p, paint);
                    break;
                }
                case BELL: {
                    Path p = new Path();
                    p.moveTo(6, 17);
                    p.lineTo(6, 11);
                    p.cubicTo(6, 7.7f, 8.7f, 5, 12, 5);
                    p.cubicTo(15.3f, 5, 18, 7.7f, 18, 11);
                    p.lineTo(18, 17);
                    p.lineTo(20, 19);
                    p.lineTo(4, 19);
                    p.close();
                    c.drawPath(p, paint);
                    c.drawLine(12, 3, 12, 5, paint);
                    c.drawArc(new RectF(9.5f, 19.5f, 14.5f, 24.5f), 0, 180, false, paint);
                    break;
                }
                case WARNING: {
                    Path p = new Path();
                    p.moveTo(12, 4);
                    p.lineTo(21, 20);
                    p.lineTo(3, 20);
                    p.close();
                    c.drawPath(p, paint);
                    c.drawLine(12, 10, 12, 14, paint);
                    paint.setStyle(Paint.Style.FILL);
                    c.drawCircle(12, 17, 1.1f, paint);
                    break;
                }
                case GEAR: {
                    Path p = new Path();
                    for (int i = 0; i < 8; i++) {
                        double center = Math.toRadians(i * 45);
                        double[] angles = {-14, -9, 9, 14};
                        float[] radii = {7.2f, 9.6f, 9.6f, 7.2f};
                        for (int k = 0; k < 4; k++) {
                            double a = center + Math.toRadians(angles[k]);
                            float x = 12 + (float) (radii[k] * Math.cos(a));
                            float y = 12 + (float) (radii[k] * Math.sin(a));
                            if (i == 0 && k == 0) p.moveTo(x, y); else p.lineTo(x, y);
                        }
                    }
                    p.close();
                    c.drawPath(p, paint);
                    c.drawCircle(12, 12, 3, paint);
                    break;
                }
                case INFO:
                    c.drawCircle(12, 12, 9, paint);
                    c.drawLine(12, 11, 12, 16, paint);
                    paint.setStyle(Paint.Style.FILL);
                    c.drawCircle(12, 7.8f, 1.2f, paint);
                    break;
                default:
                    break;
            }
            c.restore();
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter filter) {
            paint.setColorFilter(filter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
