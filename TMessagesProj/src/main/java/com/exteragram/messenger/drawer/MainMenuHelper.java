package com.exteragram.messenger.drawer;

import com.exteragram.messenger.plugins.PluginsController;
import com.exteragram.messenger.plugins.hooks.MenuItemRecord;
import com.exteragram.messenger.plugins.utils.MenuContextBuilder;

import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.ItemOptions;

import java.util.Map;
import java.util.function.IntPredicate;

public final class MainMenuHelper {
    private MainMenuHelper() {}

    public record MenuContext(BaseFragment fragment) {}

    public static void addConfiguredItemOptions(ItemOptions options, MenuContext menuContext, IntPredicate builtInFilter) {
        Map<String, Object> context = MenuContextBuilder.from(menuContext.fragment()).build();
        for (String location : new String[]{"main_menu", "drawer_menu"}) {
            for (MenuItemRecord action : PluginsController.getInstance().getMenuItemsForLocation(location, context)) {
                int icon = action.getIconResId();
                options.add(icon != 0 ? icon : R.drawable.msg_settings, action.getText(), () -> action.executeClick(context));
            }
        }
    }
}
