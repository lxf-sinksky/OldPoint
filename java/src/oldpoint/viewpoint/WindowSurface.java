package oldpoint.viewpoint;

import org.joml.Vector3f;
import viewpoint.render.MousePick;
import zombie.iso.IsoWorld;
import zombie.iso.objects.IsoWindow;

/** Glass need not write VP's depth buffer. Reconstruct the pane on its own tile edge. */
final class WindowSurface {
    static final float H = 2.4494896f;
    static final float MISS = Float.POSITIVE_INFINITY;
    private static final float SEARCH = 5f;
    private WindowSurface() {}

    static float inset(boolean tall) {
        return tall ? 0.03f : 0.14f;
    }

    static float bottom(boolean tall) {
        return tall ? 0.03f : 0.78f;
    }

    static float top(boolean tall) {
        return tall ? H - 0.03f : 2.08f;
    }

    static boolean visible(float distance, float depth) {
        return distance > 0 && distance <= depth + 0.025f;
    }

    record Pane(IsoWindow window, boolean north, int x, int y, int z, boolean tall, Vector3f point) {
        boolean valid() {
            return closed(window) && window.getSquare().getX() == x && window.getSquare().getY() == y
                    && window.getSquare().getZ() == z && window.isNorth() == north;
        }

        boolean project(Vector3f origin, Vector3f direction, Vector3f out) {
            if (!valid()) {
                return false;
            }
            float t = distance(origin, direction, north, x, y, z, tall);
            if (!Float.isFinite(t)) {
                return false;
            }
            out.set(origin).fma(t, direction);
            return true;
        }
    }

    private static boolean closed(IsoWindow window) {
        return window != null && window.getSquare() != null && window.getSprite() != null
                && !window.isOpen() && !window.isSmashed()
                && !window.isDestroyed() && !window.isGlassRemoved() && !window.isBarricaded();
    }

    // Same normal window opening as the cutaway shader. Commercial glass reaches the floor.
    static float distance(Vector3f from, Vector3f dir, boolean north, int x, int y, int z, boolean tall) {
        float axis = north ? dir.z : dir.x;
        if (Math.abs(axis) < 0.00001f) {
            return MISS;
        }
        float t = (north ? y - from.z : x - from.x) / axis;
        float along = north ? from.x - x + t * dir.x : from.z - y + t * dir.z;
        float height = from.y - z * H + t * dir.y;
        float inset = inset(tall);
        return t > 0 && along >= inset && along <= 1 - inset
                && height >= bottom(tall) && height <= top(tall) ? t : MISS;
    }

    static Pane find(MousePick.Hit hit, Vector3f point, Vector3f direction) {
        if (direction.y >= -0.00001f) {
            return null;
        }
        var windows = IsoWorld.instance.getCell().getWindowList();
        Vector3f from = new Vector3f(point).fma(-SEARCH, direction);
        float nearest = MISS;
        Pane result = null;
        for (int i = 0; i < windows.size(); i++) {
            var window = windows.get(i);
            var sq = window == null ? null : window.getSquare();
            if (sq == null || Math.abs(sq.getX() - hit.x()) > SEARCH + 1
                    || Math.abs(sq.getY() - hit.y()) > SEARCH + 1
                    || sq.getZ() < Math.floor(hit.z()) - 1 || sq.getZ() > Math.floor(hit.z()) + 3) {
                continue;
            }
            boolean north = window.isNorth();
            float plane = north ? sq.getY() - from.z : sq.getX() - from.x;
            float axis = north ? direction.z : direction.x;
            if (Math.abs(axis) < 0.00001f || !visible(plane / axis, SEARCH) || plane / axis >= nearest) {
                continue;
            }
            boolean tall = OpeningEdge.glassPane(window.getSprite());
            float t = distance(from, direction, north, sq.getX(), sq.getY(), sq.getZ(), tall);
            if (t < nearest && closed(window) && !Interior.hidePoint(null, sq.getX() + 0.5f,
                    sq.getY() + 0.5f, sq.getZ())) {
                nearest = t;
                result = new Pane(window, north, sq.getX(), sq.getY(), sq.getZ(), tall,
                        new Vector3f(from).fma(t, direction));
            }
        }
        return result;
    }
}
