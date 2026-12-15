package oldpoint.viewpoint;

import viewpoint.platform.SettingsWindow;
import zombie.characters.IsoPlayer;
import zombie.characters.IsoZombie;
import zombie.core.SpriteRenderer;
import zombie.core.physics.BallisticsController;
import zombie.input.Mouse;
import zombie.iso.IsoWorld;
import me.zed_0xff.zombie_buddy.Patch;
import zombie.iso.sprite.IsoReticle;
import zombie.characters.BodyDamage.BodyPartType;
import zombie.characters.IsoGameCharacter;
import zombie.inventory.types.HandWeapon;

/** Improved reticle and per-shot screen-space spread. */
public final class ImprovedAim {
    private static volatile boolean enabled, red;
    private static volatile long hitUntil;
    private static volatile boolean headHit;
    private static volatile long killStart, killUntil;
    private static volatile boolean killHead;
    private static IsoZombie killTarget;

    private record Hit(boolean head, long time, long killed) {}

    /** The game reuses IsoZombie objects; a kill this old belongs to the object's previous life. */
    private static final long REUSED_AFTER = 5_000_000_000L;

    private static Hit current(IsoZombie zombie, long now) {
        Hit previous = hits.get(zombie);
        if (previous != null && previous.killed > 0 && now - previous.killed > REUSED_AFTER) {
            hits.remove(zombie);
            return null;
        }
        return previous;
    }

    private static final java.util.Map<IsoZombie, Hit> hits = new java.util.WeakHashMap<>();
    private static final java.util.Map<IsoZombie, Long> pendingDeaths = new java.util.WeakHashMap<>();
    private static final long KILL_DURATION = 250_000_000L;
    private static volatile float chance = 100;
    private static float spread;
    private static long spreadAt;
    private static long pickedAt;
    private static int pickedX, pickedY;
    private static BallisticsController targetController;
    private static long targetAt;
    private static int targetX, targetY, targetId;

    private static final ThreadLocal<zombie.iso.Vector2> screenPoint =
            ThreadLocal.withInitial(zombie.iso.Vector2::new);

    static boolean cursor(zombie.iso.Vector2 point) {
        if (GamepadAim.bound(IsoPlayer.getInstance())) {
            return Pointer.gamepadCursor(point);
        }
        point.set(Mouse.getXA(), Mouse.getYA());
        return true;
    }

    private ImprovedAim() {}

    public static void configure(int mode) {
        boolean value = mode == 1;
        if (value != enabled) {
            red = false;
            pickedAt = 0;
            targetAt = 0;
            targetController = null;
            hitUntil = 0;
            killUntil = 0;
            killTarget = null;
            hits.clear();
            pendingDeaths.clear();
        }
        enabled = value;
    }

    public static boolean showing() {
        var player = IsoPlayer.getInstance();
        return enabled
                && CameraController.topDownActive()
                && !zombie.GameTime.isGamePaused()
                && player != null
                && (player.isAiming() || (GamepadAim.bound(player) && player.isPrecisionAimKeyDown()))
                && !player.isDead()
                && firearm(player.getPrimaryHandItem())
                // Keep the improved reticle through a shove or stomp; hiding it let the native one show instead.
                && !SettingsWindow.shown()
                && (GamepadAim.bound(player) ? !zombie.ui.UIManager.isModalVisible() : !Pointer.overUI());
    }

    private static boolean firearm(Object value) {
        return value instanceof HandWeapon weapon && weapon.isRanged() && weapon.isAimedFirearm();
    }

    private static boolean shot(Object attacker, Object weapon) {
        return attacker == IsoPlayer.getInstance()
                && attacker instanceof IsoPlayer player
                && firearm(weapon)
                && !player.isShoving()
                && !player.isDoStomp();
    }

    public static void update() {
        var local = IsoPlayer.getInstance();
        GamepadAim.resetIfIdle(local);
        if (local == null || !firearm(local.getPrimaryHandItem())) {
            hitUntil = 0;
            killUntil = 0;
            killTarget = null;
        }
        if (local == null || !CameraController.topDownActive()) {
            targetController = null;
            targetAt = 0;
        }
        if (System.nanoTime() >= killUntil) {
            killTarget = null;
        }
        if (!showing()) {
            red = false;
            pickedAt = 0;
            return;
        }
        long now = System.nanoTime();
        zombie.iso.Vector2 point = screenPoint.get();
        if (!cursor(point)) {
            return;
        }
        int x = Math.round(point.x), y = Math.round(point.y);
        SceneInspector.request(x, y);
        if (now - pickedAt < 50_000_000L) {
            return;
        }
        pickedAt = now;
        measure(local, (HandWeapon)local.getPrimaryHandItem(), null);
        pickedX = x;
        pickedY = y;
        red = false;
        var player = IsoPlayer.getInstance();
        var controller = player.getBallisticsController();
        var cell = IsoWorld.instance.getCell();
        if (controller == null || cell == null) {
            return;
        }
        // Presentation consumes only a recent completed vanilla query. It must
        // neither run extra JNI picking nor change the attack controller state.
        if (targetController != controller
                || now - targetAt > 100_000_000L
                || Math.abs(x - targetX) > 3
                || Math.abs(y - targetY) > 3
                || targetId < 0) {
            return;
        }
        int id = targetId;
        for (var zombie : cell.getZombieList()) {
            if (zombie.getID() == id) {
                measure(player, (HandWeapon)player.getPrimaryHandItem(), zombie);
                red = !zombie.isDead() && (!VisionSystem.active() || VisionSystem.visible(zombie, player));
                break;
            }
        }
    }

    public static void nativeTargets(Object value) {
        if (!enabled || !CameraController.topDownActive() || !(value instanceof BallisticsController controller)) {
            return;
        }
        var player = IsoPlayer.getInstance();
        if (player == null || player.getBallisticsController() != controller) {
            return;
        }
        float[] targets = controller.getCameraTargets();
        targetId =
                controller.getNumberOfCameraTargets() > 0
                                && targets != null
                                && targets.length >= 5
                                && Float.isFinite(targets[0])
                        ? (int) targets[0]
                        : -1;
        var point = screenPoint.get();
        if (!cursor(point)) {
            targetAt = 0;
            return;
        }
        targetX = Math.round(point.x);
        targetY = Math.round(point.y);
        targetController = controller;
        targetAt = System.nanoTime();
    }

    public static void hit(Object target, Object attacker, Object bodyPart, Object weapon) {
        if (enabled
                && CameraController.topDownActive()
                && target instanceof IsoZombie zombie
                && shot(attacker, weapon)) {
            long now = System.nanoTime();
            headHit = bodyPart == BodyPartType.Head;
            hitUntil = now + 100_000_000L;
            Hit previous = current(zombie, now);
            long killed = previous == null ? 0 : previous.killed;
            hits.put(zombie, new Hit(headHit, now, killed));
            Long death = pendingDeaths.remove(zombie);
            if (death != null && now - death < 250_000_000L && killed == 0) {
                confirmKill(zombie, now);
            }
            // Native death and body-part callbacks may arrive in either order.
            if (zombie == killTarget && killed > 0 && now - killed < 250_000_000L) {
                killHead = headHit;
            }
        }
    }

    public static void killed(Object target, Object attacker, Object weapon) {
        if (!enabled
                || !CameraController.topDownActive()
                || !(target instanceof IsoZombie zombie)
                || attacker != IsoPlayer.getInstance()) {
            return;
        }
        long now = System.nanoTime();
        Hit previous = current(zombie, now);
        if (previous != null && previous.killed > 0) {
            return;
        }
        // Native Kill(attacker) legitimately supplies no weapon. Only accept
        // that path when this same zombie has a recent confirmed firearm hit.
        if (weapon != null && !shot(attacker, weapon)) {
            hits.remove(zombie);
            pendingDeaths.remove(zombie);
            return;
        }
        if (weapon == null && (previous == null || now - previous.time > 2_000_000_000L)) {
            pendingDeaths.put(zombie, now);
            return;
        }
        confirmKill(zombie, now);
    }

    private static void confirmKill(IsoZombie zombie, long now) {
        Hit previous = hits.get(zombie);
        killHead = previous != null && now - previous.time < 2_000_000_000L && previous.head;
        hits.put(zombie, new Hit(killHead, previous == null ? 0 : previous.time, now));
        killTarget = zombie;
        killStart = now;
        killUntil = now + KILL_DURATION;
    }

    private static void measure(IsoPlayer p, HandWeapon weapon, IsoZombie target) {
        var pt = ImpactView.point(p);
        if (pt == null) return;
        float distance = (float)Math.hypot(pt.x-p.getX(), pt.z-p.getY());
        if (!Float.isFinite(distance)) return;
        var data = zombie.CombatManager.getInstance().calculateHitChanceData(
                p, weapon, target, Math.max(.1f, distance));
        if (Float.isFinite(data.hitChance())) chance = data.hitChance();
    }

    static boolean firing(IsoPlayer p) { return p != null && firing == p; }
    private static IsoPlayer firing;
    private static float shotX, shotY;
    private static boolean nextLeft = true;
    private static boolean sampled;

    private static float radius() {
        var player = IsoPlayer.getInstance();
        float adjusted = chance + (player != null && player.isSneaking() ? 5f : 0f);
        return 24f * (100f - Math.max(50f, Math.min(100f, adjusted))) / 50f;
    }

    static void beginShot(IsoGameCharacter actor, HandWeapon weapon) {
        endShot();
        if (!enabled || !CameraController.topDownActive() || !(actor instanceof IsoPlayer player)
                || player != IsoPlayer.getInstance() || !firearm(weapon) || player.isDoShove()
                || player.isPerformingShoveAnimation() || player.isRangedWeaponEmpty()) return;
        if (!red) measure(player, weapon, null);
        firing = player;
        var random = java.util.concurrent.ThreadLocalRandom.current();
        double angle = (random.nextDouble() - 0.5) * Math.PI;
        float distance = radius() * random.nextFloat();
        shotX = (nextLeft ? -1 : 1) * distance * (float) Math.cos(angle);
        shotY = distance * (float) Math.sin(angle);
        nextLeft = !nextLeft;
        ImpactView.capture(player);
        ImpactView.submit(player.getBallisticsController());
    }

    static void endShot() {
        ImpactView.reset();
        firing = null;
        sampled = false;
        shotX = shotY = 0;
    }

    static float offsetX() { return shotX; }
    static float offsetY() { return shotY; }

    static void raySubmitted(IsoPlayer player) {
        if (firing == player) sampled = true;
    }

    public static boolean spatialShot(Object actor) {
        return sampled && firing != null && actor == firing;
    }

    @Patch(className = "zombie.CombatManager", methodName = "getHitData")
    public static final class SpatialChance {
        @Patch.OnEnter
        public static void enter(@Patch.Argument(0) zombie.characters.IsoLivingCharacter actor,
                @Patch.Argument(value = 3, readOnly = false) float chance) {
            if (ImprovedAim.spatialShot(actor)) chance = 100f;
        }
    }

    private static float spreadOffset() {
        float target = radius();
        if (spreadAt == 0) spread = target;
        long now = System.nanoTime();
        float dt = spreadAt == 0 ? 0 : (float) Math.min(0.1, (now - spreadAt) / 1e9);
        spreadAt = now;
        spread += (target - spread) * (float) (1 - Math.exp(-12 * dt));
        return spread;
    }

    public static void draw() {
        if (!CameraController.improvedAimVisible()) {
            spreadAt = 0;
            return;
        }
        zombie.iso.Vector2 point = screenPoint.get();
        if (!cursor(point)) {
            return;
        }
        int x = Math.round(point.x), y = Math.round(point.y);
        boolean target =
                red
                        && System.nanoTime() - pickedAt < 150_000_000L
                        && Math.abs(x - pickedX) <= 3
                        && Math.abs(y - pickedY) <= 3;
        // Four hollow, white-filled arms and a black-edged central dot.
        float offset = spreadOffset();
        arm(x - 23 - offset, y - 2, x - 9 - offset, y + 2);
        arm(x + 9 + offset, y - 2, x + 23 + offset, y + 2);
        arm(x - 2, y - 23 - offset, x + 2, y - 9 - offset);
        arm(x - 2, y + 9 + offset, x + 2, y + 23 + offset);
        disc(x, y, 4.5f, 0.05f, 0.05f, 0.05f);
        disc(x, y, 3f, target ? 0.95f : 1f, target ? 0.18f : 1f, target ? 0.1f : 1f);
        long now = System.nanoTime();
        boolean killing = now < killUntil;
        float progress = killing ? Math.max(0, Math.min(1, (float) (now - killStart) / KILL_DURATION)) : 0;
        float travel = killing ? (killHead ? 56 : 32) * (1 - (1 - progress) * (1 - progress)) : 0;
        float alpha = killing ? 1 - progress : 1;
        float r = killing ? 215 / 255f : 1, g = killing ? 126 / 255f : 1, b = killing ? 9 / 255f : 1;
        boolean doubleLine = killing ? killHead : headHit;
        if (killing || now < hitUntil) {
            for (int sx = -1; sx <= 1; sx += 2) {
                for (int sy = -1; sy <= 1; sy += 2) {
                    if (doubleLine) {
                        hitLine(x, y, sx, sy, travel, -2.5f, r, g, b, alpha);
                        hitLine(x, y, sx, sy, travel, 2.5f, r, g, b, alpha);
                    } else {
                        hitLine(x, y, sx, sy, travel, 0, r, g, b, alpha);
                    }
                }
            }
        }
    }

    private static void hitLine(
            int x, int y, int sx, int sy, float travel, float perpendicular, float r, float g, float b, float alpha) {
        SpriteRenderer.instance.renderlinef(
                null,
                x + sx * (8 + travel) + sy * perpendicular,
                y + sy * (8 + travel) - sx * perpendicular,
                x + sx * (23 + travel) + sy * perpendicular,
                y + sy * (23 + travel) - sx * perpendicular,
                r,
                g,
                b,
                alpha,
                1);
    }

    private static void arm(float x, float y, float x2, float y2) {
        quad(x, y, x2, y2, 0.05f, 0.05f, 0.05f);
        quad(x + 1, y + 1, x2 - 1, y2 - 1, 1, 1, 1);
    }

    private static void quad(float x, float y, float x2, float y2, float r, float g, float b) {
        SpriteRenderer.instance.renderPoly(x, y, x2, y, x2, y2, x, y2, r, g, b, 1);
    }

    static void disc(float x, float y, float radius, float r, float g, float b) {
        for (int i = 0; i < 16; i++) {
            double a = i * Math.PI / 8, beta = (i + 1) * Math.PI / 8;
            float x1 = x + (float) Math.cos(a) * radius, y1 = y + (float) Math.sin(a) * radius;
            float x2 = x + (float) Math.cos(beta) * radius, y2 = y + (float) Math.sin(beta) * radius;
            SpriteRenderer.instance.renderPoly(x, y, x1, y1, x2, y2, x2, y2, r, g, b, 1);
        }
    }

    @Patch(className = "zombie.characters.IsoZombie", methodName = "onKilled", strictMatch = true)
    public static final class KilledPatch {
        @Patch.OnExit
        public static void exit(
                @Patch.This Object zombie, @Patch.Argument(0) Object attacker, @Patch.Argument(1) Object weapon) {
            ImprovedAim.killed(zombie, attacker, weapon);
        }
    }
}
