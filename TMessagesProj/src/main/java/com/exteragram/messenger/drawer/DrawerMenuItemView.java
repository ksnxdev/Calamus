package com.exteragram.messenger.drawer;

import android.content.Context;

import org.telegram.ui.ActionBar.ActionBarMenuSubItem;

public class DrawerMenuItemView extends ActionBarMenuSubItem {
    public DrawerMenuItemView(Context context) {
        super(context, false, false);
    }

    public void setMenuItem(int id, int account, int icon, CharSequence label) {
        setTag(id);
        setTextAndIcon(label, icon);
    }
}
