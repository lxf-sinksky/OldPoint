package oldpoint.viewpoint;

import org.joml.Vector3f;

final class WindowSurfaceTest {
    static void run() {
        for (boolean north : new boolean[] {false, true}) {
            for (int side : new int[] {-1, 1}) {
                Vector3f from = new Vector3f(north ? 3.5f : 3 + side, WindowSurface.H + 2,
                        north ? -2 + side : -1.5f);
                Vector3f dir = new Vector3f(north ? 0 : -side, -0.5f, north ? -side : 0);
                check("centre", from, dir, north, false, true);
                from.y = WindowSurface.H + 0.8f;
                check("sill", from, dir, north, false, false);
                check("full-height glass", from, dir, north, true, true);
                from.y = WindowSurface.H + 2;
                if (north) {
                    from.x = 3.05f;
                } else {
                    from.z = -1.95f;
                }
                check("frame", from, dir, north, false, false);
            }
        }
        if (WindowSurface.visible(2, 1) || !WindowSurface.visible(1, 2)
                || WindowSurface.visible(Float.POSITIVE_INFINITY, 2)) {
            throw new AssertionError("Foreground depth");
        }
        System.out.println("PASS pane orientations, frame, sill, full-height glass and foreground depth");
    }

    private static void check(String name, Vector3f from, Vector3f dir, boolean north, boolean tall, boolean hit) {
        float distance = WindowSurface.distance(from, dir, north, 3, -2, 1, tall);
        if (hit ? distance != 1 : Float.isFinite(distance)) {
            throw new AssertionError(name);
        }
    }
}
