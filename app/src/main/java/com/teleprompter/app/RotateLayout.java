package com.teleprompter.app;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/** Menampilkan satu anak yang diputar 0, 90, 180, atau 270 derajat. */
public class RotateLayout extends ViewGroup {
    private int angle;

    public RotateLayout(Context context) {
        super(context);
    }

    public void setAngle(int degrees) {
        angle = degrees;
        requestLayout();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int height = MeasureSpec.getSize(heightSpec);
        boolean sideways = angle % 180 != 0;
        getChildAt(0).measure(
                MeasureSpec.makeMeasureSpec(sideways ? height : width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(sideways ? width : height, MeasureSpec.EXACTLY));
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        View child = getChildAt(0);
        int w = child.getMeasuredWidth();
        int h = child.getMeasuredHeight();
        int left = (r - l - w) / 2;
        int top = (b - t - h) / 2;
        child.layout(left, top, left + w, top + h);
        child.setRotation(angle);
    }
}
