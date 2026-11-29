package com.exefuer.lunchface;

import android.content.Context;
import android.graphics.Color;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.dudu.wearlauncher.model.WatchFace;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 一个最小的 Lunch 表盘：黑底 + 大号时间 + 日期 + 电量。
 *
 * 关键点（与 Lunch 的表盘约定一致）：
 * - 必须有一个 `public WatchFaceImpl(Context)` 构造方法；
 * - 继承 `com.dudu.wearlauncher.model.WatchFace`（FrameLayout）；
 * - Manifest 里放一个带 `com.dudu.wearlauncher.WATCHFACE` intent-filter 的占位 Activity；
 * - `res/xml/watchface_config.xml` 描述名称、预览图、实现类。
 */
public class WatchFaceImpl extends WatchFace {

    private TextView timeView;
    private TextView dateView;
    private TextView batteryView;
    private SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm", Locale.getDefault());
    private SimpleDateFormat dateFormat = new SimpleDateFormat("M月d日 EEEE", Locale.getDefault());

    public WatchFaceImpl(Context context) {
        super(context);
    }

    @Override
    public void initView() {
        setBackgroundColor(Color.BLACK);

        LinearLayout column = new LinearLayout(getContext());
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER);
        column.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        timeView = new TextView(getContext());
        timeView.setTextColor(Color.WHITE);
        timeView.setTextSize(48f);
        timeView.setGravity(Gravity.CENTER);

        dateView = new TextView(getContext());
        dateView.setTextColor(0xFFAAAAAA);
        dateView.setTextSize(14f);
        dateView.setGravity(Gravity.CENTER);

        batteryView = new TextView(getContext());
        batteryView.setTextColor(0xFF7BE0C0);
        batteryView.setTextSize(13f);
        batteryView.setGravity(Gravity.CENTER);

        column.addView(timeView);
        column.addView(dateView);
        column.addView(batteryView);
        addView(column);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        // 构造阶段（super 调用 initView）时子类字段还没初始化，所以刷新放在这里
        updateTime();
    }

    @Override
    public void updateTime() {
        Date now = new Date();
        timeView.setText(timeFormat.format(now));
        dateView.setText(dateFormat.format(now));
    }

    @Override
    public void updateBattery(int percent, int batteryStatus) {
        batteryView.setText(percent + "%");
    }

    @Override
    public void onWatchfaceVisibilityChanged(boolean isVisible) {
        // 可见时才需要刷新；不可见可以停掉自己的动画/定时器
    }
}
