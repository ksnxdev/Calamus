package com.exteragram.messenger.utils.text;

import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.view.View;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.URLSpanNoUnderline;
import org.telegram.ui.LaunchActivity;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class LocaleUtils {
    private static final Pattern USERNAME = Pattern.compile("(?<![A-Za-z0-9_])@([A-Za-z0-9_]{1,32})(?![A-Za-z0-9_])");

    private LocaleUtils() {}

    public static CharSequence formatWithUsernames(CharSequence text, BaseFragment fragment) {
        if (text == null || fragment == null) return text;
        SpannableStringBuilder formatted = new SpannableStringBuilder(text);
        Matcher matcher = USERNAME.matcher(text);
        while (matcher.find()) {
            String username = matcher.group(1);
            formatted.setSpan(new URLSpanNoUnderline("@" + username) {
                @Override
                public void onClick(View view) {
                    if (fragment.getParentActivity() != null) {
                        fragment.getMessagesController().openByUserName(username, fragment, 1);
                    }
                }
            }, matcher.start(), matcher.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return formatted;
    }

    public static CharSequence fullyFormatText(CharSequence text) {
        return text == null ? null : AndroidUtilities.replaceTags(formatWithUsernames(text, LaunchActivity.getSafeLastFragment()));
    }
}
