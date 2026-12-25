package oldpoint.viewpoint;

import me.zed_0xff.zombie_buddy.Patch;
import java.util.function.DoubleBinaryOperator;
import viewpoint.building.BuildAim;
import viewpoint.render.FarRelief;
import viewpoint.render.MousePick;
import se.krka.kahlua.vm.KahluaTable;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.core.properties.IsoPropertyType;
import zombie.iso.IsoGridSquare;
import zombie.core.Core;
import zombie.input.Mouse;

/** Supplies the overhead mouse ray to Viewpoint's existing placement pipeline. */
public final class Placement {
    private static java.lang.reflect.Method previewHit;
    private static double lastSurface = Double.NaN;
    private static int lastFloor = Integer.MIN_VALUE;
    /** Fixed-point passes that place the fallback point on Viewpoint's relief. */
    private static final int RELIEF_PASSES = 8;

    private Placement() {}

    /**
     * Drawn height above the flat floor at game (x, y): the terrain camera offset plus Viewpoint's relief. The mouse
     * ray is in drawn space, so Viewpoint's own BuildSight passes BuildAim the relief in the same way.
     */
    private static DoubleBinaryOperator surface(FarRelief.Lift relief) {
        boolean raised = relief != null && relief.levels() > 0;
        return (px, py) -> {
            double height = TerrainCamera.height((float) px, (float) py);
            if (raised) {
                float lift = relief.scene(px, py);
                if (Float.isFinite(lift)) {
                    height += lift;
                }
            }
            return height;
        };
    }

    public static boolean active() {
        return CameraController.topDownActive();
    }

    public static boolean placementLine(double[] out, boolean original) {
        var player = zombie.characters.IsoPlayer.getInstance();
        var cell = zombie.iso.IsoWorld.instance.getCell();
        if (!active() || player == null || cell == null || cell.getDrag(player.getPlayerNum()) == null) {
            return original;
        }
        float[] ray = new float[6];
        if (!Pointer.interactionRay(ray)) {
            return false;
        }
        for (int i = 0; i < 6; i++) {
            out[i] = ray[i];
        }
        return true;
    }

    @Patch(className = "viewpoint.input.CrosshairAim", methodName = "line", strictMatch = true)
    public static final class LinePatch {
        @Patch.OnExit
        public static void exit(@Patch.Argument(0) double[] line,
                @Patch.Return(readOnly = false) boolean result) {
            result = Placement.placementLine(line, result);
        }
    }

    public static BuildAim.Target target(IsoGameCharacter player) {
        float[] ray = new float[6];
        if (Pointer.overUI() || !Pointer.interactionRay(ray)) {
            return null;
        }
        int width = Core.getInstance().getScreenWidth();
        int height = Core.getInstance().getScreenHeight();
        var ask = MousePick.ask;
        int x = Mouse.getXA(), y = Mouse.getYA();
        if (ask == null || ask.x() != x || ask.y() != y
                || ask.screenWidth() != width || ask.screenHeight() != height) {
            MousePick.ask = new MousePick.Ask(x, y, width, height);
        }
        var hit = MousePick.hit;
        DoubleBinaryOperator surface = surface(viewpoint.far.Relief.current());
        var line = new BuildAim.Line(ray[0], ray[1], ray[2], ray[3], ray[4], ray[5]);
        int floor = (int) Math.floor(player.getZ());
        if (floor != lastFloor) {
            lastSurface = Double.NaN;
            lastFloor = floor;
        }
        BuildAim.Target target = null;
        if (ray[5] < -0.00001f && player instanceof IsoPlayer owner && owner.getCell() != null) {
            var drag = owner.getCell().getDrag(owner.getPlayerNum());
            if (drag != null && !packPlacement()
                    && (Boolean.TRUE.equals(drag.rawget("isPlace3DCursor")) || floorDrag(drag))) {
                target = stableTarget(owner, drag, ray, floor, surface);
            }
        }
        if (target == null && hit != null && hit.ask().x() == x && hit.ask().y() == y
                && hit.ask().screenWidth() == width && hit.ask().screenHeight() == height) {
            // A readback belongs to an older camera frame. Reject geometry that
            // no longer lies on the current ray instead of snapping to its tile.
            double hx = hit.x() - ray[0];
            double hy = hit.y() - ray[1];
            double hz = hit.z() * 2.4494896 + surface.applyAsDouble(hit.x(), hit.y()) - ray[2];
            double distance = hx * ray[3] + hy * ray[4] + hz * ray[5];
            double errorX = hx - distance * ray[3];
            double errorY = hy - distance * ray[4];
            double errorZ = hz - distance * ray[5];
            if (distance >= 0 && errorX * errorX + errorY * errorY + errorZ * errorZ < 0.0025) {
                target = BuildAim.at(hit, line, floor, surface, isPreview(hit) ? lastSurface : Double.NaN);
                if (target != null) {
                    target = BuildAim.at(hit, line, floor, surface, target.up());
                }
            }
        }
        // GPU picking arrives asynchronously and other consumers replace its request.
        // Keep the placement live on the player's floor while that result is pending.
        if (target == null && ray[5] < -0.00001f) {
            target = ground(ray, floor, surface, player.getX(), player.getY());
        }
        if (target == null || Math.hypot(target.pointX() - player.getX(),
                target.pointY() - player.getY()) > viewpoint.platform.Tuning.buildReach) {
            return null;
        }
        lastSurface = target.up();
        return target;
    }

    // Fixes Pack 1.5 filters our return value. Leave its original input intact while its option is on.
    private static final class Pack {
        static final java.lang.reflect.Field SWITCH = findSwitch();

        private static java.lang.reflect.Field findSwitch() {
            try {
                return Class.forName("oldpointfixespack.Switches").getField("dragAndOpen");
            } catch (ReflectiveOperationException | LinkageError | SecurityException unavailable) {
                return null;
            }
        }
    }

    static boolean packPlacement() {
        try {
            return Pack.SWITCH != null && Pack.SWITCH.getBoolean(null);
        } catch (IllegalAccessException | RuntimeException | LinkageError unavailable) {
            return false;
        }
    }

    private static boolean floorDrag(KahluaTable drag) {
        if (Boolean.TRUE.equals(drag.rawget("isMoveableCursor"))) {
            return true;
        }
        var type = drag.getMetatable();
        for (int i = 0; type != null && i < 16; i++) {
            if ("ISBuildingObject".equals(type.rawget("Type"))) {
                return true;
            }
            type = type.getMetatable();
        }
        return false;
    }

    private static BuildAim.Target stableTarget(IsoPlayer owner, KahluaTable drag, float[] ray, int floor,
            DoubleBinaryOperator surface) {
        var base = ground(ray, floor, surface, owner.getX(), owner.getY());
        if (base == null) {
            return null;
        }
        boolean item = Boolean.TRUE.equals(drag.rawget("isPlace3DCursor"));
        return trace(ray, base, surface, item, (x, y) -> {
            var square = owner.getCell().getGridSquare((int) x, (int) y, floor);
            if (square == null || square.HasStairs() || square.hasSlopedSurface()) {
                return Double.NaN;
            }
            return item ? itemHeight(square, drag) : 0;
        });
    }

    // Mirror ISPlace3DItemCursor:getSurface. The game resets the index when entering a new square.
    private static double itemHeight(IsoGridSquare square, KahluaTable drag) {
        var objects = SquareObjects.of(square);
        int size = SquareObjects.size(objects);
        int selected = drag.rawget("previousSq") == square && drag.rawget("surfaceSelected") instanceof Number n
                ? n.intValue() : 1;
        double[] levels = new double[size];
        int count = 0;
        int counter = -1;
        for (int i = 0; i < size; i++) {
            var object = SquareObjects.get(objects, i);
            if (object == null) {
                continue;
            }
            double level = object.getSurfaceOffsetNoTable() / 96.0;
            if (level <= 0) {
                continue;
            }
            int j = 0;
            while (j < count && levels[j] != level) {
                j++;
            }
            if (j == count) {
                if (object.hasProperty(IsoPropertyType.COUNTERTOP)) {
                    counter = count;
                }
                levels[count++] = level;
            }
        }
        if (counter > 0 && levels[counter - 1] + 10 >= levels[counter] && selected >= counter) {
            selected++;
        }
        return selected > 0 && selected <= count ? levels[selected - 1] : 0;
    }

    // Walk from the ground back toward the eye. Test each crossed tile once, keeping the closest valid plane.
    static BuildAim.Target trace(float[] ray, BuildAim.Target base, DoubleBinaryOperator surface,
            boolean item, DoubleBinaryOperator levels) {
        double dx = ray[3] / (double) ray[5];
        double dy = ray[4] / (double) ray[5];
        int x = base.x(), y = base.y();
        double limit = item ? 1.5 * 2.4494896 : 0;
        BuildAim.Target best = null;
        for (int step = 0; step < 32; step++) {
            double level = levels.applyAsDouble(x, y);
            if (!Double.isFinite(level)) {
                return null;
            }
            if (!item) {
                return base;
            }
            double rise = level * 2.4494896;
            double px = base.pointX() + rise * dx;
            double py = base.pointY() + rise * dy;
            if (level > 0) {
                double terrain = surface.applyAsDouble(px, py);
                rise += base.z() * 2.4494896 + terrain - base.up();
                px = base.pointX() + rise * dx;
                py = base.pointY() + rise * dy;
            }
            double along = base.along() + rise / ray[5];
            if (Math.floor(px) == x && Math.floor(py) == y && along >= 0
                    && (best == null || along < best.along())) {
                best = new BuildAim.Target(x, y, base.z(), px, py, base.up() + rise, along);
            }
            double tx = dx == 0 ? Double.POSITIVE_INFINITY : (x + (dx > 0 ? 1 : 0) - base.pointX()) / dx;
            double ty = dy == 0 ? Double.POSITIVE_INFINITY : (y + (dy > 0 ? 1 : 0) - base.pointY()) / dy;
            if (Math.min(tx, ty) > limit) {
                return best == null ? base : best;
            }
            if (tx <= ty) {
                x += dx > 0 ? 1 : -1;
            }
            if (ty <= tx) {
                y += dy > 0 ? 1 : -1;
            }
        }
        return null;
    }

    static BuildAim.Target ground(float[] ray, int floor, DoubleBinaryOperator surface, double startX, double startY) {
        double flat = floor * 2.4494896;
        double up = flat + surface.applyAsDouble(startX, startY);
        double along = (up - ray[2]) / ray[5];
        double px = ray[0] + along * ray[3];
        double py = ray[1] + along * ray[4];
        // Meet the drawn ground where the ray reaches it, not the player's own ground height.
        for (int i = 0; i < RELIEF_PASSES && Double.isFinite(along); i++) {
            double next = flat + surface.applyAsDouble(px, py);
            if (Math.abs(next - up) < 0.001) {
                break;
            }
            up = i < 3 ? next : 0.5 * (next + up);
            along = (up - ray[2]) / ray[5];
            px = ray[0] + along * ray[3];
            py = ray[1] + along * ray[4];
        }
        if (Double.isFinite(along) && along >= 0) {
            return new BuildAim.Target((int) Math.floor(px), (int) Math.floor(py),
                    floor, px, py, up, along);
        }
        return null;
    }

    private static boolean isPreview(MousePick.Hit hit) {
        try {
            if (previewHit == null) {
                previewHit = Class.forName("viewpoint.building.BuildSight")
                        .getDeclaredMethod("onPreview", MousePick.Hit.class);
                previewHit.setAccessible(true);
            }
            return Boolean.TRUE.equals(previewHit.invoke(null, hit));
        } catch (ReflectiveOperationException error) {
            CompatibilityErrors.report(error);
            return false;
        }
    }

    @Patch(className = "viewpoint.building.BuildSight", methodName = "target", strictMatch = true)
    public static final class TargetPatch {
        @Patch.OnEnter(skipOn = true)
        public static boolean enter() {
            return Placement.active();
        }

        @Patch.OnExit
        public static void exit(@Patch.Argument(0) IsoGameCharacter player,
                @Patch.Return(readOnly = false) BuildAim.Target result) {
            if (Placement.active()) {
                result = Placement.target(player);
            }
        }
    }
}
