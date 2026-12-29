package oldpoint.viewpoint;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import me.zed_0xff.zombie_buddy.Patch;
import viewpoint.packs.PackBind;
import viewpoint.render.PackModel;
import viewpoint.render.SceneData;
import zombie.iso.IsoObject;
import zombie.iso.objects.IsoTree;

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

    /**
     * That mod gives a tree its model only when Viewpoint has none bound to it, so ModelPacks.bind knows nothing about
     * these trees. Remember the model it placed, or a partial fade and the crown cut skip the whole tree.
     */
    private static final Map<IsoTree, PackModel> placedModels = Collections.synchronizedMap(new WeakHashMap<>());
    private static final ThreadLocal<PackModel[]> placing = new ThreadLocal<>();

    static PackModel model(IsoTree tree) {
        return placedModels.get(tree);
    }

    public static void beginTree() {
        placing.set(new PackModel[1]);
    }

    /** The tree comes first. Its falling leaves are placed in the same call and must not replace it. */
    public static void placed(PackBind bind) {
        PackModel[] slot = placing.get();
        if (slot != null && slot[0] == null && bind != null) {
            slot[0] = bind.model;
        }
    }

    public static void endTree(Object object, boolean replaced) {
        PackModel[] slot = placing.get();
        placing.remove();
        if (!(object instanceof IsoTree tree)) {
            return;
        }
        if (replaced && slot != null && slot[0] != null) {
            placedModels.put(tree, slot[0]);
        } else {
            placedModels.remove(tree);
        }
    }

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

    @Patch(className = "pz.viewpointvegetation.Vegetation", methodName = "object", strictMatch = false)
    public static final class TreePatch {
        @Patch.OnEnter
        public static void enter() {
            NearVegetationCompat.beginTree();
        }

        @Patch.OnExit
        public static void exit(@Patch.Argument(0) IsoObject object, @Patch.Return boolean replaced) {
            NearVegetationCompat.endTree(object, replaced);
        }
    }

    @Patch(className = "viewpoint.world.Recipe", methodName = "model", strictMatch = false)
    public static final class ModelPatch {
        @Patch.OnEnter
        public static void enter(@Patch.Argument(1) PackBind bind) {
            NearVegetationCompat.placed(bind);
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
