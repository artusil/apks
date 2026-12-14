package veilbridge;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The mod-side half of the {@code GL.getCapabilities} probe.
 *
 * <p>0.7.9's log left one anonymous wall: a raw LWJGL call somewhere in the
 * pack reaches {@code GL.getCapabilities()} with no capabilities set, throws
 * {@code IllegalStateException: No GLCapabilities instance set}, and the stack
 * that would name the caller is trimmed by the JVM's fast-throw before the log
 * sees it. The merged overwrite in {@code VbGlNoCapsProbe} captures a fresh
 * stack at the throw site and hands it here reflectively; this class logs the
 * first call per distinct stack, so the next log names every raw-GL caller
 * instead of one anonymous "Caught error loading resourcepacks".
 *
 * <p>One entry per distinct stack: the same caller hitting the wall a thousand
 * times in a loop prints once.
 */
public final class VeilGlDiagnostic {

    private static final Set<String> NO_CAPS_SITES = ConcurrentHashMap.newKeySet();

    private VeilGlDiagnostic() {}

    /**
     * Called reflectively from the merged {@code GL.getCapabilities} overwrite.
     * Never throws: the overwrite must still deliver its own
     * {@code IllegalStateException} to the caller.
     */
    public static void noCaps(String stack) {
        if (NO_CAPS_SITES.add(stack)) {
            VeilGlShim.hint("GL.getCapabilities with no capabilities; caller stack:" + stack);
        }
    }
}
