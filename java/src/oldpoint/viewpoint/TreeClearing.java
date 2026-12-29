package oldpoint.viewpoint;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import viewpoint.core.Frame;
import viewpoint.render.PackModel;
import viewpoint.render.SceneData;
import viewpoint.render.FrameContext;
import zombie.characters.IsoGameCharacter;
import zombie.iso.IsoWorld;
import zombie.iso.objects.IsoTree;

/** Per-frame tree instance masks. Never alters world objects or baked chunks. */
public final class TreeClearing {
    private record Chunk(int x, int y, int level) {}

    record Selection(int x, int y, int width, int height, int floor, float[] cells, Map<Chunk, Long> hidden) {
        // The first plane belongs to the lowest possible root. Higher planes are allocated on demand.
        int layers() {
            return cells.length == 0 ? 0 : cells.length / (STRIDE * width * height);
        }

        int index(int tileX, int tileY, int level) {
            int dx = tileX - x, dy = tileY - y;
            if (dx < 0 || dx >= width || dy < 0 || dy >= height || level < floor) {
                return -1;
            }
            int at = STRIDE * (((level - floor) * height + dy) * width + dx);
            return at < cells.length ? at : -1;
        }

        long maskAt(int tileX, int tileY, int level) {
            int cx = Math.floorDiv(tileX, 8), cy = Math.floorDiv(tileY, 8);
            if (level < floor || level >= floor + layers() || cx * 8 + 7 < x || cy * 8 + 7 < y
                    || cx * 8 >= x + width || cy * 8 >= y + height) {
                return 0;
            }
            return hidden.getOrDefault(new Chunk(cx, cy, level), 0L);
        }
    }

    private static final Selection EMPTY = new Selection(0, 0, 0, 0, 0, new float[0], Map.of());

    // Each texel contains whole-tree fade, model identity, crown fade and estimated tree height.
    private static final int STRIDE = 4;

    /** Copy on first difference. Captured grids can still be in use on the drawing thread. */
    static final class Grid {
        private final int x, y, width, height, floor;
        private final Selection base;
        private float[] cells;
        private Map<Chunk, Long> masks;
        private boolean occupied;

        Grid(Selection previous, int x, int y, int width, int height, int floor) {
            this(previous, x, y, width, height, floor, floor);
        }

        Grid(Selection previous, int x, int y, int width, int height, int floor, int top) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
            this.floor = floor;
            boolean same = x == previous.x && y == previous.y && width == previous.width
                    && height == previous.height && floor == previous.floor && previous.layers() <= top - floor + 1;
            base = same ? previous : EMPTY;
        }

        // Visit each occupied or previously occupied tile exactly once, including any felled trees.
        void put(int tileX, int tileY, float progress, float model, float crop, float treeHeight) {
            put(tileX, tileY, floor, progress, model, crop, treeHeight);
        }

        void put(int tileX, int tileY, int level, float progress, float model, float crop, float treeHeight) {
            int at = STRIDE * (((level - floor) * height + tileY - y) * width + tileX - x);
            occupied |= progress > 0 || crop > 0;
            boolean fresh = at >= base.cells.length;
            float was = fresh ? 0 : base.cells[at];
            if (fresh ? progress == 0 && crop == 0
                    : progress == was && model == base.cells[at + 1]
                            && crop == base.cells[at + 2] && treeHeight == base.cells[at + 3]) {
                return;
            }
            if (cells == null || at >= cells.length) {
                float[] previous = cells == null ? base.cells : cells;
                int required = STRIDE * width * height * (level - floor + 1);
                cells = java.util.Arrays.copyOf(previous, Math.max(required, previous.length));
            }
            cells[at] = progress;
            cells[at + 1] = model;
            cells[at + 2] = crop;
            cells[at + 3] = treeHeight;
            if ((progress >= 1f) != (was >= 1f)) {
                if (masks == null) {
                    masks = new HashMap<>(base.hidden);
                }
                Chunk chunk = new Chunk(Math.floorDiv(tileX, 8), Math.floorDiv(tileY, 8), level);
                long bit = 1L << (Math.floorMod(tileY, 8) * 8 + Math.floorMod(tileX, 8));
                long old = masks.getOrDefault(chunk, 0L);
                long next = progress >= 1f ? old | bit : old & ~bit;
                if (next == 0) {
                    masks.remove(chunk);
                } else {
                    masks.put(chunk, next);
                }
            }
        }

        Selection finish() {
            if (!occupied) {
                return EMPTY;
            }
            if (cells == null) {
                return base;
            }
            return new Selection(x, y, width, height, floor, cells, masks == null ? base.hidden : Map.copyOf(masks));
        }
    }

    private static final class State {
        final SceneData scene;
        final Selection selection;
        boolean ready;
        private int lastMesh = -1;
        private long lastMask;

        State(SceneData scene, Selection selection) {
            this.scene = scene;
            this.selection = selection;
        }

        Map<Chunk, Long> hidden() {
            return selection.hidden;
        }

        long mask(int mesh) {
            if (mesh != lastMesh) {
                // Mesh origins are negative world X/Y, relative to the scene origin.
                int x = (int) Math.round(-(scene.meshOffsets[mesh * 3] + scene.originX));
                int y = (int) Math.round(-(scene.meshOffsets[mesh * 3 + 2] + scene.originZ));
                lastMask = selection.maskAt(x, y, scene.meshes[mesh].level);
                lastMesh = mesh;
            }
            return lastMask;
        }
    }

    private static volatile boolean enabled = true;
    private static volatile float radius = 10;
    /** Largest fade a cleared tree reaches. Below 1 a tree stays dithered instead of becoming an outline. */
    private static volatile float strength = 1;
    /** Vanilla IsoTree fade speed: 0.045 alpha per 30 FPS frame on foot, twice that in a vehicle. */
    private static final float FADE_PER_SECOND = 0.045f * 30;
    private static final float VEHICLE_FADE_PER_SECOND = 0.09f * 30;
    private static final Map<SceneData, Selection> snapshots = Collections.synchronizedMap(new WeakHashMap<>());
    private static final ThreadLocal<State> drawing = new ThreadLocal<>();
    private static final ThreadLocal<boolean[]> outlineMeshes = new ThreadLocal<>();
    private static final Map<PackModel, Boolean> treeModels = new WeakHashMap<>();
    /** Models Viewpoint binds to an IsoTree sprite: a tree in any pack, whatever its folder is called. */
    private static final Map<PackModel, Boolean> boundTrees = Collections.synchronizedMap(new WeakHashMap<>());
    private static Field runsField;
    private static boolean reported;
    private static boolean reportedActive;
    private static boolean outlinePass, failed;
    private static Selection previous = EMPTY;
    private static long lastFrame;
    private static IsoGameCharacter owner;

    private TreeClearing() {}

    public static void configure(boolean value, double distance) {
        if (Double.isFinite(distance)) {
            radius = (float) Math.max(0, Math.min(36, distance));
        }
        enabled = value && radius > 0;
        if (!enabled) {
            clear();
        }
    }

    public static void configureTransparency(double percent) {
        strength = Double.isFinite(percent) ? (float) (Math.max(10, Math.min(100, percent)) / 100) : 1;
    }

    public static void clear() {
        previous = EMPTY;
        owner = null;
        snapshots.clear();
    }

    public static void reset(SceneData scene) {
        previous = EMPTY;
        snapshots.remove(scene);
    }

    static boolean active() {
        return enabled && !failed;
    }

    static Selection selection(SceneData scene) {
        return enabled && !failed ? snapshots.getOrDefault(scene, EMPTY) : EMPTY;
    }

    public static void begin(SceneData scene) {
        Selection selected = snapshots.get(scene);
        drawing.set(selected == null || selected.hidden.isEmpty() ? null : new State(scene, selected));
    }

    public static void end() {
        drawing.remove();
    }

    enum Mode {
        NORMAL, TRUNK, OUTLINE, TRUNK_OUTLINE
    }

    // Approximate heights of VP's 2x native tree cards above their root, by IsoTree size.
    private static final float[] HEIGHTS = {0.64f, 1.1f, 1.9f, 2.7f, 4f, 6f, 8.5f, 11f};
    private static final float STOREY = (float) CutawayProjection.STOREY;
    private static final float MAX_HEIGHT = HEIGHTS[HEIGHTS.length - 1];
    private static final float BALCONY_RANGE = 9;

    static int lowestRoot(int level) {
        // No search below ground, or below the reach of an XXL canopy.
        return level <= 0 ? level : Math.max(0, level - (int) (MAX_HEIGHT / STOREY));
    }

    static Mode mode(float dx, float dy, float towardX, float towardY, float slope, float range, float height) {
        float d2 = dx * dx + dy * dy;
        if (range <= 0 || d2 > 4 * range * range) {
            return Mode.NORMAL;
        }
        float close = Math.min(5, range * 0.5f);
        if (d2 <= close * close) {
            return Mode.TRUNK_OUTLINE;
        }
        if (blocks(dx, dy, towardX, towardY, slope, height, 0)) {
            return Mode.OUTLINE;
        }
        return d2 <= range * range ? Mode.TRUNK : Mode.NORMAL;
    }

    // Below the player, only the canopy reaches the walkway. The short trunk stays solid.
    static boolean cutLower(float dx, float dy, float towardX, float towardY, float slope, float range,
            float height, float rise) {
        float d2 = dx * dx + dy * dy;
        if (range <= 0 || height <= rise || d2 > 4 * range * range) {
            return false;
        }
        float near = Math.min(range, BALCONY_RANGE);
        return d2 <= near * near || blocks(dx, dy, towardX, towardY, slope, height, rise);
    }

    // The width still depends on the entire tree, even when the player is above its foot.
    private static boolean blocks(float dx, float dy, float towardX, float towardY, float slope,
            float height, float rise) {
        float along = dx * towardX + dy * towardY;
        float side = Math.abs(dx * towardY - dy * towardX);
        float crown = Math.min(3.15f, 0.29f * height);
        return along > 0 && side <= crown + 0.35f && rise + (along - crown) * slope <= height;
    }

    /** Clearing around the aimed-at ground point, and how far its centre leans toward the camera. */
    private static final float AIM_RADIUS = 4;
    private static final float AIM_LEAN = 3;
    /** After a teleport the pointer still holds the last frame's place. No tree is loaded that far away. */
    static boolean aimInReach(float dx, float dy, float loaded) {
        return Math.abs(dx) <= loaded && Math.abs(dy) <= loaded;
    }

    /** In a vehicle: a circle around the car and a strip of road ahead (Peek a View's numbers). */
    private static final float VEHICLE_COVER = 6;
    private static final float ROAD_AHEAD = 14;
    private static final float ROAD_BEHIND = 2;
    /** Half the road strip plus the crown a roadside tree hangs over it. */
    private static final float ROAD_HALF_WIDTH = 3.5f;
    private static final ThreadLocal<org.joml.Vector3f[]> aimRay =
            ThreadLocal.withInitial(() -> new org.joml.Vector3f[] {
                new org.joml.Vector3f(), new org.joml.Vector3f(), new org.joml.Vector3f()
            });

    /** The areas whose trees clear this frame, in horizontal tile coordinates. */
    private static final class Areas {
        float circleX, circleY, circleRadius;
        float px, py, towardX, towardY, slope;
        boolean driving;
        boolean aim;
        float aimX, aimY;
        boolean road;
        float roadX, roadY, roadDirX, roadDirY;

        boolean candidate(float x, float y) {
            float dx = x - px, dy = y - py;
            if (dx * dx + dy * dy <= circleRadius * circleRadius) {
                return true;
            }
            if (!driving) {
                // Outside the near circle only a projected blocker or an aim target can change.
                float cx = x - circleX, cy = y - circleY;
                if (cx * cx + cy * cy <= circleRadius * circleRadius
                        && blocks(dx, dy, towardX, towardY, slope, MAX_HEIGHT, 0)) {
                    return true;
                }
            }
            return extra(x, y);
        }

        Mode select(float x, float y, float height) {
            if (driving) {
                return Mode.OUTLINE;
            }
            Mode stage = mode(x - px, y - py, towardX, towardY, slope, circleRadius, height);
            if (aim && stage != Mode.TRUNK_OUTLINE && extra(x, y)) {
                return Mode.OUTLINE;
            }
            return stage;
        }

        boolean lower(float x, float y, float height, float rise) {
            return cutLower(x - px, y - py, towardX, towardY, slope, circleRadius, height, rise);
        }

        private boolean extra(float x, float y) {
            float dx, dy;
            if (aim) {
                dx = x - aimX;
                dy = y - aimY;
                if (dx * dx + dy * dy <= AIM_RADIUS * AIM_RADIUS) {
                    return true;
                }
            }
            if (road) {
                dx = x - roadX;
                dy = y - roadY;
                float along = dx * roadDirX + dy * roadDirY;
                float across = Math.abs(dx * roadDirY - dy * roadDirX);
                return along >= -ROAD_BEHIND && along <= ROAD_AHEAD && across <= ROAD_HALF_WIDTH;
            }
            return false;
        }
    }

    public static void capture(Frame frame, IsoGameCharacter player, float cameraX, float cameraY) {
        if (!active() || radius <= 0 || IsoWorld.instance == null || IsoWorld.instance.getCell() == null) {
            reset(frame.scene);
            return;
        }
        float range = radius;
        float playerZ = player.getZ();
        int level = (int) Math.floor(playerZ);
        int bottomLevel = lowestRoot(level);
        Areas areas = areas(player, level, range, cameraX, cameraY);
        areas.slope = Math.abs((float) Math.tan(frame.viewPitch));
        float minXf = areas.circleX - areas.circleRadius, maxXf = areas.circleX + areas.circleRadius;
        float minYf = areas.circleY - areas.circleRadius, maxYf = areas.circleY + areas.circleRadius;
        if (areas.aim) {
            minXf = Math.min(minXf, areas.aimX - AIM_RADIUS);
            maxXf = Math.max(maxXf, areas.aimX + AIM_RADIUS);
            minYf = Math.min(minYf, areas.aimY - AIM_RADIUS);
            maxYf = Math.max(maxYf, areas.aimY + AIM_RADIUS);
        }
        if (!areas.driving) {
            minXf = Math.min(minXf, areas.px - range);
            maxXf = Math.max(maxXf, areas.px + range);
            minYf = Math.min(minYf, areas.py - range);
            maxYf = Math.max(maxYf, areas.py + range);
        }
        if (areas.road) {
            float reach = ROAD_AHEAD + ROAD_HALF_WIDTH;
            minXf = Math.min(minXf, areas.roadX - reach);
            maxXf = Math.max(maxXf, areas.roadX + reach);
            minYf = Math.min(minYf, areas.roadY - reach);
            maxYf = Math.max(maxYf, areas.roadY + reach);
        }
        int minX = (int) Math.floor(minXf), minY = (int) Math.floor(minYf);
        int width = (int) Math.ceil(maxXf) - minX + 1, height = (int) Math.ceil(maxYf) - minY + 1;
        long now = System.nanoTime();
        // Keep common root planes while walking up and down a flight. A tree already faded
        // at ground level must not reappear as a solid canopy on the first balcony frame.
        Selection old = owner == player ? previous : EMPTY;
        float dt = Math.min(.05f, Math.max(0f, (now - lastFrame) * 1e-9f));
        lastFrame = now;
        owner = player;
        float step = dt * (player.getVehicle() != null ? VEHICLE_FADE_PER_SECOND : FADE_PER_SECOND);
        float target = strength;
        // Retain only occupied cells outside the new footprint until they fade back in.
        int right = minX + width, bottom = minY + height;
        if (old.x < minX || old.y < minY || old.x + old.width > right || old.y + old.height > bottom) {
            for (int i = 0; i < old.cells.length; i += STRIDE) {
                if (old.cells[i] <= step && old.cells[i + 2] <= step) {
                    continue;
                }
                int row = i / STRIDE / old.width;
                int root = old.floor + row / old.height;
                if (root < bottomLevel || root > level) {
                    continue;
                }
                int x = old.x + i / STRIDE % old.width, y = old.y + row % old.height;
                if (x < minX - 32 || x >= right + 32 || y < minY - 32 || y >= bottom + 32) {
                    continue;
                }
                minX = Math.min(minX, x);
                minY = Math.min(minY, y);
                right = Math.max(right, x + 1);
                bottom = Math.max(bottom, y + 1);
            }
        }
        width = right - minX;
        height = bottom - minY;
        Grid grid = new Grid(old, minX, minY, width, height, bottomLevel, level);
        for (int root = bottomLevel; root <= level; root++) {
            float rise = root == level ? 0 : (playerZ - root) * STOREY;
            captureLayer(grid, old, areas, root, rise, step, target);
        }
        previous = grid.finish();
        snapshots.put(frame.scene, previous);
    }

    private static void captureLayer(Grid grid, Selection old, Areas areas, int level, float rise,
            float step, float target) {
        var cell = IsoWorld.instance.getCell();
        boolean lower = rise > 0;
        boolean retained = level >= old.floor && level < old.floor + old.layers();
        for (int y = grid.y; y < grid.y + grid.height; y++) {
            for (int x = grid.x; x < grid.x + grid.width; x++) {
                float tx = x + 0.5f, ty = y + 0.5f;
                // Reject lower tiles that even the tallest tree could not reach before touching the cell.
                boolean candidate = lower ? areas.lower(tx, ty, MAX_HEIGHT, rise) : areas.candidate(tx, ty);
                if (!candidate && !retained) {
                    continue;
                }
                int at = retained ? old.index(x, y, level) : -1;
                float was = at >= 0 ? old.cells[at] : 0;
                float cut = at >= 0 ? old.cells[at + 2] : 0;
                if (!candidate && was == 0 && cut == 0) {
                    continue;
                }
                var square = cell.getGridSquare(x, y, level);
                IsoTree tree = square == null ? null : square.getTree();
                float treeHeight = tree == null ? 0
                        : HEIGHTS[Math.max(0, Math.min(HEIGHTS.length, tree.getSize()) - 1)];
                Mode stage = Mode.NORMAL;
                if (candidate && tree != null) {
                    if (!lower) {
                        stage = areas.select(tx, ty, treeHeight);
                    } else if (areas.lower(tx, ty, treeHeight, rise)) {
                        stage = Mode.TRUNK;
                    }
                }
                boolean outlined = stage == Mode.OUTLINE || stage == Mode.TRUNK_OUTLINE;
                boolean trimmed = stage == Mode.TRUNK || stage == Mode.TRUNK_OUTLINE;
                float progress = fade(was, outlined ? target : 0, step);
                float crop = fade(cut, trimmed ? 1 : 0, step);
                if (tree == null || progress == 0 && crop == 0) {
                    if (was > 0 || cut > 0) {
                        grid.put(x, y, level, 0, 0, 0, 0);
                    }
                    continue;
                }
                var sprite = tree.getSprite();
                var bind = sprite == null ? null : viewpoint.packs.ModelPacks.bind(tree, sprite);
                var model = bind == null ? NearVegetationCompat.model(tree) : bind.model;
                if (model != null) {
                    boundTrees.put(model, Boolean.TRUE);
                }
                grid.put(x, y, level, progress, model == null ? 0 : model.index + 1, crop, treeHeight);
            }
        }
    }

    /** Moves the stored fade toward its goal at a fixed rate, the way vanilla moves a tree's alpha. */
    static float fade(float was, float goal, float step) {
        if (was < goal) {
            return Math.min(goal, was + step);
        }
        return Math.max(goal, was - step);
    }

    /** The forward circle bounds possible occluders. Side and rear trees use the player's own radius. */
    private static Areas areas(IsoGameCharacter player, int level, float range, float cameraX, float cameraY) {
        Areas areas = new Areas();
        float px = player.getX(), py = player.getY();
        float towardX = 0, towardY = 0;
        float horizontal = (float) Math.sqrt(cameraX * cameraX + cameraY * cameraY);
        if (Float.isFinite(horizontal) && horizontal > 0.0001f) {
            towardX = cameraX / horizontal;
            towardY = cameraY / horizontal;
        }
        areas.px = px;
        areas.py = py;
        areas.towardX = towardX;
        areas.towardY = towardY;
        areas.circleX = px + towardX * range;
        areas.circleY = py + towardY * range;
        areas.circleRadius = range;
        var vehicle = player.getVehicle();
        if (vehicle != null) {
            areas.driving = true;
            float forwardX = player.getForwardDirectionX(), forwardY = player.getForwardDirectionY();
            float forwardLength = (float) Math.sqrt(forwardX * forwardX + forwardY * forwardY);
            // The circle sits on the car, so trees right beside it clear whichever way the camera turns.
            areas.circleX = px;
            areas.circleY = py;
            areas.circleRadius = Math.max(range, VEHICLE_COVER);
            if (forwardLength > 0.0001f) {
                forwardX /= forwardLength;
                forwardY /= forwardLength;
                boolean reversing = vehicle.getCurrentSpeedKmHour() < -1;
                areas.road = true;
                areas.roadX = px;
                areas.roadY = py;
                areas.roadDirX = reversing ? -forwardX : forwardX;
                areas.roadDirY = reversing ? -forwardY : forwardY;
            }
            return areas;
        }
        if (player instanceof zombie.characters.IsoPlayer local && local.isAiming()) {
            var ray = aimRay.get();
            if (Pointer.ballisticsRay(level, ray[0], ray[1], ray[2])
                    && aimInReach(ray[2].x - px, ray[2].z - py, zombie.iso.IsoChunkMap.chunkWidthInTiles)) {
                areas.aim = true;
                areas.aimX = ray[2].x + towardX * AIM_LEAN;
                areas.aimY = ray[2].z + towardY * AIM_LEAN;
            }
        }
        return areas;
    }

    public static void mask(Object value, int runIndex) {
        State state = drawing.get();
        if (!enabled || failed || state == null || state.hidden().isEmpty()) {
            return;
        }
        PackModel model = (PackModel) value;
        // Match the installed 3D tree packs by asset directory, then require
        // an actual IsoTree tile below. Other packs/furniture stay untouched.
        // A fully cleared tree is hidden only here, so a pack this misses fades out and pops back.
        boolean isTree = boundTrees.containsKey(model) || treeModels.computeIfAbsent(
                        model,
                        m -> {
                            if (m.obj == null) {
                                return false;
                            }
                            String path = m.obj.getPath().replace('\\', '/').toLowerCase(Locale.ROOT);
                            return path.contains("/nearvegetation/")
                                    || path.contains("/pzt3d_trees/")
                                    || (path.contains("/viewpointtreepack/")
                                            && !path.contains("/emptymodel/"));
                        });
        if (!isTree && !outlinePass) {
            return;
        }
        try {
            if (runsField == null) {
                runsField = Class.forName("viewpoint.render.PackDraws").getDeclaredField("runs");
                runsField.setAccessible(true);
            }
            int[] runs = (int[]) runsField.get(null);
            int at = runIndex * 4;
            if (at < 0 || at + 3 >= runs.length) {
                return;
            }
            if (outlinePass && !isTree) {
                runs[at + 2] = runs[at + 3] = 0;
                return;
            }
            int mesh = runs[at];
            SceneData scene = state.scene;
            if (mesh < 0 || mesh >= scene.meshCount) {
                return;
            }
            long hidden = state.mask(mesh);
            if (hidden == 0 && !outlinePass) {
                return;
            }
            long visible = Integer.toUnsignedLong(runs[at + 2]) | ((long) runs[at + 3] << 32);
            visible = outlinePass ? visible & hidden : visible & ~hidden;
            runs[at + 2] = (int) visible;
            runs[at + 3] = (int) (visible >>> 32);
            if (!reportedActive) {
                reportedActive = true;
                System.out.println("[OldPoint] nearby 3D tree clearing active: "
                        + (model.obj == null ? model.index : model.obj.getName()));
            }
        } catch (ReflectiveOperationException error) {
            if (!reported) {
                reported = true;
                System.out.println("[OldPoint] 3D tree clearing error: " + error);
            }
        }
    }

    /** Select uploaded meshes without changing the player's loot target or VP's blend copy. */
    static boolean[] chooseMeshes(FrameContext frame) {
        State state = drawing.get();
        if (!enabled || failed || state == null || state.scene != frame.scene) {
            return null;
        }
        SceneData scene = frame.scene;
        boolean[] chosen = outlineMeshes.get();
        if (chosen == null || chosen.length < scene.meshCount) {
            chosen = new boolean[Math.max(64, scene.meshes.length)];
            outlineMeshes.set(chosen);
        }
        boolean any = false;
        for (int mesh = 0; mesh < scene.meshCount; mesh++) {
            chosen[mesh] = (scene.meshFlags[mesh] & SceneData.VISIBLE) != 0
                    && scene.meshes[mesh].arenaFirst >= 0 && state.mask(mesh) != 0;
            any |= chosen[mesh];
        }
        return any ? chosen : null;
    }

    public static void drawMask(FrameContext frame) {
        boolean[] chosen = chooseMeshes(frame);
        if (chosen == null) {
            return;
        }
        try {
            outlinePass = true;
            drawing.get().ready = TreeOutline.draw(frame, chosen);
        } catch (ReflectiveOperationException | RuntimeException error) {
            failOutline(error);
        } finally {
            outlinePass = false;
        }
    }

    public static void composite() {
        State state = drawing.get();
        if (state != null && state.ready && enabled && !failed) {
            state.ready = false;
            try {
                TreeOutline.composite();
            } catch (RuntimeException error) {
                failOutline(error);
            }
        }
    }

    private static void failOutline(Exception error) {
        failed = true;
        System.out.println("[OldPoint] tree outline unavailable; solid trees retained: " + error);
    }
}
