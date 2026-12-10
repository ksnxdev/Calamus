package com.exteragram.messenger.preferences;

import android.content.Context;
import android.view.View;

import com.exteragram.messenger.utils.ui.PopupUtils;

import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalRecyclerView;

import uz.unnarsx.cherrygram.preferences.BaseCGPreferencesEntry;

public abstract class BasePreferencesActivity extends BaseCGPreferencesEntry {
    protected UniversalRecyclerView listView;

    @Override
    public abstract String getTitle();

    @Override
    public View createView(Context context) {
        View view = super.createView(context);
        listView = super.listView;
        return view;
    }

    @Override
    public void clearViews() {
        super.clearViews();
        listView = null;
    }

    protected void showListDialog(UItem item, CharSequence[] options, String title, int selected,
                                  PopupUtils.OnItemClickListener onSelected) {
        Context context = getContext();
        if (context == null) return;
        showDialog(PopupUtils.createDialog(options, title, selected, context, getResourceProvider(), index -> {
            if (index != selected) {
                onSelected.onClick(index);
                updateRows(true);
            }
        }));
    }
}
