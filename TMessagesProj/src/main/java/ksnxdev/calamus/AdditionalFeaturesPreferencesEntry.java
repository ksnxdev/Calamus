package ksnxdev.calamus;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.DialogInterface;
import android.text.InputFilter;
import android.text.InputType;
import android.view.View;
import android.widget.LinearLayout;

import org.telegram.messenger.R;
import org.telegram.messenger.browser.Browser;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.Components.OutlineEditText;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;

import java.util.ArrayList;

import uz.unnarsx.cherrygram.preferences.BaseCGPreferencesEntry;

public final class AdditionalFeaturesPreferencesEntry extends BaseCGPreferencesEntry {
    private static final int CITY = 1;
    private static final int DISABLE = 2;
    private static final int MET = 3;
    private static final int GEONAMES = 4;

    @Override protected CharSequence getTitle() {
        return getString(R.string.CalamusAdditionalFeatures);
    }

    @Override protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        CalamusWeather.Location location = CalamusWeather.getLocation();
        items.add(UItem.asHeader(getString(R.string.CalamusWeatherInChats)));
        items.add(UItem.asButton(CITY, getString(R.string.CalamusWeatherLocation),
                location == null ? getString(R.string.CalamusWeatherDisabled) : location.city + ", " + location.countryName()));
        if (location != null) items.add(UItem.asButton(DISABLE, getString(R.string.CalamusWeatherDisable)));
        items.add(UItem.asShadow(getString(R.string.CalamusWeatherHint)));
        items.add(UItem.asButton(MET, getString(R.string.CalamusWeatherSource), "MET Norway"));
        items.add(UItem.asButton(GEONAMES, getString(R.string.CalamusWeatherPlaceNames), "GeoNames"));
        items.add(UItem.asShadow(null));
    }

    @Override protected void onClick(UItem item, View view, int position, float x, float y) {
        switch (item.id) {
            case CITY -> editLocation();
            case DISABLE -> {
                CalamusWeather.setLocation(null);
                updateRows(true);
            }
            case MET -> Browser.openUrl(getContext(), "https://api.met.no/weatherapi/locationforecast/2.0/documentation");
            case GEONAMES -> Browser.openUrl(getContext(), "https://www.geonames.org/");
        }
    }

    private void editLocation() {
        CalamusWeather.Location current = CalamusWeather.getLocation();
        LinearLayout form = new LinearLayout(getContext());
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(24), dp(12), dp(24), dp(8));
        OutlineEditText city = addField(form, getString(R.string.CalamusWeatherCity), current == null ? "" : current.city);
        OutlineEditText country = addField(form, getString(R.string.CalamusWeatherCountry), current == null ? "" : current.countryName());
        AlertDialog dialog = new AlertDialog.Builder(getContext(), getResourceProvider())
                .setTitle(getString(R.string.CalamusWeatherLocation))
                .setView(form)
                .setCheckFocusable(true)
                .setPositiveButton(getString(R.string.Save), null)
                .setNegativeButton(getString(R.string.Cancel), null)
                .create();
        if (showDialog(dialog) == null) return;
        View save = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
        save.setOnClickListener(v -> {
            String cityName = city.getEditText().getText().toString().trim();
            String countryName = country.getEditText().getText().toString().trim();
            if (cityName.isEmpty() || countryName.isEmpty()) {
                (cityName.isEmpty() ? city : country).getEditText().setError(getString(R.string.CalamusWeatherRequired));
                return;
            }
            save.setEnabled(false);
            CalamusWeather.findLocation(cityName, countryName, location -> {
                if (!dialog.isShowing()) return;
                save.setEnabled(true);
                if (location == null) {
                    city.getEditText().setError(getString(R.string.CalamusWeatherNotFound));
                    return;
                }
                CalamusWeather.setLocation(location);
                updateRows(true);
                dialog.dismiss();
            });
        });
    }

    private OutlineEditText addField(LinearLayout form, String label, String value) {
        OutlineEditText field = new OutlineEditText(getContext(), getResourceProvider());
        field.setHint(label);
        field.getEditText().setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        field.getEditText().setFilters(new InputFilter[]{new InputFilter.LengthFilter(100)});
        field.getEditText().setText(value);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(54));
        params.topMargin = dp(8);
        form.addView(field, params);
        return field;
    }
}
