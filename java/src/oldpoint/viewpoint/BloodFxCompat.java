package oldpoint.viewpoint;

import me.zed_0xff.zombie_buddy.Patch;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import viewpoint.render.SceneData;
import zombie.characters.IsoPlayer;

/**
 * Blood FX 1.6.1 derives its hit-region ray from the view matrix, independently of Viewpoint's add-on aim API. It
 * also centres its floor blood field and relief cache on the render eye. Overhead, the eye is the distant camera, so
 * these use the player anchor instead.
 */
public final class BloodFxCompat {
    private static volatile boolean requested;
    private static volatile Sample latest;
    private static final Vector3f origin = new Vector3f();
    private static final Vector3f direction = new Vector3f();
    private static final Vector3f ground = new Vector3f();
    private static final ThreadLocal<Matrix4f> basis = ThreadLocal.withInitial(Matrix4f::new);

    public record Sample(float x, float height, float y, float dx, float dh, float dy, long sampledAt) {}

    private BloodFxCompat() {}

    /** Resolve controller input and projection together on the game thread. */
    static void sample() {
        if (!requested) {
            return;
        }
        IsoPlayer player = IsoPlayer.getInstance();
        if (!CameraController.topDownActive() || player == null || !Pointer.hasProjection()
                || !Pointer.ballisticsRay(player.getZ(), origin, direction, ground)) {
            latest = null;
            return;
        }
        latest = new Sample(origin.x, origin.y, origin.z, direction.x, direction.y, direction.z, System.nanoTime());
    }

    public static Sample current() {
        requested = true;
        Sample sample = latest;
        return sample != null && Bridge.drawTopDown() && System.nanoTime() - sample.sampledAt() < 500_000_000L
                ? sample : null;
    }

    public static Matrix4f directionMatrix(Sample ray) {
        // Aim.capture reads only row 2. World X and Y increase opposite render X and Z.
        return basis.get().m02(ray.dx()).m12(-ray.dh()).m22(ray.dy());
    }

    /** Render-space X for Blood FX's camera-centred caches: the overhead player anchor, else the given eye X. */
    public static float anchorX(float eyeX) {
        return CameraDrawing.weatherActive() > 0 ? CameraDrawing.weatherAnchor(0) : eyeX;
    }

    /** Render-space Z for Blood FX's camera-centred caches: the overhead player anchor, else the given eye Z. */
    public static float anchorZ(float eyeZ) {
        return CameraDrawing.weatherActive() > 0 ? CameraDrawing.weatherAnchor(2) : eyeZ;
    }

    /** World X for Blood FX's relief cache centre. */
    public static float reliefX(Object scene, float x) {
        return CameraDrawing.weatherActive() > 0 && scene instanceof SceneData data
                ? (float) (-CameraDrawing.weatherAnchor(0) - data.originX) : x;
    }

    /** World Y for Blood FX's relief cache centre. */
    public static float reliefY(Object scene, float y) {
        return CameraDrawing.weatherActive() > 0 && scene instanceof SceneData data
                ? (float) (-CameraDrawing.weatherAnchor(2) - data.originZ) : y;
    }

    /**
     * BloodField culls floor blood tiles beyond 45 tiles of the eye and evicts the farthest tile first. The overhead
     * camera can be more than 45 tiles from the player, which hid all floor blood around the player when zoomed out.
     */
    @Patch(className = "bloodfx.BloodField", methodName = "draw", strictMatch = false)
    public static final class FieldPatch {
        @Patch.OnEnter
        public static void enter(
                @Patch.Argument(value = 1, readOnly = false) float eyeX,
                @Patch.Argument(value = 3, readOnly = false) float eyeZ) {
            eyeX = BloodFxCompat.anchorX(eyeX);
            eyeZ = BloodFxCompat.anchorZ(eyeZ);
        }
    }

    /** Relief caches terrain lift in a 160-tile grid around its centre and evaluates every other point again. */
    @Patch(className = "bloodfx.Relief", methodName = "frame", strictMatch = false)
    public static final class ReliefPatch {
        @Patch.OnEnter
        public static void enter(
                @Patch.Argument(0) Object scene,
                @Patch.Argument(value = 1, readOnly = false) float x,
                @Patch.Argument(value = 2, readOnly = false) float y) {
            x = BloodFxCompat.reliefX(scene, x);
            y = BloodFxCompat.reliefY(scene, y);
        }
    }

    private static final float STOREY = 2.4494896f;
    private static final StackWalker walker = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);
    private static Object[] splats, held;
    private static boolean[] hidden;
    private static java.lang.reflect.Field splatCount, splatX, splatY, splatHeight;
    private static boolean splatsFailed;
    private static int heldCount = -1;

    /**
     * Blood FX draws its splats with its own shaders, which OldPoint's floor cut never reaches, so splats on a hidden
     * upper floor stayed floating in the air. For one draw, move them behind the drawn count; the exit restores the
     * array and count exactly. Blood FX advances and draws on the same thread, inside its own draw call.
     */
    public static void hideSplats() {
        heldCount = -1;
        if (splatsFailed || !CameraController.topDownActive()) {
            return;
        }
        try {
            if (splats == null) {
                Class<?> owner = Class.forName("bloodfx.BloodFx", false, walker.getCallerClass().getClassLoader());
                var array = owner.getDeclaredField("splats");
                array.setAccessible(true);
                Object[] value = (Object[]) array.get(null);
                splatCount = owner.getDeclaredField("splatCount");
                splatCount.setAccessible(true);
                Class<?> splat = value.getClass().getComponentType();
                splatX = splat.getDeclaredField("ox");
                splatY = splat.getDeclaredField("oy");
                splatHeight = splat.getDeclaredField("oh");
                splatX.setAccessible(true);
                splatY.setAccessible(true);
                splatHeight.setAccessible(true);
                held = new Object[value.length];
                hidden = new boolean[value.length];
                splats = value;
            }
            int count = Math.min(splatCount.getInt(null), splats.length);
            for (int i = 0; i < count; i++) {
                Object s = splats[i];
                int floor = (int) Math.floor(splatHeight.getFloat(s) / STOREY + 0.01f);
                hidden[i] = Interior.hidePoint(null, splatX.getFloat(s), splatY.getFloat(s), floor);
            }
            int shown = partition(splats, count, held, hidden);
            if (shown < count) {
                splatCount.setInt(null, shown);
                heldCount = count;
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            splatsFailed = true;
            System.out.println("[OldPoint] Blood FX splat floor cut off: " + error);
        }
    }

    public static void restoreSplats() {
        if (heldCount < 0) {
            return;
        }
        try {
            System.arraycopy(held, 0, splats, 0, heldCount);
            splatCount.setInt(null, heldCount);
        } catch (ReflectiveOperationException | RuntimeException error) {
            splatsFailed = true;
            System.out.println("[OldPoint] Blood FX splat restore failed: " + error);
        } finally {
            heldCount = -1;
        }
    }

    /** Copies the first count items to held, then reorders items so the shown ones come first, in their old order. */
    static int partition(Object[] items, int count, Object[] held, boolean[] hidden) {
        System.arraycopy(items, 0, held, 0, count);
        int shown = 0;
        for (int i = 0; i < count; i++) {
            if (!hidden[i]) {
                items[shown++] = held[i];
            }
        }
        int next = shown;
        for (int i = 0; i < count; i++) {
            if (hidden[i]) {
                items[next++] = held[i];
            }
        }
        return shown;
    }

    @Patch(className = "bloodfx.Gpu", methodName = "render", strictMatch = false)
    public static final class SplatCutPatch {
        @Patch.OnEnter
        public static void enter() {
            BloodFxCompat.hideSplats();
        }

        @Patch.OnExit(onThrowable = Throwable.class)
        public static void exit() {
            BloodFxCompat.restoreSplats();
        }
    }

    @Patch(className = "bloodfx.Aim", methodName = "capture", strictMatch = false)
    public static final class CapturePatch {
        @Patch.OnEnter
        public static void enter(
                @Patch.Argument(value = 0, readOnly = false) Matrix4f view,
                @Patch.Argument(value = 1, readOnly = false) float eyeX,
                @Patch.Argument(value = 2, readOnly = false) float eyeUp,
                @Patch.Argument(value = 3, readOnly = false) float eyeZ,
                @Patch.Argument(4) double originX,
                @Patch.Argument(5) double originUp,
                @Patch.Argument(6) double originZ) {
            Sample ray = BloodFxCompat.current();
            if (ray != null) {
                view = BloodFxCompat.directionMatrix(ray);
                eyeX = (float) (-ray.x() - originX);
                eyeUp = (float) (ray.height() - originUp);
                eyeZ = (float) (-ray.y() - originZ);
            }
        }
    }
}
