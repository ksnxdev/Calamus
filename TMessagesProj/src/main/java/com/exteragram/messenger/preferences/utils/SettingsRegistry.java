package com.exteragram.messenger.preferences.utils;

import android.net.Uri;
import android.text.TextUtils;

import com.exteragram.messenger.preferences.BasePreferencesActivity;

import org.telegram.ui.Components.UItem;

public final class SettingsRegistry {
    private static final SettingsRegistry INSTANCE = new SettingsRegistry();

    private SettingsRegistry() {}

    public static SettingsRegistry getInstance() {
        return INSTANCE;
    }

    public String getFirstSettingLink(Class<?> fragmentClass, UItem item) {
        if (!BasePreferencesActivity.class.isAssignableFrom(fragmentClass) || TextUtils.isEmpty(item.slug)) {
            return null;
        }
        return "https://t.me/exteraSettings?s=" + Uri.encode(item.slug);
    }
}
