package oldpoint.viewpoint;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import viewpoint.core.Frame;
import viewpoint.packs.ModelPacks;
import viewpoint.packs.PackBind;
import org.lwjgl.opengl.GL20;
import viewpoint.platform.GlProgram;
import viewpoint.render.PackModel;
import viewpoint.render.SceneData;
import viewpoint.world.WorldMesher;
import zombie.characters.IsoGameCharacter;
import zombie.iso.IsoWorld;

/** Mask selected roof instances, without cutting wall vertices in the same space. */
public final class RoofModels {
    private record Chunk(int x, int y, int floor) {}

    // A weak-key cache value must never hold its own SceneData key.
    private record State(
            Map<PackModel, Map<Chunk, Long>> models,
            long captured,
            int regions,
            int floor,
            int x,
            int y,
            boolean outdoor) {}

    private record Drawing(SceneData scene, State state) {}

    private static final Map<SceneData, State> snapshots = Collections.synchronizedMap(new WeakHashMap<>());
    private static final ThreadLocal<Drawing> drawing = new ThreadLocal<>();
    private static Field runsField;
    private static boolean reported;
    private static boolean reportedActive;
    private static final Map<PackModel, Boolean> roofAssets = new WeakHashMap<>();

    private RoofModels() {}

    static void reset(SceneData scene) {
        snapshots.remove(scene);
    }

    private static RoofSelection request, completed;
    private static CaptureScan scan;
    private static Map<PackModel, Map<Chunk, Long>> pending;
    private static ArrayList<RoofSelection.Source<PackModel>> sources;
    private static List<RoofSelection.Source<PackModel>> completedSources = List.of();
    private static Map<PackModel, Map<Chunk, Long>> retained;
    private static Map<PackModel, Map<Chunk, Long>> completedModels = Map.of();
    private static long completedAt;

    static void clear() {
        snapshots.clear();
        roofAssets.clear();
        clearScan();
    }

    private static void clearScan() {
        request = null;
        completed = null;
        scan = null;
        pending = null;
        sources = null;
        completedSources = List.of();
        retained = null;
        completedModels = Map.of();
        completedAt = 0;
    }

    static final int NEARBY_RADIUS = 12;

    static boolean roofSprite(zombie.iso.sprite.IsoSprite sprite) {
        if (sprite == null) {
            return false;
        }
        var type = sprite.getType();
        if (type == zombie.iso.SpriteDetails.IsoObjectType.WestRoofB
                || type == zombie.iso.SpriteDetails.IsoObjectType.WestRoofM
                || type == zombie.iso.SpriteDetails.IsoObjectType.WestRoofT) {
            return true;
        }
        if (roofName(sprite.name)) {
            return true;
        }
        var props = sprite.getProperties();
        if (props.has(zombie.iso.SpriteDetails.IsoFlagType.isEave)) {
            return true;
        }
        String name = props.get("CustomName");
        return name != null
                && (name.equalsIgnoreCase("Canopy")
                        || name.equalsIgnoreCase("Awning")
                        || name.equalsIgnoreCase("Roof"));
    }

    static boolean roofName(String name) {
        return RoofIdentity.name(name);
    }

    static boolean roofObject(zombie.iso.IsoObject object, zombie.iso.sprite.IsoSprite sprite, PackBind bind) {
        if (roofSprite(sprite)) {
            return true;
        }
        if (bind != null
                && bind.model.obj != null
                && roofAssets.computeIfAbsent(bind.model, model -> RoofIdentity.asset(model.obj.getPath()))) {
            return true;
        }
        if (sprite != null
                && sprite.name != null
                && sprite.name.startsWith("tilefix_markers_")
                && object.hasModData()) {
            Object original = object.getModData().rawget("tilefixFrom");
            if (original instanceof String from) {
                return roofName(from);
            }
        }
        return false;
    }

    private static boolean selectedTile(RoofSelection key, int x, int y) {
        if (!key.outdoor && Math.abs(x - key.x) <= NEARBY_RADIUS && Math.abs(y - key.y) <= NEARBY_RADIUS) {
            return true;
        }
        return key.borders(x, y);
    }

    static void capture(
            Frame frame,
            IsoGameCharacter player,
            List<Layout.Rect> regions,
            int top,
            OutdoorCutaway.Selection outdoor) {
        var current = StairView.square(player);
        if (current == null || regions.isEmpty()) {
            RoofUniformState.diagnostic("capture_reset");
            reset(frame.scene);
            clearScan();
            return;
        }
        int cx = (int) Math.floor(player.getX()), cy = (int) Math.floor(player.getY());
        int floor = StairView.floor(player);
        long captured = System.nanoTime();
        var cell = IsoWorld.instance.getCell();
        var key = RoofSelection.of(cell, player, current, cx, cy, floor, top, regions, outdoor);
        if (captured - completedAt < 250_000_000L && key.matches(completed, 0)) {
            publish(frame, key, completedModels, completedAt);
            return;
        }
        if (!key.matches(request, 4)) {
            boolean eavesOnly = outdoor != null && outdoor.filtersRoofs() && outdoor.buildings().isEmpty();
            scan = key.scan(eavesOnly, eavesOnly ? 0 : 2);
            pending = new HashMap<>();
            sources = new ArrayList<>();
            retained = null;
            request = key;
        } else if (!key.outdoor) {
            // Match RoofEdges: both the indoor selection and its completed cache use the scan's starting tile.
            key = request;
        }
        Map<PackModel, Map<Chunk, Long>> models = pending;
        float[] placed = null;
        scan.begin();
        while (scan.next()) {
            int x = scan.x, y = scan.y, z = scan.z;
            var square = cell.getGridSquare(x, y, z);
            if (square == null) {
                continue;
            }
            if (outdoor != null && outdoor.filtersRoofs() && !outdoor.roofOwner(square, x, y)) {
                continue;
            }
            Object objects = SquareObjects.of(square);
            boolean tested = false;
            boolean selected = false;
            for (int i = scan.objectIndex, count = SquareObjects.size(objects); i < count; i++) {
                if (!scan.allowObject(i)) {
                    break;
                }
                var object = SquareObjects.get(objects, i);
                var sprite = object.getSprite();
                // RoofEdges matches trim per instance, even when another roof shares its anchor.
                if (sprite == null || RoofAccents.name(sprite.name)) {
                    continue;
                }
                if (sprite.getType() != null && sprite.getType().name().startsWith("stairs")
                        || sprite.getProperties().has(zombie.iso.SpriteDetails.IsoFlagType.attachtostairs)) {
                    continue;
                }
                var bind = ModelPacks.bind(sprite);
                if (bind == null || bind.model.state() != PackModel.RESIDENT) {
                    if (RoofUniformState.DIAGNOSTICS && roofSprite(sprite)) {
                        RoofUniformState.diagnostic(bind == null ? "roof_sprite_unbound" : "roof_sprite_not_resident");
                    }
                    continue;
                }
                boolean roof = roofObject(object, sprite, bind);
                if (!roof) {
                    String prefix = "tilefix_markers_";
                    if (sprite.name == null || !sprite.name.regionMatches(true, 0, prefix, 0, prefix.length())
                            || object.hasModData() && object.getModData().rawget("tilefixFrom") instanceof String) {
                        continue;
                    }
                }
                RoofUniformState.diagnostic("roof_candidate");
                // Never hide a complete packed roof that lies at/below the
                // player's walking floor. Read existing bounds; do not build.
                float[] bounds = bind.model.bounds();
                if (bounds != null && bounds.length >= 6) {
                    float high =
                            z * 2.4494896f
                                    + WorldMesher.rise(object)
                                    + bind.z
                                    + Math.max(bounds[1] * bind.scale, bounds[4] * bind.scale);
                    if (!Float.isFinite(high) || high <= floor * 2.4494896f + 0.05f) {
                        continue;
                    }
                } else if (z <= floor) {
                    continue;
                }
                // An eave can be anchored outside the room while its mesh
                // projects into the selected room. Use its actual footprint.
                if (!tested) {
                    selected = selectedTile(key, x, y);
                    tested = true;
                }
                if (!selected) {
                    if (bounds == null || bounds.length < 6) {
                        continue;
                    }
                    float minX = Float.POSITIVE_INFINITY, minY = minX;
                    float maxX = Float.NEGATIVE_INFINITY, maxY = maxX;
                    if (placed == null) {
                        placed = new float[3];
                    }
                    var turns = PackBind.turns(sprite);
                    for (int corner = 0; corner < 8; corner++) {
                        bind.place(
                                bounds[(corner & 1) == 0 ? 0 : 3],
                                bounds[(corner & 2) == 0 ? 1 : 4],
                                bounds[(corner & 4) == 0 ? 2 : 5],
                                turns,
                                placed);
                        float px = x + 0.5f + bind.x - placed[0], py = y + 0.5f + bind.y - placed[2];
                        minX = Math.min(minX, px);
                        maxX = Math.max(maxX, px);
                        minY = Math.min(minY, py);
                        maxY = Math.max(maxY, py);
                    }
                    boolean overlap = false;
                    for (var r : regions) {
                        if (maxX > r.x() && maxY > r.y() && minX < r.x() + r.width() && minY < r.y() + r.height()) {
                            overlap = true;
                            break;
                        }
                    }
                    if (!overlap) {
                        continue;
                    }
                }
                // A high marker can be a wall cap. Height alone is not evidence of a roof.
                if (!roof && z <= floor) {
                    continue;
                }
                var source = request.source(square, x, y, z, bind.model);
                RoofUniformState.diagnostic("roof_selected");
                sources.add(source);
                add(models, source);
            }
        }
        scan.finish();
        if (!scan.done()) {
            if (retained == null) {
                retained = request.covers(completed)
                        ? completedModels : retain(request, completed, completedSources);
            }
            publish(frame, key, retained, captured);
            return;
        }
        completed = key;
        completedModels = freeze(models);
        completedSources = sources;
        completedAt = System.nanoTime();
        request = null;
        scan = null;
        pending = null;
        sources = null;
        retained = null;
        publish(frame, key, completedModels, captured);
    }

    private static <T> void add(Map<T, Map<Chunk, Long>> models, RoofSelection.Source<T> source) {
        int x = source.x(), y = source.y();
        Chunk chunk = new Chunk(Math.floorDiv(x, 8), Math.floorDiv(y, 8), source.z());
        long bit = 1L << (Math.floorMod(y, 8) * 8 + Math.floorMod(x, 8));
        models.computeIfAbsent(source.value(), k -> new HashMap<>()).merge(chunk, bit, (a, b) -> a | b);
    }

    static <T> Map<T, Map<Chunk, Long>> retain(
            RoofSelection next, RoofSelection old, List<RoofSelection.Source<T>> previous) {
        Map<T, Map<Chunk, Long>> models = new HashMap<>();
        for (var source : previous) {
            if (next.retains(old, source)) {
                add(models, source);
            }
        }
        return freeze(models);
    }

    private static <T> Map<T, Map<Chunk, Long>> freeze(Map<T, Map<Chunk, Long>> models) {
        Map<T, Map<Chunk, Long>> frozen = new HashMap<>();
        models.forEach((model, masks) -> frozen.put(model, Map.copyOf(masks)));
        return Map.copyOf(frozen);
    }

    private static void publish(Frame frame, RoofSelection key, Map<PackModel, Map<Chunk, Long>> models, long time) {
        RoofUniformState.diagnostic(models.isEmpty() ? "published_empty" : "published_nonempty");
        snapshots.put(
                frame.scene, new State(models, time, key.regions.hashCode(), key.floor, key.x, key.y, key.outdoor));
    }

    public static void begin(SceneData scene, GlProgram program) {
        drawing.remove();
        // Default shadow shaders lack uOPInterior; Iris shadow draws set it to
        // zero. Retain roof shadow casters to avoid changing room illumination.
        RoofUniformState.diagnostic("begin");
        if (!CameraDrawing.drawTopDown()) {
            RoofUniformState.diagnostic("not_overhead");
            return;
        }
        if (!program.has("uOPInterior")) {
            RoofUniformState.diagnostic("no_uniform");
            return;
        }
        State state = snapshots.get(scene);
        if (state == null) {
            RoofUniformState.diagnostic("no_snapshot");
            return;
        }
        if (state.models.isEmpty()) {
            RoofUniformState.diagnostic("empty_models");
            return;
        }
        RoofUniformState.diagnostic("eligible");
        int id = program.id(), location = program.location("uOPInterior");
        if (RoofUniformState.read(scene, program, id, location, () -> GL20.glGetUniformi(id, location)) != 0) {
            drawing.set(new Drawing(scene, state));
        }
    }

    public static void end() {
        drawing.remove();
    }

    public static void mask(Object value, int run) {
        Drawing context = drawing.get();
        if (context == null) {
            return;
        }
        State state = context.state;
        Map<Chunk, Long> masks = state.models.get((PackModel) value);
        if (masks == null) {
            return;
        }
        try {
            if (runsField == null) {
                runsField = Class.forName("viewpoint.render.PackDraws").getDeclaredField("runs");
                runsField.setAccessible(true);
            }
            int[] runs = (int[]) runsField.get(null);
            int at = run * 4;
            if (at < 0 || at + 3 >= runs.length) {
                return;
            }
            int mesh = runs[at];
            SceneData scene = context.scene;
            if (mesh < 0 || mesh >= scene.meshCount) {
                return;
            }
            int x = (int) Math.round(-(scene.meshOffsets[mesh * 3] + scene.originX));
            int y = (int) Math.round(-(scene.meshOffsets[mesh * 3 + 2] + scene.originZ));
            Long hidden = masks.get(new Chunk(Math.floorDiv(x, 8), Math.floorDiv(y, 8), scene.meshes[mesh].level));
            if (hidden == null) {
                return;
            }
            long visible = Integer.toUnsignedLong(runs[at + 2]) | ((long) runs[at + 3] << 32);
            if (!reportedActive && (visible & hidden) != 0) {
                reportedActive = true;
                PackModel model = (PackModel) value;
                System.out.println(
                        "[OldPoint] roof instance mask active: "
                                + (model.obj == null ? model.index : model.obj.getName()));
            }
            visible &= ~hidden;
            runs[at + 2] = (int) visible;
            runs[at + 3] = (int) (visible >>> 32);
        } catch (ReflectiveOperationException | RuntimeException error) {
            if (!reported) {
                reported = true;
                System.out.println("[OldPoint] roof model cutaway unavailable: " + error);
            }
        }
    }
}
