package oldpoint.viewpoint;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntSupplier;

public final class RoofUniformStateTest {
    private static final AtomicInteger READS = new AtomicInteger();
    private static int actual;
    private static final IntSupplier NATIVE = () -> {
        READS.incrementAndGet();
        return actual;
    };

    private static void check(boolean value, String detail) {
        if (!value) {
            throw new AssertionError(detail);
        }
    }

    private static int read(Object scene, Object p, int id, int loc) {
        return RoofUniformState.read(scene, p, id, loc, NATIVE);
    }

    public static void main(String[] args) throws InterruptedException {
        Object scene = new Object(), other = new Object(), p = new Object(), q = new Object();
        actual = 1;
        RoofUniformState.begin(scene);
        check(read(scene, p, 3, 5) == 1 && READS.get() == 1, "unknown native");
        RoofUniformState.uploaded(p, 3, 5, 1);
        for (int i = 0; i < 64; i++) {
            check(read(scene, p, 3, 5) == 1, "warmup native equivalence");
        }
        check(READS.get() == 65, "warmup performed");
        check(read(scene, p, 3, 5) == 1 && READS.get() == 65, "same draw cached");
        check(read(other, p, 3, 5) == 1 && READS.get() == 66, "foreign scene native");
        check(read(scene, q, 3, 5) == 1 && READS.get() == 67, "foreign program native");
        check(read(scene, p, 4, 5) == 1 && READS.get() == 68, "relinked id native");
        check(read(scene, p, 3, 6) == 1 && READS.get() == 69, "changed location native");
        Thread t = new Thread(() -> check(read(scene, p, 3, 5) == 1, "foreign thread native"));
        t.start();
        t.join();
        check(READS.get() == 70, "thread isolation");
        RoofUniformState.invalidate();
        check(read(scene, p, 3, 5) == 1 && READS.get() == 71, "unknown use invalidates");
        // Shadow upload must be zero even in the overhead draw scope.
        actual = 0;
        RoofUniformState.uploaded(p, 3, 5, 0);
        check(read(scene, p, 3, 5) == 0 && READS.get() == 72, "shadow transition verified");
        check(read(scene, p, 3, 5) == 0 && READS.get() == 72, "shadow remains zero");
        RoofUniformState.end();
        check(read(scene, p, 3, 5) == 0 && READS.get() == 73, "end invalidates");
        RoofUniformState.begin(scene);
        check(read(scene, p, 3, 5) == 0 && READS.get() == 74, "new scope requires upload");
        RoofUniformState.uploaded(p, 3, 5, 0);
        check(read(scene, p, 3, 5) == 0 && READS.get() == 74, "new known upload");
        RoofUniformState.begin(other);
        check(read(scene, p, 3, 5) == 0 && READS.get() == 75, "nested begin invalidation");
        RoofUniformState.uploaded(p, 3, 5, 0);
        RoofUniformState.end();
        check(read(scene, p, 3, 5) == 0 && READS.get() == 76, "nested end leaves outer unknown");
        RoofUniformState.begin(scene);
        RoofUniformState.uploaded(p, 3, 5, 0);
        actual = 1; // external divergence: periodic compare reverts to native for remainder of process.
        for (int i = 0; i < 128; i++) {
            read(scene, p, 3, 5);
        }
        int before = READS.get();
        check(read(scene, p, 3, 5) == 1 && READS.get() == before + 1, "mismatch fail-open");
        RoofUniformState.end();
        System.out.println("Roof uniform provenance, shadow, lifetime, thread and fallback checks passed.");
    }
}
