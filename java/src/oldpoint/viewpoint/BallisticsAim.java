package oldpoint.viewpoint;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import me.zed_0xff.zombie_buddy.Patch;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.core.physics.BallisticsController;
import zombie.core.physics.Bullet;
import zombie.inventory.types.HandWeapon;
import zombie.iso.Vector3;
import zombie.network.GameServer;

/** Adapt the camera input to native skeleton picking, aim pitch and hit calculation. */
public final class BallisticsAim {
    private static final float HEIGHT_SCALE = 2.4494896f;
    private static final Map<BallisticsController, Integer> changed = Collections.synchronizedMap(new WeakHashMap<>());
    private static Field targetPosition;
    private static boolean reported;

    private static final class Scratch {
        final Vector3f position = new Vector3f(), direction = new Vector3f(), ground = new Vector3f();
        final Quaternionf rotation = new Quaternionf();
        float[] depths = new float[16];
        final float[] point = new float[4], entry = new float[5];
        final Vector3 assisted = new Vector3();
    }

    private static final ThreadLocal<Scratch> scratch = ThreadLocal.withInitial(Scratch::new);
    private static final ThreadLocal<Scratch> probe = ThreadLocal.withInitial(Scratch::new);
    /** Native units from a character's feet to above its head. */
    private static final float BODY_HEIGHT = 1.9f;

    private BallisticsAim() {}

    /**
     * Vanilla only adds a character's native body when it is near the iso ground point under the cursor or near the
     * muzzle line. Overhead, a cursor on a head puts that ground point behind the body, so whether the body existed
     * for camera picking depended on where the gun pointed. Also admit what the camera ray passes.
     */
    public static boolean admit(IsoGameCharacter owner, float threshold, Vector3 target) {
        if (target == null
                || !(owner instanceof IsoPlayer player)
                || player != IsoPlayer.getInstance()
                || !player.isLocalPlayer()
                || !(threshold > 0)
                || !CameraController.topDownActive()) {
            return false;
        }
        Scratch work = probe.get();
        if (!Pointer.ballisticsRay(player.getZ(), work.position, work.direction, work.ground)) {
            return false;
        }
        float gap = rayGap(work.position, work.direction, target.x, target.y, target.z, null);
        return gap <= threshold;
    }

    /**
     * Distance from the camera ray to a character's vertical axis, in native units. When point is given it receives
     * the ray point closest to that axis, in the camera-target layout (x, height, y).
     */
    private static float rayGap(Vector3f origin, Vector3f direction, float x, float y, float floor, float[] point) {
        double wx = origin.x - x;
        double wy = origin.y - floor * HEIGHT_SCALE;
        double wz = origin.z - y;
        double up = direction.y;
        double along = direction.x * wx + direction.y * wy + direction.z * wz;
        double denominator = 1 - up * up;
        double height = denominator > 1e-9 ? (wy - up * along) / denominator : wy;
        height = Math.max(0, Math.min(BODY_HEIGHT, height));
        double t = Math.max(0, up * height - along);
        height = Math.max(0, Math.min(BODY_HEIGHT, wy + t * up));
        double dx = wx + t * direction.x;
        double dy = wy + t * direction.y - height;
        double dz = wz + t * direction.z;
        if (point != null) {
            point[0] = (float) (origin.x + t * direction.x);
            point[1] = (float) (origin.y + t * direction.y);
            point[2] = (float) (origin.z + t * direction.z);
            point[3] = (float) t;
        }
        return (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /**
     * Native camera targets arrive in broadphase order and all carry the first ray hit's point. With several bodies
     * on the ray, put the one nearest the camera first and give each its own point on the ray.
     */
    public static void orderCameraTargets(Object value) {
        BallisticsController controller = (BallisticsController) value;
        IsoPlayer player = owner(controller);
        if (player == null || !changed.containsKey(controller) || !CameraController.topDownActive()) {
            return;
        }
        float[] hits = controller.getCameraTargets();
        int count = Math.min(controller.getNumberOfCameraTargets(), hits.length / 5);
        var cell = zombie.iso.IsoWorld.instance == null ? null : zombie.iso.IsoWorld.instance.getCell();
        if (count < 2 || cell == null) {
            return;
        }
        Scratch work = probe.get();
        if (!Pointer.ballisticsRay(player.getZ(), work.position, work.direction, work.ground)) {
            return;
        }
        if (work.depths.length < count) work.depths = new float[count];
        float[] depth = work.depths;
        java.util.Arrays.fill(depth, 0, count, Float.POSITIVE_INFINITY);
        float[] point = work.point;
        for (var object : cell.getObjectList()) {
            if (!(object instanceof IsoGameCharacter character)) {
                continue;
            }
            int id = character.getID();
            for (int i = 0; i < count; i++) {
                if ((int) hits[i * 5] != id) {
                    continue;
                }
                rayGap(work.position, work.direction, character.getX(), character.getY(), character.getZ(), point);
                hits[i * 5 + 1] = point[0];
                hits[i * 5 + 2] = point[1];
                hits[i * 5 + 3] = point[2];
                depth[i] = point[3];
            }
        }
        float[] entry = work.entry;
        for (int i = 1; i < count; i++) {
            float key = depth[i];
            System.arraycopy(hits, i * 5, entry, 0, 5);
            int j = i - 1;
            while (j >= 0 && depth[j] > key) {
                depth[j + 1] = depth[j];
                System.arraycopy(hits, j * 5, hits, (j + 1) * 5, 5);
                j--;
            }
            depth[j + 1] = key;
            System.arraycopy(entry, 0, hits, (j + 1) * 5, 5);
        }
        try {
            cacheFields();
            System.arraycopy(hits, 0, (float[]) cachedHits.get(controller), 0, count * 5);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("Unable to synchronize ordered camera hits", ex);
        }
    }

    private static IsoPlayer owner(BallisticsController controller) {
        IsoPlayer player = IsoPlayer.getInstance();
        return player != null && player.isLocalPlayer() && player.getBallisticsController() == controller
                ? player
                : null;
    }

    private static void restore(int id) {
        Quaternionf rotation = new Quaternionf().rotationYXZ((float) (Math.PI / 4), Layout.NATIVE_PITCH, 0);
        Bullet.updateBallisticsAimReticleQuaternion(id, rotation.x, rotation.y, rotation.z, rotation.w);
    }

    public static void clear() {
        // Cleanup may run after Bullet has removed the player. Never submit
        // cached IDs to native code during teardown.
        changed.clear();
    }

    public static void forget(Object controller) {
        changed.remove(controller);
    }

    /** Run after the vanilla update and immediately before each camera target query. */
    public static void prepare(Object value) {
        if (GameServer.server) {
            return;
        }
        BallisticsController controller = (BallisticsController) value;
        IsoPlayer player = owner(controller);
        // A controller is pooled. Its previous ID must not survive release or
        // reassignment, and an absent/dead player has no safe reticle to restore.
        if (player == null
                || player.isDead()
                || player.getCurrentSquare() == null
                || controller.getID() != player.getID()) {
            changed.remove(controller);
            return;
        }
        Scratch work = scratch.get();
        Vector3f position = work.position, direction = work.direction;
        if (!CameraController.topDownActive()
                || !(player.getPrimaryHandItem() instanceof HandWeapon weapon)
                || !weapon.isRanged()
                || player.primaryHandModel == null
                || player.primaryHandModel.modelScript == null
                || !Pointer.ballisticsRay(player.getZ(), position, direction, work.ground)) {
            Integer id = changed.remove(controller);
            if (id != null && id == player.getID()) {
                restore(id);
            }
            return;
        }
        // At the default overhead angle this agrees with vanilla's YXZ(45,-30,0).
        // Use the individual perspective ray, so screen edges and zoom also agree.
        Quaternionf rotation =
                work.rotation.rotationYXZ(
                        (float) Math.atan2(-direction.x, -direction.z),
                        (float) Math.asin(Math.max(-1f, Math.min(1f, direction.y))),
                        0);
        if (!Float.isFinite(rotation.x)
                || !Float.isFinite(rotation.y)
                || !Float.isFinite(rotation.z)
                || !Float.isFinite(rotation.w)) {
            return;
        }
        int id = player.getID();
        Bullet.updateBallisticsAimReticlePosition(id, position.x, position.y, position.z);
        Bullet.updateBallisticsAimReticleQuaternion(id, rotation.x, rotation.y, rotation.z, rotation.w);
        ImprovedAim.raySubmitted(player);
        // The reticle ray starts at the camera. Character-facing fallback still
        // uses the projected ground point when native picking finds no body.
        if (GamepadAim.assistedPoint(player, work.assisted)) {
            controller.getIsoAimingPosition().set(work.assisted);
        } else {
            if (ImprovedAim.showing()) ImpactView.surface(player, position, direction, work.ground);
            controller.getIsoAimingPosition().set(work.ground.x, work.ground.z, work.ground.y / HEIGHT_SCALE);
        }
        changed.put(controller, id);
    }

    static int restrictCameraHits(int targetId, float[] hits, int count) {
        int kept = 0;
        for (int i = 0; i < Math.min(count, hits.length / 5); i++) {
            if ((int) hits[i * 5] == targetId) {
                System.arraycopy(hits, i * 5, hits, kept * 5, 5);
                kept++;
            }
        }
        return kept;
    }

    private static Field liveCount, cachedCount, cachedHits;

    private static void cacheFields() throws ReflectiveOperationException {
        if (cachedHits == null) {
            liveCount = BallisticsController.class.getDeclaredField("numberOfCameraTargets");
            cachedCount = BallisticsController.class.getDeclaredField("cachedNumberOfCameraTargets");
            Field data = BallisticsController.class.getDeclaredField("cachedBallisticsCameraTargets");
            liveCount.setAccessible(true);
            cachedCount.setAccessible(true);
            data.setAccessible(true);
            cachedHits = data;
        }
    }

    public static void filterLockedCameraTargets(Object value) {
        BallisticsController controller = (BallisticsController) value;
        IsoPlayer player = owner(controller);
        var target = GamepadAim.targetFor(player);
        if (target == null || !changed.containsKey(controller)) {
            return;
        }
        try {
            cacheFields();
            float[] hits = controller.getCameraTargets();
            int count = restrictCameraHits(target.getID(), hits, controller.getNumberOfCameraTargets());
            System.arraycopy(hits, 0, (float[]) cachedHits.get(controller), 0, count * 5);
            liveCount.setInt(controller, count);
            cachedCount.setInt(controller, count);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("Unable to synchronize locked camera hits", ex);
        }
    }

    /** Feed the latest native body hit to updateAimingVector, including prone targets. */
    public static void refreshTarget(Object value) {
        if (!CameraController.topDownActive()) {
            return;
        }
        BallisticsController controller = (BallisticsController) value;
        IsoPlayer player = owner(controller);
        if (player == null
                || !changed.containsKey(controller)) {
            return;
        }
        float[] hits = controller.getCameraTargets();
        // The previous query can still describe A after the reticle has snapped to B.
        // Drop mismatched live/cached hits before vanilla computes its firing direction.
        var target = GamepadAim.targetFor(player);
        if (target != null) {
            filterLockedCameraTargets(controller);
        }
        if (controller.getNumberOfCameraTargets() <= 0 || hits.length < 5 || !Float.isFinite(hits[1])
                || !Float.isFinite(hits[2]) || !Float.isFinite(hits[3])) {
            return;
        }
        try {
            if (targetPosition == null) {
                targetPosition = BallisticsController.class.getDeclaredField("targetPosition");
                targetPosition.setAccessible(true);
            }
            ((Vector3) targetPosition.get(controller)).set(hits[1], hits[3], hits[2] / HEIGHT_SCALE);
        } catch (ReflectiveOperationException error) {
            if (!reported) {
                reported = true;
                System.out.println("[OldPoint] native ballistics target integration failed: " + error);
            }
        }
    }

    /** Viewpoint's late aiming callback must preserve native body direction and pitch. */
    public static boolean aimCharacter(IsoGameCharacter character) {
        if (!(character instanceof IsoPlayer player)
                || !player.isLocalPlayer()
                || !(player.getPrimaryHandItem() instanceof HandWeapon weapon)
                || !weapon.isRanged()) {
            return false;
        }
        BallisticsController controller = player.getBallisticsController();
        if (controller == null) {
            return false;
        }
        BallisticsController.AimingVectorParameters parameters = new BallisticsController.AimingVectorParameters();
        if (!controller.updateAimingVector(player, parameters)) {
            return false;
        }
        player.setForwardDirection(parameters.desiredForward2f);
        player.setTargetVerticalAimAngle((float) Math.toDegrees(parameters.desiredForwardPitchRads));
        return true;
    }

    @Patch(className = "zombie.core.physics.BallisticsController", methodName = "update", strictMatch = false)
    public static final class UpdatePatch {
        @Patch.OnExit
        public static void exit(@Patch.This Object controller) {
            BallisticsAim.prepare(controller);
        }
    }

    @Patch(className = "zombie.core.physics.BallisticsController", methodName = "releaseController", strictMatch = true)
    public static final class ReleasePatch {
        @Patch.OnEnter
        public static void enter(@Patch.This Object controller) {
            BallisticsAim.forget(controller);
        }
    }

    @Patch(
            className = "zombie.core.physics.BallisticsController",
            methodName = "setIsoGameCharacter",
            strictMatch = false)
    public static final class OwnerPatch {
        @Patch.OnEnter
        public static void enter(@Patch.This Object controller) {
            BallisticsAim.forget(controller);
        }
    }

    @Patch(className = "zombie.core.physics.BallisticsController", methodName = "getCameraTargets", strictMatch = true)
    public static final class CameraTargetsPatch {
        @Patch.OnEnter
        public static void enter(
                @Patch.This Object controller, @Patch.Argument(0) float range, @Patch.Argument(1) boolean allParts) {
            BallisticsAim.prepare(controller);
        }

        @Patch.OnExit
        public static void exit(
                @Patch.This Object controller, @Patch.Argument(0) float range, @Patch.Argument(1) boolean allParts) {
            BallisticsAim.orderCameraTargets(controller);
            BallisticsAim.filterLockedCameraTargets(controller);
            ImprovedAim.nativeTargets(controller);
        }
    }

    @Patch(className = "zombie.CombatManager", methodName = "isHittableBallisticsTarget", strictMatch = false)
    public static final class CandidatePatch {
        @Patch.OnExit
        public static void exit(
                @Patch.Argument(0) IsoGameCharacter owner,
                @Patch.Argument(1) float range,
                @Patch.Argument(2) float threshold,
                @Patch.Argument(3) Vector3 target,
                @Patch.Return(readOnly = false) boolean result) {
            if (!result) {
                result = BallisticsAim.admit(owner, threshold, target);
            }
        }
    }

    @Patch(
            className = "zombie.core.physics.BallisticsController",
            methodName = "updateAimingVector",
            strictMatch = false)
    public static final class AimVectorPatch {
        @Patch.OnEnter
        public static void enter(@Patch.This Object controller) {
            BallisticsAim.refreshTarget(controller);
        }

        @Patch.OnExit
        public static void exit(@Patch.This Object controller, @Patch.Argument(0) IsoGameCharacter actor,
                @Patch.Argument(1) BallisticsController.AimingVectorParameters parameters,
                @Patch.Return(readOnly = false) boolean result) {
            if (!result) {
                result = BallisticsAim.assistedVector(controller, actor, parameters);
            }
        }
    }

    public static boolean assistedVector(Object value, IsoGameCharacter actor,
            BallisticsController.AimingVectorParameters parameters) {
        BallisticsController controller = (BallisticsController) value;
        IsoPlayer player = owner(controller);
        if (player == null || actor != player || !changed.containsKey(controller)
                || !GamepadAim.assistedPoint(player, probe.get().assisted)) {
            return false;
        }
        Vector3 point = probe.get().assisted;
        float dx = point.x - player.getAimOriginPosX(), dy = point.y - player.getAimOriginPosY();
        float dz = point.z - player.getAimOriginPosZ();
        double horizontal = Math.hypot(dx, dy);
        if (!(horizontal > 0.0001) || !Float.isFinite(dz)) {
            return false;
        }
        parameters.targetPosition.set(point);
        parameters.muzzlePosition.set(controller.getMuzzlePosition());
        parameters.muzzleDirection.set(controller.getMuzzleDirection());
        parameters.desiredForward.set(dx, dy, dz);
        parameters.desiredForward.normalize();
        parameters.desiredForward2f.set((float) (dx / horizontal), (float) (dy / horizontal));
        parameters.desiredForwardPitchRads = (float) Math.atan2(dz, horizontal) * HEIGHT_SCALE;
        return true;
    }
}
