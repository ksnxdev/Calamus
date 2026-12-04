package ksnxdev.calamus;

import android.app.Instrumentation;
import android.content.Context;
import android.content.ContentValues;
import android.database.sqlite.SQLiteDatabase;
import android.os.Bundle;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Collections;
import java.util.Map;
import okio.ByteString;

public class StateInstrumentation extends Instrumentation {
    private String phase;
    public void onCreate(Bundle args) {
        super.onCreate(args);
        phase = args.getString("phase");
        start();
    }

    private byte[] asset(String name) throws Exception {
        try (InputStream input = getContext().getAssets().open(name)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[1024];
            int n;
            while ((n = input.read(buf)) != -1) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }

    public void onStart() {
        Bundle result = new Bundle();
        try {
            Context ctx = getTargetContext();
            PublicKey key = KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(asset("first.der")));
            Map<String, PublicKey> keys = Collections.singletonMap(ByteString.of(key.getEncoded()).sha256().hex(), key);
            byte[] older = asset("one"), newer = asset("two");
            SignedConfig one = SignedConfig.verify(older, keys), two = SignedConfig.verify(newer, keys);
            long now = two.issued;
            for (String file : new String[]{"one", "rotated"}) {
                String wire = new String(asset(file), java.nio.charset.StandardCharsets.US_ASCII);
                check(Legacy35.code(wire, key) == 35 && Legacy37.code(wire, key) == ("one".equals(file) ? 37 : 38));
            }
            try (ConfigStore store = new ConfigStore(ctx)) {
                if ("write".equals(phase)) {
                    check(store.cached(keys, now, 0) == null);
                    store.accept(one, older, now, 20);
                    store.accept(two, newer, now, 20);
                } else {
                    ConfigStore.Snapshot[] active = {null};
                    ConfigRefresh.Source offlineSource = () -> { throw new java.net.UnknownHostException(); };
                    ConfigRefresh.Check check = ConfigRefresh.run(store, keys, offlineSource, () -> now, () -> 21, v -> active[0] = v);
                    check(check.network == ConfigRefresh.Outcome.UNAVAILABLE && check.cache == ConfigRefresh.Outcome.CACHED);
                    ConfigStore.Snapshot offline = active[0];
                    check(ConfigRefresh.run(store, keys, () -> older, () -> now, () -> 21, v -> active[0] = v).network == ConfigRefresh.Outcome.ROLLBACK);
                    check(active[0] != null && active[0].config.announce);
                    check(ConfigRefresh.run(store, keys, offlineSource, () -> two.expires + 301, () -> 21, v -> active[0] = v).cache == ConfigRefresh.Outcome.EXPIRED);
                    check(active[0] == null);
                    check(offline != null && offline.config.announce && offline.config.revision == two.revision);
                    check(!offline.usable(now, 21 + SignedConfig.MAX_LIFE + 1000));
                    check(!offline.usable(now - 1000, 21));
                    rollback(() -> store.accept(one, older, now, 22));
                    byte[] conflict = asset("conflict");
                    rollback(() -> store.accept(SignedConfig.verify(conflict, keys), conflict, now, 22));
                    File db = new File(ctx.getNoBackupFilesDir(), "remote-config-v2.db");
                    try (SQLiteDatabase mutable = SQLiteDatabase.openDatabase(db.toString(), null, SQLiteDatabase.OPEN_READWRITE)) {
                        ContentValues damage = new ContentValues();
                        damage.put("envelope", new byte[]{1,2,3});
                        mutable.update("state", damage, "id=1", null);
                    }
                    boolean rejected = false;
                    try { store.cached(keys, now, 23); } catch (Exception expected) { rejected = true; }
                    check(rejected);
                    check(ConfigRefresh.run(store, keys, offlineSource, () -> now, () -> 23, v -> active[0] = v).cache == ConfigRefresh.Outcome.INVALID);
                    check(active[0] == null);
                    rollback(() -> store.accept(one, older, now, 23));
                    store.accept(two, newer, now, 23);
                    try (SQLiteDatabase mutable = SQLiteDatabase.openDatabase(db.toString(), null, SQLiteDatabase.OPEN_READWRITE)) {
                        mutable.delete("state", null, null);
                    }
                    rollback(() -> store.accept(one, older, now, 24));
                    store.accept(two, newer, now, 24);
                }
            }
            result.putString("result", "ConfigStore passed " + phase);
            finish(-1, result);
        } catch (Throwable e) {
            result.putString("error", android.util.Log.getStackTraceString(e));
            finish(0, result);
        }
    }

    interface Operation { void run() throws Exception; }
    private void rollback(Operation op) throws Exception {
        try { op.run(); } catch (SignedConfig.Rollback expected) { return; }
        throw new AssertionError("Expected rollback rejection");
    }
    private void check(boolean value) {
        if (!value) throw new AssertionError();
    }
}
