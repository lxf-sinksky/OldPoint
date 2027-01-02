package oldpoint.viewpoint;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import oldpoint.viewpoint.OcclusionSnapshot.Fading;
import oldpoint.viewpoint.OcclusionSnapshot.Wall;
import viewpoint.core.Frame;
import viewpoint.render.SceneData;
import zombie.characters.IsoGameCharacter;
import zombie.iso.IsoWorld;
import zombie.iso.RoomDef;

/** Room ceilings and individually detected obstruction walls. */
public final class Interior {
    private static final float STOREY = 2.4494896f;
    private static final int MAX_ROOMS = OcclusionRules.MAX_ROOMS, MAX_WALLS = OcclusionRules.MAX_WALLS;

    private static final Map<SceneData, OcclusionSnapshot> snapshots = Collections.synchronizedMap(new WeakHashMap<>());
    private static volatile OcclusionSnapshot latest;
    private static boolean reported;
    private static int reportedRoom;

    private Interior() {}

    // Intersect the camera sightline with nearby physical wall segments, even
    // when native visibility excludes the player's tile or the scan is pending.
    private static HashSet<Wall> bodyWalls(Layout.Sight eye) {
        var result = new HashSet<Wall>();
        var cell = IsoWorld.instance.getCell();
        for (int kind = 1; kind <= 2; kind++) {
            boolean north = kind == 1;
            float p = north ? eye.py() : eye.px();
            float delta = (north ? eye.cy() : eye.cx()) - p;
            if (Math.abs(delta) < 0.001f) continue;
            float along = north ? eye.px() : eye.py();
            float side = (north ? eye.cx() : eye.cy()) - along;
            for (int plane = (int)Math.floor(p)-4; plane <= p+4; plane++) {
                float t = (plane-p)/delta;
                if (t <= 0 || t >= 1 || t*t*(delta*delta+side*side)>16) continue;
                float h = 0.36f + t*(eye.cup()-eye.floor()*STOREY-0.36f);
                if (h < 0.10f || h >= STOREY) continue;
                float u = along + t*side;
                for (int a=(int)Math.floor(u-0.18f); a<=u+0.18f; a++) {
                    int x=north?a:plane, y=north?plane:a;
                    var sq=cell.getGridSquare(x,y,eye.floor());
                    if (sq!=null && RoomWallOcclusion.hasWall(sq,kind))
                        result.add(new Wall(x,y,eye.floor(),kind));
                }
            }
        }
        return result;
    }

    public static void reset(SceneData scene) {
        // A physical camera can borrow the view while the overhead toggle stays on. Queries without
        // a scene follow this capture, while previously published scenes can still be drawing.
        latest = null;
        snapshots.remove(scene);
        RoofModels.reset(scene);
    }

    static void publish(SceneData scene, OcclusionSnapshot state) {
        snapshots.put(scene, state);
        latest = state;
    }

    public static void clear() {
        snapshots.clear();
        latest = null;
        NativeCutaway.clear();
        NativeRooms.clear();
        OutdoorCutaway.clear();
        RoofModels.clear();
        OpeningFade.clear();
        ObjectFade.clear();
        RoofEdges.clear();
        RoomWallOcclusion.clear();
        RoomBoundary.clear();
        BuiltUpperFloors.clear();
        VehiclePicking.clear();
    }

    public static void begin(SceneData scene) {
        RoofUniformState.begin(scene);
        OcclusionRendering.begin(snapshots.get(scene));
    }

    public static void end() {
        try {
            OcclusionRendering.end();
        } finally {
            RoofUniformState.end();
        }
    }

    public static void capture(
            Frame frame, IsoGameCharacter player, float ex, float ey, float ez, float dx, float dy, float dz) {
        CaptureScan.startFrame();
        try {
            long costStart = System.nanoTime();
            StairView.update(player);
            // While climbing, the view is cut at the top of the flight (Peek a View's stair view).
            var square = StairView.square(player);
            ArrayList<Layout.Rect> rooms = new ArrayList<>();
            if (square != null && square.getRoom() != null) {
                RoomDef def = square.getRoom().getRoomDef();
                if (def != null) {
                    for (RoomDef.RoomRect r : def.getRects()) {
                        rooms.add(new Layout.Rect(r.x, r.y, r.w, r.h));
                    }
                }
            }
            List<Layout.Rect> occupiedRoom = List.copyOf(rooms);
            NativeRooms.Selection visibleRooms =
                    player instanceof zombie.characters.IsoPlayer local
                            ? NativeRooms.capture(local, occupiedRoom)
                            : new NativeRooms.Selection(occupiedRoom, List.of());
            List<Layout.Rect> targets = visibleRooms.targets();
            int floor = StairView.floor(player);
            ArrayList<Layout.Rect> upper = new ArrayList<>(rooms);
            boolean nativeMode = false;
            if (player instanceof zombie.characters.IsoPlayer local
                    && square != null
                    && !occupiedRoom.isEmpty()) {
                try (NativeCutaway nativeCut = new NativeCutaway(IsoWorld.instance.getCell(), local)) {
                    nativeCut.prepare(local);
                    // Native room selection supplies the intended space; geometry below
                    // follows the real camera rather than fixed isometric wall offsets.
                    targets = nativeCut.rooms.isEmpty() ? occupiedRoom : List.copyOf(nativeCut.rooms);
                    if (CameraController.nativeFixedView()) {
                        rooms.clear();
                        rooms.addAll(nativeCut.rooms);
                        nativeMode = true;
                    }
                    upper.clear();
                    var own = square.getBuilding();
                    if (own != null && own.getDef() != null) {
                        var b = own.getDef();
                        upper.add(new Layout.Rect(b.getX(), b.getY(), b.getW(), b.getH()));
                    }
                    // Nearby buildings are selected below using the actual camera,
                    // never the original isometric projection's occluder list.
                    upper.addAll(targets);
                    upper.addAll(rooms);
                } catch (RuntimeException error) {
                    report(error);
                }
            }
            Layout.Sight sight =
                    new Layout.Sight(
                            player.getX(),
                            player.getY(),
                            player.getZ() * STOREY + 0.8f,
                            (float) (-ex - frame.scene.originX),
                            (float) (-ez - frame.scene.originZ),
                            (float) (ey + frame.scene.originY),
                            floor);
            OutdoorCutaway.Selection outdoor =
                    occupiedRoom.isEmpty()
                                    && square != null
                                    && player instanceof zombie.characters.IsoPlayer local
                            ? OutdoorCutaway.capture(local, sight)
                            : null;
            if (outdoor != null) {
                upper.clear();
                upper.addAll(outdoor.upper());
            }
            var shadeBuildings = outdoor == null ? List.<zombie.iso.BuildingDef>of() : outdoor.buildings();
            int foreignUpperCount = 0;
            if (!occupiedRoom.isEmpty() && player instanceof zombie.characters.IsoPlayer local) {
                // The original isometric candidates cannot track a rotated camera.
                // Reuse cached local building prisms indoors, without scanning walls.
                var neighbours = OutdoorCutaway.captureUpper(local, sight);
                shadeBuildings = neighbours.buildings();
                var own = square.getBuilding();
                ArrayList<Layout.Rect> selected = new ArrayList<>();
                for (var b : neighbours.buildings()) {
                    if (own != null && b == own.getDef()) {
                        continue;
                    }
                    var rect = new Layout.Rect(b.getX(), b.getY(), b.getW(), b.getH());
                    if (!selected.contains(rect)) {
                        selected.add(rect);
                    }
                }
                // Prioritize real camera obstructions within the existing GPU limit.
                foreignUpperCount = Math.min(MAX_ROOMS, selected.size());
                for (var rect : upper) {
                    if (!selected.contains(rect)) {
                        selected.add(rect);
                    }
                }
                upper = selected;
            }
            var roomShades = visibleRooms.shades();
            if (player instanceof zombie.characters.IsoPlayer local) {
                var hidden = NativeRooms.unvisited(local, shadeBuildings, floor);
                if (NativeRooms.hideUnentered) roomShades = hidden;
            }
            long costNative = System.nanoTime();
            var foreign = RoomWallOcclusion.capture(player, targets, sight);
            var boundary = RoomBoundary.capture(targets);
            HashSet<Wall> blocked = new HashSet<>();
            // Outdoors the obstruction test applies to individual walls and to the building
            // obscuring the player. Indoor selection remains per wall.
            if (outdoor != null) {
                for (var wall : outdoor.walls()) {
                    blocked.add(new Wall(wall.x(), wall.y(), floor, wall.kind()));
                }
            }
            for (var wall : foreign.hidden()) {
                blocked.add(new Wall(wall.x(), wall.y(), wall.floor(), wall.kind()));
            }
            Set<Wall> direct = occupiedRoom.isEmpty() ? Set.of() : bodyWalls(sight);
            if (!direct.isEmpty()) {
                blocked.addAll(direct);
            }
            ArrayList<Fading> walls = new ArrayList<>(blocked.size());
            for (Wall wall : blocked) {
                walls.add(new Fading(wall, 1f));
            }
            if (walls.size() > 1) {
                java.util.Comparator<Fading> order =
                        java.util.Comparator.comparingDouble(
                                fading -> {
                                    double x = fading.wall().x() - sight.px();
                                    double y = fading.wall().y() - sight.py();
                                    return x * x + y * y;
                                });
                if (!occupiedRoom.isEmpty()) {
                    java.util.Comparator<Fading> roomFacingFirst =
                            java.util.Comparator.comparingInt(
                                    fading -> {
                                        Wall wall = fading.wall();
                                        if (direct.contains(wall)) {
                                            return -1;
                                        }
                                        float axis = wall.kind() == 1 ? sight.cy() : sight.cx();
                                        int face = roomFace(occupiedRoom, wall.x(), wall.y(), wall.kind(), axis);
                                        return face > 0 ? 0 : 1;
                                    });
                    order = roomFacingFirst.thenComparing(order);
                }
                walls.sort(order);
            }
            if (walls.size() > MAX_WALLS) {
                walls.subList(MAX_WALLS, walls.size()).clear();
            }
            if (!walls.isEmpty()) {
                walls = WallTopology.capture(
                        walls, IsoWorld.instance.getCell(), CutawayProjection.Camera.perspective(sight), MAX_WALLS);
            }
            if (!direct.isEmpty()) {
                for (int i = 0; i < walls.size(); i++) {
                    var f = walls.get(i);
                    if (!f.maskOnly() && direct.contains(f.wall())) {
                        walls.set(i,
                                new Fading(f.wall(), f.amount(), f.startArc(), f.endArc(), false, f.window(), true));
                    }
                }
            }
            long costSelection = System.nanoTime();
            var blackRooms = roomShades.isEmpty()
                    ? List.<Layout.Rect>of()
                    : roomShades.stream()
                            .filter(shade -> shade.ratio() <= 0.001f)
                            .map(NativeRooms.Shade::rect)
                            .toList();
            var openings =
                    occupiedRoom.isEmpty() && outdoor == null
                            ? new OpeningFade.Capture(List.of(), Map.of())
                            : OpeningFade.capture(player, outdoor == null ? targets : upper, sight, outdoor,
                                    blocked, blackRooms);
            openings = ObjectFade.capture(openings, IsoWorld.instance.getCell(), player, floor, System.nanoTime());
            // A staircase can cover the player even when no wall or room cutaway is active.
            openings = StairOcclusion.capture(openings, player, sight);
            long costOpenings = System.nanoTime();
            if (occupiedRoom.isEmpty() && outdoor == null) {
                upper.clear();
            }
            // Only use the local fallback when no mapped outdoor structure owns this tile.
            // A partial walkway flood can otherwise clip a strip out of the adjoining roof.
            if (outdoor == null || !outdoor.mappedCover()) {
                upper.addAll(BuiltUpperFloors.capture(player));
            }
            // Slopes clip only upper geometry. Keep them out of wall, opening and room visibility capture.
            if (outdoor != null && !outdoor.eaves().isEmpty()) {
                upper.addAll(outdoor.eaves());
            }
            // Room visibility changes inside one building do not change its roof footprint.
            var upperFloors = List.copyOf(upper);
            List<Layout.Rect> roofRegions = upperFloors;
            if (!occupiedRoom.isEmpty() && square != null && square.getBuilding() != null
                    && square.getBuilding().getDef() != null) {
                var b = square.getBuilding().getDef();
                upper.removeIf(r -> r.x() >= b.getX() && r.y() >= b.getY()
                        && r.x() + r.width() <= b.getX() + b.getW() && r.y() + r.height() <= b.getY() + b.getH());
                upper.add(new Layout.Rect(b.getX(), b.getY(), b.getW(), b.getH()));
                upper.sort(java.util.Comparator.comparingInt(Layout.Rect::x).thenComparingInt(Layout.Rect::y));
                roofRegions = List.copyOf(upper);
            }
            int roofTop = floor + 1;
            if (square != null && !roofRegions.isEmpty()) {
                // FrameFill has already reset meshCount here. ChunkCache fills it after capture.
                // Use only the buildings in this view, including trim one level above the top room.
                if (!occupiedRoom.isEmpty() && square.getBuilding() != null && square.getBuilding().getDef() != null) {
                    roofTop = Math.max(roofTop, square.getBuilding().getDef().getMaxLevel() + 1);
                }
                for (var building : shadeBuildings) {
                    roofTop = Math.max(roofTop, building.getMaxLevel() + 1);
                }
                roofTop = Math.min(31, roofTop);
            }
            var roof = RoofEdges.capture(player, roofRegions, roofTop, outdoor);
            OcclusionSnapshot state =
                    new OcclusionSnapshot(
                            frame.scene.originX,
                            frame.scene.originY,
                            frame.scene.originZ,
                            List.copyOf(rooms),
                            upperFloors,
                            nativeMode,
                            outdoor != null,
                            List.copyOf(walls),
                            roof.edges(),
                            boundary,
                            roof.apply(openings),
                            TreeClearing.selection(frame.scene),
                            roomShades,
                            floor,
                            foreignUpperCount,
                            (float) (-player.getX() - frame.scene.originX),
                            (float) (player.getZ() * STOREY + 0.8f - frame.scene.originY),
                            (float) (-player.getY() - frame.scene.originZ),
                            dx,
                            dy,
                            dz,
                            ex,
                            ey,
                            ez,
                            NearbyFade.area(player.getX(), player.getY(), sight.cx(), sight.cy()));
            publish(frame.scene, state);
            int roomKey = occupiedRoom.hashCode() * 31 + floor;
            if (!occupiedRoom.isEmpty() && reportedRoom != roomKey) {
                reportedRoom = roomKey;
                System.out.println(
                        "[OldPoint] cutaway room="
                                + occupiedRoom
                                + ", floor="
                                + floor
                                + ", boundary runs="
                                + boundary.size()
                                + ", walls="
                                + walls.size()
                                + ", roof art="
                                + state.roofs().size()
                                + ", packed trim="
                                + roof.fascia().size()
                                + ", near openings="
                                + openings.instances().size()
                                + ", foreign wall segments="
                                + foreign.hidden().size()
                                + ", eye="
                                + (ex + frame.scene.originX)
                                + ","
                                + (ey + frame.scene.originY)
                                + ","
                                + (ez + frame.scene.originZ));
            }
            RoofModels.capture(frame, player, roofRegions, roofTop, outdoor);
            InteriorCost.record(
                    !occupiedRoom.isEmpty(), costStart, costNative, costSelection, costOpenings, System.nanoTime(),
                    roof.fascia().size());
        } finally {
            CaptureScan.endFrame();
        }
    }

    /** +1 camera-side room boundary, -1 far boundary, 0 not a boundary. */
    static int roomFace(List<Layout.Rect> rooms, int x, int y, int kind, float cameraAxis) {
        boolean inside = Layout.contains(rooms, x, y);
        boolean across = Layout.contains(rooms, x - (kind == 2 ? 1 : 0), y - (kind == 1 ? 1 : 0));
        if (inside == across) {
            return 0;
        }
        float plane = kind == 1 ? y : x;
        // An owner tile lies on the positive side of a north/west wall plane.
        float interiorSide = inside ? 1f : -1f;
        return (cameraAxis - plane) * interiorSide < 0 ? 1 : -1;
    }

    public static boolean ownsRoomSelection(Frame frame) {
        OcclusionSnapshot state = latest;
        return frame != null && !frame.onCamera && state != null && CameraController.topDownActive()
                && snapshots.get(frame.scene) == state;
    }

    public static void roomCulling() {
        // Rooms.selected has no frame argument. CameraCapture publishes or resets before Rooms.select.
        if (latest != null) {
            ViewpointVisibilityAdapter.roomCulling();
        }
    }

    public static boolean hideModel(float x, float y, float x2, float y2, int floor) {
        OcclusionSnapshot state = latest;
        if (!CameraController.topDownActive() || state == null || floor <= state.floor()) {
            return false;
        }
        if (state.floor() < 0) {
            return true;
        }
        // Both modes use the same selected building/room footprints and eave margin.
        float edge = 0.75f;
        for (Layout.Rect r : state.upperFloors()) {
            if (x >= r.x() - edge
                    && y >= r.y() - edge
                    && x2 <= r.x() + r.width() + edge
                    && y2 <= r.y() + r.height() + edge) {
                return true;
            }
        }
        return false;
    }

    /** Called directly by PickPatch after ZombieBuddy inlines it into viewpoint.interact.MouseTargets. */
    public static boolean blackRoom(SceneData scene, int x, int y, int floor) {
        OcclusionSnapshot state = scene == null ? latest : snapshots.get(scene);
        if (state == null || floor != state.floor()) {
            return false;
        }
        for (var shade : state.roomShades()) {
            if (shade.ratio() <= 0.001f && shade.rect().contains(x, y)) {
                return true;
            }
        }
        return false;
    }

    public static boolean hidePoint(SceneData scene, float x, float y, int floor) {
        OcclusionSnapshot state = scene == null ? latest : snapshots.get(scene);
        if (!CameraController.topDownActive() || state == null || floor <= state.floor()) {
            return false;
        }
        if (state.floor() < 0) {
            return true;
        }
        for (Layout.Rect r : state.upperFloors()) {
            if (x >= r.x() - 0.75f
                    && y >= r.y() - 0.75f
                    && x < r.x() + r.width() + 0.75f
                    && y < r.y() + r.height() + 0.75f) {
                return true;
            }
        }
        return false;
    }

    static boolean nearOpening(SceneData scene, int x, int y, int floor, int kind) {
        var s = snapshots.get(scene);
        if (s == null || floor != s.floor()) {
            return false;
        }
        if (s.outdoor()) {
            for (var f : s.walls()) {
                if (!f.maskOnly()
                        && f.wall().x() == x
                        && f.wall().y() == y
                        && f.wall().kind() == kind
                        && f.amount() > 0) {
                    return true;
                }
            }
            return false;
        }
        float cameraAxis = kind == 1 ? (float) (-s.eyeZ() - s.originZ()) : (float) (-s.eyeX() - s.originX());
        for (var r : s.boundary()) {
            if (r.kind() != kind) {
                continue;
            }
            boolean matches =
                    kind == 1
                            ? y == r.y() && x >= r.x() && x < r.x() + r.length()
                            : x == r.x() && y >= r.y() && y < r.y() + r.length();
            if (matches) {
                return r.face(cameraAxis) > 0;
            }
        }
        return false;
    }

    static boolean selectedWall(SceneData scene, int x, int y, int floor, int kind) {
        var s = snapshots.get(scene);
        if (s == null || floor != s.floor()) {
            return false;
        }
        for (var f : s.walls()) {
            if (!f.maskOnly() && f.wall().x() == x && f.wall().y() == y && f.wall().kind() == kind && f.amount() > 0) {
                return true;
            }
        }
        return false;
    }

    static float nearbyObjectFade(SceneData scene, zombie.iso.IsoGridSquare square, zombie.iso.IsoObject object) {
        var s = snapshots.get(scene);
        if (s == null
                || !s.outdoor()
                || square.getZ() != s.floor()
                || !NearbyFade.eligible(object, object == null ? null : object.getSprite())) {
            return 0;
        }
        return s.nearbyArea().contains(square.getX() + 0.5f, square.getY() + 0.5f) ? NearbyFade.amount(object) : 0;
    }

    static float furnitureObjectFade(SceneData scene, zombie.iso.IsoObject object) {
        var s = snapshots.get(scene);
        return s == null || object == null ? 0 : s.openings().furniture().getOrDefault(object, 0f);
    }

    public static void uniforms(Object value) {
        OcclusionRendering.uniforms(value);
    }

    public static void irisUniforms(Object value, Object context, boolean shadow) {
        OcclusionRendering.irisUniforms(value, context, shadow);
    }

    public static String shader(String path, String source) {
        return OcclusionShaders.shader(path, source);
    }

    static OcclusionSnapshot snapshot(SceneData scene) {
        return snapshots.get(scene);
    }

    static void report(Throwable error) {
        if (reported) {
            return;
        }
        reported = true;
        System.out.println("[OldPoint] interior rendering error: " + error);
        error.printStackTrace(System.out);
    }
}
