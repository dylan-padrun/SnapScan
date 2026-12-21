package de.privat.fotopdf;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import android.widget.ImageView;

final class ZoomView extends ImageView {
    private final ScaleGestureDetector pinch;
    private final GestureDetector gestures;
    private float zoom = 1, x, y;

    interface Pager { void turn(int delta); }
    private Pager pager;
    private boolean multiTouch;

    void setPager(Pager pager) { this.pager=pager; }

    ZoomView(Context context) {
        super(context);
        setScaleType(ScaleType.FIT_CENTER);
        setContentDescription(context.getString(R.string.zoom_hint));
        pinch = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) {
                scaleAt(zoom * d.getScaleFactor(), d.getFocusX(), d.getFocusY());
                return true;
            }
        });
        gestures = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onFling(MotionEvent a, MotionEvent b,float vx,float vy) {
                if (pager==null || multiTouch || zoom>1 || a==null || Math.abs(vx)<=Math.abs(vy)
                    || Math.abs(a.getX()-b.getX())<getWidth()*.12f) return false;
                pager.turn(vx<0?1:-1);
                return true;
            }
            @Override public boolean onDoubleTap(MotionEvent e) {
                scaleAt(zoom > 1 ? 1 : 2.5f, e.getX(), e.getY());
                return true;
            }
            @Override public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) {
                if (!pinch.isInProgress()) {
                    x -= dx;
                    y -= dy;
                    constrain();
                }
                return true;
            }
        });
    }

    private void scaleAt(float value, float focusX, float focusY) {
        float target = Math.max(1, Math.min(6, value));
        x = focusX - (focusX - x) * target / zoom;
        y = focusY - (focusY - y) * target / zoom;
        zoom = target;
        constrain();
    }

    private void constrain() {
        x = Math.min(0, Math.max(getWidth() * (1 - zoom), x));
        y = Math.min(0, Math.max(getHeight() * (1 - zoom), y));
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        canvas.save();
        canvas.translate(x, y);
        canvas.scale(zoom, zoom);
        super.onDraw(canvas);
        canvas.restore();
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked()==MotionEvent.ACTION_DOWN) multiTouch=false;
        if (event.getPointerCount()>1) multiTouch=true;
        pinch.onTouchEvent(event);
        gestures.onTouchEvent(event);
        return true;
    }
}
