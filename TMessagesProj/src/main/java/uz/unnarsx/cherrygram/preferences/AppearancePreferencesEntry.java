/**
 * This is the source code of Cherrygram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 * Please, be respectful and credit the original author if you use this code.
 *
 * Copyright github.com/arsLan4k1390, 2022-2026.
 */

package uz.unnarsx.cherrygram.preferences;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.Components.ColorPicker;
import uz.ksnxdev.calamus.CalamusConfig;
import org.telegram.ui.Components.IconBackgroundColors;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.SeekBarView;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.SettingsActivity;

import java.util.ArrayList;

import kotlin.Pair;
import uz.unnarsx.cherrygram.core.configs.CherrygramAppearanceConfig;
import uz.unnarsx.cherrygram.core.firebase.FirebaseAnalyticsHelper;
import uz.unnarsx.cherrygram.core.helpers.DeeplinkHelper;
import uz.unnarsx.cherrygram.helpers.ui.PopupHelper;
import uz.unnarsx.cherrygram.preferences.helpers.SettingsHelper;
import uz.unnarsx.cherrygram.preferences.helpers.TelegramSettingsHelper;

public class AppearancePreferencesEntry extends BaseCGPreferencesEntry {

    private final int centerTitleRow = 1;
    private final int hideSearchBar = 2;
    private final int snowflakesRow = 3;

    private final int iconPackRow = 4;
    private final int switchCheckmarksRow = 5;
    private final int disableDividersRow = 6;

    private final int foldersRow = 7;
    private final int bottomTabsRow = 8;
    private final int messagesAndProfilesRow = 9;
    private final int translucentElementsRow = 10;
    private final int systemColorRow = 11;
    private final int appColorRow = 12;
    private final int navigationLabelsRow = 13;
    private NavigationSizeSlider navigationSizeSlider;
    private NavigationSizeSlider glassBubbleSizeSlider;
    private uz.ksnxdev.calamus.CalamusStyleChooser styleChooser;

    @Override
    public void clearViews() {
        styleChooser = null;
        navigationSizeSlider = null;
        glassBubbleSizeSlider = null;
        super.clearViews();
    }

    @Override
    protected CharSequence getTitle() {
        FirebaseAnalyticsHelper.INSTANCE.trackEventWithEmptyBundle("appearance_preferences_screen");
        return getString(R.string.AP_Header_Appearance);
    }

    @Override
    protected String getKey() {
        return DeeplinkHelper.DeepLinksRepo.CG_Appearance;
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        if (getContext() != null) {
            if (styleChooser == null || styleChooser.getContext() != getContext()) {
                styleChooser = new uz.ksnxdev.calamus.CalamusStyleChooser(getContext(), getResourceProvider(), material -> {
                    CalamusConfig.INSTANCE.setMaterial3(material);
                    org.telegram.utils.glass.GlassEngine.getCurrentGlassSettings();
                    Theme.refreshThemeColors();
                    if (getParentLayout() != null) {
                        getParentLayout().rebuildAllFragmentViews(true, true);
                    } else {
                        updateRows(false);
                    }
                });
            }
            styleChooser.updateSelection();
            items.add(UItem.asCustom(styleChooser).setTransparent(true));
            items.add(UItem.asShadow(null));
        }
        items.add(UItem.asHeader(getString(R.string.CalamusAppColor)));
        items.add(SettingsHelper.asSwitchCG(systemColorRow, getString(R.string.CalamusUseSystemColor))
                .setChecked(CalamusConfig.INSTANCE.getUseSystemColor()).slug("useSystemColor"));
        items.add(UItem.asButton(appColorRow, getString(R.string.CalamusAppColor),
                String.format(java.util.Locale.ROOT, "#%06X", CalamusConfig.INSTANCE.getAppColor() & 0xffffff))
                .setEnabled(!CalamusConfig.INSTANCE.getUseSystemColor()).slug("appColor"));
        items.add(UItem.asShadow(null));
        items.add(UItem.asHeader(getString(R.string.AP_Header)));
        items.add(SettingsHelper.asSwitchCG(centerTitleRow, getString(R.string.AP_CenterTitle))
                .setChecked(CherrygramAppearanceConfig.INSTANCE.getCenterTitle())
                .slug("centerTitle")
        );
        items.add(SettingsHelper.asSwitchCG(hideSearchBar, getString(R.string.AP_HideSearchBar))
                .setChecked(CherrygramAppearanceConfig.INSTANCE.getHideSearchFiled())
                .slug("hideSearchBar")
        );
        items.add(SettingsHelper.asSwitchCG(snowflakesRow, getString(R.string.CP_Snowflakes_Header))
                .setChecked(CherrygramAppearanceConfig.INSTANCE.getDrawSnowInActionBar())
                .slug("snowflakes")
        );
        items.add(UItem.asShadow(null));

        items.add(UItem.asHeader(getString(R.string.AP_Header_Appearance)));
        items.add(SettingsHelper.asSwitchCG(navigationLabelsRow, getString(R.string.CalamusNavigationLabels))
                .setChecked(CherrygramAppearanceConfig.INSTANCE.getShowMainTabsTitle()).slug("navigationLabels"));
        if (getContext() != null) {
            if (navigationSizeSlider == null) {
                navigationSizeSlider = new NavigationSizeSlider(getContext(), false);
            }
            navigationSizeSlider.refreshValue();
            items.add(UItem.asCustom(navigationSizeSlider, LayoutHelper.WRAP_CONTENT).slug("navigationSize"));
            if (CalamusConfig.INSTANCE.getLiquidGlass()) {
                if (glassBubbleSizeSlider == null) {
                    glassBubbleSizeSlider = new NavigationSizeSlider(getContext(), true);
                }
                glassBubbleSizeSlider.refreshValue();
                items.add(UItem.asCustom(glassBubbleSizeSlider, LayoutHelper.WRAP_CONTENT).slug("glassBubbleSize"));
            }
        }
        if (CalamusConfig.INSTANCE.getMaterial3()) items.add(SettingsHelper.asSwitchCG(translucentElementsRow,
                getString(R.string.CG_TranslucentElements), getString(R.string.CG_TranslucentElementsDesc))
                .setChecked(uz.ksnxdev.calamus.CalamusConfig.INSTANCE.getTranslucentElements())
                .slug("translucentElements"));
        items.add(UItem.asButton(iconPackRow, getString(R.string.AP_IconReplacements), getIconPackValueText()));
        items.add(SettingsHelper.asSwitchCG(switchCheckmarksRow, getString(R.string.CalamusSwitchCheckmarks))
                .setChecked(CalamusConfig.INSTANCE.getSwitchCheckmarks())
                .slug("switchCheckmarks")
        );
        items.add(SettingsHelper.asSwitchCG(disableDividersRow, getString(R.string.AP_DisableDividers))
                .setChecked(CherrygramAppearanceConfig.INSTANCE.getDisableDividers())
                .slug("dividers")
        );
        items.add(UItem.asShadow(null));

        items.add(UItem.asHeader(getString(R.string.LocalMiscellaneousCache)));
        items.add(
                SettingsActivity.SettingCell.Factory.of(
                        foldersRow,
                        IconBackgroundColors.BLUE_ALT.top, IconBackgroundColors.BLUE_ALT.bottom,
                        R.drawable.settings_folders_filled_solar,
                        getString(R.string.CP_Filters_Header),
                        getString(R.string.CGP_Folders_Desc),
                        true
                )
                .slug(DeeplinkHelper.DeepLinksRepo.CG_Folders)
        );
        items.add(
                SettingsActivity.SettingCell.Factory.of(
                        bottomTabsRow,
                        IconBackgroundColors.ORANGE_DEEP.top, IconBackgroundColors.ORANGE_DEEP.bottom,
                        R.drawable.settings_reorder_filled_solar,
                        getString(R.string.CP_MainTabs_Header),
                        getString(R.string.CGP_BottomTabs_Desc),
                        true
                )
                .slug(DeeplinkHelper.DeepLinksRepo.CG_Tabs)
        );
        Pair<Integer, Integer> colors = TelegramSettingsHelper.Helper.INSTANCE.getProfileButtonColor(getUserConfig().getCurrentUser(), true);
        items.add(
                SettingsActivity.SettingCell.Factory.of(
                        messagesAndProfilesRow,
                        Theme.isCurrentThemeDay() ? colors.getSecond() : colors.getFirst(),
                        Theme.isCurrentThemeDay() ? colors.getFirst() : colors.getSecond(),
                        R.drawable.settings_customize_filled_solar,
                        getString(R.string.CP_ProfileReplyBackground),
                        getString(R.string.CGP_MessagesProfiles_Desc),
                        true
                )
                .slug(DeeplinkHelper.DeepLinksRepo.CG_Messages_And_Profiles)
        );
        items.add(UItem.asShadow(null));
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == navigationLabelsRow) {
            CherrygramAppearanceConfig.INSTANCE.setShowMainTabsTitle(!CherrygramAppearanceConfig.INSTANCE.getShowMainTabsTitle());
            SettingsHelper.updateCheckState(view, CherrygramAppearanceConfig.INSTANCE.getShowMainTabsTitle());
            getParentLayout().rebuildAllFragmentViews(true, true);
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.cgTabsUpdated);
            updateRows(false);
        } else if (item.id == systemColorRow) {
            CalamusConfig.INSTANCE.setUseSystemColor(!CalamusConfig.INSTANCE.getUseSystemColor());
            refreshColors();
        } else if (item.id == appColorRow) {
            if (!CalamusConfig.INSTANCE.getUseSystemColor()) showAppColorPicker();
        } else if (item.id == translucentElementsRow) {
            uz.ksnxdev.calamus.CalamusConfig.INSTANCE.setTranslucentElements(
                    !uz.ksnxdev.calamus.CalamusConfig.INSTANCE.getTranslucentElements());
            SettingsHelper.updateCheckState(view, uz.ksnxdev.calamus.CalamusConfig.INSTANCE.getTranslucentElements());
            getParentLayout().rebuildAllFragmentViews(true, true);
        } else if (item.id == centerTitleRow) {
            CherrygramAppearanceConfig.INSTANCE.setCenterTitle(!CherrygramAppearanceConfig.INSTANCE.getCenterTitle());
            SettingsHelper.updateCheckState(view, CherrygramAppearanceConfig.INSTANCE.getCenterTitle());

            getParentLayout().rebuildAllFragmentViews(true, true);
        } else  if (item.id == hideSearchBar) {
            CherrygramAppearanceConfig.INSTANCE.setHideSearchFiled(!CherrygramAppearanceConfig.INSTANCE.getHideSearchFiled());
            SettingsHelper.updateCheckState(view, CherrygramAppearanceConfig.INSTANCE.getHideSearchFiled());

            getNotificationCenter().postNotificationName(NotificationCenter.cgUpdateSearchFiledVisibility);
        } else if (item.id == snowflakesRow) {
            CherrygramAppearanceConfig.INSTANCE.setDrawSnowInActionBar(!CherrygramAppearanceConfig.INSTANCE.getDrawSnowInActionBar());
            SettingsHelper.updateCheckState(view, CherrygramAppearanceConfig.INSTANCE.getDrawSnowInActionBar());

            showRestartBulletin();
        } else if (item.id == iconPackRow) {
            ArrayList<String> configStringKeys = new ArrayList<>();
            ArrayList<Integer> configValues = new ArrayList<>();

            configStringKeys.add(getString(R.string.Default));
            configValues.add(CherrygramAppearanceConfig.ICON_REPLACE_NONE);

            configStringKeys.add(getString(R.string.AP_IconReplacement_Solar));
            configValues.add(CherrygramAppearanceConfig.ICON_REPLACE_SOLAR);

            PopupHelper.show(configStringKeys, getString(R.string.AP_IconReplacements), configValues.indexOf(CherrygramAppearanceConfig.INSTANCE.getIconReplacement()), getContext(), i -> {
                CherrygramAppearanceConfig.INSTANCE.setIconReplacement(configValues.get(i));
                SettingsHelper.updateButtonValue(view, getIconPackValueText());

                if (getParentActivity() instanceof LaunchActivity) {
                    ((LaunchActivity) getParentActivity()).reloadResources();
                }
                Theme.reloadAllResources(getContext() != null ? getContext() : ApplicationLoader.applicationContext);

                getParentLayout().rebuildAllFragmentViews(false, false);
            });
        } else if (item.id == switchCheckmarksRow) {
            CalamusConfig.INSTANCE.setSwitchCheckmarks(!CalamusConfig.INSTANCE.getSwitchCheckmarks());
            SettingsHelper.updateCheckState(view, CalamusConfig.INSTANCE.getSwitchCheckmarks());

            updateRows(true);
        } else if (item.id == disableDividersRow) {
            CherrygramAppearanceConfig.INSTANCE.setDisableDividers(!CherrygramAppearanceConfig.INSTANCE.getDisableDividers());
            SettingsHelper.updateCheckState(view, CherrygramAppearanceConfig.INSTANCE.getDisableDividers());

            Theme.applyCommonTheme();
            updateRows(true);
        } else if (item.id == foldersRow) {
            CherrygramPreferencesNavigator.INSTANCE.createFoldersPrefs(this);
        } else if (item.id == bottomTabsRow) {
            CherrygramPreferencesNavigator.INSTANCE.createTabs(this);
        } else if (item.id == messagesAndProfilesRow) {
            CherrygramPreferencesNavigator.INSTANCE.createMessagesAndProfiles(this);
        }
    }

    private void refreshColors() {
        Theme.refreshThemeColors();
        if (getParentActivity() instanceof org.telegram.ui.LaunchActivity launchActivity) {
            launchActivity.rebuildAllFragments(true);
        } else if (getParentLayout() != null) {
            getParentLayout().rebuildAllFragmentViews(true, true);
        }
        updateRows(false);
    }

    private void showAppColorPicker() {
        if (getParentActivity() == null) return;
        int[] selected = {CalamusConfig.INSTANCE.getAppColor()};
        ColorPicker picker = new ColorPicker(getParentActivity(), false, (color, num, applyNow) -> selected[0] = color) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                super.onMeasure(widthMeasureSpec, View.MeasureSpec.makeMeasureSpec(AndroidUtilities.dp(300), View.MeasureSpec.EXACTLY));
            }
        };
        picker.setColor(selected[0], 0);
        picker.setType(-1, true, 1, 1, false, 0, false);
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity(), getResourceProvider());
        builder.setTitle(getString(R.string.CalamusAppColor));
        builder.setView(picker);
        builder.setPositiveButton(getString(R.string.ApplyTheme), (dialog, which) -> {
            if (CalamusConfig.INSTANCE.getUseSystemColor()) return;
            CalamusConfig.INSTANCE.setAppColor(selected[0] | 0xff000000);
            refreshColors();
        });
        builder.setNegativeButton(getString(R.string.Cancel), null);
        showDialog(builder.create());
    }

    private final class NavigationSizeSlider extends LinearLayout {
        private final boolean bubble;
        private final int minimum;
        private final int maximum;
        private final String title;
        private final TextView valueText;
        private final SeekBarView slider;
        private int displayedValue = -1;

        NavigationSizeSlider(Context context, boolean bubble) {
            super(context);
            this.bubble = bubble;
            minimum = bubble ? 100 : 85;
            maximum = bubble ? 140 : 125;
            title = getString(bubble ? R.string.CalamusGlassBubbleSize : R.string.CalamusNavigationSize);
            setOrientation(VERTICAL);
            setPadding(dp(20), dp(12), dp(20), dp(4));

            LinearLayout labelRow = new LinearLayout(context);
            labelRow.setGravity(Gravity.CENTER_VERTICAL);
            TextView titleView = new TextView(context);
            titleView.setText(title);
            titleView.setTextSize(16);
            ThemeBind.textColor(titleView, Theme.key_windowBackgroundWhiteBlackText, getResourceProvider());
            labelRow.addView(titleView, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

            valueText = new TextView(context);
            valueText.setTextSize(15);
            valueText.setGravity(Gravity.END);
            ThemeBind.textColor(valueText, Theme.key_windowBackgroundWhiteValueText, getResourceProvider());
            valueText.setPadding(dp(12), 0, 0, 0);
            labelRow.addView(valueText, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
            addView(labelRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            slider = new SeekBarView(context, true, getResourceProvider()) {
                private float downX;
                private float downY;

                @Override
                public boolean dispatchTouchEvent(MotionEvent event) {
                    int action = event.getActionMasked();
                    if (action == MotionEvent.ACTION_DOWN) {
                        downX = event.getX();
                        downY = event.getY();
                        getParent().requestDisallowInterceptTouchEvent(true);
                    } else if (action == MotionEvent.ACTION_MOVE && !isDragging()) {
                        float dx = Math.abs(event.getX() - downX);
                        float dy = Math.abs(event.getY() - downY);
                        if (dy > dx && dy > ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
                            getParent().requestDisallowInterceptTouchEvent(false);
                        }
                    }
                    boolean handled = super.dispatchTouchEvent(event);
                    if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) && getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(false);
                    }
                    return handled;
                }
            };
            slider.setLineWidth(4);
            slider.setReportChanges(true);
            slider.setDelegate(new SeekBarView.SeekBarViewDelegate() {
                @Override
                public void onSeekBarDrag(boolean stop, float progress) {
                    int value = Math.max(minimum, Math.min(maximum, Math.round(minimum + progress * (maximum - minimum))));
                    showValue(value);
                    if (stop && value != savedValue()) {
                        if (bubble) CalamusConfig.INSTANCE.setGlassBubbleScale(value);
                        else CalamusConfig.INSTANCE.setNavigationScale(value);
                        if (getParentLayout() != null) getParentLayout().rebuildAllFragmentViews(false, false);
                    }
                }

                @Override
                public void onSeekBarPressed(boolean pressed) {
                    if (!pressed) refreshValue();
                }

                @Override
                public CharSequence getContentDescription() {
                    return title + ", " + displayedValue + "%";
                }

                @Override
                public int getStepsCount() {
                    return maximum - minimum;
                }
            });
            addView(slider, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 44));
            refreshValue();
        }

        private int savedValue() {
            return bubble ? CalamusConfig.INSTANCE.getGlassBubbleScale() : CalamusConfig.INSTANCE.getNavigationScale();
        }

        private void showValue(int value) {
            if (displayedValue != value) {
                displayedValue = value;
                valueText.setText(value + "%");
            }
        }

        private void refreshValue() {
            int value = savedValue();
            showValue(value);
            slider.setProgress((value - minimum) / (float) (maximum - minimum));
        }
    }

    private String getIconPackValueText()  {
        return switch (CherrygramAppearanceConfig.INSTANCE.getIconReplacement()) {
            case CherrygramAppearanceConfig.ICON_REPLACE_SOLAR -> getString(R.string.AP_IconReplacement_Solar);
            default -> getString(R.string.Default);
        };
    }

}
