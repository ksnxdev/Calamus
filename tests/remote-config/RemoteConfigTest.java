package ksnxdev.calamus;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Map;
import okio.ByteString;

public final class RemoteConfigTest {
    public static void main(String[] args) throws Exception {
        Path dir = Path.of(args[0]);
        PublicKey primary = key(dir.resolve("first.der"));
        PublicKey secondary = key(dir.resolve("second.der"));
        Map<String, PublicKey> first = Map.of(id(primary), primary);
        Map<String, PublicKey> second = Map.of(id(secondary), secondary);
        byte[] raw = Files.readAllBytes(dir.resolve("one"));
        SignedConfig one = SignedConfig.verify(raw, first);
        check(one.fresh(one.issued) && !one.fresh(0) && !one.fresh(one.expires + 301));
        SignedConfig two = SignedConfig.verify(Files.readAllBytes(dir.resolve("two")), first);
        two.checkFloor(one.revision, one.digest);
        one.checkFloor(one.revision, one.digest);
        check(SignedConfig.verify(Files.readAllBytes(dir.resolve("mini")), first).announce);
        reject(() -> one.checkFloor(two.revision, two.digest));
        reject(() -> one.checkFloor(one.revision, two.digest));
        reject(() -> SignedConfig.verify(raw, second));
        byte[] rotated = Files.readAllBytes(dir.resolve("rotated"));
        SignedConfig.verify(rotated, first);
        SignedConfig.verify(rotated, second);
        try (var files = Files.list(dir.resolve("reject"))) {
            for (Path invalid : files.toList()) {
                try { reject(() -> SignedConfig.verify(Files.readAllBytes(invalid), first)); }
                catch (AssertionError e) { throw new AssertionError(invalid.toString(), e); }
            }
        }
        System.out.println("Java signature, parser, rotation, expiry and rollback cases passed");
    }

    private static PublicKey key(Path file) throws Exception {
        return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(Files.readAllBytes(file)));
    }

    private static String id(PublicKey key) {
        return ByteString.of(key.getEncoded()).sha256().hex();
    }

    interface Checked { void run() throws Exception; }
    private static void reject(Checked action) throws Exception {
        try { action.run(); } catch (Exception expected) { return; }
        throw new AssertionError("Unexpected acceptance");
    }
    private static void check(boolean value) {
        if (!value) throw new AssertionError();
    }
}
