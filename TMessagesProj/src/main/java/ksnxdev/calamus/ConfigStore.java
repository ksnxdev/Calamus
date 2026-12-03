package ksnxdev.calamus;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.provider.Settings;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.Key;
import java.security.KeyStore;
import java.security.PublicKey;
import java.util.Collections;
import java.util.Map;
import javax.crypto.KeyGenerator;
import javax.crypto.Mac;

final class ConfigStore implements AutoCloseable {
    private static final String PREFIX = "calamus.rc.v2.";
    private final SQLiteDatabase db;
    private final KeyStore keys;
    private final int boot;

    ConfigStore(Context ctx) throws Exception {
        keys = KeyStore.getInstance("AndroidKeyStore");
        keys.load(null);
        boot = Settings.Global.getInt(ctx.getContentResolver(), "boot_count", -1);
        db = SQLiteDatabase.openOrCreateDatabase(new File(ctx.getNoBackupFilesDir(), "remote-config-v2.db"), null);
        try {
            db.execSQL("PRAGMA synchronous=FULL");
            db.execSQL("CREATE TABLE IF NOT EXISTS state (id INTEGER PRIMARY KEY CHECK(id=1), revision INTEGER NOT NULL, digest TEXT NOT NULL, wall INTEGER NOT NULL, elapsed INTEGER NOT NULL, boot INTEGER NOT NULL, stamp BLOB NOT NULL, envelope BLOB NOT NULL)");
        } catch (RuntimeException error) {
            db.close();
            throw error;
        }
    }

    static final class Snapshot {
        final SignedConfig config;
        final long wall, elapsed;
        Snapshot(SignedConfig config, long wall, long elapsed) {
            this.config = config;
            this.wall = wall;
            this.elapsed = elapsed;
        }

        boolean usable(long now, long uptime) {
            long lower = wall + Math.max(0, uptime - elapsed);
            return now >= lower - SignedConfig.SKEW && config.fresh(Math.max(now, lower));
        }
    }

    private void checkFences(SignedConfig config) throws Exception {
        for (String alias : Collections.list(keys.aliases())) {
            if (!alias.startsWith(PREFIX)) continue;
            String[] parts = alias.substring(PREFIX.length()).split("_", -1);
            if (parts.length != 2 || !parts[0].matches("[0-9]{10}") || !parts[1].matches("[0-9a-f]{64}"))
                throw new IOException("Invalid configuration fence");
            config.checkFloor(Long.parseLong(parts[0]), parts[1]);
        }
    }

    private byte[] stamp(String alias, long wall, long elapsed, int bootId) throws Exception {
        Key key = keys.getKey(alias, null);
        if (key == null) return null;
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(key);
        return mac.doFinal(ByteBuffer.allocate(20).putLong(wall).putLong(elapsed).putInt(bootId).array());
    }

    private boolean authenticClock(Cursor row) throws Exception {
        if (row.isNull(5) || row.getBlob(5).length != 32) return false;
        String alias = PREFIX + row.getLong(0) + "_" + row.getString(1);
        byte[] expected = stamp(alias, row.getLong(2), row.getLong(3), row.getInt(4));
        return expected != null && MessageDigest.isEqual(expected, row.getBlob(5));
    }

    Snapshot cached(Map<String,PublicKey> trust, long wall, long elapsed) throws Exception {
        try (Cursor row = db.rawQuery("SELECT revision,digest,wall,elapsed,boot,substr(stamp,1,33),substr(envelope,1,16385) FROM state WHERE id=1", null)) {
            if (!row.moveToFirst()) return null;
            SignedConfig config = SignedConfig.verify(row.getBlob(6), trust);
            if (row.getLong(0) != config.revision || !config.digest.equals(row.getString(1))) throw new IOException("Cache mismatch");
            checkFences(config);
            if (!authenticClock(row)) throw new IOException("Invalid cache metadata");
            long anchor = row.getLong(2);
            long start = boot >= 0 && boot == row.getInt(4) ? row.getLong(3) : elapsed;
            if (!config.fresh(anchor) || start < 0 || start > elapsed) throw new SignedConfig.Stale();
            Snapshot result = new Snapshot(config, anchor, start);
            if (!result.usable(wall, elapsed)) throw new SignedConfig.Stale();
            return result;
        }
    }

    Snapshot accept(SignedConfig config, byte[] raw, long wall, long elapsed) throws Exception {
        if (!config.fresh(wall)) throw new SignedConfig.Stale();
        db.beginTransaction();
        String alias = alias(config);
        try {
            checkFences(config);
            try (Cursor row = db.rawQuery("SELECT revision,digest,wall,elapsed,boot,substr(stamp,1,33) FROM state WHERE id=1", null)) {
                if (row.moveToFirst() && authenticClock(row)) {
                    config.checkFloor(row.getLong(0), row.getString(1));
                    long previous = row.getLong(2);
                    if (boot >= 0 && boot == row.getInt(4)) previous += Math.max(0, elapsed - row.getLong(3));
                    if (wall < previous - SignedConfig.SKEW) throw new SignedConfig.Stale();
                    wall = Math.max(wall, previous);
                    if (!config.fresh(wall)) throw new SignedConfig.Stale();
                }
            }
            if (!keys.containsAlias(alias)) {
                KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, "AndroidKeyStore");
                generator.init(new KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN).build());
                generator.generateKey();
            }
            ContentValues values = new ContentValues();
            values.put("id", 1);
            values.put("revision", config.revision);
            values.put("digest", config.digest);
            values.put("wall", wall);
            values.put("elapsed", elapsed);
            values.put("boot", boot);
            values.put("stamp", stamp(alias, wall, elapsed, boot));
            values.put("envelope", raw);
            db.replaceOrThrow("state", null, values);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        for (String old : Collections.list(keys.aliases())) {
            if (old.startsWith(PREFIX) && old.compareTo(alias) < 0) keys.deleteEntry(old);
        }
        return new Snapshot(config, wall, elapsed);
    }

    private static String alias(SignedConfig config) {
        return PREFIX + config.revision + "_" + config.digest;
    }

    public void close() {
        db.close();
    }
}
