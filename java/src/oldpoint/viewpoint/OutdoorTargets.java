package oldpoint.viewpoint;

import java.util.ArrayList;
import java.util.List;
import zombie.characters.IsoPlayer;
import zombie.iso.IsoCell;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoWorld;

/** Capture native-style outdoor points of interest in the current camera's orientation. */
final class OutdoorTargets {
    /** Vanilla cuts away around the player within this many tiles; the range option reaches further. */
    static final int NATIVE_RANGE = 4;
    /** Peek a View's wall cutaway range. */
    private static final int RANGE = 10;
    /** Peek a View: the camera-side band narrows to 0.9 of the range across its iso diamond. */
    private static final float BAND_WIDTH = 0.64f;
    /** Keep the wall scan affordable: at most this many extra targets. */
    private static final int MOST_EXTRA = 64;

    private OutdoorTargets() {}

    static List<CutawayGeometry.Target> capture(IsoPlayer player, Layout.Sight eye) {
        var targets = new ArrayList<CutawayGeometry.Target>();
        // Protect the full body footprint as a region, not a bundle of sample rays.
        targets.add(CutawayGeometry.Target.body(player.getX(), player.getY()));
        int cx = (int) Math.floor(player.getX()), cy = (int) Math.floor(player.getY());
        var cell = IsoWorld.instance.getCell();
        int playerIndex = player.getIndex();
        long peekRoom = cell.playerWindowPeekingRoomId[playerIndex];
        for (int y = cy - NATIVE_RANGE; y <= cy + NATIVE_RANGE; y++) {
            for (int x = cx - NATIVE_RANGE; x <= cx + NATIVE_RANGE; x++) {
                var square = cell.getGridSquare(x, y, eye.floor());
                if (square == null || !square.isCouldSee(playerIndex)) {
                    continue;
                }
                boolean peeked = peekRoom != -1 && square.getRoomID() == peekRoom;
                if (!peeked
                        && (square.getBuilding() != null || !CutawayGeometry.protectsSpace(eye, x + 0.5f, y + 0.5f))) {
                    continue;
                }
                targets.add(CutawayGeometry.Target.tile(x, y));
            }
        }
        int nativeCount = targets.size();
        addRange(targets, cell, eye, player, cx, cy);
        if (targets.size() - nativeCount > MOST_EXTRA) {
            // Keep the nearest extra targets; the native set always stays.
            var extra = new ArrayList<>(targets.subList(nativeCount, targets.size()));
            extra.sort(java.util.Comparator.comparingDouble(
                    t -> (t.x() - player.getX()) * (t.x() - player.getX())
                            + (t.y() - player.getY()) * (t.y() - player.getY())));
            targets.subList(nativeCount, targets.size()).clear();
            targets.addAll(extra.subList(0, MOST_EXTRA));
        }
        return List.copyOf(targets);
    }

    /**
     * Peek a View's wall cutaway: beyond vanilla's few tiles, seen tiles next to a wall within the range, on the
     * camera side of the player, so doorways, corners and storefronts open up from further away.
     */
    private static void addRange(
            ArrayList<CutawayGeometry.Target> targets, IsoCell cell, Layout.Sight eye, IsoPlayer player, int cx,
            int cy) {
        int reach = RANGE;
        float camX = eye.cx() - eye.px(), camY = eye.cy() - eye.py();
        float length = (float) Math.hypot(camX, camY);
        if (length < 0.0001f) {
            return;
        }
        camX /= length;
        camY /= length;
        int index = player.getIndex();
        for (int y = cy - reach; y <= cy + reach; y++) {
            for (int x = cx - reach; x <= cx + reach; x++) {
                if (Math.abs(x - cx) <= NATIVE_RANGE && Math.abs(y - cy) <= NATIVE_RANGE) {
                    continue;
                }
                float dx = x + 0.5f - eye.px(), dy = y + 0.5f - eye.py();
                float toward = dx * camX + dy * camY;
                float sideways = Math.abs(dx * camY - dy * camX);
                if (toward < -0.5f || toward > reach || sideways > BAND_WIDTH * reach) {
                    continue;
                }
                var square = cell.getGridSquare(x, y, eye.floor());
                if (square != null && square.getBuilding() == null && square.isCouldSee(index)
                        && nearWall(cell, square)) {
                    targets.add(CutawayGeometry.Target.tile(x, y));
                }
            }
        }
    }

    /** A wall on any edge: its own north or west wall, or the east and south neighbours' west and north walls. */
    private static boolean nearWall(IsoCell cell, IsoGridSquare square) {
        if (square.getWall() != null) {
            return true;
        }
        var east = cell.getGridSquare(square.getX() + 1, square.getY(), square.getZ());
        if (east != null && east.getWall() != null) {
            return true;
        }
        var south = cell.getGridSquare(square.getX(), square.getY() + 1, square.getZ());
        return south != null && south.getWall() != null;
    }
}
