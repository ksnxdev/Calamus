package com.exteragram.messenger.drawer;

import android.content.Context;
import android.widget.LinearLayout;

import com.exteragram.messenger.plugins.PluginsController;
import com.exteragram.messenger.plugins.hooks.MenuItemRecord;
import com.exteragram.messenger.plugins.utils.MenuContextBuilder;

import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.BaseFragment;

import java.util.Map;

public class DrawerMenuView extends LinearLayout {
    private final LinearLayout container;
    private Runnable onItemClick;

    public DrawerMenuView(Context context) {
        super(context);
        container = new LinearLayout(context);
        container.setOrientation(VERTICAL);
        addView(container, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }

    public void setOnMenuItemClick(Runnable onItemClick) {
        this.onItemClick = onItemClick;
    }

    public void rebuildMenu(int account, BaseFragment fragment) {
        container.removeAllViews();
        Map<String, Object> context = MenuContextBuilder.from(fragment).build();
        int id = 0;
        for (MenuItemRecord action : PluginsController.getInstance().getMenuItemsForLocation("drawer_menu", context)) {
            DrawerMenuItemView row = new DrawerMenuItemView(getContext());
            int icon = action.getIconResId();
            row.setMenuItem(++id, account, icon != 0 ? icon : R.drawable.msg_settings, action.getText());
            row.setOnClickListener(v -> {
                if (onItemClick != null) onItemClick.run();
                action.executeClick(context);
            });
            container.addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        }
    }
}
