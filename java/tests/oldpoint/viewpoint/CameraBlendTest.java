package oldpoint.viewpoint;

import oldpoint.viewpoint.CameraBlend.Pose;
import org.joml.Matrix4f;
import viewpoint.core.Frame;

final class CameraBlendTest {
    private static final class Drawer {
        final Frame frame = new Frame();
        final float[] eye = {0, 0, 0};
        final float[] dir = {0, 0, -1};
        final float[] up = {0, 1, 0};
        static final Matrix4f view = new Matrix4f();
    }

    static void run() {
        CameraBlend.Track track = new CameraBlend.Track();
        Pose first = new Pose(0, 0, 0, 3.1f, 0, 0, 1);
        Pose overhead = new Pose(0, 1, 0, -3.1f, -1, 24, 8);
        track.sample(0, 1, 1, first);
        if (!first.equals(track.sample(1, 3, 1, overhead))) {
            throw new AssertionError("Entry jumped");
        }
        Pose mid = track.sample(225_000_001, 3, 1, overhead);
        if (Math.abs(mid.yaw() - Math.PI) > 0.001 || mid.distance() != 4 || mid.pitch() != -0.5f) {
            throw new AssertionError("Invalid midpoint " + mid);
        }
        if (!mid.equals(track.sample(230_000_000, 1, 1, first))
                || track.sample(680_000_000, 1, 1, first) != first) {
            throw new AssertionError("Interrupted transition");
        }
        track.sample(700_000_000, 2, 1, overhead);
        if (track.sample(950_000_000, 2, 1, overhead) != overhead
                || track.sample(960_000_000, 3, 2, first) != first
                || track.sample(1_600_000_000, 1, 2, overhead) != overhead) {
            throw new AssertionError("Duration or reset");
        }
        Drawer drawer = new Drawer();
        Matrix4f lens = drawer.frame.scene.projection;
        lens.identity();
        CameraBlend.publish(drawer.frame, new CameraBlend.Target(1, 0, 0, 0, 1));
        CameraBlend.draw(drawer, 0, false);
        CameraBlend.publish(drawer.frame, new CameraBlend.Target(3, 2, 0, 0, 1));
        for (long time : new long[] {1, 225_000_001}) {
            drawer.eye[0] = 2;
            drawer.eye[2] = 24;
            lens.m00(4).m11(8);
            CameraBlend.draw(drawer, time, false);
        }
        if (Math.abs(drawer.eye[2] - 4) > 0.001 || Math.abs(drawer.eye[0] - 2) > 0.001
                || Math.abs(lens.m11() - Math.sqrt(8)) > 0.001 || lens.m00() * 2 != lens.m11()) {
            throw new AssertionError("Moving pivot or projection");
        }
        System.out.println("PASS camera blend, wrap, reversal, reset, moving anchor and projection");
    }
}
