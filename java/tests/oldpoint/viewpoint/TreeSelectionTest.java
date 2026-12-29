package oldpoint.viewpoint;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;
import java.util.Random;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryUtil;
import viewpoint.platform.VertexFormat;
import viewpoint.render.ChunkMeshData;
import viewpoint.render.FrameContext;
import viewpoint.render.ModelDraws;
import viewpoint.render.SceneData;
import zombie.core.textures.TextureID;

/** Compare incremental capture against fresh cell and chunk masks without running a renderer. */
public final class TreeSelectionTest {
    private static final int WIDTH = 20, HEIGHT = 13, STRIDE = 4;

    public static void main(String[] args) throws Exception {
        var blank = new TreeClearing.Selection(0, 0, 0, 0, 0, new float[0], Map.of());
        var empty = new TreeClearing.Grid(blank, -8, -8, WIDTH, HEIGHT, -1).finish();
        check(empty.cells().length == 0, "Empty grid allocated shader data");
        var grid = new TreeClearing.Grid(empty, -8, -8, WIDTH, HEIGHT, -1);
        grid.put(-1, -1, 1, 0, 1, 11);
        grid.put(-2, -1, 1, 0, 0, 8);
        grid.put(0, 0, 0.8f, 7, 0.5f, 9);
        var trees = grid.finish();
        check(trees.maskAt(-8, -8, -1) == (3L << 62), "Negative chunk or high bits lost");
        check(trees.maskAt(-1, -1, 0) == 0, "Leaked mask across storeys");

        grid = new TreeClearing.Grid(trees, -8, -8, WIDTH, HEIGHT, -1);
        grid.put(-1, -1, 1, 0, 1, 11);
        grid.put(-2, -1, 1, 0, 0, 8);
        grid.put(0, 0, 0.8f, 7, 0.5f, 9);
        check(grid.finish() == trees, "Identical snapshot not reused");
        grid = new TreeClearing.Grid(trees, -8, -8, WIDTH, HEIGHT, -1);
        grid.put(-1, -1, 0, 0, 0, 0);
        grid.put(-2, -1, 1, 0, 0, 8);
        grid.put(0, 0, 0.8f, 9, 0.5f, 9);
        var changed = grid.finish();
        check(changed.maskAt(-1, -1, -1) == (1L << 62), "Felled tree retained");
        int model = STRIDE * (8 * WIDTH + 8) + 1;
        check(changed.cells()[model] == 9, "Changed model ignored");
        check(trees.cells()[model] == 7 && trees.maskAt(-1, -1, -1) == (3L << 62), "Old snapshot mutated");
        grid = new TreeClearing.Grid(changed, -8, -8, WIDTH, HEIGHT, -1);
        grid.put(-2, -1, 0, 0, 0, 0);
        grid.put(0, 0, 0, 0, 0, 0);
        check(grid.finish() == empty, "Cleared grid retained data");
        // A teleport while aiming: the aim point is still at the old place, thousands of tiles away.
        check(!TreeClearing.aimInReach(931 - 23165, 9669 - 19338, 104), "Stale aim point after a teleport kept");
        check(TreeClearing.aimInReach(-40, 60, 104), "Aim point in the loaded map dropped");
        placedTreeModels();
        cropOnly(empty);
        motelBalcony(empty);
        compareFresh(empty);
        System.out.println("PASS tree capture, crown clipping, model changes and moving chunk masks");
        modes();
        outlineSelection();
        outlineShaders();
        System.out.println("PASS tree modes, standalone outlines, VP target isolation, depth order and jitter offsets");
    }

    /** Near Vegetation places the tree, then its falling leaves. Only the first one is the tree. */
    private static void placedTreeModels() throws Exception {
        var field = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe");
        field.setAccessible(true);
        var unsafe = (sun.misc.Unsafe) field.get(null);
        var tree = (zombie.iso.objects.IsoTree) unsafe.allocateInstance(zombie.iso.objects.IsoTree.class);
        var wood = (viewpoint.render.PackModel) unsafe.allocateInstance(viewpoint.render.PackModel.class);
        var leaves = (viewpoint.render.PackModel) unsafe.allocateInstance(viewpoint.render.PackModel.class);
        NearVegetationCompat.placed(new viewpoint.packs.PackBind(leaves, 0, 0, 0, 0, 1));
        NearVegetationCompat.beginTree();
        NearVegetationCompat.placed(new viewpoint.packs.PackBind(wood, 0, 0, 0, 0, 1));
        NearVegetationCompat.placed(new viewpoint.packs.PackBind(leaves, 0, 0, 0, 0, 1));
        NearVegetationCompat.endTree(tree, true);
        check(NearVegetationCompat.model(tree) == wood, "Falling leaves replaced the tree model");
        NearVegetationCompat.beginTree();
        NearVegetationCompat.endTree(tree, false);
        check(NearVegetationCompat.model(tree) == null, "Tree kept a model that is no longer drawn");
    }

    private static void motelBalcony(TreeClearing.Selection empty) {
        float up = (float) CutawayProjection.STOREY;
        float slope = (float) Math.tan(Math.PI / 6), axis = (float) Math.sqrt(0.5);
        int x = 8075, y = 11419;
        check(TreeClearing.lowestRoot(-1) == -1 && TreeClearing.lowestRoot(0) == 0
                && TreeClearing.lowestRoot(1) == 0 && TreeClearing.lowestRoot(4) == 0
                && TreeClearing.lowestRoot(5) == 1, "Unexpected root search range");
        for (int[] player : new int[][] {{8072, 11411}, {8073, 11411}, {8078, 11411}, {8071, 11416}}) {
            check(TreeClearing.cutLower(x - player[0], y - player[1], axis, axis, slope, 25, 11, up),
                    "Ground canopy in front of the motel walkway was left intact");
        }
        check(!TreeClearing.cutLower(3, 3, axis, axis, slope, 25, 1.9f, up),
                "Short tree entirely below the balcony lost its crown");
        check(!TreeClearing.cutLower(0, 0, axis, axis, slope, 0, 11, up),
                "Zero radius changed a lower tree");
        check(TreeClearing.cutLower(12, 0, 1, 0, slope, 25, 11, up)
                && !TreeClearing.cutLower(12, 0, 0, 1, slope, 25, 11, up)
                && !TreeClearing.cutLower(12, 0, 1, 0, slope, 25, 11, 3 * up),
                "Lower crown projection ignored camera rotation or player height");
        var grid = new TreeClearing.Grid(empty, x - 1, y - 1, 3, 2, 0, 1);
        grid.put(x, y, 0, 0, 17, 1, 11);
        var lower = grid.finish();
        check(lower.layers() == 1 && lower.index(x, y, 1) == -1 && lower.hidden().isEmpty(),
                "A trimmed ground tree allocated an empty upper plane or requested an outline");
        grid = new TreeClearing.Grid(lower, x - 1, y - 1, 3, 2, 0, 1);
        grid.put(x, y, 0, 0, 17, 1, 11);
        grid.put(x, y, 1, 1, 8, 0, 6);
        var both = grid.finish();
        int low = both.index(x, y, 0), high = both.index(x, y, 1);
        check(both.layers() == 2 && high - low == STRIDE * 6 && both.cells()[low + 1] == 17
                && both.cells()[high + 1] == 8 && both.cells()[low + 2] == 1 && both.cells()[high + 2] == 0,
                "Same XY tree roots shared model or crop data");
        check(both.maskAt(x, y, 0) == 0 && both.maskAt(x, y, 1) != 0 && both.maskAt(x, y, 2) == 0,
                "Upper outline leaked onto the solid ground trunk");
        grid = new TreeClearing.Grid(both, x - 1, y - 1, 3, 2, 0, 0);
        grid.put(x, y, 0, 0, 17, 1, 11);
        var back = grid.finish();
        check(back.layers() == 1 && back.hidden().isEmpty() && Arrays.equals(lower.cells(), back.cells())
                && both.maskAt(x, y, 1) != 0, "Descending kept a stale upper tree or mutated the old scene");
        System.out.println("PASS motel canopy from both balconies, independent roots and stair transitions");
    }

    private static void cropOnly(TreeClearing.Selection empty) {
        var grid = new TreeClearing.Grid(empty, 0, 0, 1, 1, 0);
        grid.put(0, 0, 0, 7, 1, 8);
        var trunk = grid.finish();
        check(Arrays.equals(trunk.cells(), new float[] {0, 7, 1, 8}), "Dropped opaque cropped trunk");
        check(trunk.maskAt(0, 0, 0) == 0, "Opaque trunk requested an outline");
        grid = new TreeClearing.Grid(trunk, 0, 0, 1, 1, 0);
        grid.put(0, 0, 0, 7, 0.5f, 8);
        var cropped = grid.finish();
        check(cropped.cells()[2] == 0.5f && trunk.cells()[2] == 1, "Crop change lost or leaked");
        grid = new TreeClearing.Grid(cropped, 0, 0, 1, 1, 0);
        grid.put(0, 0, 0, 7, 0.5f, 11);
        var taller = grid.finish();
        check(taller.cells()[3] == 11 && cropped.cells()[3] == 8, "Height change lost or leaked");
        grid = new TreeClearing.Grid(taller, 0, 0, 1, 1, 0);
        grid.put(0, 0, 0, 0, 0, 0);
        check(grid.finish() == empty, "Felled trunk retained a crop rule");
    }

    private static void modes() {
        float slope = 0.577f;
        check(TreeClearing.mode(0, 0, 1, 0, slope, 10, 11) == TreeClearing.Mode.TRUNK_OUTLINE,
                "Player tile lost the near trunk outline");
        check(TreeClearing.mode(-3, 4, 1, 0, slope, 10, 1.9f) == TreeClearing.Mode.TRUNK_OUTLINE,
                "Five-tile boundary must include short trees behind the player");
        check(TreeClearing.mode(5, 0, 1, 0, slope, 10, 11) == TreeClearing.Mode.TRUNK_OUTLINE,
                "Near trunk took the full crown outline of a distant blocker");
        check(TreeClearing.mode(-7, 0, 1, 0, slope, 10, 11) == TreeClearing.Mode.TRUNK,
                "Unobstructed tree in range lost its trunk");
        check(TreeClearing.mode(0, 10, 1, 0, slope, 10, 11) == TreeClearing.Mode.TRUNK,
                "Trunk range excluded the ten-tile boundary");
        check(TreeClearing.mode(7, 0, 1, 0, slope, 10, 1.9f) == TreeClearing.Mode.TRUNK,
                "Short tree below the sight line became an outline");
        check(TreeClearing.mode(7, 0, 1, 0, slope, 10, 11) == TreeClearing.Mode.OUTLINE,
                "Blocked player in the outer ring");
        check(TreeClearing.mode(7, 0, 0, 1, slope, 10, 11) == TreeClearing.Mode.TRUNK,
                "Rotating the camera retained an off-axis obstruction");
        check(TreeClearing.mode(12, 0, 1, 0, slope, 10, 11) == TreeClearing.Mode.OUTLINE,
                "XXL tree can cover the player beyond the normal radius");
        check(TreeClearing.mode(-12, 0, 1, 0, slope, 10, 11) == TreeClearing.Mode.NORMAL,
                "Tree behind the player beyond the radius was altered");
        check(TreeClearing.mode(0, -12, 0, -1, slope, 10, 11) == TreeClearing.Mode.OUTLINE,
                "Rotating the camera missed the new blocker");
        check(TreeClearing.mode(12, 0, 1, 0, 2, 10, 11) == TreeClearing.Mode.NORMAL,
                "Steep camera still treated a low crown as an obstruction");
        check(TreeClearing.mode(0, 0, 1, 0, slope, 0, 11) == TreeClearing.Mode.NORMAL,
                "Disabled range still changed the tree at the player");
        check(TreeClearing.fade(0.25f, 1, 0.5f) == 0.75f && TreeClearing.fade(0.75f, 1, 0.5f) == 1,
                "Fade out skipped or overshot its goal");
        check(TreeClearing.fade(1, 0, 0.25f) == 0.75f && TreeClearing.fade(0.25f, 0, 0.5f) == 0,
                "Recovery skipped or overshot its goal");
        for (float start : new float[] {0, 1}) {
            float body = start, cut = 1 - start;
            for (int i = 0; i < 48; i++) {
                body = TreeClearing.fade(body, 1 - start, 1.35f / 60);
                cut = TreeClearing.fade(cut, start, 1.35f / 60);
                check(body + cut > 0.99999f, "Crown became visible while changing outline modes");
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static void outlineSelection() throws Exception {
        var frame = new FrameContext();
        var scene = frame.scene = new SceneData();
        var targeted = ModelDraws.class.getDeclaredField("targeted");
        targeted.setAccessible(true);
        var snapshots = TreeClearing.class.getDeclaredField("snapshots");
        snapshots.setAccessible(true);
        var selections = (Map<SceneData, TreeClearing.Selection>) snapshots.get(null);
        var grid = new TreeClearing.Grid(TreeClearing.selection(scene), 0, 0, 8, 8, 0);
        grid.put(2, 2, 1, 0, 1, 8);
        var hidden = grid.finish();
        var data = MemoryUtil.memCallocFloat(4 * VertexFormat.STRIDE);
        var mesh = new ChunkMeshData(new TextureID[1], new int[] {0}, new int[] {4}, data, 0, null, null);
        try {
            scene.meshes[0] = mesh;
            scene.meshCount = 1;
            scene.targetObject = 9;
            mesh.arenaFirst = 0;
            TreeClearing.begin(scene);
            check(TreeClearing.chooseMeshes(frame) == null, "Selected an empty scene");
            TreeClearing.end();
            selections.put(scene, hidden);
            TreeClearing.begin(scene);
            check(TreeClearing.chooseMeshes(frame) == null, "Selected an invisible mesh");
            scene.meshFlags[0] = SceneData.VISIBLE;
            mesh.arenaFirst = -1;
            check(TreeClearing.chooseMeshes(frame) == null, "Selected a mesh before upload");
            mesh.arenaFirst = 0;
            for (boolean previous : new boolean[] {false, true}) {
                targeted.setBoolean(scene.models, previous);
                boolean[] chosen = TreeClearing.chooseMeshes(frame);
                check(chosen != null && chosen[0], "Visible mesh with an outlined trunk was skipped");
                check(scene.targetObject == 9 && targeted.getBoolean(scene.models) == previous,
                        "Overwrote native target");
            }
            scene.meshFlags[0] = 0;
            check(TreeClearing.chooseMeshes(frame) == null, "Retained a mesh from the previous draw");
            TreeClearing.end();
            scene.meshFlags[0] = SceneData.VISIBLE;
            check(TreeClearing.chooseMeshes(frame) == null, "Tree outline leaked to a normal view");
            grid = new TreeClearing.Grid(hidden, 0, 0, 8, 8, 0);
            grid.put(2, 2, 0, 0, 1, 8);
            selections.put(scene, grid.finish());
            TreeClearing.begin(scene);
            check(TreeClearing.chooseMeshes(frame) == null, "Opaque trunk still selected for outline");
        } finally {
            TreeClearing.end();
            TreeClearing.reset(scene);
            mesh.arenaFirst = -1;
            mesh.discard();
        }
    }

    private static String original(String path) throws Exception {
        try (var input = TreeSelectionTest.class.getResourceAsStream("/viewpoint/shaders/" + path)) {
            check(input != null, "Missing VP shader " + path);
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static String shader(String path) throws Exception {
        String patched = TreeCards.library(path, original(path));
        check(patched.equals(TreeCards.library(path, patched)), "Patched twice: " + path);
        return patched.replaceAll("\\s+", "");
    }

    private static void outlineShaders() throws Exception {
        for (String path : new String[] {"gbuffer.frag", "forward.frag"}) {
            String scene = OcclusionShaders.shader(path, original(path));
            check(scene.contains("opTreeCrown(vOPStructure-vOPObjectRoot,vOPTree.z)")
                    && scene.contains("min(1.0,treeFade+vOPTree.y)"), "Crown transition lost in " + path);
        }
        String cards = shader("lib/mesh_vertex.glsl");
        check(cards.contains("layer>=uOPTreeFloors.y") && cards.contains("abs(rise-layer*SQRT6)>0.2")
                && cards.contains("int(layer)*size.y+cell.y") && cards.contains("uOPTreeOffset+row*size.x+cell.x")
                && cards.contains("returndata.xzw;")
                && cards.contains("int(data.y)!=model+1"), "Tree cell layout differs between CPU and shader");
        check(cards.contains("FLAG_GRASS|FLAG_FACING") && cards.contains("PLANE_MASK)==3")
                && cards.contains("v.opTree.x>=1.0"), "Folded tree cards lost their visibility checks");
        String vertex = shader("shadow.vert");
        check(vertex.contains("uOPTreeMaskPass!=0") && vertex.contains("vOPTreeLocal=pos-foot;")
                && vertex.contains("opTreeState(foot+offset,-1)") && vertex.contains("opTreeCard(vFlags)"),
                "Tree mask lost its local vertex coordinates");
        String mask = shader("target_mask.frag");
        check(mask.contains("uOPTreeMaskPass") && mask.contains("vOPTreeLocal") && mask.contains("opTreeCrown("),
                "Tree mask lost its crown cut");
        check(mask.contains("texelFetch(uOPTreeDepth")
                && mask.contains("(scene-gl_FragCoord.z)*sign(uOPTreeDepthScale)>bias"), "Depth comparison lost");
        for (String path : new String[] {"target_blur.frag", "target_outline.frag"}) {
            String source = original(path);
            check(source.equals(TreeCards.library(path, source)), "Tree outline modified VP's target shader: " + path);
        }
        String edge = TreeCards.library("oldpoint_tree_edge.frag", null);
        check(edge != null && edge.contains("texelFetch(") && !edge.contains("textureLod(")
                && !edge.contains("opTreeReach") && !edge.contains("uOPTreePass"), "Missing standalone thin edge");
        for (boolean reversed : new boolean[] {false, true}) {
            var plain = new Matrix4f().perspective(0.26f, 1.78f, reversed ? 400 : 2, reversed ? 2 : 400);
            var jitter = new Matrix4f(plain).m20(0.00044f).m21(-0.00082f);
            var original = plain.transformProject(new Vector3f(1, 1, -45));
            var shifted = jitter.transformProject(new Vector3f(1, 1, -45));
            check(Math.abs(original.x + 2 * TreeOutline.depthShift(plain.m20(), jitter.m20()) - shifted.x) < 1e-6
                    && Math.abs(original.y + 2 * TreeOutline.depthShift(plain.m21(), jitter.m21()) - shifted.y) < 1e-6,
                    "Depth texel moved away from the scene sample");
            float bias = 0.03f * Math.abs(jitter.m32()) / (45 * 45) + 0.0000002f;
            for (float roof : new float[] {42, 44.98f, 45, 46}) {
                float scene = jitter.transformProject(new Vector3f(0, 0, -roof)).z;
                boolean hidden = (scene - original.z) * 0.5f * Math.signum(jitter.m32()) > bias;
                check(hidden == (roof == 42), "Wrong side of roof at " + roof);
            }
        }
    }

    private static void compareFresh(TreeClearing.Selection previous) {
        Random random = new Random(17);
        for (int frame = 0; frame < 150; frame++) {
            int x = frame / 5 - 14, y = 1 - frame / 9, floor = frame / 13 - 2;
            var grid = new TreeClearing.Grid(previous, x, y, WIDTH, HEIGHT, floor);
            float[] expected = new float[WIDTH * HEIGHT * STRIDE];
            long[][] masks = new long[4][4];
            for (int j = 0; j < HEIGHT; j++) {
                for (int i = 0; i < WIDTH; i++) {
                    int at = STRIDE * (j * WIDTH + i);
                    int tx = x + i, ty = y + j;
                    float amount = random.nextInt(3) * 0.5f;
                    float crop = random.nextInt(3) * 0.5f;
                    boolean present = amount > 0 || crop > 0;
                    expected[at] = amount;
                    expected[at + 1] = present ? random.nextInt(16) : 0;
                    expected[at + 2] = crop;
                    expected[at + 3] = present ? 1 + random.nextInt(12) : 0;
                    grid.put(tx, ty, amount, expected[at + 1], crop, expected[at + 3]);
                    if (amount >= 1) {
                        masks[(ty >> 3) - (y >> 3)][(tx >> 3) - (x >> 3)] |= 1L << (8 * (ty & 7) + (tx & 7));
                    }
                }
            }
            var current = grid.finish();
            check(Arrays.equals(current.cells(), expected), "Different cell data");
            for (int j = 0; j < 4; j++) {
                for (int i = 0; i < 4; i++) {
                    long actual = current.maskAt((x & ~7) + 8 * i, (y & ~7) + 8 * j, floor);
                    check(actual == masks[j][i], "Different chunk mask");
                }
            }
            previous = current;
        }
    }

    private static void check(boolean value, String message) {
        if (!value) {
            throw new AssertionError(message);
        }
    }
}
