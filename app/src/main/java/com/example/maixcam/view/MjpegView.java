package com.example.maixcam.view;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;

public class MjpegView extends View {
    private Bitmap currentBitmap;
    private final Paint paint = new Paint();
    private Matrix matrix = new Matrix();
    private int videoWidth = 0;
    private int videoHeight = 0;
    private ScaleType scaleType = ScaleType.CENTER_INSIDE;

    public enum ScaleType {
        CENTER_INSIDE,   // 等比缩放，完整显示，不裁剪
        CENTER_CROP,     // 等比缩放，填满，可能裁剪
        FIT_XY           // 拉伸填满
    }

    public MjpegView(Context context) {
        super(context);
        init();
    }

    public MjpegView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        paint.setFilterBitmap(true);
        paint.setDither(true);
    }

    public void setScaleType(ScaleType scaleType) {
        this.scaleType = scaleType;
        requestLayout();
    }

    public void setFrame(byte[] jpegData) {
        Bitmap bitmap = BitmapFactory.decodeByteArray(jpegData, 0, jpegData.length);
        if (bitmap != null) {
            currentBitmap = bitmap;
            videoWidth = bitmap.getWidth();
            videoHeight = bitmap.getHeight();
            invalidate();
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int height = MeasureSpec.getSize(heightMeasureSpec);
        if (videoWidth > 0 && videoHeight > 0) {
            if (scaleType == ScaleType.CENTER_INSIDE) {
                float scale = Math.min((float) width / videoWidth, (float) height / videoHeight);
                int scaledWidth = (int) (videoWidth * scale);
                int scaledHeight = (int) (videoHeight * scale);
                setMeasuredDimension(scaledWidth, scaledHeight);
            } else {
                setMeasuredDimension(width, height);
            }
        } else {
            setMeasuredDimension(width, height);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (currentBitmap == null) return;

        int viewWidth = getWidth();
        int viewHeight = getHeight();

        matrix.reset();
        float scale;
        float dx = 0, dy = 0;

        switch (scaleType) {
            case CENTER_INSIDE:
                scale = Math.min((float) viewWidth / videoWidth, (float) viewHeight / videoHeight);
                dx = (viewWidth - videoWidth * scale) * 0.5f;
                dy = (viewHeight - videoHeight * scale) * 0.5f;
                matrix.setScale(scale, scale);
                matrix.postTranslate(dx, dy);
                break;
            case CENTER_CROP:
                scale = Math.max((float) viewWidth / videoWidth, (float) viewHeight / videoHeight);
                dx = (viewWidth - videoWidth * scale) * 0.5f;
                dy = (viewHeight - videoHeight * scale) * 0.5f;
                matrix.setScale(scale, scale);
                matrix.postTranslate(dx, dy);
                break;
            case FIT_XY:
                matrix.setScale((float) viewWidth / videoWidth, (float) viewHeight / videoHeight);
                break;
        }

        canvas.drawBitmap(currentBitmap, matrix, paint);
    }
}