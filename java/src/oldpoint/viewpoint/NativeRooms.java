package oldpoint.viewpoint;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import zombie.characters.IsoPlayer;
import zombie.iso.LightingJNI;
import zombie.iso.RoomDef;
import zombie.iso.fboRenderChunk.FBORenderCell;

/** Read native room visibility without owning or changing the lighting lists. */
final class NativeRooms {
    record Shade(Layout.Rect rect, float ratio) {}

    record Selection(List<Layout.Rect> targets, List<Shade> shades) {}

    private record Key(int cellX, int cellY, long id) {}

    private record Fade(float from, float target, long start) {
        float value(long now) {
            long elapsedMs = now - start;
            float durationMs = Math.max(1, FBORenderCell.blackedOutRoomFadeDurationMs);
            float progress = Math.min(1f, elapsedMs / durationMs);
            return from + (target - from) * progress;
        }
    }

    private static Object building, owner, cell;
    private static Object currentRoom;
    private static int floor;
    private static long updated;
    private static Selection cached;
    private static final HashMap<RoomDef, Fade> fades = new HashMap<>();
    private static boolean reported;
    static volatile boolean hideUnentered;
    private static final java.util.WeakHashMap<IsoPlayer, java.util.Set<RoomDef>> visits = new java.util.WeakHashMap<>();
    private static long lastLog;
    /** Rooms revealed in this save, as "cellX:cellY:metaId". Lua stores them in the player's mod data on save. */
    private static final java.util.Set<String> remembered = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private static long nextSight;
    private static java.lang.ref.WeakReference<IsoPlayer> sightPlayer = new java.lang.ref.WeakReference<>(null);
    private static RoomDef sightRoom;
    private static int sightFloor;

    private static void reveal(IsoPlayer player, zombie.iso.BuildingDef def, int z, java.util.Set<RoomDef> entered) {
        var cell = zombie.iso.IsoWorld.instance.getCell();
        int index = player.getIndex();
        var queue = new java.util.ArrayDeque<RoomDef>();
        var rooms = new HashSet<>(def.getRooms());
        for (var room : rooms) {
            if (room.level != z) continue;
            if (!entered.contains(room)) {
                // A visible interior tile counts, including sight through a window.
                search: for (var r : room.getRects()) {
                    for (int x = r.x; x < r.x + r.w; x++) {
                        for (int y = r.y; y < r.y + r.h; y++) {
                            var tile = cell.getGridSquare(x, y, z);
                            if (tile != null && tile.getRoom() != null && tile.getRoom().getRoomDef() == room
                                    && tile.isCanSee(index)) {
                                entered.add(room);
                                break search;
                            }
                        }
                    }
                }
            }
            if (entered.contains(room)) queue.add(room);
        }
        // Walk shared edges only. Never cross an exterior tile or another building.
        while (!queue.isEmpty()) {
            var room = queue.remove();
            for (var r : room.getRects()) {
                for (int side = 0; side < 4; side++) {
                    int dx = side == 0 ? -1 : side == 1 ? 1 : 0;
                    int dy = side == 2 ? -1 : side == 3 ? 1 : 0;
                    for (int i = 0; i < (dx == 0 ? r.w : r.h); i++) {
                        int x = r.x + (dx == 0 ? i : dx > 0 ? r.w - 1 : 0);
                        int y = r.y + (dy == 0 ? i : dy > 0 ? r.h - 1 : 0);
                        var b = cell.getGridSquare(x + dx, y + dy, z);
                        if (b == null || b.getRoom() == null) continue;
                        var next = b.getRoom().getRoomDef();
                        if (next == null || !rooms.contains(next) || entered.contains(next) || next.level != z) continue;
                        var a = cell.getGridSquare(x, y, z);
                        if (a == null || a.getRoom() == null || a.getRoom().getRoomDef() != room
                                || a.isWallTo(b) || a.isWindowTo(b) || a.isDoorTo(b) || a.isBlockedTo(b)) continue;
                        entered.add(next);
                        queue.add(next);
                    }
                }
            }
        }
    }

    static List<Shade> unvisited(IsoPlayer player, List<zombie.iso.BuildingDef> nearby, int z) {
        var entered = visits.computeIfAbsent(player, k -> java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>()));
        var sq = player.getCurrentSquare();
        var own = sq == null ? null : sq.getRoom();
        if (own != null && own.getRoomDef() != null) entered.add(own.getRoomDef());
        if (!hideUnentered) return List.of();
        var buildings = new java.util.LinkedHashSet<>(nearby);
        if (sq != null && sq.getBuilding() != null) buildings.add(sq.getBuilding().getDef());
        long tick = System.nanoTime();
        var current = own == null ? null : own.getRoomDef();
        if (tick >= nextSight || sightPlayer.get() != player || sightRoom != current || sightFloor != z) {
            sightPlayer = new java.lang.ref.WeakReference<>(player);
            sightRoom = current;
            sightFloor = z;
            nextSight = tick + 250_000_000L;
            var visible = LightingJNI.getVisibleRooms(player.getIndex());
            var keys = new HashSet<Key>();
            if (visible != null) for (var v : visible) keys.add(new Key(v.cellX, v.cellY, v.metaId));
            for (var def : buildings) {
                if (def == null) continue;
                for (var room : def.getRooms()) {
                    if (room.level != z) continue;
                    // Not vanilla RoomDef.explored: world generation also sets it for whole looted, burnt, stash and
                    // basement buildings the player has never seen.
                    if (keys.contains(new Key(def.getCellX(), def.getCellY(), room.metaId))
                            || remembered.contains(memoryKey(def, room))) {
                        entered.add(room);
                    }
                }
                reveal(player, def, z, entered);
                for (var room : def.getRooms()) {
                    if (room.level == z && entered.contains(room)) {
                        remembered.add(memoryKey(def, room));
                    }
                }
            }
        }
        var result = new ArrayList<Shade>();
        int count = 0;
        for (var def : buildings) {
            if (def == null) continue;
            for (var room : def.getRooms()) {
                if (room.level != z || entered.contains(room)) continue;
                count++;
                for (var r : room.getRects()) {
                    result.add(new Shade(new Layout.Rect(r.x, r.y, r.w, r.h), 0f));
                }
            }
        }
        long now = System.currentTimeMillis();
        if (now - lastLog > 5000) {
            lastLog = now;
            System.out.println("[OldPoint] room blackout floor=" + z + " visited=" + entered.size()
                    + " hidden=" + count + " rectangles=" + result.size());
        }
        return List.copyOf(result);
    }

    private static String memoryKey(zombie.iso.BuildingDef def, RoomDef room) {
        return def.getCellX() + ":" + def.getCellY() + ":" + room.metaId;
    }

    /** The remembered rooms, separated by ';', for the save. */
    static String remembered() {
        return String.join(";", remembered);
    }

    /** Replaces the remembered rooms with those from a save; null or empty starts with none. */
    static void remember(String saved) {
        remembered.clear();
        if (saved == null) {
            return;
        }
        for (String key : saved.split(";")) {
            if (!key.isBlank()) {
                remembered.add(key.trim());
            }
        }
    }

    private NativeRooms() {}

    static void clear() {
        building = null;
        owner = null;
        cell = null;
        currentRoom = null;
        cached = null;
        fades.clear();
        updated = 0;
    }

    static Selection capture(IsoPlayer player, List<Layout.Rect> occupied) {
        var square = StairView.square(player);
        var own = square == null ? null : square.getRoom();
        var b = square == null ? null : square.getBuilding();
        if (own == null || b == null || b.getDef() == null) {
            clear();
            return new Selection(occupied, List.of());
        }
        int z = StairView.floor(player);
        var world = zombie.iso.IsoWorld.instance.getCell();
        boolean same = building == b && owner == player && cell == world && floor == z;
        long now = System.currentTimeMillis();
        if (same && currentRoom == own && cached != null && now - updated < 100) {
            return cached;
        }
        if (!same) {
            fades.clear();
        }
        building = b;
        owner = player;
        cell = world;
        currentRoom = own;
        floor = z;
        updated = now;
        var targets = new ArrayList<Layout.Rect>(occupied);
        var shades = new ArrayList<Shade>();
        try {
            var nativeVisible = LightingJNI.getVisibleRooms(player.getIndex());
            // Lighting is not ready yet: preserve the current room, rather than
            // interpreting an absent native list as all rooms being invisible.
            if (nativeVisible == null) {
                return cached = new Selection(List.copyOf(targets), List.of());
            }
            var visible = new HashSet<Key>();
            for (var v : nativeVisible) {
                visible.add(new Key(v.cellX, v.cellY, v.metaId));
            }
            var def = b.getDef();
            float dark = FBORenderCell.blackedOutRoomFadeBlackness;
            boolean darken = Float.isFinite(dark) && dark > 0;
            dark = Math.max(0, Math.min(1, dark));
            for (var room : def.getRooms()) {
                if (room.level != z) {
                    continue;
                }
                boolean seen =
                        room == own.getRoomDef()
                                || visible.contains(new Key(def.getCellX(), def.getCellY(), room.metaId));
                float target = seen || !darken ? 1 : dark;
                Fade old = fades.get(room);
                if (old == null) {
                    old = new Fade(target, target, now);
                } else if (old.target != target) {
                    old = new Fade(old.value(now), target, now);
                }
                fades.put(room, old);
                float ratio = old.value(now);
                for (var r : room.getRects()) {
                    var rect = new Layout.Rect(r.x, r.y, r.w, r.h);
                    if (seen && targets.size() < 32 && !targets.contains(rect)) {
                        targets.add(rect);
                    }
                    if (ratio < 0.999f && shades.size() < 64) {
                        shades.add(new Shade(rect, ratio));
                    }
                }
            }
        } catch (RuntimeException error) {
            if (!reported) {
                reported = true;
                System.out.println("[OldPoint] native room visibility unavailable: " + error);
            }
            targets.clear();
            targets.addAll(occupied);
            shades.clear();
        }
        return cached = new Selection(List.copyOf(targets), List.copyOf(shades));
    }
}
