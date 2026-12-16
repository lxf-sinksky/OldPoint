package oldpoint.viewpoint;

import me.zed_0xff.zombie_buddy.Patch;
import viewpoint.render.SceneData;

/**
 * Project Viewpoint Near Vegetation draws its falling leaves only within 18 tiles of {@code SceneData.viewer}, the
 * render camera. Overhead, that camera sits far behind the player, so leaves near the player vanished when zoomed
 * out. While the leaf uniforms are set, the viewer is moved to the overhead player anchor and then restored.
 */
public final class NearVegetationCompat {
    private static SceneData moved;
    private static float savedX;
    private static float savedZ;

    private NearVegetationCompat() {}

    /** Moves the scene viewer to the overhead player anchor. Render thread only. */
    public static void enter(SceneData scene) {
        moved = null;
        if (scene == null || CameraDrawing.weatherActive() <= 0) {
            return;
        }
        moved = scene;
        savedX = scene.viewerX;
        savedZ = scene.viewerZ;
        scene.viewerX = CameraDrawing.weatherAnchor(0);
        scene.viewerZ = CameraDrawing.weatherAnchor(2);
    }

    /** Restores the viewer moved by {@link #enter}. */
    public static void exit() {
        SceneData scene = moved;
        moved = null;
        if (scene != null) {
            scene.viewerX = savedX;
            scene.viewerZ = savedZ;
        }
    }

    @Patch(className = "pz.viewpointvegetation.FallingLeaves", methodName = "beforeDraw", strictMatch = false)
    public static final class LeavesPatch {
        @Patch.OnEnter
        public static void enter(@Patch.Argument(0) SceneData scene) {
            NearVegetationCompat.enter(scene);
        }

        @Patch.OnExit(onThrowable = Throwable.class)
        public static void exit() {
            NearVegetationCompat.exit();
        }
    }
}
