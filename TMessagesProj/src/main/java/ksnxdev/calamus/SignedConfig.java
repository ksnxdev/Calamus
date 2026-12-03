package ksnxdev.calamus;

import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.security.PublicKey;
import java.security.Signature;
import java.security.SignatureException;
import java.security.interfaces.RSAPublicKey;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import okio.ByteString;

final class SignedConfig {
    static final int LIMIT = 16384;
    static final long FLOOR = 1796299761L;
    static final long END = 4102444800L;
    static final long SKEW = 300;
    static final long MAX_LIFE = 30 * 86400;
    final long revision, issued, expires;
    final int versionCode;
    final String versionName, tag, digest;
    final boolean announce, ios;

    private SignedConfig(Map<String,Object> payload, byte[] raw) throws IOException {
        if (payload.containsKey("compatKeyId")) {
            fields(payload, "schema", "protocol", "keyId", "compatKeyId", "revision", "issuedAt", "expiresAt", "release", "update", "features");
        } else {
            fields(payload, "schema", "protocol", "keyId", "revision", "issuedAt", "expiresAt", "release", "update", "features");
        }
        number(payload, "schema", 1, 1);
        number(payload, "protocol", 2, 2);
        issued = number(payload, "issuedAt", FLOOR - SKEW, END);
        expires = number(payload, "expiresAt", issued + 1, Math.min(END, issued + MAX_LIFE));
        revision = number(payload, "revision", Math.max(FLOOR, issued), Math.min(issued + SKEW, END));
        digest = ByteString.of(raw).sha256().hex();
        Map<String,Object> legacy = child(payload, "update");
        releaseFields(legacy);
        require(number(legacy, "versionCode", 35, 35) == 35 && "1.8.12 Beta".equals(legacy.get("versionName"))
                && !bool(legacy, "announce"));
        Map<String,Object> release = child(payload, "release");
        releaseFields(release);
        versionCode = (int) number(release, "versionCode", 35, 2100000000);
        versionName = string(release, "versionName");
        tag = string(release, "tag");
        announce = bool(release, "announce");
        Map<String,Object> features = child(payload, "features");
        fields(features, "iosMessageMenu");
        ios = bool(features, "iosMessageMenu");
    }

    boolean fresh(long now) {
        return now >= issued - SKEW && now <= expires + SKEW;
    }

    void checkFloor(long highest, String previousDigest) throws Rollback {
        if (revision < highest || (revision == highest && !digest.equals(previousDigest))) throw new Rollback();
    }

    static final class Rollback extends IOException {}
    static final class Stale extends IOException {}

    static SignedConfig verify(byte[] envelope, Map<String, PublicKey> keys) throws Exception {
        Map<String,Object> outer = parse(envelope, LIMIT);
        boolean dual = outer.containsKey("primarySignature");
        if (dual) fields(outer, "payload", "signature", "primarySignature");
        else fields(outer, "payload", "signature");
        byte[] raw = decode(string(outer, "payload"), 8192);
        byte[] proof = decode(string(outer, "signature"), 384);
        Map<String,Object> payload = parse(raw, 8192);
        String id = string(payload, "keyId");
        require(dual == payload.containsKey("compatKeyId") && id.matches("[0-9a-f]{64}"));
        if (dual) {
            String compat = string(payload, "compatKeyId");
            require(compat.matches("[0-9a-f]{64}") && !compat.equals(id) && proof.length == 384);
            byte[] primary = decode(string(outer, "primarySignature"), 384);
            require(primary.length == 384);
            if (keys.containsKey(id)) proof = primary;
            else id = compat;
        }
        PublicKey key = keys.get(id);
        if (!(key instanceof RSAPublicKey) || ((RSAPublicKey) key).getModulus().bitLength() != 3072
                || !id.equals(ByteString.of(key.getEncoded()).sha256().hex()) || proof.length != 384) {
            throw new SignatureException();
        }
        Signature verifier = Signature.getInstance("SHA256withRSA");
        verifier.initVerify(key);
        verifier.update(raw);
        if (!verifier.verify(proof)) throw new SignatureException();
        return new SignedConfig(payload, raw);
    }

    private static void releaseFields(Map<String,Object> release) throws IOException {
        fields(release, "versionCode", "versionName", "tag", "announce");
        String name = string(release, "versionName");
        require(name.matches("(0|[1-9][0-9]{0,5})(\\.(0|[1-9][0-9]{0,5})){1,2}( Beta)?"));
        require(("v" + name.replace(" Beta", "-beta")).equals(release.get("tag")));
        long code = number(release, "versionCode", 35, 2100000000);
        require((code == 35) == name.equals("1.8.12 Beta"));
        if (code > 35) {
            String[] parts = name.split(" ")[0].split("\\.");
            int major = Integer.parseInt(parts[0]);
            int minor = Integer.parseInt(parts[1]);
            require(major > 1 || (major == 1 && minor >= 9));
            require(code > 38 || name.equals("1.9 Beta"));
        }
    }

    private static byte[] decode(String value, int limit) throws IOException {
        require(value.length() <= ((limit + 2) / 3) * 4);
        ByteString decoded = ByteString.decodeBase64(value);
        require(decoded != null && decoded.size() <= limit && decoded.base64().equals(value));
        return decoded.toByteArray();
    }

    static Map<String,Object> parse(byte[] raw, int limit) throws IOException {
        require(raw.length > 0 && raw.length <= limit);
        for (byte b : raw) require(b == 9 || b == 10 || b == 13 || (b >= 32 && b <= 126 && b != 92));
        try (JsonReader in = new JsonReader(new StringReader(new String(raw, StandardCharsets.US_ASCII)))) {
            in.setStrictness(Strictness.STRICT);
            Map<String,Object> result = object(in, 1);
            require(in.peek() == JsonToken.END_DOCUMENT);
            return result;
        }
    }

    private static Map<String,Object> object(JsonReader in, int depth) throws IOException {
        require(depth <= 3 && in.peek() == JsonToken.BEGIN_OBJECT);
        in.beginObject();
        Map<String,Object> result = new HashMap<>();
        while (in.hasNext()) {
            String name = in.nextName();
            require(!result.containsKey(name) && result.size() < 12);
            Object value;
            switch (in.peek()) {
                case BEGIN_OBJECT: value = object(in, depth + 1); break;
                case BOOLEAN: value = in.nextBoolean(); break;
                case STRING: value = in.nextString(); break;
                case NUMBER:
                    String literal = in.nextString();
                    require(literal.matches("0|[1-9][0-9]{0,9}"));
                    value = Long.parseLong(literal);
                    break;
                default: throw new IOException("Unsupported JSON token");
            }
            result.put(name, value);
        }
        in.endObject();
        return result;
    }

    private static void fields(Map<String,Object> obj, String... names) throws IOException {
        require(obj.keySet().equals(new HashSet<>(Arrays.asList(names))));
    }

    @SuppressWarnings("unchecked")
    private static Map<String,Object> child(Map<String,Object> obj, String name) throws IOException {
        require(obj.get(name) instanceof Map);
        return (Map<String,Object>) obj.get(name);
    }

    private static boolean bool(Map<String,Object> obj, String name) throws IOException {
        require(obj.get(name) instanceof Boolean);
        return (boolean) obj.get(name);
    }

    private static String string(Map<String,Object> obj, String name) throws IOException {
        require(obj.get(name) instanceof String);
        return (String) obj.get(name);
    }

    private static long number(Map<String,Object> obj, String name, long low, long high) throws IOException {
        require(obj.get(name) instanceof Long);
        long value = (long) obj.get(name);
        require(value >= low && value <= high);
        return value;
    }

    private static void require(boolean valid) throws IOException {
        if (!valid) throw new IOException("Invalid signed configuration");
    }
}
