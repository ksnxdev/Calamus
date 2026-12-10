package ksnxdev.calamus.extera.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.core.graphics.ColorUtils;
import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.browser.Browser;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.CheckBoxCell;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import java.util.ArrayList;
import ksnxdev.calamus.extera.ExteraPluginManager;
import uz.unnarsx.cherrygram.preferences.BaseCGPreferencesEntry;

public final class ExteraPluginsActivity extends BaseCGPreferencesEntry {
    private static final int HELP = 71;
    private static final int IMPORT = 1;
    private static final int DISABLE = 2;
    private static final int UPSTREAM = 3;
    private static final int SYSTEM = 4;
    private static final int PICK = 2916;
    private JSONArray plugins = new JSONArray();
    private String error = "";
    private boolean loading = true;
    private ExteraWarningDialog warning;
    private Uri pendingImport;
    private boolean pendingTrustedSource;
    private boolean fullyVisible;
    public ExteraPluginsActivity() {}
    public ExteraPluginsActivity(Uri uri) { this(uri, false); }
    public ExteraPluginsActivity(Uri uri, boolean trustedSource) {
        pendingImport = uri;
        pendingTrustedSource = trustedSource;
    }
    private ExteraPluginManager manager() { return ExteraPluginManager.getInstance(); }
    @Override protected CharSequence getTitle() { return LocaleController.getString(R.string.CalamusExteraPlugins); }
    @Override public View createView(Context context) {
        View root = super.createView(context);
        actionBar.createMenu().addItem(HELP, "?").setContentDescription(LocaleController.getString(R.string.CalamusExteraWarningTitle));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) {
                if (id == -1) { if (warning == null || !warning.isLocked()) finishFragment(); }
                else if (id == HELP && ExteraPluginManager.isWarningAccepted()) showWarning(false);
            }
        });
        return root;
    }
    @Override public void onResume() {
        super.onResume();
        if (pendingImport != null && !fullyVisible) return;
        if (!ExteraPluginManager.isWarningAccepted()) {
            if (warning == null || !warning.isShowing()) showWarning(true);
        } else refresh();
    }
    @Override public void onBecomeFullyVisible() {
        super.onBecomeFullyVisible();
        fullyVisible = true;
        if (pendingImport != null) {
            if (!ExteraPluginManager.isWarningAccepted()) showWarning(true);
            else refresh();
        }
    }
    @Override public void onPause() {
        fullyVisible = false;
        super.onPause();
    }
    private void showWarning(boolean first) {
        if (getParentActivity() == null || warning != null && warning.isShowing()) return;
        warning = new ExteraWarningDialog(getParentActivity(), getResourceProvider(), first, () -> {
            if (first) {
                ExteraPluginManager.acceptWarning();
                if (!isFinished) refresh();
            }
        });
        showDialog(warning);
    }
    private void refresh() {
        manager().list(result -> {
            if (isFinished) return;
            loading = false;
            error = result.optString("error");
            JSONArray list = result.optJSONArray("plugins");
            if (list != null) plugins = list;
            if (listView != null) listView.adapter.update(true);
            if (fullyVisible && pendingImport != null && error.isEmpty() && ExteraPluginManager.isSystemEnabled()) {
                Uri uri = pendingImport;
                pendingImport = null;
                review(uri, pendingTrustedSource);
            }
        });
    }
    @Override public boolean onBackPressed(boolean invoked) {
        return warning != null && warning.isLocked() ? false : super.onBackPressed(invoked);
    }
    @Override public boolean isSwipeBackEnabled(MotionEvent event) {
        return (warning == null || !warning.isShowing()) && super.isSwipeBackEnabled(event);
    }
    @Override public void onFragmentDestroy() {
        if (warning != null) warning.dismissForDestroy();
        super.onFragmentDestroy();
    }
    @Override protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        items.add(uz.unnarsx.cherrygram.preferences.helpers.SettingsHelper.asSwitchCG(SYSTEM, LocaleController.getString(R.string.CalamusExteraPluginSystem)).setChecked(ExteraPluginManager.isSystemEnabled()).slug("exteraPluginSystem"));
        if (!ExteraPluginManager.isSystemEnabled()) items.add(UItem.asShadow(LocaleController.getString(R.string.CalamusPluginSystemOff)));
        UItem install = UItem.asButton(IMPORT, R.drawable.msg_add, LocaleController.getString(R.string.CalamusPluginImport));
        install.enabled = ExteraPluginManager.isWarningAccepted() && ExteraPluginManager.isSystemEnabled();
        items.add(install);
        items.add(UItem.asButton(DISABLE, LocaleController.getString(R.string.CalamusExteraDisableAll)));
        items.add(UItem.asShadow(null));
        items.add(UItem.asCenteredHeader(LocaleController.getString(R.string.CalamusExteraInstalled)));
        if (!error.isEmpty()) items.add(UItem.asShadow(error));
        else if (loading) items.add(UItem.asShadow(LocaleController.getString(R.string.Loading)));
        else if (plugins.length() == 0) items.add(UItem.asShadow(LocaleController.getString(R.string.CalamusExteraEmpty)));
        for (int i = 0; i < plugins.length(); i++) {
            JSONObject p = plugins.optJSONObject(i);
            items.add(UItem.asButton(100 + i, p.optString("name"), LocaleController.getString(!p.optString("error").isEmpty() ? R.string.CalamusPluginError : p.optBoolean("enabled") ? R.string.CalamusPluginEnabled : R.string.CalamusPluginDisabled)));
        }
        items.add(UItem.asShadow(null));
        items.add(UItem.asButton(UPSTREAM, LocaleController.getString(R.string.CalamusExteraAttribution)));
    }
    @Override protected void onClick(UItem item, View view, int position, float x, float y) {
        if (!ExteraPluginManager.isWarningAccepted()) return;
        if (item.id == SYSTEM) manager().setSystemEnabled(!ExteraPluginManager.isSystemEnabled(), this::received);
        else if (item.id == IMPORT) {
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);
            try { startActivityForResult(pick, PICK); }
            catch (android.content.ActivityNotFoundException e) { error = LocaleController.getString(R.string.CalamusPluginPickerMissing); listView.adapter.update(true); }
        } else if (item.id == DISABLE) manager().disableAll(this::received);
        else if (item.id == UPSTREAM) Browser.openUrl(getContext(), "https://github.com/exteraSquad/exteraGram");
        else if (item.id >= 100 && item.id - 100 < plugins.length()) showPlugin(plugins.optJSONObject(item.id - 100));
    }
    private void received(JSONObject result) {
        if (isFinished) return;
        error = result.optString("error");
        refresh();
    }
    @Override public void onActivityResultFragment(int request, int result, Intent data) {
        super.onActivityResultFragment(request, result, data);
        if (request == PICK && result == Activity.RESULT_OK && data != null && data.getData() != null) review(data.getData(), false);
    }
    private void review(Uri uri, boolean trustedSource) {
        manager().review(uri, proposal -> {
            if (isFinished || getParentActivity() == null) {
                manager().cancelReview(proposal.optString("token"));
                return;
            }
            error = proposal.optString("error");
            if (!error.isEmpty()) { listView.adapter.update(true); return; }
            AlertDialog.Builder dialog = new AlertDialog.Builder(getParentActivity(), getResourceProvider());
            dialog.setTitle(proposal.optString("name"));
            String compatibility = ExteraPluginManager.compatibilityMessage(proposal.optJSONArray("compatibility"));
            LinearLayout preview = new LinearLayout(getParentActivity());
            preview.setOrientation(LinearLayout.VERTICAL);
            preview.setPadding(dp(24), dp(6), dp(24), dp(8));
            int textColor = getThemedColor(Theme.key_dialogTextBlack);
            int secondary = getThemedColor(Theme.key_dialogTextGray2);
            int background = getThemedColor(Theme.key_dialogBackground);
            int trustedColor = getThemedColor(Theme.key_windowBackgroundWhiteBlueText);
            int warning = getThemedColor(Theme.key_text_RedRegular);

            TextView metadata = reviewText(proposal.optString("id") + " · " + proposal.optString("version")
                    + "\n" + proposal.optString("author"), secondary, 14);
            preview.addView(metadata);
            String description = proposal.optString("description");
            if (!description.isEmpty()) preview.addView(reviewText(description, textColor, 15));

            int sourceColor = trustedSource ? trustedColor : warning;
            TextView sourceLabel = reviewText(LocaleController.getString(trustedSource
                    ? R.string.CalamusExteraTrustedSource : R.string.CalamusExteraUnknownSource), sourceColor, 14);
            sourceLabel.setPadding(dp(12), dp(8), dp(12), dp(8));
            sourceLabel.setBackground(Theme.createRoundRectDrawable(dp(16), ColorUtils.blendARGB(background, sourceColor, .13f)));
            LinearLayout.LayoutParams sourceLayout = new LinearLayout.LayoutParams(-2, -2);
            sourceLayout.topMargin = dp(8);
            sourceLayout.bottomMargin = dp(10);
            preview.addView(sourceLabel, sourceLayout);

            JSONArray findings = proposal.optJSONArray("findings");
            StringBuilder categories = new StringBuilder();
            StringBuilder lines = new StringBuilder();
            boolean highRisk = false;
            if (findings != null) {
                for (int i = 0; i < findings.length(); i++) {
                    JSONObject finding = findings.optJSONObject(i);
                    if (finding == null) continue;
                    int label = switch (finding.optString("category")) {
                        case "code" -> R.string.CalamusExteraScanCode;
                        case "embedded" -> R.string.CalamusExteraScanEmbeddedCode;
                        case "network" -> R.string.CalamusExteraScanNetwork;
                        case "files" -> R.string.CalamusExteraScanFiles;
                        case "device" -> R.string.CalamusExteraScanDevice;
                        case "messages" -> R.string.CalamusExteraScanMessages;
                        case "app" -> R.string.CalamusExteraScanApp;
                        case "dependencies" -> R.string.CalamusExteraScanDependencies;
                        default -> 0;
                    };
                    if (label == 0) continue;
                    if (categories.length() > 0) {
                        categories.append(" · ");
                        lines.append('\n');
                    }
                    String category = LocaleController.getString(label);
                    categories.append(category);
                    lines.append("• ").append(category);
                    int line = finding.optInt("line");
                    if (line > 0) lines.append(" ").append(LocaleController.formatString(R.string.CalamusExteraScanLine, line));
                    highRisk |= finding.optBoolean("highRisk");
                }
            }

            LinearLayout scan = new LinearLayout(getParentActivity());
            scan.setOrientation(LinearLayout.VERTICAL);
            scan.setPadding(dp(12), dp(5), dp(12), dp(7));
            scan.setBackground(Theme.createRoundRectDrawable(dp(16), ColorUtils.blendARGB(background, textColor, .07f)));
            preview.addView(scan);
            int summary = highRisk ? R.string.CalamusExteraScanHighRisk : categories.length() > 0
                    ? R.string.CalamusExteraScanWarnings : R.string.CalamusExteraScanNone;
            scan.addView(reviewText(LocaleController.getString(summary), highRisk ? warning : textColor, 16));
            if (categories.length() > 0) {
                scan.addView(reviewText(categories, secondary, 14));
                TextView details = reviewText(lines, secondary, 14);
                details.setVisibility(View.GONE);
                TextView toggle = reviewText(LocaleController.getString(R.string.CalamusExteraScanShowDetails), trustedColor, 14);
                toggle.setMinimumHeight(dp(48));
                toggle.setGravity(android.view.Gravity.CENTER_VERTICAL);
                toggle.setBackground(Theme.getSelectorDrawable(false));
                toggle.setOnClickListener(v -> {
                    boolean show = details.getVisibility() == View.GONE;
                    details.setVisibility(show ? View.VISIBLE : View.GONE);
                    toggle.setText(LocaleController.getString(show
                            ? R.string.CalamusExteraScanHideDetails : R.string.CalamusExteraScanShowDetails));
                });
                scan.addView(toggle);
                scan.addView(details);
            }
            preview.addView(reviewText(LocaleController.getString(R.string.CalamusExteraScanLimits), secondary, 13));
            if (!compatibility.isEmpty()) {
                preview.addView(reviewText(compatibility + "\n"
                        + LocaleController.getString(R.string.CalamusExteraInstallInactive), warning, 14));
            }
            CheckBoxCell enableAfterInstall = compatibility.isEmpty()
                    ? new CheckBoxCell(getParentActivity(), 1, getResourceProvider())
                    : null;
            if (enableAfterInstall != null) {
                enableAfterInstall.setText(LocaleController.getString(R.string.CalamusExteraEnableAfterInstall), "", false, false);
                enableAfterInstall.setBackground(Theme.getSelectorDrawable(false));
                enableAfterInstall.setOnClickListener(v -> enableAfterInstall.setChecked(!enableAfterInstall.isChecked(), true));
                preview.addView(enableAfterInstall, new LinearLayout.LayoutParams(-1, dp(52)));
            }
            dialog.setView(preview);
            boolean[] confirmed = {false};
            String token = proposal.optString("token");
            dialog.setPositiveButton(LocaleController.getString(proposal.optBoolean("update") ? R.string.CalamusPluginApproveUpdate : R.string.CalamusPluginApproveInstall), (d, w) -> {
                confirmed[0] = true;
                manager().install(token, enableAfterInstall != null && enableAfterInstall.isChecked(), this::received);
            });
            dialog.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
            dialog.setOnDismissListener(d -> { if (!confirmed[0]) manager().cancelReview(token); });
            showDialog(dialog.create());
        });
    }
    private TextView reviewText(CharSequence text, int color, int size) {
        TextView view = new TextView(getParentActivity());
        view.setText(text);
        view.setTextColor(color);
        view.setTextSize(size);
        view.setPadding(0, dp(5), 0, dp(5));
        return view;
    }

    private void showPlugin(JSONObject plugin) {
        String id = plugin.optString("id");
        AlertDialog.Builder dialog = new AlertDialog.Builder(getParentActivity(), getResourceProvider());
        dialog.setTitle(plugin.optString("name"));
        dialog.setMessage(plugin.optString("description") + "\n\n" + id + " · " + plugin.optString("version") + "\n" + plugin.optString("author") + (plugin.optString("error").isEmpty() ? "" : "\n\n" + plugin.optString("error")));
        dialog.setPositiveButton(LocaleController.getString(plugin.optBoolean("enabled") ? R.string.CalamusPluginDisable : R.string.CalamusPluginEnable), (d, w) -> manager().setEnabled(id, !plugin.optBoolean("enabled"), this::received));
        dialog.setNegativeButton(LocaleController.getString(R.string.Close), null);
        dialog.setNeutralButton(LocaleController.getString(R.string.Settings), (d, w) -> {
            AlertDialog.Builder options = new AlertDialog.Builder(getParentActivity(), getResourceProvider());
            options.setItems(new CharSequence[]{LocaleController.getString(R.string.CalamusPluginSettings), LocaleController.getString(R.string.Delete)}, (a, index) -> {
                if (index == 0) presentFragment(new ExteraPluginSettingsActivity(id));
                else {
                    AlertDialog.Builder confirm = new AlertDialog.Builder(getParentActivity(), getResourceProvider());
                    confirm.setTitle(LocaleController.getString(R.string.Delete));
                    confirm.setMessage(plugin.optString("name"));
                    confirm.setPositiveButton(LocaleController.getString(R.string.Delete), (c, q) -> manager().remove(id, this::received));
                    confirm.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
                    showDialog(confirm.create());
                }
            });
            showDialog(options.create());
        });
        showDialog(dialog.create());
    }
}
