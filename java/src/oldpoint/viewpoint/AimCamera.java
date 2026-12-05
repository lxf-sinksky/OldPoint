package oldpoint.viewpoint;

import me.zed_0xff.zombie_buddy.Patch;
import viewpoint.core.Frame;
import viewpoint.platform.SettingsWindow;
import zombie.GameTime;
import zombie.characters.IsoPlayer;
import zombie.core.Core;
import zombie.iso.IsoCamera;
import zombie.iso.PlayerCamera;
import zombie.ui.UIManager;

/** Adapts vanilla camera pan to the overhead view. */
public final class AimCamera {
    /** UIManager's UI lists change on the main thread; the render thread reads this copy instead. */
    private static volatile boolean uiForcesCursor;

    private AimCamera() {}

    /** Called on the main thread each overhead frame. */
    static void sampleUi() {
        uiForcesCursor = UIManager.isForceCursorVisible();
    }

    /**
     * Whether vanilla would hide the mouse pointer while aiming (IsoPlayer.updateCursorVisibility): aiming, alive,
     * "Show cursor while aiming" off, a visible iso cursor and no UI forcing the cursor.
     */
    public static boolean hidePointer() {
        var player = IsoPlayer.getInstance();
        Core core = Core.getInstance();
        return CameraController.topDownActive()
                && player != null
                && player.getPlayerNum() == 0
                && player.isAiming()
                && !player.isDead()
                && !core.getOptionShowCursorWhileAiming()
                && core.getIsoCursorVisibility() != 0
                && !uiForcesCursor
                && !GameTime.isGamePaused()
                && !SettingsWindow.shown()
                && !Pointer.overUI();
    }

    static void pan(Frame frame, IsoPlayer player, float distance, float dx, float dy, float dz) {
        Core core = Core.getInstance();
        boolean drivingPan = player.getVehicle() != null
                && (core.getOptionPanCameraWhileDriving() || core.getOptionPanCameraWhileAiming());
        // Vanilla PlayerCamera pans for a controller whenever it is held with RB, whatever "Pan camera while
        // aiming" says; that option only covers the mouse.
        boolean pad = GamepadAim.bound(player);
        if (player.isDead() || (!drivingPan && ((!pad && !core.getOptionPanCameraWhileAiming())
                || SettingsWindow.shown() || UIManager.isModalVisible() || GameTime.isGamePaused()))) {
            return;
        }
        int index = player.getIndex();
        if (index < 0 || index >= IsoCamera.cameras.length) {
            return;
        }
        var camera = IsoCamera.cameras[index];
        if (camera == null) {
            return;
        }
        if (drivingPan) {
            drive(frame, player, camera);
            return;
        }
        float pixels =
                2
                        * distance
                        * (float) Math.tan(Layout.FOV * 0.5)
                        / Math.max(1, IsoCamera.getScreenHeight(index))
                        / Math.max(0.01f, core.getZoom(index));
        float px = camera.rightClickX * pixels, py = camera.rightClickY * pixels;
        // Without a target lock, use vanilla's own controller pan (aiming or looking, RB held, right stick), which
        // PlayerCamera has already eased into rightClickX/Y.
        if (pad && player.getVehicle() == null && GamepadAim.targetFor(player) != null) {
            if (!player.isAiming() && !player.isPrecisionAimKeyDown()) {
                return;
            }
            int id = viewpoint.input.PadLook.bind(player);
            var input = zombie.GameWindow.GameInput;
            if (id < 0 || input.getAxisCount(id) < 4) {
                return;
            }
            float x = input.getAxisValue(id, 2), y = input.getAxisValue(id, 3);
            x = GamepadAim.cameraAxis(true, x);
            y = GamepadAim.cameraAxis(false, y);
            float length = (float) Math.hypot(x, y);
            if (length <= 0.15f) {
                return;
            }
            float shift = Math.min(1, (length - 0.15f) / 0.85f) / length;
            float worldHeight = 2 * distance * (float) Math.tan(Layout.FOV * 0.5);
            px = x * shift * worldHeight * 0.20f * IsoCamera.getScreenWidth(index)
                    / Math.max(1, IsoCamera.getScreenHeight(index));
            py = y * shift * worldHeight * 0.20f;
        }
        float horizontal = (float) Math.sqrt(dx * dx + dz * dz);
        if (!Float.isFinite(px) || !Float.isFinite(py) || horizontal < 0.001f) {
            return;
        }
        // Translate target and eye together, preserving yaw/pitch and all picking rays.
        frame.eyeX += (-dz * px - dx * py / Math.max(0.1f, Math.abs(dy))) / horizontal;
        frame.eyeZ += (dx * px - dz * py / Math.max(0.1f, Math.abs(dy))) / horizontal;
    }

    static void drive(Frame frame, IsoPlayer player, PlayerCamera camera) {
        float screenX = camera.rightClickX;
        float screenY = camera.rightClickY;
        if (player.isLookingWhileInVehicle()) {
            float yaw = frame.viewYaw;
            float pitch = frame.viewPitch;
            float distance = Layout.distance(Core.getInstance().getScreenHeight(), Core.getTileScale(),
                    Zoom.renderedFactor());
            float pixels = 2 * distance * (float) Math.tan(Layout.FOV * 0.5)
                    / Math.max(1, IsoCamera.getScreenHeight(player.getIndex()))
                    / Math.max(0.01f, Core.getInstance().getZoom(player.getIndex()));
            float dx = (float) -Math.cos(yaw);
            float dz = (float) -Math.sin(yaw);
            float vertical = Math.max(0.1f, Math.abs((float) Math.sin(pitch)));
            frame.eyeX = frame.camX - player.getX()
                    + (-dz * screenX - dx * screenY / vertical) * pixels;
            frame.eyeZ = frame.camY - player.getY()
                    + (dx * screenX - dz * screenY / vertical) * pixels;
            return;
        }
        frame.eyeX = frame.camX - player.getX() - (screenX + 2 * screenY) / 128;
        frame.eyeZ = frame.camY - player.getY() - (2 * screenY - screenX) / 128;
    }

    @Patch(className = "viewpoint.input.PadPan", methodName = "updated", strictMatch = false)
    public static final class NativePanPatch {
        @Patch.OnEnter(skipOn = true)
        public static boolean enter() {
            // Viewpoint clears the native rightClick offsets here. Keep vanilla's
            // already updated result in overhead; its own option still applies.
            return Bridge.topDownActive();
        }
    }

    @Patch(className = "viewpoint.Hooks", methodName = "skipMouseCursorUpdate", strictMatch = false)
    public static final class NativeCursorPatch {
        @Patch.OnExit
        public static void exit(@Patch.Return(readOnly = false) boolean result) {
            if (Bridge.keepAimCursor()) {
                result = false;
            }
        }
    }
}
