package oldpoint.viewpoint;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import viewpoint.core.Frame;
import viewpoint.render.PackModel;
import viewpoint.render.SceneData;
import viewpoint.render.FrameContext;
import viewpoint.platform.GlProgram;
import zombie.characters.IsoGameCharacter;
import zombie.iso.IsoWorld;
import zombie.iso.objects.IsoTree;

/** Per-frame tree instance masks. Never alters world objects or baked chunks. */
public final class TreeClearing {
    private record Chunk(int x, int y, int level) {}

    record Selection(int x, int y, int width, int height, int floor, float[] cells, Map<Chunk, Long> hidden) {}

    private static final Selection EMPTY = new Selection(0, 0, 0, 0, 0, new float[0], Map.of());

    private record State(SceneData scene, Selection selection) {
        Map<Chunk, Long> hidden() {
            return selection.hidden;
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
    private static final Map<PackModel, Boolean> treeModels = new WeakHashMap<>();
    /** Models Viewpoint binds to an IsoTree sprite: a tree in any pack, whatever its folder is called. */
    private static final Map<PackModel, Boolean> boundTrees = Collections.synchronizedMap(new WeakHashMap<>());
    private static Field runsField;
    private static boolean reported;
    private static boolean reportedActive;
    private static boolean outlinePass, failed;
    private static Boolean savedDrawsTargeted;
    private static Object savedDraws;
    private static Field outlineMask;
    private static Field targetedField, projectionField;
    private static Method drawTarget;
    private static Method drawNative;
    private static Method modelDraws;
    private static GlProgram nativeMask;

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
        drawing.set(selected == null ? null : new State(scene, selected));
    }

    public static void end() {
        drawing.remove();
    }

    /** On foot, how far trees in the view cone clear: Peek a View's 7 tiles plus a tree's height. */
    private static final float LOOK_RANGE = 10;
    /** Clearing around the aimed-at ground point, and how far its centre leans toward the camera. */
    private static final float AIM_RADIUS = 4;
    private static final float AIM_LEAN = 3;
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

    /** The areas whose trees clear this frame, in tile coordinates on the player's floor. */
    private static final class Areas {
        float circleX, circleY, circleRadius;
        boolean look;
        float lookX, lookY, forwardX, forwardY, lookRange, lookCone;
        boolean aim;
        float aimX, aimY;
        boolean road;
        float roadX, roadY, roadDirX, roadDirY;

        boolean contains(float x, float y) {
            float dx = x - circleX, dy = y - circleY;
            if (dx * dx + dy * dy <= circleRadius * circleRadius) {
                return true;
            }
            if (aim) {
                dx = x - aimX;
                dy = y - aimY;
                if (dx * dx + dy * dy <= AIM_RADIUS * AIM_RADIUS) {
                    return true;
                }
            }
            if (look) {
                dx = x - lookX;
                dy = y - lookY;
                float distance = (float) Math.sqrt(dx * dx + dy * dy);
                if (distance <= lookRange && distance > 0.001f
                        && (dx * forwardX + dy * forwardY) / distance >= lookCone) {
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
        if (!enabled || radius <= 0 || IsoWorld.instance == null || IsoWorld.instance.getCell() == null) {
            reset(frame.scene);
            return;
        }
        float range = radius;
        int level = (int) Math.floor(player.getZ());
        Areas areas = areas(player, level, range, cameraX, cameraY);
        float minXf = areas.circleX - areas.circleRadius, maxXf = areas.circleX + areas.circleRadius;
        float minYf = areas.circleY - areas.circleRadius, maxYf = areas.circleY + areas.circleRadius;
        if (areas.aim) {
            minXf = Math.min(minXf, areas.aimX - AIM_RADIUS);
            maxXf = Math.max(maxXf, areas.aimX + AIM_RADIUS);
            minYf = Math.min(minYf, areas.aimY - AIM_RADIUS);
            maxYf = Math.max(maxYf, areas.aimY + AIM_RADIUS);
        }
        if (areas.look) {
            minXf = Math.min(minXf, areas.lookX - areas.lookRange);
            maxXf = Math.max(maxXf, areas.lookX + areas.lookRange);
            minYf = Math.min(minYf, areas.lookY - areas.lookRange);
            maxYf = Math.max(maxYf, areas.lookY + areas.lookRange);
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
        Selection old = owner == player && previous.floor == level ? previous : EMPTY;
        float dt = Math.min(.05f, Math.max(0f, (now - lastFrame) * 1e-9f));
        lastFrame = now;
        owner = player;
        float step = dt * (player.getVehicle() != null ? VEHICLE_FADE_PER_SECOND : FADE_PER_SECOND);
        float target = strength;
        // Retain only occupied cells outside the new footprint until they fade back in.
        int right = minX + width, bottom = minY + height;
        for (int i = 0; i < old.cells.length; i += 2) {
            if (old.cells[i] <= step) continue;
            int x = old.x + i / 2 % old.width, y = old.y + i / 2 / old.width;
            if (x < minX - 32 || x >= right + 32 || y < minY - 32 || y >= bottom + 32) continue;
            minX = Math.min(minX,x);
            minY = Math.min(minY,y);
            right = Math.max(right,x+1);
            bottom = Math.max(bottom,y+1);
        }
        width = right - minX;
        height = bottom - minY;
        float[] cells = new float[2 * width * height];
        HashMap<Chunk, Long> masks = new HashMap<>();
        var cell = IsoWorld.instance.getCell();
        for (int y = minY; y < minY + height; y++) {
            for (int x = minX; x < minX + width; x++) {
                boolean selected = areas.contains(x + 0.5f, y + 0.5f);
                int ox = x - old.x, oy = y - old.y;
                float was = ox >= 0 && ox < old.width && oy >= 0 && oy < old.height
                        ? old.cells[2 * (oy * old.width + ox)] : 0;
                float progress = fade(was, selected ? target : 0, step);
                if (progress <= 0) continue;
                var square = cell.getGridSquare(x, y, level);
                if (square == null) {
                    continue;
                }
                IsoTree tree = null;
                Object objects = SquareObjects.of(square);
                for (int i = 0, count = SquareObjects.size(objects); i < count; i++) {
                    if (SquareObjects.get(objects, i) instanceof IsoTree t) {
                        tree = t;
                        break;
                    }
                }
                if (tree == null) {
                    continue;
                }
                int at = 2 * ((y - minY) * width + x - minX);
                cells[at] = progress;
                var bind = tree.getSprite() == null ? null : viewpoint.packs.ModelPacks.bind(tree.getSprite());
                if (bind != null && bind.model != null) boundTrees.put(bind.model, Boolean.TRUE);
                if (progress < 1f) {
                    if (bind != null) cells[at+1] = bind.model.index + 1;
                    continue;
                }
                Chunk chunk = new Chunk(Math.floorDiv(x, 8), Math.floorDiv(y, 8), level);
                long bit = 1L << (Math.floorMod(y, 8) * 8 + Math.floorMod(x, 8));
                masks.merge(chunk, bit, (a, b) -> a | b);
            }
        }
        previous = new Selection(minX, minY, width, height, level, cells, Map.copyOf(masks));
        snapshots.put(frame.scene, previous);
    }

    /** Moves the stored fade toward its goal at a fixed rate, the way vanilla moves a tree's alpha. */
    static float fade(float was, float goal, float step) {
        if (was < goal) {
            return Math.min(goal, was + step);
        }
        return Math.max(goal, was - step);
    }

    /**
     * The player's own circle as before (the player on its far edge, centred toward the camera), plus Peek a View's
     * reveals: on foot, trees in the view cone within LOOK_RANGE (a wider cone while aiming) and around the aimed-at
     * ground point; in a vehicle, a circle around the car and the road ahead, behind when reversing.
     */
    private static Areas areas(IsoGameCharacter player, int level, float range, float cameraX, float cameraY) {
        Areas areas = new Areas();
        float px = player.getX(), py = player.getY();
        float towardX = 0, towardY = 0;
        float horizontal = (float) Math.sqrt(cameraX * cameraX + cameraY * cameraY);
        if (Float.isFinite(horizontal) && horizontal > 0.0001f) {
            towardX = cameraX / horizontal;
            towardY = cameraY / horizontal;
        }
        areas.circleX = px + towardX * range;
        areas.circleY = py + towardY * range;
        areas.circleRadius = range;
        float forwardX = player.getForwardDirectionX(), forwardY = player.getForwardDirectionY();
        float forwardLength = (float) Math.sqrt(forwardX * forwardX + forwardY * forwardY);
        if (forwardLength > 0.0001f) {
            forwardX /= forwardLength;
            forwardY /= forwardLength;
        }
        var vehicle = player.getVehicle();
        if (vehicle != null) {
            // The circle sits on the car, so trees right beside it clear whichever way the camera turns.
            areas.circleX = px;
            areas.circleY = py;
            areas.circleRadius = Math.max(range, VEHICLE_COVER);
            if (forwardLength > 0.0001f) {
                boolean reversing = vehicle.getCurrentSpeedKmHour() < -1;
                areas.road = true;
                areas.roadX = px;
                areas.roadY = py;
                areas.roadDirX = reversing ? -forwardX : forwardX;
                areas.roadDirY = reversing ? -forwardY : forwardY;
            }
            return areas;
        }
        boolean aiming = player instanceof zombie.characters.IsoPlayer local && local.isAiming();
        if (forwardLength > 0.0001f) {
            float cone = -0.2f;
            try {
                cone = player.calculateVisibilityData().getCone();
            } catch (RuntimeException ignored) {
                // Keep the default cone.
            }
            // Vanilla's cone is a dot product against the direction to the player; flip it to face forward.
            areas.look = true;
            areas.lookX = px;
            areas.lookY = py;
            areas.forwardX = forwardX;
            areas.forwardY = forwardY;
            // Peek a View widens the cone by 0.3 for trees, and reaches one tile short of the radius unless aiming.
            areas.lookRange = aiming ? LOOK_RANGE : Math.max(0, range - 1);
            areas.lookCone = -(cone - 0.3f) - 0.05f;
        }
        if (aiming) {
            var ray = aimRay.get();
            if (Pointer.ballisticsRay(level, ray[0], ray[1], ray[2])) {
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
            // Mesh origins are negative world X/Y, relative to the scene origin.
            int x = (int) Math.round(-(scene.meshOffsets[mesh * 3] + scene.originX));
            int y = (int) Math.round(-(scene.meshOffsets[mesh * 3 + 2] + scene.originZ));
            Long hidden =
                    state.hidden().get(new Chunk(Math.floorDiv(x, 8), Math.floorDiv(y, 8), scene.meshes[mesh].level));
            if (hidden == null) {
                return;
            }
            long visible = Integer.toUnsignedLong(runs[at + 2]) | ((long) runs[at + 3] << 32);
            visible = outlinePass ? visible & hidden : visible & ~hidden;
            runs[at + 2] = (int) visible;
            runs[at + 3] = (int) (visible >>> 32);
            if (!reportedActive) {
                reportedActive = true;
                System.out.println("[OldPoint] nearby 3D tree clearing active: " + model.obj.getName());
            }
        } catch (ReflectiveOperationException error) {
            if (!reported) {
                reported = true;
                System.out.println("[OldPoint] 3D tree clearing error: " + error);
            }
        }
    }

    /**
     * Open Viewpoint's outline mask when hidden trees are the only silhouette. {@code mask} reads
     * {@code ModelPass.draws()}, the blend copy made in {@code prepare}, not {@code scene.models}.
     */
    public static void beforeOutline(FrameContext frame, Object models) {
        State state = drawing.get();
        if (!enabled || failed || state == null || state.hidden().isEmpty() || models == null) {
            return;
        }
        try {
            if (drawTarget == null) {
                Field mask = Class.forName("viewpoint.render.TargetOutline").getDeclaredField("mask");
                Method draw =
                        Class.forName("viewpoint.render.PackDraws")
                                .getDeclaredMethod(
                                        "drawTarget", SceneData.class, GlProgram.class, int.class, long.class);
                Method draws = models.getClass().getDeclaredMethod("draws");
                mask.setAccessible(true);
                draw.setAccessible(true);
                draws.setAccessible(true);
                targetedField = frame.scene.models.getClass().getDeclaredField("targeted");
                projectionField = FrameContext.class.getDeclaredField("plainViewProjection");
                targetedField.setAccessible(true);
                projectionField.setAccessible(true);
                outlineMask = mask;
                drawTarget = draw;
                modelDraws = draws;
                drawNative =
                        Class.forName("viewpoint.render.Meshes")
                                .getDeclaredMethod(
                                        "draw", SceneData.class, GlProgram.class, byte.class, boolean[].class);
                drawNative.setAccessible(true);
            }
            Object draws = modelDraws.invoke(models);
            savedDraws = draws;
            savedDrawsTargeted = targetedField.getBoolean(draws);
            targetedField.setBoolean(draws, true);
        } catch (ReflectiveOperationException | RuntimeException error) {
            failOutline(error);
        }
    }

    public static void afterOutlineWorld(Object renderer, FrameContext frame) {
        State state = drawing.get();
        if (!enabled || failed || state == null || state.hidden().isEmpty() || drawTarget == null) {
            return;
        }
        try {
            GlProgram program = (GlProgram) outlineMask.get(renderer);
            program.use();
            program.set("uViewProjection", (org.joml.Matrix4f) projectionField.get(frame));
            outlinePass = true;
            SceneData scene = frame.scene;
            for (int mesh = 0; mesh < scene.meshCount; mesh++) {
                if (scene.meshes[mesh].arenaFirst < 0 || !scene.meshes[mesh].hasModels()) {
                    continue;
                }
                int x = (int) Math.round(-(scene.meshOffsets[mesh * 3] + scene.originX));
                int y = (int) Math.round(-(scene.meshOffsets[mesh * 3 + 2] + scene.originZ));
                Long trees =
                        state.hidden()
                                .get(new Chunk(Math.floorDiv(x, 8), Math.floorDiv(y, 8), scene.meshes[mesh].level));
                if (trees != null) {
                    drawTarget.invoke(null, scene, program, mesh, trees.longValue());
                }
            }
            // Draw folded cards into the same silhouette mask. Restrict the
            // batch to selected tree chunks; the vertex mask rejects all other
            // surfaces, packed models, shrubs and grass within those chunks.
            if (nativeMask == null) {
                nativeMask = GlProgram.create("OldPoint native tree mask", "shadow.vert", "target_mask.frag");
                nativeMask.sampler("uTexture", 0);
                nativeMask.sampler("uPlantSlots", 48);
            }
            boolean[] chosen = new boolean[scene.meshCount];
            for (int mesh = 0; mesh < scene.meshCount; mesh++) {
                int x = (int) Math.round(-(scene.meshOffsets[mesh * 3] + scene.originX));
                int y = (int) Math.round(-(scene.meshOffsets[mesh * 3 + 2] + scene.originZ));
                chosen[mesh] =
                        state.hidden()
                                .containsKey(
                                        new Chunk(Math.floorDiv(x, 8), Math.floorDiv(y, 8), scene.meshes[mesh].level));
            }
            nativeMask.use();
            nativeMask.set("uViewProjection", (org.joml.Matrix4f) projectionField.get(frame));
            nativeMask.set("uEye", frame.eyeX, frame.eyeY, frame.eyeZ);
            nativeMask.setInt("uOPTreeMaskPass", 1);
            try {
                drawNative.invoke(null, scene, nativeMask, SceneData.VISIBLE, chosen);
            } finally {
                nativeMask.setInt("uOPTreeMaskPass", 0);
            }
        } catch (ReflectiveOperationException | RuntimeException error) {
            failOutline(error);
        } finally {
            outlinePass = false;
        }
    }

    public static void restoreTargeted(FrameContext frame) {
        if (frame != null && savedDraws != null && savedDrawsTargeted != null) {
            try {
                targetedField.setBoolean(savedDraws, savedDrawsTargeted);
            } catch (IllegalAccessException | RuntimeException error) {
                failOutline(error);
            } finally {
                savedDraws = null;
                savedDrawsTargeted = null;
            }
        }
    }

    private static void failOutline(Exception error) {
        failed = true;
        System.out.println("[OldPoint] tree outline unavailable; solid trees retained: " + error);
    }
}
