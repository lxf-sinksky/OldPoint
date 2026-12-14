package oldpoint.viewpoint;

import me.zed_0xff.zombie_buddy.Patch;
import viewpoint.api.combat.AimState;
import viewpoint.api.view.Ray;
import viewpoint.api.view.ViewState;
import viewpoint.interact.FurnitureMode;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;

/** Overhead fixes for Viewpoint features and add-ons that assume a first- or third-person camera. */
public final class OverheadCompat {
    /** Chest height of a standing character, in floors (Viewpoint's storey is 2.4494896 units). */
    private static final double CHEST = 1.3 / 2.4494896;

    private OverheadCompat() {}

    /**
     * Viewpoint's furniture mode acts through its item menu, which the overhead view hides. Overhead, keep it off so
     * the sidebar's vanilla moveable cursor is used (see OldPoint_Furniture.lua).
     */
    public static boolean skipFurnitureKeys() {
        if (!CameraController.topDownActive()) {
            return false;
        }
        FurnitureMode.off();
        return true;
    }

    /**
     * Viewpoint gives add-ons a crosshair ray along the camera. Overhead that ray points down from the orbit camera,
     * so add-ons that check where the gun points, such as Visible Laser Sights, never see the gun pointing along it.
     * While aiming overhead, the crosshair runs from the player's chest along their facing instead.
     */
    public static ViewState overheadCrosshair(ViewState state) {
        if (state == null || !CameraController.topDownActive()) {
            return state;
        }
        IsoPlayer player = IsoPlayer.getInstance();
        if (player == null || player.isDead() || !player.isAiming()) {
            return state;
        }
        Ray crosshair = facing(player);
        if (crosshair == null) {
            return state;
        }
        return new ViewState(
                state.mode(),
                state.eye(),
                state.fov(),
                crosshair,
                state.versions(),
                state.freeCamera(),
                state.cursorCaptured(),
                state.sceneOrigin(),
                java.util.Optional.empty(),
                state.cursorHit(),
                state.terrain());
    }

    /** The same overhead crosshair for Viewpoint's own aim reports to add-ons. */
    public static AimState overheadAim(AimState aim) {
        if (aim == null || !CameraController.topDownActive()) {
            return aim;
        }
        Ray crosshair = facing(IsoPlayer.getInstance());
        if (crosshair == null) {
            return aim;
        }
        return new AimState(
                aim.weapon(),
                aim.origin(),
                aim.yaw(),
                aim.pitch(),
                aim.swayRight(),
                aim.swayUp(),
                aim.ring(),
                aim.patience(),
                crosshair,
                aim.target(),
                aim.onTarget());
    }

    /** From the player's chest along their facing, level: the way the gun points while aiming overhead. */
    private static Ray facing(IsoPlayer player) {
        if (player == null) {
            return null;
        }
        if (ImprovedAim.showing()) {
            var point = ImpactView.point(player);
            if (point != null) {
                double z = player.getZ()+CHEST;
                double x = point.x-player.getX(), y = point.z-player.getY(), dz = point.y/2.4494896-z;
                double n = Math.sqrt(x*x+y*y+dz*dz);
                if (n>0.001) return new Ray(player.getX(),player.getY(),z,x/n,y/n,dz/n);
            }
        }
        float dx = player.getForwardDirectionX();
        float dy = player.getForwardDirectionY();
        double length = Math.hypot(dx, dy);
        if (!(length > 0.0001)) {
            return null;
        }
        return new Ray(player.getX(), player.getY(), player.getZ() + CHEST, dx / length, dy / length, 0);
    }

    /**
     * Below ground the overhead view cuts the ground floor away. Atmospherics' blown leaves and litter are drawn in
     * their own pass at ground level, so they floated over the basement. Skip that pass there.
     */
    public static boolean skipGroundAmbience() {
        if (!CameraController.topDownActive()) {
            return false;
        }
        IsoGameCharacter player = IsoPlayer.getInstance();
        return player != null && Math.floor(player.getZ()) < 0;
    }

    @Patch(className = "viewpoint.interact.FurnitureMode", methodName = "keys", strictMatch = false)
    public static final class FurnitureKeysPatch {
        @Patch.OnEnter(skipOn = true)
        public static boolean enter() {
            return OverheadCompat.skipFurnitureKeys();
        }
    }

    @Patch(className = "viewpoint.ViewFeed", methodName = "state", strictMatch = false)
    public static final class CrosshairPatch {
        @Patch.OnExit
        public static void exit(@Patch.Return(readOnly = false) ViewState result) {
            result = OverheadCompat.overheadCrosshair(result);
        }
    }

    @Patch(className = "viewpoint.gunplay.AddonFeed", methodName = "aim", strictMatch = false)
    public static final class AimFeedPatch {
        @Patch.OnExit
        public static void exit(@Patch.Return(readOnly = false) AimState result) {
            result = OverheadCompat.overheadAim(result);
        }
    }

    @Patch(className = "wt.atmospherics.Renderer", methodName = "nativeFrame", strictMatch = false)
    public static final class AmbientNativePatch {
        @Patch.OnEnter(skipOn = true)
        public static boolean enter() {
            return OverheadCompat.skipGroundAmbience();
        }
    }

    @Patch(className = "wt.atmospherics.Renderer", methodName = "packFrame", strictMatch = false)
    public static final class AmbientPackPatch {
        @Patch.OnEnter(skipOn = true)
        public static boolean enter() {
            return OverheadCompat.skipGroundAmbience();
        }
    }
}
