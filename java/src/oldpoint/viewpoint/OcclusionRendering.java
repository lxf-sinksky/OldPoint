package oldpoint.viewpoint;

import java.lang.reflect.Field;
import viewpoint.platform.GlProgram;
import viewpoint.render.FrameContext;

/** Drawing-thread state and shader uniforms; selection and packing stay outside this module. */
final class OcclusionRendering {
    private static final float STOREY = 2.4494896f;
    private static final int MAX_ROOMS = OcclusionRules.MAX_ROOMS, MAX_WALLS = OcclusionRules.MAX_WALLS;
    private static final ThreadLocal<OcclusionSnapshot> drawing = new ThreadLocal<>();
    private static Field irisGl;

    private OcclusionRendering() {}

    private static volatile float hiddenWallOpacity = 0.2f;

    static void setHiddenWallOpacity(double percent) {
        hiddenWallOpacity = Double.isFinite(percent) ? (float) (Math.max(0, Math.min(50, percent)) / 100) : 0.2f;
    }

    static void begin(OcclusionSnapshot snapshot) {
        drawing.set(snapshot);
    }

    static void end() {
        try {
            CutawayData.end();
        } finally {
            drawing.remove();
        }
    }

    static void uniforms(Object value) {
        RoofUniformState.invalidate();
        GlProgram program = (GlProgram) value;
        OpeningFade.program(program);
        boolean clear = program.has("uOPNoCameraClear");
        boolean interior = program.has("uOPInterior");
        boolean trees = program.has("uOPTreeEnabled");
        if (!clear && !interior && !trees) {
            return;
        }
        var snapshot = drawing.get();
        boolean enabled = snapshot != null && CameraDrawing.drawTopDown();
        if (clear) {
            program.setInt("uOPNoCameraClear", enabled ? 1 : 0);
        }
        if (interior || trees) {
            upload(program, snapshot, enabled, interior, trees, true);
        }
    }

    static void irisUniforms(Object value, Object context, boolean shadow) {
        RoofUniformState.invalidate();
        try {
            GlProgram program = (GlProgram) irisField(value.getClass()).get(value);
            boolean clear = program.has("uOPNoCameraClear");
            boolean keep = program.has("uOPKeepNearGeometry");
            boolean interior = program.has("uOPInterior");
            boolean trees = program.has("uOPTreeEnabled");
            if (!clear && !keep && !interior && !trees) {
                return;
            }
            var snapshot = shadow ? null : Interior.snapshot(((FrameContext) context).scene);
            boolean enabled = snapshot != null && CameraDrawing.drawTopDown();
            if (clear) {
                program.setInt("uOPNoCameraClear", enabled ? 1 : 0);
            }
            if (keep) {
                program.setInt("uOPKeepNearGeometry", enabled ? 1 : 0);
            }
            if (interior || trees) {
                boolean sameScene = context instanceof FrameContext frame && RoofUniformState.belongsTo(frame.scene);
                upload(program, snapshot, enabled, interior, trees, sameScene);
            }
        } catch (ReflectiveOperationException error) {
            report(error);
        }
    }

    private static void upload(
            GlProgram p, OcclusionSnapshot s, boolean enabled, boolean interior, boolean trees, boolean knownScope) {
        if (interior) {
            int value = enabled ? 1 : 0;
            p.setInt("uOPInterior", value);
            if (knownScope) {
                RoofUniformState.uploaded(p, p.id(), p.location("uOPInterior"), value);
            }
        }
        if (p.has("uOPHiddenWallOpacity")) {
            p.set("uOPHiddenWallOpacity", hiddenWallOpacity);
        }
        if (p.has("uOPRoundedWalls")) {
            p.setInt("uOPRoundedWalls", enabled ? 1 : 0);
        }
        if (trees) {
            p.setInt("uOPTreeEnabled", enabled && TreeClearing.active() && s.trees().cells().length > 0 ? 1 : 0);
        }
        if (!enabled) {
            CutawayData.bind(p);
            return;
        }
        CutawayData.Data packedRules = OcclusionRules.forSnapshot(s);
        CutawayData.upload(packedRules);
        // Restore texture binding on every use. Only snapshot constants survive a program switch.
        var samplers = CutawayData.bind(p);
        if (samplers != null && samplers.uniformsCurrent()) {
            return;
        }
        if (interior) {
            uploadInterior(p, s, packedRules);
        }
        if (trees) {
            p.setInt("uOPTreeOffset", packedRules.trees());
            p.set("uOPTreeGrid", s.trees().x(), s.trees().y(), s.trees().width(), s.trees().height());
            p.set("uOPTreeFloors", s.trees().floor() * STOREY, (float) s.trees().layers());
            p.set("uOPTreeOrigin", (float) s.originX(), (float) s.originY(), (float) s.originZ());
        }
        if (samplers != null) {
            samplers.uniformsApplied();
        }
    }

    private static void uploadInterior(GlProgram p, OcclusionSnapshot s, CutawayData.Data packedRules) {
        p.set("uOPOrigin", (float) s.originX(), (float) s.originY(), (float) s.originZ());
        p.set("uOPFloor", (s.floor() + 1) * STOREY);
        p.set("uOPPlayer", s.playerX(), s.playerY(), s.playerZ());
        p.set("uOPDirection", s.directionX(), s.directionY(), s.directionZ());
        p.set("uOPEye", s.eyeX(), s.eyeY(), s.eyeZ());
        p.setInt("uOPBoundaryCount", s.boundary().size());
        p.setInt("uOPRoomCount", Math.min(MAX_ROOMS, s.upperFloors().size()));
        p.setInt("uOPForeignUpperCount", s.foreignUpperCount());
        p.setInt("uOPRoomShadeCount", s.roomShades().size());
        p.setInt("uOPOccupiedOffset", packedRules.occupied());
        p.setInt("uOPRoomOffset", packedRules.rooms());
        p.setInt("uOPWallOffset", packedRules.walls());
        p.setInt("uOPRoofOffset", packedRules.roofs());
        p.setInt("uOPWallCount", packedRules.wallCount());
        p.setInt("uOPStructureWallCount", Math.min(s.walls().size(), MAX_WALLS));
        p.setInt("uOPSpatialOffset", packedRules.spatial());
        int grid = packedRules.spatial() * 4;
        float[] data = packedRules.values();
        p.set("uOPSpatialGrid", data[grid], data[grid + 1], data[grid + 2], data[grid + 3]);
        var bounds = packedRules.openingBounds();
        p.setInt("uOPOpeningLookup", bounds == null ? -1 : packedRules.lookup());
        if (bounds != null) {
            p.set("uOPOpeningMin", bounds.x(), bounds.y(), bounds.z());
            p.set("uOPOpeningMax", bounds.x2(), bounds.y2(), bounds.z2());
        }
        p.setInt("uOPRoomShadeOffset", packedRules.shades());
        var shade = packedRules.shadeBounds();
        if (shade != null && p.has("uOPShadeBounds")) {
            p.set("uOPShadeBounds", shade.x(), shade.y(), shade.x() + shade.width(), shade.y() + shade.height());
        }
    }

    private static Field irisField(Class<?> type) throws ReflectiveOperationException {
        Field field = irisGl;
        if (field == null || field.getDeclaringClass() != type) {
            field = type.getDeclaredField("gl");
            field.setAccessible(true);
            irisGl = field;
        }
        return field;
    }

    private static void report(Throwable error) {
        Interior.report(error);
    }
}
