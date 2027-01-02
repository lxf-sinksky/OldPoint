package oldpoint.viewpoint;

import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.IntSupplier;

/** Provenance for the interior switch written by this renderer, scoped to one drawing thread and scene. */
public final class RoofUniformState {
    private static final long WARMUP = 64, CHECK_EVERY = 128;
    private static final boolean VERIFY_ALL = Boolean.getBoolean("oldpoint.roofUniformVerify");
    private static final boolean OFF = Boolean.getBoolean("oldpoint.roofUniformOff");
    private static volatile boolean disabled;
    public static final boolean DIAGNOSTICS = Boolean.getBoolean("oldpoint.roofUniformDiagnostics");
    private static final ConcurrentHashMap<String, LongAdder> counters = new ConcurrentHashMap<>();

    static {
        if (DIAGNOSTICS) {
            for (String key : new String[] {
                    "begin", "not_overhead", "no_uniform", "no_snapshot", "empty_models", "eligible",
                    "scope_begin", "scope_end", "upload", "upload_without_scope", "read_known", "read_native",
                    "read_reused", "read_unknown", "unknown_no_scope", "unknown_foreign_scene",
                    "unknown_program", "unknown_no_upload", "unknown_changed_id", "unknown_changed_location",
                    "unknown_disabled", "roof_sprite_unbound", "roof_sprite_not_resident", "roof_candidate",
                    "roof_selected", "published_empty", "published_nonempty", "capture_reset"
            }) {
                counters.put(key, new LongAdder());
            }
            Runtime.getRuntime().addShutdownHook(new Thread(
                    () -> reportDiagnostics("exit"), "OldPointRoofUniformDiagnostics"));
        }
    }

    /** Test-only counters; ordinary FPS runs must leave diagnostics off. */
    public static void diagnostic(String key) {
        if (DIAGNOSTICS) {
            LongAdder n = counters.get(key);
            n.increment();
            if (key.equals("begin") && n.sum() % 8192 == 0) {
                reportDiagnostics("periodic");
            }
        }
    }

    private static void reportDiagnostics(String phase) {
        var summary = new java.util.TreeMap<String, Long>();
        counters.forEach((key, count) -> summary.put(key, count.sum()));
        System.out.println("[OldPoint] roof uniform diagnostic " + phase + " " + summary);
    }

    private record Value(int id, int location, int value) {}

    private static final class Scope {
        Object scene, program;
        Value uploaded;
        final WeakHashMap<Object, Value> verified = new WeakHashMap<>();
        long checks, reused, unknown;
    }

    private static final ThreadLocal<Scope> state = ThreadLocal.withInitial(Scope::new);

    private RoofUniformState() {}

    public static void begin(Object scene) {
        diagnostic("scope_begin");
        Scope s = state.get();
        s.scene = scene;
        invalidate();
    }

    public static void end() {
        diagnostic("scope_end");
        Scope s = state.get();
        s.scene = null;
        invalidate();
    }

    public static void invalidate() {
        Scope s = state.get();
        s.program = null;
        s.uploaded = null;
    }

    public static boolean belongsTo(Object scene) {
        return scene != null && scene == state.get().scene;
    }

    public static void uploaded(Object program, int id, int location, int value) {
        Scope s = state.get();
        if (s.scene != null && program != null && id > 0 && location >= 0 && (value == 0 || value == 1)) {
            s.program = program;
            s.uploaded = new Value(id, location, value);
            diagnostic("upload");
        } else {
            diagnostic("upload_without_scope");
        }
    }

    public static int read(Object scene, Object program, int id, int location, IntSupplier nativeRead) {
        Scope s = state.get();
        Value known = s.uploaded;
        if (OFF || disabled || scene == null || scene != s.scene || program != s.program || known == null
                || known.id != id || known.location != location) {
            s.unknown++;
            diagnostic("read_unknown");
            diagnostic("read_native");
            if (DIAGNOSTICS) {
                String reason = OFF || disabled ? "unknown_disabled"
                        : s.scene == null ? "unknown_no_scope"
                        : scene == null || scene != s.scene ? "unknown_foreign_scene"
                        : known == null ? "unknown_no_upload"
                        : program != s.program ? "unknown_program"
                        : known.id != id ? "unknown_changed_id" : "unknown_changed_location";
                diagnostic(reason);
            }
            return nativeRead.getAsInt();
        }

        // Validate the actual GL value on warmup, a changed program/location/value, and periodically.
        // Never trust a value not uploaded in this exact draw scope, including unknown shader paths.
        s.checks++;
        diagnostic("read_known");
        if (VERIFY_ALL || s.checks <= WARMUP || s.checks % CHECK_EVERY == 0
                || !known.equals(s.verified.get(program))) {
            diagnostic("read_native");
            int actual = nativeRead.getAsInt();
            if (actual != known.value) {
                disabled = true;
                System.err.println("[OldPoint] roof interior uniform disagreed; native reads restored for session");
                return actual;
            }
            s.verified.put(program, known);
            return actual;
        }
        s.reused++;
        diagnostic("read_reused");
        if (s.reused == 1 || s.reused % 4096 == 0) {
            System.out.println("[OldPoint] roof uniform readbacks avoided=" + s.reused
                    + ", known=" + s.checks + ", unknown=" + s.unknown);
        }
        return known.value;
    }
}
