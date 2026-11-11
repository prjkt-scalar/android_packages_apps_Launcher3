/*
 * Copyright (C) 2026 Fakhri Adi Saputra
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.android.launcher3.allapps;

import static com.android.launcher3.util.Executors.MAIN_EXECUTOR;
import static com.android.launcher3.util.Executors.UI_HELPER_EXECUTOR;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.app.animation.Interpolators;
import com.android.launcher3.LauncherPrefChangeListener;
import com.android.launcher3.LauncherPrefs;
import com.android.launcher3.R;
import com.android.launcher3.Utilities;
import com.android.launcher3.model.data.AppInfo;
import com.android.launcher3.views.ActivityContext;

import java.util.Collections;
import java.util.List;

/** The drawer tabs (see {@link DrawerTabs}) as a scrolling row above the search bar. */
public class DrawerTabsRowView extends HorizontalScrollView
        implements AllAppsStore.OnUpdateListener, LauncherPrefChangeListener {

    private static final int SWITCH_DURATION_MS = 200;
    private static final float UNSELECTED_ALPHA = 0.64f;

    private final ActivityContext mActivityContext;
    private final LinearLayout mRow;
    private final Paint mIndicatorPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int mIndicatorHeight;
    private final int mTabPadding;

    @Nullable
    private ActivityAllAppsContainerView<?> mAppsView;
    private List<DrawerTabs.Tab> mTabs = Collections.emptyList();
    private int mSelected;
    // Drops the tabs of an older app list once a newer one is being sorted
    private int mGeneration;
    private float mIndicatorLeft;
    private float mIndicatorRight;
    @Nullable
    private ValueAnimator mIndicatorAnimator;

    public DrawerTabsRowView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        mActivityContext = ActivityContext.lookupContext(context);
        mIndicatorHeight = getResources().getDimensionPixelSize(
                R.dimen.drawer_tabs_indicator_height);
        mTabPadding = getResources().getDimensionPixelSize(R.dimen.drawer_tabs_padding);
        mIndicatorPaint.setColor(context.getColor(Utilities.isDarkTheme(context)
                ? android.R.color.system_accent1_200 : android.R.color.system_accent1_600));
        mRow = new LinearLayout(context);
        addView(mRow, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT));
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        mAppsView = mActivityContext.getAppsView();
        if (mAppsView == null) {
            return;
        }
        mAppsView.getAppsStore().addUpdateListener(this);
        LauncherPrefs.get(getContext()).addListener(this, LauncherPrefs.DRAWER_TABS);
        reload();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        mGeneration++;
        if (mIndicatorAnimator != null) {
            mIndicatorAnimator.cancel();
        }
        if (mAppsView == null) {
            return;
        }
        mAppsView.getAppsStore().removeUpdateListener(this);
        LauncherPrefs.get(getContext()).removeListener(this, LauncherPrefs.DRAWER_TABS);
        mAppsView = null;
    }

    @Override
    public void onAppsUpdated() {
        reload();
    }

    @Override
    public void onPrefChanged(String key) {
        if (LauncherPrefs.DRAWER_TABS.getSharedPrefKey().equals(key)) {
            reload();
        }
    }

    private void reload() {
        if (mAppsView == null) {
            return;
        }
        final int generation = ++mGeneration;
        if (!LauncherPrefs.get(getContext()).get(LauncherPrefs.DRAWER_TABS)) {
            applyTabs(Collections.emptyList());
            return;
        }
        final Context context = getContext();
        final AppInfo[] apps = mAppsView.getAppsStore().getApps();
        UI_HELPER_EXECUTOR.execute(() -> {
            List<DrawerTabs.Tab> tabs = DrawerTabs.build(context, apps);
            MAIN_EXECUTOR.execute(() -> {
                if (generation == mGeneration) {
                    applyTabs(tabs);
                }
            });
        });
    }

    private void applyTabs(List<DrawerTabs.Tab> tabs) {
        if (tabs.equals(mTabs)) {
            return;
        }
        int selectedTitle = mSelected < mTabs.size() ? mTabs.get(mSelected).title : 0;
        mTabs = tabs;
        mSelected = 0;
        mRow.removeAllViews();
        for (int i = 0; i < tabs.size(); i++) {
            if (tabs.get(i).title == selectedTitle) {
                mSelected = i;
            }
            mRow.addView(createTab(tabs.get(i), i));
        }
        updateSelection();
        applyFilter();
        if (mAppsView != null) {
            mAppsView.requestLayout();
        }
    }

    private TextView createTab(DrawerTabs.Tab tab, int index) {
        TextView view = new TextView(getContext());
        view.setText(tab.title);
        view.setSingleLine(true);
        view.setGravity(Gravity.CENTER);
        view.setTypeface(Typeface.create(view.getTypeface(), 500, false));
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        view.setTextColor(AllAppsGlassColors.getTextColor(getContext()));
        view.setPadding(mTabPadding, 0, mTabPadding, 0);
        view.setLayoutParams(new LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT));
        view.setOnClickListener(v -> select(index));
        return view;
    }

    /** Whether there is more than one tab to pick from. */
    boolean hasTabs() {
        return mTabs.size() > 1;
    }

    /** Goes back to All, for the next time the drawer opens. */
    void reset() {
        if (mSelected != 0) {
            mSelected = 0;
            updateSelection();
            applyFilter();
        }
        scrollTo(0, 0);
    }

    private void select(int index) {
        if (index < 0 || index >= mTabs.size() || index == mSelected || mAppsView == null) {
            return;
        }
        mSelected = index;
        updateSelection();
        View tab = mRow.getChildAt(index);
        smoothScrollTo(getPaddingLeft() + tab.getLeft() + (tab.getWidth() - getWidth()) / 2, 0);
        applyFilter();
        AllAppsRecyclerView list = mAppsView.getActiveRecyclerView();
        if (list != null) {
            list.scrollToTop();
        }
    }

    private void applyFilter() {
        if (mAppsView != null) {
            mAppsView.setDrawerTabFilter(
                    mSelected < mTabs.size() ? mTabs.get(mSelected).filter : null);
        }
    }

    private void updateSelection() {
        for (int i = 0; i < mRow.getChildCount(); i++) {
            View tab = mRow.getChildAt(i);
            tab.setSelected(i == mSelected);
            tab.setAlpha(i == mSelected ? 1f : UNSELECTED_ALPHA);
        }
        if (mIndicatorAnimator != null) {
            mIndicatorAnimator.cancel();
            mIndicatorAnimator = null;
        }
        View tab = mRow.getChildAt(mSelected);
        if (tab == null || !tab.isLaidOut() || !isShown()) {
            placeIndicator();
            return;
        }
        final float fromLeft = mIndicatorLeft;
        final float fromRight = mIndicatorRight;
        mIndicatorAnimator = ValueAnimator.ofFloat(0f, 1f).setDuration(SWITCH_DURATION_MS);
        mIndicatorAnimator.setInterpolator(Interpolators.EMPHASIZED_DECELERATE);
        mIndicatorAnimator.addUpdateListener(animator -> {
            float fraction = animator.getAnimatedFraction();
            mIndicatorLeft = Utilities.mapRange(fraction, fromLeft, tab.getLeft() + mTabPadding);
            mIndicatorRight = Utilities.mapRange(fraction, fromRight,
                    tab.getRight() - mTabPadding);
            invalidate();
        });
        mIndicatorAnimator.start();
    }

    private void placeIndicator() {
        View tab = mRow.getChildAt(mSelected);
        mIndicatorLeft = tab == null ? 0 : tab.getLeft() + mTabPadding;
        mIndicatorRight = tab == null ? 0 : tab.getRight() - mTabPadding;
        invalidate();
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        if (mIndicatorAnimator == null || !mIndicatorAnimator.isRunning()) {
            placeIndicator();
        }
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        super.dispatchDraw(canvas);
        if (mIndicatorRight > mIndicatorLeft) {
            float left = mRow.getLeft();
            float bottom = getHeight() - mIndicatorHeight;
            canvas.drawRoundRect(left + mIndicatorLeft, bottom - mIndicatorHeight,
                    left + mIndicatorRight, bottom, mIndicatorHeight, mIndicatorHeight,
                    mIndicatorPaint);
        }
    }
}
