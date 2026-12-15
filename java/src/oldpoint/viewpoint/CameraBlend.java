package oldpoint.viewpoint;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import me.zed_0xff.zombie_buddy.Patch;
import org.joml.Matrix4f;
import viewpoint.core.Frame;
import viewpoint.core.View;
import viewpoint.input.FreeCam;
import zombie.characters.IsoGameCharacter;

/** Sample VP's finished camera after project/freeView, before the world view is consumed. */
@Patch(className = "viewpoint.SceneDrawer", methodName = "moved", strictMatch = true)
public final class CameraBlend {
    record Target(int mode, float x, float y, float z, int owner) {}

    private static final Map<Frame, Target> targets = Collections.synchronizedMap(new WeakHashMap<>());
    private static final ThreadLocal<Track> tracks = ThreadLocal.withInitial(Track::new);
    private static Field frameField, eyeField, dirField, upField, viewField;

    static void capture(Frame frame, Object character, boolean overhead) {
        if (frame.onCamera || FreeCam.active || !(character instanceof IsoGameCharacter player)) {
            targets.remove(frame);
            return;
        }
        int mode = overhead ? 3 : View.thirdPerson ? 2 : 1;
        publish(frame, new Target(mode, frame.camX - player.getX(),
                (player.getZ() - frame.camZ) * 2.4494896f + 0.8f, frame.camY - player.getY(),
                System.identityHashCode(player)));
    }

    static void publish(Frame frame, Target target) {
        targets.put(frame, target);
    }

    @Patch.OnExit
    public static void exit(@Patch.This Object drawer, @Patch.Argument(0) long now,
            @Patch.Argument(1) boolean placed, @Patch.Return boolean moved) {
        CameraBlend.draw(drawer, now, moved);
    }

    private static Field field(Class<?> type, String name) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    public static void draw(Object drawer, long now, boolean moved) {
        if (moved) {
            tracks.remove();
            return;
        }
        try {
            if (frameField == null) {
                Class<?> type = drawer.getClass();
                eyeField = field(type, "eye");
                dirField = field(type, "dir");
                upField = field(type, "up");
                viewField = field(type, "view");
                frameField = field(type, "frame");
            }
            Frame frame = (Frame) frameField.get(drawer);
            Target target = targets.get(frame);
            if (target == null || frame.cameraShot.claimed) {
                tracks.remove();
                return;
            }
            float[] eye = (float[]) eyeField.get(drawer);
            float[] dir = (float[]) dirField.get(drawer);
            float[] up = (float[]) upField.get(drawer);
            Matrix4f projection = frame.scene.projection;
            Pose goal = Pose.read(eye, dir, target, projection.m11());
            Pose pose = tracks.get().sample(now, target.mode, target.owner, goal);
            if (target.mode == 3) {
                ProjectionDepth.blendNear(frame.scene, pose == goal ? ProjectionDepth.NEAR : pose.distance * 0.25f);
            }
            if (pose == goal) {
                return;
            }
            float dx = (float) (Math.cos(pose.yaw) * Math.cos(pose.pitch));
            float dy = (float) Math.sin(pose.pitch);
            float dz = (float) (Math.sin(pose.yaw) * Math.cos(pose.pitch));
            eye[0] = target.x + pose.x - dx * pose.distance;
            eye[1] = target.y + pose.y - dy * pose.distance;
            eye[2] = target.z + pose.z - dz * pose.distance;
            dir[0] = dx;
            dir[1] = dy;
            dir[2] = dz;
            up[0] = (float) -Math.cos(pose.yaw) * dy;
            up[1] = (float) Math.cos(pose.pitch);
            up[2] = (float) -Math.sin(pose.yaw) * dy;
            ((Matrix4f) viewField.get(null)).setLookAt(eye[0], eye[1], eye[2],
                    eye[0] + dx, eye[1] + dy, eye[2] + dz, up[0], up[1], up[2]);
            projection.m00(projection.m00() * pose.scale / goal.scale).m11(pose.scale);
        } catch (ReflectiveOperationException error) {
            CompatibilityErrors.report(error);
        }
    }

    // Orbit around the moving player. Keep the shoulder/pan residual independent of boom length.
    record Pose(float x, float y, float z, float yaw, float pitch, float distance, float scale) {
        static Pose read(float[] eye, float[] dir, Target target, float scale) {
            float x = eye[0] - target.x;
            float y = eye[1] - target.y;
            float z = eye[2] - target.z;
            float distance = Math.max(0, -x * dir[0] - y * dir[1] - z * dir[2]);
            return new Pose(x + distance * dir[0], y + distance * dir[1], z + distance * dir[2],
                    (float) Math.atan2(dir[2], dir[0]), (float) Math.asin(Math.max(-1, Math.min(1, dir[1]))),
                    distance, scale);
        }

        Pose toward(Pose goal, float t) {
            double turn = Math.IEEEremainder(goal.yaw - yaw, 2 * Math.PI);
            float zoom = (float) (scale * Math.pow(goal.scale / scale, t));
            float boom = (float) ((1 + distance) * Math.pow((1 + goal.distance) / (1 + distance), t) - 1);
            return new Pose(x + t * (goal.x - x), y + t * (goal.y - y), z + t * (goal.z - z),
                    yaw + (float) turn * t, pitch + t * (goal.pitch - pitch), boom, zoom);
        }
    }

    static final class Track {
        private Pose last, source;
        private long previous, start, duration;
        private int mode, owner;

        Pose sample(long now, int next, int player, Pose goal) {
            if (last == null || owner != player || now < previous || now - previous > 500_000_000L) {
                source = null;
            } else if (mode != next) {
                source = last;
                start = now;
                duration = mode == 3 || next == 3 ? 450_000_000L : 250_000_000L;
            }
            mode = next;
            owner = player;
            previous = now;
            if (source != null && now - start >= duration) {
                source = null;
            }
            if (source == null) {
                last = goal;
            } else {
                float t = (float) (now - start) / duration;
                last = source.toward(goal, t * t * (3 - 2 * t));
            }
            return last;
        }
    }
}
