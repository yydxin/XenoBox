package android.util;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * TEST-ONLY functional stand-in for {@code android.util.Base64}.
 *
 * <p>Local JVM unit tests run against the mockable android.jar, whose
 * {@code Base64} methods just throw {@code RuntimeException("Stub!")}. The
 * share-link parsers under test (via {@code moe.matsuri.nb4a.utils.Util} and
 * {@code NGUtil}) need a working decoder, so the test source set shadows the
 * stub with this implementation backed by {@link java.util.Base64}. Test
 * classes precede the mockable android.jar on the unit-test classpath, which
 * is what makes the shadowing work. This class must never move to a main
 * source set.
 *
 * <p>Semantics are deliberately strict, mirroring what the parsers rely on in
 * production: characters outside the selected alphabet (other than
 * whitespace) raise {@link IllegalArgumentException} — that is what makes
 * {@code NGUtil.decode} return "" for non-Base64 input such as a vless://
 * URL, letting {@code parseV2Ray} fall through to the standard-format parser.
 * Missing padding is tolerated, like Android's decoder.
 */
public final class Base64 {

    public static final int DEFAULT = 0;
    public static final int NO_PADDING = 1;
    public static final int NO_WRAP = 2;
    public static final int CRLF = 4;
    public static final int URL_SAFE = 8;
    public static final int NO_CLOSE = 16;

    private Base64() {
    }

    public static byte[] decode(String str, int flags) {
        return decode(str.getBytes(StandardCharsets.US_ASCII), flags);
    }

    public static byte[] decode(byte[] input, int flags) {
        return decode(input, 0, input.length, flags);
    }

    public static byte[] decode(byte[] input, int offset, int len, int flags) {
        boolean urlSafe = (flags & URL_SAFE) != 0;
        StringBuilder cleaned = new StringBuilder(len);
        for (int i = offset; i < offset + len; i++) {
            char c = (char) (input[i] & 0xFF);
            if (c == ' ' || c == '\t' || c == '\r' || c == '\n') {
                continue;
            }
            boolean alphabet = (c >= 'A' && c <= 'Z')
                    || (c >= 'a' && c <= 'z')
                    || (c >= '0' && c <= '9')
                    || (urlSafe ? (c == '-' || c == '_') : (c == '+' || c == '/'))
                    || c == '=';
            if (!alphabet) {
                throw new IllegalArgumentException("bad base-64");
            }
            cleaned.append(c);
        }
        String body = cleaned.toString();
        int end = body.length();
        while (end > 0 && body.charAt(end - 1) == '=') {
            end--;
        }
        body = body.substring(0, end);
        if (body.indexOf('=') >= 0) {
            throw new IllegalArgumentException("bad base-64");
        }
        int remainder = body.length() % 4;
        if (remainder == 1) {
            throw new IllegalArgumentException("bad base-64");
        }
        StringBuilder padded = new StringBuilder(body);
        if (remainder == 2) {
            padded.append("==");
        } else if (remainder == 3) {
            padded.append('=');
        }
        java.util.Base64.Decoder decoder = urlSafe
                ? java.util.Base64.getUrlDecoder()
                : java.util.Base64.getDecoder();
        return decoder.decode(padded.toString());
    }

    public static byte[] encode(byte[] input, int flags) {
        return encode(input, 0, input.length, flags);
    }

    public static byte[] encode(byte[] input, int offset, int len, int flags) {
        boolean urlSafe = (flags & URL_SAFE) != 0;
        java.util.Base64.Encoder encoder = urlSafe
                ? java.util.Base64.getUrlEncoder()
                : java.util.Base64.getEncoder();
        if ((flags & NO_PADDING) != 0) {
            encoder = encoder.withoutPadding();
        }
        return encoder.encode(Arrays.copyOfRange(input, offset, offset + len));
    }

    public static String encodeToString(byte[] input, int flags) {
        return new String(encode(input, flags), StandardCharsets.US_ASCII);
    }

    public static String encodeToString(byte[] input, int offset, int len, int flags) {
        return new String(encode(input, offset, len, flags), StandardCharsets.US_ASCII);
    }
}
