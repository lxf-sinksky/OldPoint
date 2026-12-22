package oldpoint.viewpoint;

import java.util.function.Supplier;

/** Keep the failure latch independent of VP classes, even if SettingsMirror cannot link. */
final class SettingsSync {
    private static volatile boolean enabled = true;

    private SettingsSync() {}

    static boolean enabled() {
        return enabled;
    }

    static synchronized void disable(Throwable error) {
        if (!enabled) return;
        enabled = false;
        System.err.println("[OldPoint] Viewpoint menu sync disabled until restart. "
                + "Use PZAPI.ModOptions for OldPoint settings. " + error);
    }

    static void run(Runnable action) {
        if (!enabled) return;
        try {
            action.run();
        } catch (LinkageError | RuntimeException error) {
            disable(error);
        }
    }

    static <T> T call(Supplier<T> action, T fallback) {
        if (!enabled) return fallback;
        try {
            return action.get();
        } catch (LinkageError | RuntimeException error) {
            disable(error);
            return fallback;
        }
    }
}
