package oldpoint.viewpoint;

import zombie.characters.CharacterInputMode;
import zombie.characters.CharacterJoypadButtonBinding;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.characters.IsoZombie;
import zombie.iso.Vector2;

/** Resolve the mapped aiming stick in screen space against the active overhead projection. */
final class GamepadAim {
    private static final float NEAR_DISTANCE = 1.5f;
    // Approximate the native 1500-unit pan in the middle of its horizontal/vertical tile ranges.
    private static final float FAR_DISTANCE = 24f;
    private final Vector2 groundPoint = new Vector2();
    static volatile float gain = 1f;
    static volatile float lockGain = 1f;
    private final GamepadCursorMotion motion = new GamepadCursorMotion();
    private IsoPlayer motionOwner;
    static volatile boolean assist, assistHead;
    static volatile boolean allowLock;
    private static final GamepadAim local = new GamepadAim();
    private IsoZombie manual;
    private IsoPlayer owner;
    private boolean waitForRelease;
    private boolean r3Held, wasDown;
    private final org.lwjgl.util.vector.Vector3f head = new org.lwjgl.util.vector.Vector3f();
    private long sampled, fullSince;
    private float trackedX, trackedY, trimX, trimY, panX, panY;

    static synchronized void resetIfIdle(IsoPlayer player) {
        if (local.owner != player || !CameraController.topDownActive() || !bound(player)
                || player.isDead() || !distanceAimHeld(player)) {
            local.motion.reset();
            local.panX = local.panY = 0;
            local.locked = null;
            local.nextSearch = 0;
        }
        if (!allowLock || local.owner != player || !CameraController.topDownActive() || !bound(player)
                || !distanceAimHeld(player) || player.isDead()) {
            local.manual = null;
            local.waitForRelease = false;
            local.r3Held = false;
            local.owner = player;
        }
    }

    static synchronized IsoZombie targetFor(IsoPlayer player) {
        if (player == null || player != local.owner || !bound(player) || !CameraController.topDownActive()
                || !distanceAimHeld(player) || local.waitForRelease || !player.isRangedWeaponEquipped()) {
            return null;
        }
        IsoZombie target = allowLock && local.manual != null ? local.manual : assist ? local.locked : null;
        return target != null && local.eligible(player, target) ? target : null;
    }

    private IsoZombie cursorTarget;
    private float cursorX, cursorY, targetFloor;

    static synchronized boolean assistedPoint(IsoPlayer player, zombie.iso.Vector3 out) {
        if (local.cursorTarget == null || local.cursorTarget != targetFor(player)
                || !Pointer.ground(local.targetFloor, local.cursorX, local.cursorY, local.groundPoint)) {
            return false;
        }
        out.set(local.groundPoint.x, local.groundPoint.y, local.targetFloor);
        return true;
    }

    static synchronized void cameraPan(Vector2 out) {
        out.set(local.panX, local.panY);
    }
    private final float[] point = new float[2];
    private IsoZombie locked;
    private long nextSearch;

    static boolean bound(IsoGameCharacter actor) {
        return actor instanceof IsoPlayer p && p.isLocalPlayer() && p.getInputMode() == CharacterInputMode.GAMEPAD;
    }

    static synchronized boolean distanceAimHeld(IsoPlayer player) {
        int id = player.getJoypadBind();
        if (id < 0) {
            return false;
        }
        var precision = CharacterJoypadButtonBinding.PrecisionAim;
        // PlayerCamera uses the mapped look modifier independently of the precision-aim preset.
        if (zombie.input.JoypadManager.instance.isRBPressed(id)) {
            return true;
        }
        // A directional stick alone only selects a point on the nearby ring. Like vanilla
        // IsoGameCharacter.getAimingMode, precision aim frees the cursor only with a ranged weapon; with the
        // default binding it is a light right-trigger pull, which every melee attack passes through.
        return precision.getJoypadAxis2d() == null && precision.isDown(id) && player.isRangedWeaponEquipped();
    }

    static synchronized boolean cursor(IsoPlayer p, int width, int height, Vector2 out, boolean visual) {
        if (ControllerCameraControl.active()) {
            return false;
        }
        return local.resolve(p, width, height, out, visual);
    }

    private boolean resolve(IsoPlayer p, int width, int height, Vector2 out, boolean visual) {
        // Read the stick vanilla aims with, so remapped controllers and vanilla's dead zone apply.
        int id = viewpoint.input.PadLook.bind(p);
        if (id < 0) {
            return false;
        }
        var joypads = zombie.input.JoypadManager.instance;
        var pad = joypads.getFromControllerID(id);
        return resolveStick(p, width, height, out, visual, joypads.getAimingAxisX(id), joypads.getAimingAxisY(id),
                pad != null && pad.isR3Pressed());
    }

    boolean resolveStick(IsoPlayer p, int width, int height, Vector2 out, boolean visual, float x, float y, boolean r3) {
        return resolveStick(p, width, height, out, visual, x, y, r3, System.nanoTime());
    }

    boolean resolveStick(IsoPlayer p, int width, int height, Vector2 out, boolean visual,
                         float x, float y, boolean r3, long time) {
        out.set(x, y);
        cursorTarget = null;
        float length = out.getLength();
        resetIfIdle(p);
        if (length < 0.90f) {
            waitForRelease = false;
        }
        if (motionOwner != p) {
            motion.reset();
            motionOwner = p;
        }
        // Moving the stick can set the game's aiming flag even with the aim trigger released.
        if (!distanceAimHeld(p)) {
            motion.reset();
            manual = null;
            locked = null;
            nextSearch = 0;
            waitForRelease = false;
            r3Held = r3;
            return nearAim(p, x, y, length, visual, out);
        }
        float stickX = x, stickY = y;
        boolean ranged = p.isRangedWeaponEquipped();
        if (!ranged) {
            // R3 lock-on is a far-reticle feature; the melee and unarmed cursor stays beside the player.
            manual = null;
        } else if (allowLock && r3 && !r3Held) {
            acquire(p, time, width, height);
        }
        r3Held = r3;
        if (manual != null && track(p, x, y, length, time, out)) {
            motion.reset();
            return finishTarget(p, manual, out);
        }
        if (!Float.isFinite(length) || !Pointer.project(p.getX(), p.getY(),
                Pointer.groundHeight(p.getZ()), point, 0)) {
            motion.reset();
            locked = null;
            nextSearch = 0;
            return false;
        }
        float cx = point[0], cy = point[1];

        // Integrate a virtual mouse in viewport space. Releasing the stick (including
        // entering its dead zone) keeps the same cursor for both drawing and shot rays.
        float startX = cx, startY = cy;
        if (Pointer.project(p.getX() + NEAR_DISTANCE * p.getForwardDirectionX(),
                p.getY() + NEAR_DISTANCE * p.getForwardDirectionY(), Pointer.groundHeight(p.getZ()), point, 0)) {
            startX = point[0];
            startY = point[1];
        }
        motion.advance(x, y, gain, time, startX, startY, width, height, out);
        if (!limitReach(p, out)) {
            motion.reset();
            return false;
        }
        motion.constrainTo(out);
        // Pan from the persistent virtual mouse, not the instantaneous stick deflection.
        panX = (2f * out.x / width) - 1f;
        panY = (2f * out.y / height) - 1f;
        if (!ranged) {
            // Vanilla keeps the melee and unarmed reticle at a fixed short distance (AimingMode
            // fixedAtMinDistance); the look button only pans the camera. Pan from the virtual mouse above,
            // but keep the cursor beside the player.
            locked = null;
            nextSearch = 0;
            return nearAim(p, stickX, stickY, length, visual, out);
        }
        float span = (float) Math.hypot(out.x - cx, out.y - cy);
        if (span > 0.001f) {
            x = (out.x - cx) / span;
            y = (out.y - cy) / span;
        }
        if (waitForRelease) {
            return true;
        }
        if (!assist || span <= 0.001f || p.getCell() == null) {
            locked = null;
            nextSearch = 0;
            return true;
        }
        long now = time;
        if (now >= nextSearch) {
            nextSearch = now + 50_000_000L;
            IsoZombie best = null;
            float bestScore = Float.POSITIVE_INFINITY;
            for (var z : p.getCell().getZombieList()) {
                float score = score(p, z, cx, cy, x, y, span);
                if (score < bestScore) {
                    best = z;
                    bestScore = score;
                }
            }
            locked = best;
        }
        if (locked != null && Float.isFinite(score(p, locked, cx, cy, x, y, span))) {
            out.set(point[0], point[1]);
            return finishTarget(p, locked, out);
        }
        locked = null;
        return true;
    }

    private boolean finishTarget(IsoPlayer p, IsoZombie target, Vector2 cursor) {
        if (!limitReach(p, cursor)) {
            return false;
        }
        cursorTarget = target;
        cursorX = cursor.x;
        cursorY = cursor.y;
        return true;
    }

    private boolean limitReach(IsoPlayer p, Vector2 cursor) {
        if (!Pointer.ground(p.getZ(), cursor.x, cursor.y, groundPoint)) {
            // Above the horizon, sample the same screen line close to the player's feet
            // to recover its bearing on the ground plane.
            if (!Pointer.project(p.getX(), p.getY(), Pointer.groundHeight(p.getZ()), point, 0)
                    || !Pointer.ground(p.getZ(), point[0] + (cursor.x - point[0]) * 0.01,
                            point[1] + (cursor.y - point[1]) * 0.01, groundPoint)) return false;
        } else if (Math.hypot(groundPoint.x - p.getX(), groundPoint.y - p.getY()) <= FAR_DISTANCE) {
            return true;
        }
        double dx = groundPoint.x - p.getX(), dy = groundPoint.y - p.getY();
        double length = Math.hypot(dx, dy);
        if (length == 0 || !Pointer.project(p.getX() + dx * FAR_DISTANCE / length,
                p.getY() + dy * FAR_DISTANCE / length, Pointer.groundHeight(p.getZ()), point, 0)) return false;
        cursor.set(point[0], point[1]);
        return true;
    }

    /** The short-range cursor: along the stick, or along the player's facing while the stick rests. */
    private boolean nearAim(IsoPlayer p, float x, float y, float length, boolean visual, Vector2 out) {
        if (!Float.isFinite(length)) {
            return false;
        }
        if (length <= 0.15f) {
            if (!visual || !Pointer.project(p.getX() + NEAR_DISTANCE * p.getForwardDirectionX(),
                    p.getY() + NEAR_DISTANCE * p.getForwardDirectionY(), Pointer.groundHeight(p.getZ()), point, 0)) {
                return false;
            }
            out.set(point[0], point[1]);
            return true;
        }
        return nearCursor(p.getX(), p.getY(), p.getZ(), x / length, y / length, point, out);
    }

    static boolean nearCursor(float px, float py, float floor, float stickX, float stickY, float[] screen, Vector2 out) {
        double height = Pointer.groundHeight(floor);
        if (!Pointer.project(px, py, height, screen, 0)) {
            return false;
        }
        // Sample the stick bearing on the same ground plane, then measure reach in world tiles.
        if (!Pointer.ground(floor, screen[0] + 8 * stickX, screen[1] + 8 * stickY, out)) {
            return false;
        }
        double dx = out.x - px;
        double dy = out.y - py;
        double length = Math.hypot(dx, dy);
        if (length < 1e-6 || !Pointer.project(px + dx * NEAR_DISTANCE / length, py + dy * NEAR_DISTANCE / length,
                height, screen, 0)) {
            return false;
        }
        out.set(screen[0], screen[1]);
        return true;
    }

    private boolean eligible(IsoPlayer p, IsoZombie z) {
        return !z.isDead() && p.DistToSquared(z) <= FAR_DISTANCE * FAR_DISTANCE
                && z.getCurrentSquare() != null && z.getCell() == p.getCell()
                && Math.floor(z.getZ()) == Math.floor(p.getZ()) && z.getCurrentSquare().isCanSee(p.getIndex());
    }

    private final float[] feet = new float[2];

    private void acquire(IsoPlayer p, long now, int width, int height) {
        if (p.getCell() == null) {
            return;
        }
        IsoZombie nearest = null;
        double best = Double.POSITIVE_INFINITY;
        for (var z : p.getCell().getZombieList()) {
            double distance = p.DistToSquared(z);
            if (distance < best && eligible(p, z)
                    && Pointer.project(z.getX(), z.getY(), Pointer.groundHeight(z.getZ()), point, 0)
                    && point[0] >= 0 && point[0] < width && point[1] >= 0 && point[1] < height) {
                best = distance;
                nearest = z;
            }
        }
        if (nearest != null) {
            manual = nearest;
            wasDown = false;
            trackedX = manual.getX();
            trackedY = manual.getY();
            trimX = trimY = 0;
            locked = null;
            sampled = now;
            fullSince = 0;
            waitForRelease = false;
        }
    }

    private boolean track(IsoPlayer p, float x, float y, float length, long now, Vector2 out) {
        if (length < 0.95f) {
            fullSince = 0;
        } else if (fullSince == 0) {
            fullSince = now;
        }
        if (!eligible(p, manual) || (fullSince != 0 && now - fullSince > 1_000_000_000L)) {
            waitForRelease = fullSince != 0 && now - fullSince > 1_000_000_000L;
            manual = null;
            return false;
        }
        double dt = Math.min(0.1, (now - sampled) / 1e9);
        sampled = now;
        double follow = -Math.expm1(-dt / 0.20);
        trackedX += (manual.getX() - trackedX) * follow;
        trackedY += (manual.getY() - trackedY) * follow;
        boolean down = manual.isProne() || manual.isOnFloor();
        if (down && !wasDown) {
            trimX = trimY = 0;
        }
        wasDown = down;
        double floor = Pointer.groundHeight(manual.getZ());
        if (!Pointer.project(trackedX, trackedY, floor, feet, 0)
                || !projectTarget(manual, trackedX, trackedY, down || (assist && assistHead))) {
            manual = null;
            return false;
        }
        float scale = Math.max(14, Math.abs(feet[1] - point[1]));
        if (length > 0.15f) {
            double speed = GamepadCursorMotion.PIXELS_PER_SECOND * lockGain * dt / scale;
            double travel = Math.min(1, (length - 0.15f) / 0.85f);
            trimX = (float) Math.max(-1.5, Math.min(1.5, trimX + speed * travel * x / length));
            trimY = (float) Math.max(-1.5, Math.min(1.5, trimY + speed * travel * y / length));
        }
        out.set(point[0] + trimX * scale, point[1] + trimY * scale);
        return true;
    }

    private boolean projectTarget(IsoZombie z, float x, float y, boolean useHead) {
        if (useHead) {
            var anim = z.getAnimationPlayer();
            if (anim != null && anim.isReady() && !anim.isBoneTransformsNeedFirstFrame()) {
                anim.getBoneWorldPosition(zombie.core.skinnedmodel.model.SkeletonBone.Bip01_Head, head);
                targetFloor = head.z;
                return Pointer.project(x + (head.x - z.getX()), y + (head.y - z.getY()),
                        Pointer.groundHeight(head.z), point, 0);
            }
        }
        double height = z.isProne() || z.isOnFloor() ? 0.10 : useHead ? 0.64 : 0.44;
        targetFloor = (float) (z.getZ() + height);
        return Pointer.project(x, y, Pointer.groundHeight(z.getZ()) + height, point, 0);
    }

    private float score(IsoPlayer p, IsoZombie z, float cx, float cy, float x, float y, float span) {
        if (z.isDead() || z.getCurrentSquare() == null || z.getCell() != p.getCell()
                || Math.floor(z.getZ()) != Math.floor(p.getZ()) || p.DistToSquared(z) > 400
                || !z.getCurrentSquare().isCanSee(p.getIndex())) {
            return Float.POSITIVE_INFINITY;
        }
        if (!Pointer.project(z.getX(), z.getY(), Pointer.groundHeight(z.getZ()), point, 0)) {
            return Float.POSITIVE_INFINITY;
        }
        float dx = point[0] - cx, dy = point[1] - cy;
        float along = dx * x + dy * y;
        float side = Math.abs(dx * y - dy * x);
        if (along <= 0 || along > span * 1.5f || side > along * (z == locked ? 0.24f : 0.16f)) {
            return Float.POSITIVE_INFINITY;
        }
        float score = side / along + 0.16f * Math.abs(along / span - 1);
        if (p.getPrimaryHandItem() instanceof zombie.inventory.types.HandWeapon weapon && weapon.isRanged()
                && !projectTarget(z, z.getX(), z.getY(), assistHead)) {
            return Float.POSITIVE_INFINITY;
        }
        return z == locked ? score - 0.06f : score;
    }
}
