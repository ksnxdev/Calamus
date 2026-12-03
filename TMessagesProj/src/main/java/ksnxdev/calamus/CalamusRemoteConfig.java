package ksnxdev.calamus;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildConfig;
import org.telegram.messenger.DispatchQueue;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.R;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.KeyFactory;
import java.security.PublicKey;
import ksnxdev.calamus.ConfigRefresh.Outcome;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.*;
import java.util.function.Consumer;
import okhttp3.Call;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

public final class CalamusRemoteConfig {
    private static final String RELEASE_URL = "https://github.com/ksnxdev/Calamus/releases/tag/";
    public static final long CHECK_INTERVAL_MS = 3600000;
    private static final DispatchQueue queue = new DispatchQueue("calamusConfig");
    private static final ArrayList<Consumer<Result>> callbacks = new ArrayList<>();
    private static final OkHttpClient client = new OkHttpClient.Builder()
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
            .connectTimeout(5, TimeUnit.SECONDS).readTimeout(5, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.SECONDS).build();
    private static final ExecutorService transport = new ThreadPoolExecutor(0, 1, 15, TimeUnit.SECONDS,
            new SynchronousQueue<>(), r -> new Thread(r, "calamusConfigHttp"));
    private static volatile ConfigStore.Snapshot current;
    private static long nextCheck, manualAfter;
    private static int failures;
    private static ConfigRefresh.Check last = new ConfigRefresh.Check(Outcome.UNAVAILABLE, Outcome.UNAVAILABLE);
    private static int lastPrompt;

    private CalamusRemoteConfig() {}

    public static final class Result {
        public final Outcome outcome, cacheOutcome;
        public final boolean usingCache;
        public final long retryAfter;
        Result(Outcome outcome, Outcome cacheOutcome, long retryAfter) {
            this.outcome = outcome;
            this.cacheOutcome = cacheOutcome;
            this.usingCache = outcome != Outcome.VERIFIED && usable() != null;
            this.retryAfter = Math.max(1000, retryAfter);
        }
    }

    private static long wall() { return System.currentTimeMillis() / 1000; }
    private static long elapsed() { return SystemClock.elapsedRealtime() / 1000; }

    private static SignedConfig usable() {
        ConfigStore.Snapshot snap = current;
        return snap != null && snap.usable(wall(), elapsed()) ? snap.config : null;
    }

    public static boolean isIosMessageMenuEnabled() {
        SignedConfig config = usable();
        return config != null && config.ios;
    }

    public static final class Config {
        final int versionCode;
        public final String versionName, releaseUrl;
        Config(SignedConfig config) {
            versionCode = config.versionCode;
            versionName = config.versionName;
            releaseUrl = RELEASE_URL + config.tag;
        }
    }

    public static Config newerRelease(boolean manual) {
        SignedConfig config = usable();
        if (config == null || config.versionCode <= BuildConfig.CALAMUS_VERSION_CODE
                || (!manual && (!config.announce || lastPrompt >= config.versionCode))) return null;
        return new Config(config);
    }

    public static void markPromptShown(Config config) {
        lastPrompt = Math.max(lastPrompt, config.versionCode);
        queue.postRunnable(() -> {
            SharedPreferences prefs = preferences();
            prefs.edit().putInt("last_prompt_version", Math.max(config.versionCode, prefs.getInt("last_prompt_version", 0))).commit();
        });
    }

    private static SharedPreferences preferences() {
        return ApplicationLoader.applicationContext.getSharedPreferences("calamus_remote_config", Context.MODE_PRIVATE);
    }

    public static void refresh(boolean manual, Consumer<Result> callback) {
        AndroidUtilities.runOnUIThread(() -> {
            long now = SystemClock.elapsedRealtime();
            if (callbacks.size() >= 16) {
                callback.accept(new Result(Outcome.UNAVAILABLE, last.cache, 15000));
                return;
            }
            if (!callbacks.isEmpty()) {
                callbacks.add(callback);
                return;
            }
            if (now < (manual ? manualAfter : nextCheck)) {
                callback.accept(new Result(last.network == Outcome.VERIFIED ? Outcome.CACHED : last.network, last.cache, nextCheck - now));
                return;
            }
            callbacks.add(callback);
            queue.postRunnable(() -> {
                ConfigRefresh.Check check = new ConfigRefresh.Check(Outcome.STORAGE, Outcome.UNAVAILABLE);
                int prompted = 0;
                try {
                    prompted = preferences().getInt("last_prompt_version", 0);
                    check = fetch();
                } catch (Exception e) {
                    current = null;
                }
                ConfigRefresh.Check finished = check;
                int previous = prompted;
                AndroidUtilities.runOnUIThread(() -> complete(finished, previous));
            });
        });
    }

    private static ConfigRefresh.Check fetch() throws Exception {
        Context ctx = ApplicationLoader.applicationContext;
        PublicKey key;
        try (InputStream input = ctx.getResources().openRawResource(R.raw.calamus_config_public_key)) {
            key = KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(read(input, 4096)));
        }
        Map<String,PublicKey> trust = Collections.singletonMap("7eb5331fce0abb2f203e763acd424630b3677c2f9897d7f793697b7a8fb87148", key);
        try (ConfigStore store = new ConfigStore(ctx)) {
            return ConfigRefresh.run(store, trust, CalamusRemoteConfig::download, CalamusRemoteConfig::wall,
                    CalamusRemoteConfig::elapsed, snapshot -> current = snapshot);
        }
    }

    private static void complete(ConfigRefresh.Check check, int previous) {
        lastPrompt = Math.max(lastPrompt, previous);
        last = check;
        Outcome outcome = check.network;
        long delay;
        if (outcome == Outcome.VERIFIED) {
            failures = 0;
            delay = CHECK_INTERVAL_MS;
        } else {
            long ceiling = Math.min(CHECK_INTERVAL_MS, 60000L << Math.min(failures, 6));
            failures = Math.min(7, failures + 1);
            delay = ThreadLocalRandom.current().nextLong(ceiling / 2, ceiling + 1);
        }
        long now = SystemClock.elapsedRealtime();
        nextCheck = now + delay;
        manualAfter = now + (outcome == Outcome.VERIFIED ? 15000 : delay);
        ArrayList<Consumer<Result>> pending = new ArrayList<>(callbacks);
        callbacks.clear();
        for (Consumer<Result> cb : pending) {
            try { cb.accept(new Result(outcome, check.cache, delay)); }
            catch (RuntimeException e) { FileLog.e(e); }
        }
    }

    private static byte[] download() throws Exception {
        if (BuildConfig.CALAMUS_REMOTE_CONFIG_URL.isEmpty()) throw new IOException("Unconfigured");
        Request request = new Request.Builder().url(BuildConfig.CALAMUS_REMOTE_CONFIG_URL)
                .header("Accept", "application/json").header("Accept-Encoding", "identity").build();
        Call call = client.newCall(request);
        Future<byte[]> pending = transport.submit(() -> {
            try (Response response = call.execute()) {
                if (response.code() != 200 || response.body() == null) throw new IOException("Configuration unavailable");
                return read(response.body().byteStream(), SignedConfig.LIMIT);
            }
        });
        try {
            return pending.get(11, TimeUnit.SECONDS);
        } finally {
            if (!pending.isDone()) {
                call.cancel();
                pending.cancel(true);
            }
        }
    }

    private static byte[] read(InputStream input, int limit) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[2048];
        int n;
        while ((n = input.read(buffer)) != -1) {
            if (out.size() + n > limit) throw new IOException("Size limit exceeded");
            out.write(buffer, 0, n);
        }
        return out.toByteArray();
    }
}
