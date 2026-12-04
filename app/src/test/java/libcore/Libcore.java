package libcore;

/**
 * TEST-ONLY no-op stand-in for the gomobile-generated {@code libcore.Libcore}.
 *
 * <p>{@code io.nekohasekai.sagernet.ktx.Logs} forwards every log line to
 * {@link #nekoLogPrintln(String)}, which is a native (Go) method in the real
 * AAR and cannot run on a desktop JVM. {@code parseV2Ray} logs from its
 * legacy-format fallback branches (v2rayN / Kitsunebi attempts always fail
 * for standard vless:// links and land in a {@code Logs.i} catch block), so
 * the parser duel test needs this shadow to let those branches complete.
 * Test classes precede library jars on the unit-test classpath, which is
 * what makes the shadowing work. This class must never move to a main
 * source set.
 */
public final class Libcore {

    private Libcore() {
    }

    public static void nekoLogPrintln(String message) {
        // No-op: JVM unit tests have no Go core attached.
    }
}
