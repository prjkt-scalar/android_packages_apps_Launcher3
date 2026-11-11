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

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.res.Resources;

import androidx.annotation.ArrayRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.WorkerThread;

import com.android.launcher3.R;
import com.android.launcher3.model.data.AppInfo;
import com.android.launcher3.model.data.ItemInfo;
import com.android.launcher3.util.ApplicationInfoWrapper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

/** The tabs of the app drawer: All, then one per category that has apps. */
final class DrawerTabs {

    private static final int[] CATEGORIES = {
            R.string.drawer_tab_social,
            R.string.drawer_tab_finance,
            R.string.drawer_tab_ai,
            R.string.drawer_tab_games,
            R.string.drawer_tab_media,
            R.string.drawer_tab_tools,
            R.string.drawer_tab_others,
    };

    private DrawerTabs() {}

    /** One tab; {@link #packages} and {@link #filter} are null for All. */
    static final class Tab {
        @StringRes final int title;
        @Nullable final Set<String> packages;
        @Nullable final Predicate<ItemInfo> filter;

        Tab(@StringRes int title, @Nullable Set<String> packages) {
            this.title = title;
            this.packages = packages;
            this.filter = packages == null
                    ? null : info -> packages.contains(info.getTargetPackage());
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Tab other && title == other.title
                    && Objects.equals(packages, other.packages);
        }

        @Override
        public int hashCode() {
            return Objects.hash(title, packages);
        }
    }

    @WorkerThread
    @NonNull
    static List<Tab> build(Context context, AppInfo[] apps) {
        Map<String, Integer> known = new HashMap<>();
        addKnown(context, known, R.array.config_drawerSocialPackages, R.string.drawer_tab_social);
        addKnown(context, known, R.array.config_drawerFinancePackages,
                R.string.drawer_tab_finance);
        addKnown(context, known, R.array.config_drawerAiPackages, R.string.drawer_tab_ai);

        Map<Integer, Set<String>> packages = new HashMap<>();
        Set<String> seen = new HashSet<>();
        for (AppInfo app : apps) {
            String packageName = app.getTargetPackage();
            if (packageName == null || !seen.add(packageName)) {
                continue;
            }
            Integer category = known.get(packageName);
            if (category == null) {
                category = getCategory(
                        new ApplicationInfoWrapper(context, packageName, app.user).getInfo());
            }
            packages.computeIfAbsent(category, key -> new HashSet<>()).add(packageName);
        }

        List<Tab> tabs = new ArrayList<>();
        tabs.add(new Tab(R.string.drawer_tab_all, null));
        for (int category : CATEGORIES) {
            if (packages.containsKey(category)) {
                tabs.add(new Tab(category, packages.get(category)));
            }
        }
        return tabs;
    }

    private static void addKnown(Context context, Map<String, Integer> known,
            @ArrayRes int packages, @StringRes int category) {
        Resources res = context.getResources();
        Arrays.stream(res.getStringArray(packages)).forEach(name -> known.put(name, category));
    }

    @StringRes
    private static int getCategory(@Nullable ApplicationInfo info) {
        if (info == null) {
            return R.string.drawer_tab_others;
        }
        switch (info.category) {
            case ApplicationInfo.CATEGORY_SOCIAL:
                return R.string.drawer_tab_social;
            case ApplicationInfo.CATEGORY_GAME:
                return R.string.drawer_tab_games;
            case ApplicationInfo.CATEGORY_AUDIO:
            case ApplicationInfo.CATEGORY_VIDEO:
            case ApplicationInfo.CATEGORY_IMAGE:
                return R.string.drawer_tab_media;
            case ApplicationInfo.CATEGORY_PRODUCTIVITY:
            case ApplicationInfo.CATEGORY_MAPS:
            case ApplicationInfo.CATEGORY_ACCESSIBILITY:
                return R.string.drawer_tab_tools;
            default:
                return (info.flags & ApplicationInfo.FLAG_SYSTEM) != 0
                        ? R.string.drawer_tab_tools : R.string.drawer_tab_others;
        }
    }
}
