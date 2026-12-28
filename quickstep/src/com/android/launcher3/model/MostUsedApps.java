/*
 * Copyright (C) 2026 Project Scalar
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
package com.android.launcher3.model;

import static android.text.format.DateUtils.MINUTE_IN_MILLIS;
import static android.text.format.DateUtils.WEEK_IN_MILLIS;

import android.app.prediction.AppTarget;
import android.app.prediction.AppTargetId;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.os.Process;
import android.os.SystemClock;

import androidx.annotation.WorkerThread;

import com.android.launcher3.model.data.AppInfo;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Picks the apps opened most often in the last week. */
class MostUsedApps {

    private static final long QUERY_INTERVAL = 30 * MINUTE_IN_MILLIS;

    private final UsageStatsManager mUsageStatsManager;

    private Map<String, UsageStats> mStats = Map.of();
    private long mLastQueryTime;
    private boolean mHasEnough;

    MostUsedApps(Context context) {
        mUsageStatsManager = context.getSystemService(UsageStatsManager.class);
    }

    /** Returns up to count apps, the most used first. */
    @WorkerThread
    List<AppTarget> getTargets(List<AppInfo> apps, int count) {
        updateStats();
        final Set<String> packages = new HashSet<>();
        final List<AppTarget> targets = new ArrayList<>();
        apps.stream()
                .filter(app -> Process.myUserHandle().equals(app.user))
                .filter(app -> getLaunchCount(app) > 0)
                .sorted(Comparator.comparingInt(this::getLaunchCount).reversed())
                .filter(app -> packages.add(app.getTargetPackage()))
                .limit(count)
                .forEach(app -> targets.add(createTarget(app)));
        mHasEnough = targets.size() == count;
        return targets;
    }

    private void updateStats() {
        final long now = SystemClock.elapsedRealtime();
        // Keep looking on a new phone, to fill the row as apps get used
        if (mHasEnough && now - mLastQueryTime < QUERY_INTERVAL) {
            return;
        }
        final long endTime = System.currentTimeMillis();
        mStats = mUsageStatsManager.queryAndAggregateUsageStats(endTime - WEEK_IN_MILLIS, endTime);
        mLastQueryTime = now;
    }

    private int getLaunchCount(AppInfo app) {
        final UsageStats stats = mStats.get(app.getTargetPackage());
        return stats != null ? stats.getAppLaunchCount() : 0;
    }

    private static AppTarget createTarget(AppInfo app) {
        return new AppTarget.Builder(new AppTargetId(app.componentName.flattenToShortString()),
                app.componentName.getPackageName(), app.user)
                .setClassName(app.componentName.getClassName())
                .build();
    }
}
