package com.exteragram.messenger.utils.ui;

import android.content.Context;
import android.widget.LinearLayout;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.RadioCell;

public final class PopupUtils {
    private PopupUtils() {}

    public interface OnItemClickListener {
        void onClick(int index);
    }

    public static void showDialog(CharSequence[] items, String title, int selected, Context context, OnItemClickListener listener) {
        createDialog(items, title, selected, context, null, listener).show();
    }

    public static AlertDialog createDialog(CharSequence[] items, String title, int selected, Context context,
                                           Theme.ResourcesProvider resources, OnItemClickListener listener) {
        AlertDialog.Builder builder = new AlertDialog.Builder(context, resources).setTitle(title)
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        LinearLayout rows = new LinearLayout(context);
        rows.setOrientation(LinearLayout.VERTICAL);
        AlertDialog dialog = builder.setView(rows).create();
        for (int i = 0; i < items.length; i++) {
            int index = i;
            RadioCell row = new RadioCell(context, true, 24, resources);
            row.setText(items[i], i == selected, i + 1 < items.length);
            row.setBackground(Theme.getSelectorDrawable(false));
            row.setOnClickListener(v -> {
                dialog.dismiss();
                listener.onClick(index);
            });
            rows.addView(row);
        }
        return dialog;
    }
}
