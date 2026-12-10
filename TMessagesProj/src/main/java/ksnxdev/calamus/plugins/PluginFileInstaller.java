package ksnxdev.calamus.plugins;

import android.net.Uri;
import java.io.File;
import java.util.Locale;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.FileLoader;
import org.telegram.ui.ActionBar.BaseFragment;
import ksnxdev.calamus.plugins.ui.PluginsActivity;
import ksnxdev.calamus.extera.ExteraPluginSource;
import ksnxdev.calamus.extera.ui.ExteraPluginsActivity;

public final class PluginFileInstaller {
    private PluginFileInstaller() {}
    public static boolean open(BaseFragment source, MessageObject message) {
        if (source == null || message == null) return false;
        String name = message.getDocumentName().toLowerCase(Locale.ROOT);
        boolean calamus = name.endsWith(".plug");
        if (!calamus && !name.endsWith(".plugin")) return false;
        File file = message.messageOwner.attachPath == null ? null : new File(message.messageOwner.attachPath);
        File downloaded = FileLoader.getInstance(source.getCurrentAccount()).getPathToMessage(message.messageOwner);
        if (file == null || !file.isFile()) file = downloaded;
        if (file == null || !file.isFile()) return false;
        BaseFragment settings = calamus ? new PluginsActivity(Uri.fromFile(file))
                : new ExteraPluginsActivity(Uri.fromFile(file), ExteraPluginSource.isTrusted(message, file, downloaded));
        settings.setCurrentAccount(source.getCurrentAccount());
        return source.presentFragment(settings);
    }
}
