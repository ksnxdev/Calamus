package ksnxdev.calamus;

import java.security.PublicKey;
import java.security.SignatureException;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

public final class ConfigRefresh {
    public enum Outcome { VERIFIED, CACHED, UNAVAILABLE, EXPIRED, SIGNATURE, ROLLBACK, INVALID, STORAGE }

    static final class Check {
        final Outcome network, cache;
        Check(Outcome network, Outcome cache) {
            this.network = network;
            this.cache = cache;
        }
    }

    interface Source { byte[] read() throws Exception; }

    private ConfigRefresh() {}

    static Check run(ConfigStore store, Map<String, PublicKey> trust, Source source,
                       LongSupplier wall, LongSupplier elapsed, Consumer<ConfigStore.Snapshot> apply) throws Exception {
        Outcome cache;
        try {
            ConfigStore.Snapshot snapshot = store.cached(trust, wall.getAsLong(), elapsed.getAsLong());
            apply.accept(snapshot);
            cache = snapshot == null ? Outcome.UNAVAILABLE : Outcome.CACHED;
        } catch (SignedConfig.Stale e) {
            apply.accept(null);
            cache = Outcome.EXPIRED;
        } catch (SignedConfig.Rollback e) {
            apply.accept(null);
            cache = Outcome.ROLLBACK;
        } catch (SignatureException e) {
            apply.accept(null);
            cache = Outcome.SIGNATURE;
        } catch (Exception e) {
            apply.accept(null);
            cache = Outcome.INVALID;
        }
        byte[] raw;
        try {
            raw = source.read();
        } catch (Exception e) {
            return new Check(Outcome.UNAVAILABLE, cache);
        }
        SignedConfig config;
        try {
            config = SignedConfig.verify(raw, trust);
        } catch (SignatureException e) {
            return new Check(Outcome.SIGNATURE, cache);
        } catch (Exception e) {
            return new Check(Outcome.INVALID, cache);
        }
        try {
            apply.accept(store.accept(config, raw, wall.getAsLong(), elapsed.getAsLong()));
            return new Check(Outcome.VERIFIED, cache);
        } catch (SignedConfig.Rollback e) {
            return new Check(Outcome.ROLLBACK, cache);
        } catch (SignedConfig.Stale e) {
            return new Check(Outcome.EXPIRED, cache);
        } catch (Exception e) {
            apply.accept(null);
            return new Check(Outcome.STORAGE, cache);
        }
    }
}
