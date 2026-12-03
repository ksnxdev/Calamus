package ksnxdev.calamus;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.util.Base64;

import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildConfig;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.R;
import org.telegram.messenger.DispatchQueue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import javax.net.ssl.HttpsURLConnection;

public final class CalamusRemoteConfig {
    private static final String CONFIG_URL = "https://raw.githubusercontent.com/ksnxdev/Calamus/main/calamus-config.json";
    private static final String RELEASE_URL = "https://github.com/ksnxdev/Calamus/releases/tag/";
    public static final long CHECK_INTERVAL_MS = 60 * 60 * 1000L;
    private static final long RETRY_INTERVAL_MS = 60 * 1000L;
    private static final Pattern TAG = Pattern.compile("v[0-9]{1,6}(?:\\.[0-9]{1,6}){1,3}(?:-[a-zA-Z0-9.]{1,24})?");
    private static final Pattern VERSION_NAME = Pattern.compile("[0-9]{1,6}(?:\\.[0-9]{1,6}){1,3}(?: [a-zA-Z0-9 .-]{1,24})?");
    private static final int MAX_BYTES = 16 * 1024;
    private static final String SNAPSHOT = "verified_config";
    private static final String LAST_PROMPT = "last_prompt_version";
    private static final ArrayList<Consumer<Boolean>> callbacks = new ArrayList<>();
    private static final DispatchQueue networkQueue = new DispatchQueue("calamusConfig");
    private static volatile Config current;
    private static boolean initialized;
    private static boolean lastRequestSucceeded;
    private static long nextCheckAt;

    private CalamusRemoteConfig() {}

    public static boolean isIosMessageMenuEnabled() {
        Config config = current;
        return config == null || config.iosMessageMenuEnabled;
    }

    public static Config newerRelease(boolean manual) {
        Config config = current;
        if (config == null || config.versionCode <= BuildConfig.CALAMUS_VERSION_CODE) {
            return null;
        }
        if (!manual && (!config.announceUpdate || preferences().getInt(LAST_PROMPT, 0) >= config.versionCode)) {
            return null;
        }
        return config;
    }

    public static void markPromptShown(Config config) {
        SharedPreferences prefs = preferences();
        if (prefs.getInt(LAST_PROMPT, 0) < config.versionCode) {
            prefs.edit().putInt(LAST_PROMPT, config.versionCode).apply();
        }
    }

    public static void refresh(boolean force, Consumer<Boolean> callback) {
        if (!callbacks.isEmpty()) {
            callbacks.add(callback);
            return;
        }
        if (!force && SystemClock.elapsedRealtime() < nextCheckAt) {
            callback.accept(lastRequestSucceeded);
            return;
        }
        callbacks.add(callback);
        networkQueue.postRunnable(() -> {
            boolean success = false;
            try {
                PublicKey key;
                try (InputStream input = ApplicationLoader.applicationContext.getResources()
                        .openRawResource(R.raw.calamus_config_public_key)) {
                    key = KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(readLimited(input, 4096)));
                }
                SharedPreferences prefs = preferences();
                if (!initialized) {
                    initialized = true;
                    String cached = prefs.getString(SNAPSHOT, null);
                    if (cached != null) {
                        try {
                            current = verify(cached, key);
                        } catch (Exception e) {
                            FileLog.e(e);
                        }
                    }
                }
                String downloaded = download();
                Config received = verify(downloaded, key);
                if (current == null || received.revision > current.revision) {
                    prefs.edit().putString(SNAPSHOT, downloaded).apply();
                    current = received;
                }
                success = true;
            } catch (Exception e) {
                FileLog.e(e);
            }
            boolean finished = success;
            AndroidUtilities.runOnUIThread(() -> complete(finished));
        });
    }

    private static void complete(boolean success) {
        lastRequestSucceeded = success;
        nextCheckAt = SystemClock.elapsedRealtime() + (success ? CHECK_INTERVAL_MS : RETRY_INTERVAL_MS);
        ArrayList<Consumer<Boolean>> completed = new ArrayList<>(callbacks);
        callbacks.clear();
        for (Consumer<Boolean> callback : completed) {
            callback.accept(success);
        }
    }

    private static SharedPreferences preferences() {
        return ApplicationLoader.applicationContext.getSharedPreferences("calamus_remote_config", Context.MODE_PRIVATE);
    }

    private static String download() throws IOException {
        HttpsURLConnection connection = (HttpsURLConnection) new URL(CONFIG_URL).openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(5000);
        connection.setUseCaches(false);
        connection.setRequestProperty("Accept", "application/json");
        try {
            if (connection.getResponseCode() != 200) {
                throw new IOException("Unable to load Calamus configuration");
            }
            try (InputStream input = connection.getInputStream()) {
                return new String(readLimited(input, MAX_BYTES), StandardCharsets.UTF_8);
            }
        } finally {
            connection.disconnect();
        }
    }

    private static byte[] readLimited(InputStream input, int limit) throws IOException {
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        byte[] buffer = new byte[2048];
        int length;
        while ((length = input.read(buffer)) != -1) {
            if (result.size() + length > limit) {
                throw new IOException("Calamus configuration exceeds the size limit");
            }
            result.write(buffer, 0, length);
        }
        return result.toByteArray();
    }

    private static Config verify(String envelope, PublicKey key) throws Exception {
        JSONObject signed = new JSONObject(envelope);
        byte[] payload = Base64.decode(signed.getString("payload"), Base64.NO_WRAP);
        Signature signature = Signature.getInstance("SHA256withRSA");
        signature.initVerify(key);
        signature.update(payload);
        if (!signature.verify(Base64.decode(signed.getString("signature"), Base64.NO_WRAP))) {
            throw new IOException("Invalid Calamus configuration signature");
        }
        JSONObject config = new JSONObject(new String(payload, StandardCharsets.UTF_8));
        long schema = integer(config, "schema");
        long revision = integer(config, "revision");
        JSONObject update = config.optJSONObject("release");
        if (update == null) update = config.getJSONObject("update");
        long versionCode = integer(update, "versionCode");
        String versionName = update.getString("versionName");
        String tag = update.getString("tag");
        Object announce = update.get("announce");
        Object iosMessageMenu = config.getJSONObject("features").get("iosMessageMenu");
        if (schema != 1 || revision <= 0 || versionCode <= 0 || versionCode > Integer.MAX_VALUE
                || !VERSION_NAME.matcher(versionName).matches() || !TAG.matcher(tag).matches()
                || !(announce instanceof Boolean) || !(iosMessageMenu instanceof Boolean)) {
            throw new IOException("Invalid Calamus configuration fields");
        }
        return new Config(revision, (int) versionCode, versionName, tag, (Boolean) announce, (Boolean) iosMessageMenu);
    }

    private static long integer(JSONObject object, String field) throws Exception {
        Object value = object.get(field);
        if (value instanceof Integer || value instanceof Long) {
            return ((Number) value).longValue();
        }
        throw new IOException("Invalid Calamus configuration number");
    }

    public static final class Config {
        private final long revision;
        private final int versionCode;
        public final String versionName;
        public final String releaseUrl;
        private final boolean announceUpdate;
        private final boolean iosMessageMenuEnabled;

        private Config(long revision, int versionCode, String versionName, String tag, boolean announceUpdate, boolean iosMessageMenuEnabled) {
            this.revision = revision;
            this.versionCode = versionCode;
            this.versionName = versionName;
            this.releaseUrl = RELEASE_URL + tag;
            this.announceUpdate = announceUpdate;
            this.iosMessageMenuEnabled = iosMessageMenuEnabled;
        }
    }
}
