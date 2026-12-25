package oldpoint.viewpoint;

import me.zed_0xff.zombie_buddy.Exposer;
import me.zed_0xff.zombie_buddy.Patch;
import viewpoint.core.Frame;
import zombie.characters.IsoGameCharacter;
import zombie.iso.Vector2;

/**
 * Public Lua and Hook entry points for OldPoint's player-following camera. Patch bodies are inlined into foreign
 * packages: keep calls to package-private modules behind this public facade.
 */
@Exposer.LuaClass(name = "OldPointBridge")
public final class Bridge {
    static {
        // Resolve storage before the pass so neither loads inside another class transformation.
        try {
            Class.forName("viewpoint.render.GrassStorage", false, Bridge.class.getClassLoader());
            Class.forName("viewpoint.render.GrassPass", false, Bridge.class.getClassLoader());
        } catch (ClassNotFoundException | LinkageError | SecurityException unavailable) {
            System.out.println("[OldPoint] grass pass unavailable: " + unavailable);
        }
        System.out.println("[OldPoint] loaded build 0.6.169: Viewpoint 0.1.7.2, game 42.23");
    }

    private Bridge() {}

    public static void configureShotLog(boolean enabled) {
        ShotLog.configure(enabled);
    }

    public static String pollShotLog() {
        return ShotLog.poll();
    }

    public static void configureTiltShift(boolean enabled, int center, int band, int upper, int lower,
                                          int curve, boolean follow) {
        TiltShift.configure(enabled, center, band, upper, lower, curve, follow);
    }

    public static void drawTiltShift(Object frame) {
        TiltShift.draw((viewpoint.render.FrameContext) frame);
    }

    @Patch(className = "viewpoint.render.TargetOutline", methodName = "composite", strictMatch = true)
    public static final class TiltPass {
        @Patch.OnEnter
        public static void enter(@Patch.Argument(0) Object frame) {
            Bridge.drawTiltShift(frame);
        }
    }

    public static void setEnabled(boolean value) {
        CameraController.setEnabled(value);
    }

    public static boolean topDownActive() {
        return CameraController.topDownActive();
    }

    public static void setLootContainer(Object object) {
        LootHighlight.select(object);
    }

    public static void beginLootContainers() {
        LootHighlight.beginExtras();
    }

    public static void addLootContainer(Object object) {
        LootHighlight.addExtra(object);
    }

    public static void endLootContainers() {
        LootHighlight.endExtras();
    }

    public static void setZoomLimits(double minimum, double maximum) {
        Zoom.limits(minimum, maximum);
    }

    public static double nativeMinimumDistance() {
        return Zoom.nativeMinimumDistance();
    }

    public static void configureZoom(double minimum, double maximum, boolean stepped, int size) {
        Zoom.configure(minimum, maximum, stepped, size);
    }

    public static boolean settingsAvailable() {
        return SettingsSync.enabled();
    }

    public static void settingsToggle(String id, String label, String section, String help, boolean value) {
        SettingsSync.run(() -> SettingsMirror.toggle(id, label, section, help, value));
    }

    public static void settingsNumber(String id, String label, String section, String help,
                                      double min, double max, double step, double value) {
        SettingsSync.run(() -> SettingsMirror.number(id, label, section, help, min, max, step, value));
    }

    public static void settingsChoice(String id, String label, String section, String help,
                                      String values, String labels, int value) {
        SettingsSync.run(() -> SettingsMirror.choice(id, label, section, help, values, labels, value));
    }

    public static void settingsKey(String id, String label, String section, String help, int value) {
        SettingsSync.run(() -> SettingsMirror.key(id, label, section, help, value));
    }

    public static void settingsTabs(String labels) {
        SettingsSync.run(() -> SettingsMirror.tabs(labels));
    }

    public static void settingsShownWhen(String id, String controller, int value) {
        SettingsSync.run(() -> SettingsMirror.showWhen(id, controller, value));
    }

    public static boolean drawSettingsTabs(Object page, java.util.Map<?, ?> byTab,
                                           java.util.Map<?, ?> byPlace, float width) {
        return SettingsSync.call(() -> SettingsMirror.drawTabs(page, byTab, byPlace, width), false);
    }

    @Patch(className = "viewpoint.platform.SettingsPages", methodName = "body", strictMatch = true)
    public static final class SettingsTabsPatch {
        @Patch.OnEnter(skipOn = true)
        public static boolean enter(@Patch.Argument(0) Object page,
                                    @Patch.Argument(1) java.util.Map<?, ?> byTab,
                                    @Patch.Argument(2) java.util.Map<?, ?> byPlace,
                                    @Patch.Argument(3) float width) {
            return Bridge.drawSettingsTabs(page, byTab, byPlace, width);
        }
    }

    public static void settingsPut(String id, double value) {
        SettingsSync.run(() -> SettingsMirror.put(id, value));
    }

    public static double settingsGet(String id) {
        return SettingsSync.call(() -> SettingsMirror.get(id), Double.NaN);
    }

    public static boolean settingsChanged() {
        return SettingsSync.call(() -> SettingsMirror.changed(), false);
    }

    public static void setQolWheelRouting(boolean value) {
        Zoom.qolWheelRouting(value);
    }

    public static void qolMouseWheel(double delta) {
        Zoom.wheel(delta);
    }

    public static void mouseWheel(double delta, boolean allowed) {
        Zoom.wheel(delta, allowed);
    }

    public static void configureWheelModifier(boolean enabled, int key) {
        Zoom.reserveModifier(enabled, key);
    }

    public static void setPlayerOutline(boolean enabled) {
        PlayerOutline.enabled(enabled);
    }

    public static void setTreeClearing(boolean enabled, double radius) {
        TreeClearing.configure(enabled, radius);
    }

    public static void setTreeTransparency(double percent) {
        TreeClearing.configureTransparency(percent);
    }

    public static void setHideUnenteredRooms(boolean enabled) {
        NativeRooms.hideUnentered = enabled;
    }

    public static void setHiddenWallOpacity(double percent) {
        OcclusionRendering.setHiddenWallOpacity(percent);
    }

    public static void setStairView(boolean enabled) {
        StairView.configure(enabled);
    }

    public static void setAutomaticCameraModes(double enter, double leave, double driver, double leaveDriver) {
        CameraController.setAutomaticCameraModes(enter, leave, driver, leaveDriver);
    }

    public static void resetAutomaticCamera() {
        CameraController.resetAutomaticCamera();
    }

    public static void updateAutomaticCamera() {
        AutomaticCamera.update();
    }

    public static void setAimCameraModes(double aiming, double released) {
        AimModeCamera.configure(aiming, released);
    }

    public static void resetAimCamera() {
        AimModeCamera.reset();
    }

    public static void updateAimCamera() {
        AimModeCamera.update();
    }

    /** 0 unchanged, 1 first person, 2 third person, 3 remembered overhead, 4 vanilla. */
    public static boolean requestCameraMode(int mode) {
        return CameraController.requestCameraMode(mode);
    }

    static boolean requestCameraModeFacing(int mode, float yaw) {
        return CameraController.requestCameraModeFacing(mode, yaw);
    }

    static boolean requestAimCameraMode(int mode, float yaw) {
        return CameraController.requestAimCameraMode(mode, yaw);
    }

    public static boolean nativeFixedView() {
        return CameraController.nativeFixedView();
    }

    public static void setRotationKey(double value) {
        CameraController.setRotationKey(value);
    }

    public static void configureStepRotation(
            boolean enabled, double degrees, boolean smooth, double left, double right) {
        CameraController.configureStepRotation(enabled, degrees, smooth, left, right);
    }

    public static void updateStepRotation(boolean inputAllowed) {
        CameraController.updateStepRotation(inputAllowed);
    }

    public static void setVisionRange(boolean enabled, double indicator) {
        VisionSystem.configure(enabled, (int) indicator);
    }

    public static void setVisionShade(double mode, double strength) {
        VisionShade.configure((int) mode, strength);
    }

    private static volatile boolean itemMenuEnabled;

    private static volatile boolean controllerBackpack;

    public static void setControllerBackpack(boolean enabled) {
        controllerBackpack = enabled;
    }

    public static boolean backpackMenuShown() {
        return controllerBackpack && controllerItemMenuShown() && ControllerLootNavigation.hasWorldContainer();
    }

    public static boolean backpackItemFocused() {
        // VP clears its "shown" flag while executing pending actions in its next snapshot.
        return controllerBackpack && ControllerLootNavigation.playerColumn && controllerItemMenuActive();
    }

    public static void bindBackpack(zombie.inventory.ItemContainer bag) {
        BackpackPanel.bind(bag);
    }

    public static zombie.inventory.ItemContainer updateCarriedBags(zombie.characters.IsoPlayer player, boolean cycle) {
        return BackpackPanel.update(player, cycle);
    }

    public static zombie.inventory.InventoryItem selectedBackpackItem() {
        return BackpackPanel.selected();
    }

    public static void setItemMenuEnabled(boolean enabled) {
        itemMenuEnabled = enabled;
    }

    public static boolean hideItemMenu() {
        return topDownActive() && (!itemMenuEnabled || ControllerCameraControl.active());
    }

    public static void setControllerCameraLB(boolean enabled) {
        ControllerCameraControl.useLB = enabled;
    }

    public static void setControllerCameraPanel(boolean shown) {
        ControllerCameraControl.show(shown);
    }

    public static boolean controllerCameraPanelActive() {
        return ControllerCameraControl.active();
    }

    public static int updateControllerCameraPanel(double x, double y) {
        return ControllerCameraControl.update(x, y);
    }

    public static boolean controllerItemMenuActive() {
        var player = zombie.characters.IsoPlayer.players[0];
        return itemMenuEnabled && topDownActive() && GamepadAim.bound(player) && !ControllerCameraControl.active();
    }

    public static boolean controllerItemMenuShown() {
        return controllerItemMenuActive() && viewpoint.interact.LootMenu.shown();
    }

    public static java.util.ArrayList<zombie.iso.IsoObject> controllerItemMenuObjects(zombie.iso.IsoObject primary) {
        return ControllerLootGroup.objects(primary);
    }

    public static void setLockSensitivity(double sensitivity) {
        GamepadAim.lockGain = sensitivityGain(sensitivity);
    }

    public static void setAssistHead(boolean enabled) {
        GamepadAim.assistHead = enabled;
    }

    public static void setGamepadTargetLock(boolean enabled) {
        GamepadAim.allowLock = enabled;
    }

    public static void configureGamepadAim(double sensitivity, boolean assist) {
        GamepadAim.gain = sensitivityGain(sensitivity);
        GamepadAim.assist = assist;
    }

    private static float sensitivityGain(double value) {
        return Double.isFinite(value) ? (float) Math.max(0.2, Math.min(4, value)) : 1f;
    }

    public static void setMemoryPolicy(double value) {
        ResourceBudget.configure((int) value);
    }

    public static void setAimingSystem(double mode) {
        ImprovedAim.configure((int) mode);
    }

    public static void updateImprovedAim() {
        ResourceBudget.tick();
        Pointer.refreshUI();
        ImprovedAim.update();
        BloodFxCompat.sample();
    }

    public static void drawImprovedAim() {
        ImprovedAim.draw();
    }

    public static void drawScenePick() {
        SceneInspector.draw(true);
    }

    public static void updateScenePick(boolean debug) {
        SceneInspector.draw(debug);
    }

    public static void drawVehicleArea() {
        VehicleArea.draw();
    }

    public static void setSearchOverlay(boolean on, double radius, double darkness, double desaturation,
            double blur) {
        SearchShade.setSearch(on, radius, darkness, desaturation, blur);
    }

    public static void improvedAimHit(Object target, Object attacker, Object bodyPart, Object weapon) {

        ImprovedAim.hit(target, attacker, bodyPart, weapon);
    }

    public static boolean improvedAimVisible() {
        return CameraController.improvedAimVisible();
    }

    public static float overheadPitch() {
        return CameraController.overheadPitch();
    }

    public static void setNativeFixedView(boolean value) {
        CameraController.setNativeFixedView(value);
    }

    public static void setVerticalViewAdjustment(int degrees) {
        CameraController.setVerticalViewAdjustment(degrees);
    }

    public static boolean keepAimCursor() {
        return CameraController.keepAimCursor();
    }

    public static void pressWorldContext() {
        WorldContext.press();
    }

    public static void releaseWorldContext() {
        WorldContext.refreshPick();
    }

    public static Object beginWorldContext(Object object) {
        return WorldContext.begin((zombie.iso.IsoObject) object);
    }

    public static void endWorldContext() {
        WorldContext.clear();
    }

    public static void expireWorldContext() {
        WorldContext.expire();
    }

    public static Object walkGroundSquare() {
        return WorldContext.groundSquare();
    }

    public static void drawWalkCursor(Object square, boolean valid) {
        WorldContext.draw((zombie.iso.IsoGridSquare) square, valid);
    }

    public static boolean handleViewKey() {
        return CameraController.handleViewKey();
    }

    /** Toggle remembered overhead and return to the entry view on the next press. */
    public static void enterOverheadRemembered() {
        CameraController.enterOverheadRemembered();
    }

    public static void resetOverheadOrientation() {
        CameraController.resetOverheadOrientation();
    }

    public static void setThirdPersonMode(boolean value) {
        CameraController.setThirdPersonMode(value);
    }

    public static void afterToggle() {
        CameraController.afterToggle();
    }

    public static void syncCursor() {
        CameraController.syncCursor();
    }

    public static void finishOrbitInput() {
        CameraController.finishOrbitInput();
    }

    public static void prepareOrbitInput() {
        CameraController.prepareOrbitInput();
    }

    public static boolean nativeMove(Object value) {
        return CameraController.nativeMove(value);
    }

    public static boolean nativeAim(Object value) {
        return Pointer.aimCharacter(value);
    }

    public static boolean captureCamera(Object value, Object character) {
        Frame frame = (Frame) value;
        boolean overhead = CameraCapture.capture(frame, character);
        CameraBlend.capture(frame, character, overhead);
        return overhead;
    }

    public static void beginDrawing(Object drawer) {
        CameraDrawing.beginDrawing(drawer);
    }

    public static void endDrawing() {
        CameraDrawing.endDrawing();
    }

    public static boolean centerDrawing(Object drawer) {
        return CameraDrawing.centerDrawing(drawer);
    }

    public static boolean drawTopDown() {
        return CameraDrawing.drawTopDown();
    }

    public static float weatherActive() {
        return CameraDrawing.weatherActive();
    }

    public static float weatherAnchor(int axis) {
        return CameraDrawing.weatherAnchor(axis);
    }

    public static boolean direction(float[] result) {
        return CameraDrawing.direction(result);
    }

    public static boolean position(Object value, float[] result) {
        return CameraDrawing.position(value, result);
    }

    public static boolean frameTopDown(Object value) {
        return CameraDrawing.frameTopDown(value);
    }

    public static float fieldOfView(float normal) {
        return CameraDrawing.fieldOfView(normal);
    }

    public static void roomView(Object value) {
        ViewpointVisibilityAdapter.roomView(value);
    }

    @Patch(className = "zombie.characters.IsoPlayer", methodName = "calculateAimVector", strictMatch = false)
    public static final class ProjectedAimPatch {
        @Patch.OnEnter(skipOn = true)
        public static boolean enter(@Patch.This Object player, @Patch.Argument(0) Object vector) {
            return Pointer.aim(player, vector);
        }

        @Patch.OnExit
        public static void exit(@Patch.Argument(0) Vector2 vector, @Patch.Return(readOnly = false) Vector2 result) {
            if (Bridge.topDownActive()) {
                result = vector;
            }
        }
    }

    @Patch(className = "zombie.characters.IsoPlayer", methodName = "setAngleFromAim", strictMatch = true)
    public static final class MeleeAttackAnglePatch {
        @Patch.OnExit
        public static void exit(@Patch.This zombie.characters.IsoPlayer player) {
            Pointer.alignMeleeAttack(player);
        }
    }

    @Patch(className = "zombie.core.Core", methodName = "doZoomScroll", strictMatch = false)
    public static final class ZoomPatch {
        @Patch.OnEnter(skipOn = true)
        public static boolean enter(@Patch.Argument(0) int player, @Patch.Argument(1) int direction) {
            return Zoom.scroll(player, direction);
        }
    }

    // Mods place world labels and markers with these. Overhead, use the 3D view's projection.
    @Patch(className = "zombie.Lua.LuaManager$GlobalObject", methodName = "isoToScreenX", strictMatch = true)
    public static final class IsoToScreenXPatch {
        @Patch.OnExit
        public static void exit(@Patch.Argument(0) int player, @Patch.Argument(1) float x,
                @Patch.Argument(2) float y, @Patch.Argument(3) float z,
                @Patch.Return(readOnly = false) float result) {
            result = Pointer.isoToScreen(player, x, y, z, false, result);
        }
    }

    @Patch(className = "zombie.Lua.LuaManager$GlobalObject", methodName = "isoToScreenY", strictMatch = true)
    public static final class IsoToScreenYPatch {
        @Patch.OnExit
        public static void exit(@Patch.Argument(0) int player, @Patch.Argument(1) float x,
                @Patch.Argument(2) float y, @Patch.Argument(3) float z,
                @Patch.Return(readOnly = false) float result) {
            result = Pointer.isoToScreen(player, x, y, z, true, result);
        }
    }

    // Vanilla Zoom In / Zoom Out keys reach doZoomScroll through this method. Mark it so ZoomPatch applies them.
    @Patch(className = "zombie.ui.UIManager", methodName = "handleZoomKeys", strictMatch = true)
    public static final class ZoomKeysPatch {
        @Patch.OnEnter
        public static void enter() {
            Zoom.zoomKeys(true);
        }

        @Patch.OnExit(onThrowable = Throwable.class)
        public static void exit() {
            Zoom.zoomKeys(false);
        }
    }

    @Patch(className = "zombie.ui.UIManager", methodName = "update", strictMatch = true)
    public static final class WheelInputDispatchPatch {
        @Patch.OnEnter
        public static void enter() {
            Zoom.beginWheelCycle();
        }

        @Patch.OnExit(onThrowable = Throwable.class)
        public static void exit() {
            Zoom.endWheelCycle();
        }
    }

    @Patch(className = "zombie.ui.UIElement", methodName = "onConsumeMouseWheel", strictMatch = false)
    public static final class WheelUIConsumptionPatch {
        @Patch.OnExit
        public static void exit(@Patch.Return Boolean consumed) {
            if (Boolean.TRUE.equals(consumed)) {
                Zoom.consumeUIWheel();
            }
        }
    }

    @Patch(className = "viewpoint.interact.LootMenu", methodName = "snapshot", strictMatch = false)
    public static final class HoverOnlyPatch {
        @Patch.OnEnter(skipOn = true)
        public static boolean enter(@Patch.Argument(0) Object frame) {
            return MouseInteraction.begin((Frame) frame);
        }
    }

    @Patch(className = "viewpoint.interact.MouseTargets", methodName = "object", strictMatch = false)
    public static final class PreciseWallControlPatch {
        @Patch.OnExit
        public static void exit(@Patch.Return(readOnly = false) zombie.iso.IsoObject result) {
            result = PickTargets.resolve(result);
        }
    }

    // Keep draw() consuming panelDue, but omit the visual panel in overhead mode.
    @Patch(className = "viewpoint.interact.LootPanel", methodName = "render", strictMatch = false)
    public static final class InteractionPanelPatch {
        @Patch.OnEnter(skipOn = true)
        public static boolean enter() {
            return Bridge.hideItemMenu();
        }
    }

    // A hidden menu must not consume keys or execute its selected action.
    @Patch(className = "viewpoint.interact.LootMenu", methodName = "keyDown", strictMatch = false)
    public static final class InteractionKeyPatch {
        @Patch.OnEnter(skipOn = true)
        public static boolean enter() {
            return Bridge.hideItemMenu();
        }

        @Patch.OnExit
        public static void exit(@Patch.Argument(1) boolean original, @Patch.Return(readOnly = false) boolean result) {
            if (Bridge.hideItemMenu()) {
                result = original;
            }
        }
    }

    @Patch(className = "viewpoint.interact.LootMenu", methodName = "mouse", strictMatch = false)
    public static final class InteractionWheelPatch {
        @Patch.OnEnter(skipOn = true)
        public static boolean enter() {
            return Bridge.hideItemMenu();
        }
    }

    // Advice is inlined into the target class. Keep callbacks limited to public helpers.
    // ZombieBuddy strictMatch compares the number of mapped @Argument parameters to
    // the target arity. Return-only and sparse-argument callbacks must use false.
    // These target method names are unique in the supported Viewpoint/game versions.
    @Patch(className = "viewpoint.camera.ThirdPerson", methodName = "poll", strictMatch = false)
    public static final class CyclePatch {
        @Patch.OnEnter(skipOn = true)
        public static boolean enter() {
            return Bridge.handleViewKey();
        }
    }

    @Patch(className = "viewpoint.FP", methodName = "toggle", strictMatch = false)
    public static final class TogglePatch {
        @Patch.OnExit
        public static void exit() {
            Bridge.afterToggle();
        }
    }

    @Patch(className = "viewpoint.FP", methodName = "cursorMode", strictMatch = false)
    public static final class CursorPatch {
        @Patch.OnEnter(skipOn = true)
        public static boolean enter() {
            return Bridge.topDownActive();
        }

        @Patch.OnExit
        public static void exit() {
            Bridge.syncCursor();
        }
    }

    @Patch(className = "viewpoint.input.Look", methodName = "onUpdateMouseCursor", strictMatch = false)
    public static final class MousePatch {
        @Patch.OnEnter
        public static void enter() {
            Bridge.syncCursor();
            Bridge.prepareOrbitInput();
        }

        @Patch.OnExit
        public static void exit() {
            Bridge.finishOrbitInput();
        }
    }

    @Patch(className = "viewpoint.OverWorldDrawer", methodName = "draw", strictMatch = true)
    public static final class OverheadCrosshairPatch {
        @Patch.OnEnter(skipOn = true)
        public static boolean enter() {
            return Bridge.drawTopDown();
        }
    }

    @Patch(className = "viewpoint.input.MouseButtons", methodName = "rightHeld", strictMatch = true)
    public static final class NativeRightButtonPatch {
        @Patch.OnEnter(skipOn = true)
        public static boolean enter(@Patch.Argument(0) boolean original) {
            return Bridge.topDownActive();
        }

        @Patch.OnExit
        public static void exit(@Patch.Argument(0) boolean original, @Patch.Return(readOnly = false) boolean result) {
            // Native mouse state already respects UI capture. Released-cursor
            // overhead aiming must not require Viewpoint's captured FPS mouse.
            if (Bridge.topDownActive()) {
                result = original;
            }
        }
    }

    @Patch(className = "viewpoint.input.Look", methodName = "readBeforeDrawing", strictMatch = false)
    public static final class OrbitSnapshotPatch {
        @Patch.OnEnter(skipOn = true)
        public static boolean enter() {
            return Bridge.topDownActive();
        }
    }

    @Patch(className = "viewpoint.Hooks", methodName = "skipIsoCursor", strictMatch = false)
    public static final class AimCursorDrawPatch {
        @Patch.OnExit
        public static void exit(@Patch.Return(readOnly = false) boolean result) {
            if (Bridge.topDownActive()) {
                result = !Pointer.showNativeAim();
            }
        }
    }

    @Patch(className = "viewpoint.CombatHooks", methodName = "skipIsoReticle", strictMatch = false)
    public static final class AimReticleDrawPatch {
        @Patch.OnEnter(skipOn = true)
        public static boolean enter() {
            return Bridge.topDownActive();
        }

        @Patch.OnExit
        public static void exit(@Patch.Return(readOnly = false) boolean result) {
            if (Bridge.topDownActive()) {
                result = !Pointer.showNativeAim();
            }
        }
    }

    @Patch(className = "viewpoint.gunplay.Gunplay", methodName = "aimsFirearm", strictMatch = false)
    public static final class NativeFirearmRulesPatch {
        @Patch.OnExit
        public static void exit(@Patch.Return(readOnly = false) boolean result) {
            // 0.1.6's gunplay uses a screen-centred FPS ray. Overhead retains
            // the native skeleton picking and hit chance through BallisticsAim.
            if (Bridge.topDownActive()) {
                result = false;
            }
        }
    }

    @Patch(className = "viewpoint.CombatHooks", methodName = "reticleArm", strictMatch = false)
    public static final class NativeReticleArmPatch {
        @Patch.OnEnter(skipOn = true)
        public static boolean enter() {
            return Bridge.topDownActive();
        }

        @Patch.OnExit
        public static void exit(
                @Patch.Argument(0) float red,
                @Patch.Argument(1) float green,
                @Patch.Argument(2) float blue,
                @Patch.Argument(3) float alpha,
                @Patch.Return(readOnly = false) float[] result) {
            // Viewpoint's SpriteRenderer advice always reads all four entries.
            // Skipping its gunplay color calculation must return the native RGBA,
            // not the null return value produced by skipping a reference method.
            if (Bridge.topDownActive()) {
                result = new float[] {red, green, blue, alpha};
            }
        }
    }

    @Patch(className = "zombie.core.opengl.RenderThread", methodName = "isCursorVisible", strictMatch = false)
    public static final class AimHardwareCursorPatch {
        @Patch.OnExit
        public static void exit(@Patch.Return(readOnly = false) boolean result) {
            if (Bridge.improvedAimVisible() || AimCamera.hidePointer()) {
                result = false;
            } else if (Bridge.keepAimCursor()) {
                result = true;
            }
        }
    }

    @Patch(className = "zombie.input.Mouse", methodName = "isCursorVisible", strictMatch = false)
    public static final class AimSoftwareCursorPatch {
        @Patch.OnExit
        public static void exit(@Patch.Return(readOnly = false) boolean result) {
            if (Bridge.improvedAimVisible() || AimCamera.hidePointer()) {
                result = false;
            } else if (Bridge.keepAimCursor()) {
                result = true;
            }
        }
    }

    @Patch(className = "viewpoint.input.Controls", methodName = "reticle", strictMatch = false)
    public static final class NativeReticlePositionPatch {
        @Patch.OnEnter(skipOn = true)
        public static boolean enter() {
            return Bridge.topDownActive();
        }

        @Patch.OnExit
        public static void exit(@Patch.Argument(0) int index, @Patch.Argument(1) int original,
                @Patch.Argument(2) boolean horizontal, @Patch.Return(readOnly = false) int result) {
            if (Bridge.topDownActive()) {
                result = Pointer.nativeReticleCoordinate(index, original, horizontal);
            }
        }
    }

    /**
     * Viewpoint's controller look takes the right stick for first and third person: it turns off the vanilla aiming
     * axis and right-stick precision aim, so aiming needs its extra Aim button. The overhead view has no look to
     * turn, so hand the stick back to vanilla there: pushing it aims, as in the isometric view.
     */
    @Patch(className = "viewpoint.input.PadLook", methodName = "owns", strictMatch = false)
    public static final class PadLookPatch {
        @Patch.OnExit
        public static void exit(@Patch.Return(readOnly = false) boolean result) {
            if (Bridge.topDownActive()) {
                result = false;
            }
        }
    }

    @Patch(className = "viewpoint.input.Controls", methodName = "owns", strictMatch = false)
    public static final class NativeControlsPatch {
        @Patch.OnExit
        public static void exit(@Patch.Return(readOnly = false) boolean result) {
            if (Bridge.topDownActive()) {
                result = false;
            }
        }
    }

    // Stop camera-relative steering at the actual input entry points as well.
    // Native player movement and reticle aiming run before Viewpoint's callbacks.
    @Patch(className = "viewpoint.input.Controls", methodName = "beforeMovement", strictMatch = false)
    public static final class NativeMovementStartPatch {
        @Patch.OnEnter(skipOn = true)
        public static boolean enter() {
            return Bridge.topDownActive();
        }
    }

    @Patch(className = "viewpoint.input.Controls", methodName = "afterMovement", strictMatch = false)
    public static final class NativeMovementEndPatch {
        @Patch.OnEnter(skipOn = true)
        public static boolean enter() {
            return Bridge.topDownActive();
        }
    }

    @Patch(className = "viewpoint.input.Controls", methodName = "moveVector", strictMatch = false)
    public static final class NativeMoveVectorPatch {
        @Patch.OnEnter(skipOn = true)
        public static boolean enter(@Patch.Argument(1) Object vector) {
            return Bridge.nativeMove(vector);
        }
    }

    @Patch(className = "viewpoint.input.Controls", methodName = "rootMotion", strictMatch = false)
    public static final class NativeRootMotionPatch {
        @Patch.OnEnter(skipOn = true)
        public static boolean enter() {
            return Bridge.topDownActive();
        }
    }

    @Patch(className = "viewpoint.input.Controls", methodName = "aim", strictMatch = false)
    public static final class NativeAimPatch {
        @Patch.OnEnter(skipOn = true)
        public static boolean enter(@Patch.Argument(0) Object player) {
            return Bridge.nativeAim(player);
        }
    }

    @Patch(className = "viewpoint.input.Controls", methodName = "lookAngle", strictMatch = false)
    public static final class NativeLookAnglePatch {
        @Patch.OnEnter(skipOn = true)
        public static boolean enter() {
            return Bridge.topDownActive();
        }

        @Patch.OnExit
        public static void exit(@Patch.Argument(1) float original, @Patch.Return(readOnly = false) float result) {
            if (Bridge.topDownActive()) {
                result = original;
            }
        }
    }

    @Patch(className = "viewpoint.camera.ThirdPerson", methodName = "capture", strictMatch = false)
    public static final class CapturePatch {
        @Patch.OnEnter(skipOn = true)
        public static boolean enter(@Patch.Argument(0) Object frame, @Patch.Argument(2) Object player) {
            return Bridge.captureCamera(frame, player);
        }
    }

    @Patch(className = "viewpoint.core.View", methodName = "fovY", strictMatch = false)
    public static final class FovPatch {
        @Patch.OnExit
        public static void exit(@Patch.Return(readOnly = false) float result) {
            result = Bridge.fieldOfView(result);
        }
    }

    @Patch(className = "viewpoint.SceneDrawer", methodName = "drawFrame", strictMatch = false)
    public static final class DrawPatch {
        @Patch.OnEnter
        public static void enter(@Patch.This Object drawer) {
            Bridge.beginDrawing(drawer);
        }

        @Patch.OnExit(onThrowable = Throwable.class)
        public static void exit() {
            Bridge.endDrawing();
            Rc2OrbitInterpolation.end();
        }
    }

    @Patch(className = "viewpoint.SceneDrawer", methodName = "lookAlong", strictMatch = true)
    public static final class CenterViewPatch {
        @Patch.OnEnter(skipOn = true)
        public static boolean enter(@Patch.This Object drawer) {
            return Rc2CameraInterpolation.centerDrawing(drawer);
        }
    }

    @Patch(className = "viewpoint.render.TargetOutline", methodName = "mask", strictMatch = true)
    public static final class TreeOutlineMaskPatch {
        @Patch.OnEnter
        public static void enter(
                @Patch.Argument(0) viewpoint.render.FrameContext frame, @Patch.Argument(1) Object models) {
            TreeClearing.beforeOutline(frame, models);
            LootHighlight.beforeMask(frame);
        }

        @Patch.OnExit(onThrowable = Throwable.class)
        public static void exit(@Patch.Argument(0) viewpoint.render.FrameContext frame) {
            TreeClearing.restoreTargeted(frame);
            LootHighlight.afterMask(frame);
        }
    }

    @Patch(className = "viewpoint.models.ModelCapture", methodName = "capture", strictMatch = false)
    public static final class PlayerOutlinePatch {
        @Patch.OnEnter
        public static void enter(@Patch.Argument(0) Frame frame, @Patch.Argument(2) IsoGameCharacter character) {
            PlayerOutline.begin(frame, character);
        }

        @Patch.OnExit(onThrowable = Throwable.class)
        public static void exit(@Patch.Argument(0) Frame frame, @Patch.Argument(2) IsoGameCharacter character) {
            PlayerOutline.end(frame, character);
        }
    }

    @Patch(className = "viewpoint.render.IrisFrame", methodName = "draw", strictMatch = false)
    public static final class PlayerOutlineIrisDepthPatch {
        @Patch.OnExit
        public static void exit(
                @Patch.Argument(0) Object pipeline, @Patch.Argument(1) viewpoint.render.FrameContext frame) {
            PlayerOutline.iris(pipeline, frame);
            VisionIndicator.iris(pipeline, frame);
        }
    }

    @Patch(className = "viewpoint.render.ModelPass", methodName = "endFrame", strictMatch = true)
    public static final class PlayerOutlineCompositePatch {
        @Patch.OnEnter
        public static void enter(@Patch.This Object models) {
            PlayerOutline.draw(models);
            VisionIndicator.draw();
        }
    }

    @Patch(className = "viewpoint.render.TargetOutline", methodName = "world", strictMatch = true)
    public static final class TreeOutlineWorldPatch {
        @Patch.OnExit
        public static void exit(@Patch.This Object renderer, @Patch.Argument(0) viewpoint.render.FrameContext frame) {
            // OldPoint runs world() again for each extra loot container; draw trees and extras once.
            if (!LootHighlight.drawingExtra()) {
                TreeClearing.afterOutlineWorld(renderer, frame);
                LootHighlight.afterWorld(renderer, frame);
            }
        }
    }

    @Patch(className = "viewpoint.render.PackDraws$Bucket", methodName = "add", strictMatch = true)
    public static final class NearbyTreeMaskPatch {
        @Patch.OnEnter
        public static void enter(
                @Patch.Argument(0) Object model, @Patch.Argument(1) int count, @Patch.Argument(2) int run) {
            TreeClearing.mask(model, run);
            RoofModels.mask(model, run);
        }
    }

    @Patch(className = "viewpoint.render.PackDraws", methodName = "draw", strictMatch = true)
    public static final class RoofModelPassPatch {
        @Patch.OnEnter
        public static void enter(
                @Patch.Argument(0) viewpoint.render.SceneData scene,
                @Patch.Argument(1) viewpoint.platform.GlProgram program) {
            RoofModels.begin(scene, program);
        }

        @Patch.OnExit(onThrowable = Throwable.class)
        public static void exit() {
            RoofModels.end();
        }
    }

    @Patch(className = "viewpoint.input.Camera", methodName = "direction", strictMatch = false)
    public static final class DirectionPatch {
        @Patch.OnEnter(skipOn = true)
        public static boolean enter(@Patch.AllArguments Object[] arguments) {
            return !Rc2HandCamera.active() && Rc2OrbitInterpolation.direction((float[]) arguments[2]);
        }
    }

    @Patch(className = "viewpoint.input.Camera", methodName = "eye", strictMatch = false)
    public static final class EyePatch {
        @Patch.OnEnter(skipOn = true)
        public static boolean enter(@Patch.AllArguments Object[] arguments) {
            return !Rc2HandCamera.active()
                    && Rc2OrbitInterpolation.position(arguments[0], (float[]) arguments[2]);
        }
    }

    @Patch(className = "viewpoint.camera.CameraView", methodName = "place", strictMatch = false)
    public static final class CameraPatch {
        @Patch.OnEnter(skipOn = true)
        public static boolean enter(@Patch.AllArguments Object[] arguments) {
            return Rc2OrbitInterpolation.position(
                    arguments[0], (float[]) arguments[arguments.length - 1]);
        }

        @Patch.OnExit
        public static void exit(@Patch.Argument(0) Object frame, @Patch.Return(readOnly = false) boolean result) {
            if (Bridge.frameTopDown(frame)) {
                result = true;
            }
        }
    }

    @Patch(className = "viewpoint.visibility.Rooms", methodName = "selected", strictMatch = true)
    public static final class RoomSelectionPatch {
        @Patch.OnExit
        public static void exit() {
            Interior.roomCulling();
        }
    }

    @Patch(className = "viewpoint.iris.IrisAssembler", methodName = "fragment", strictMatch = false)
    public static final class EclipseFarAlbedoPatch {
        @Patch.OnExit
        public static void exit(
                @Patch.Argument(0) viewpoint.iris.IrisTransform.Stage stage,
                @Patch.Argument(2) Object kind,
                @Patch.Return(readOnly = false) String source) {
            source = EclipseAlbedo.restore(stage, kind, source);
            source = EclipseLightmap.restore(stage, kind, source);
            source = NearGeometry.shader(kind, source);
        }
    }

    @Patch(className = "viewpoint.platform.Shaders", methodName = "read", strictMatch = false)
    public static final class InteriorShaderPatch {
        @Patch.OnEnter(skipOn = true)
        public static boolean enter(@Patch.Argument(0) String path) {
            return PlayerOutline.shader(path, null) != null || VisionIndicator.shader(path, null) != null;
        }

        @Patch.OnExit
        public static void exit(@Patch.Argument(0) String path, @Patch.Return(readOnly = false) String source) {
            source = PlayerOutline.shader(path, source);
            source = VisionIndicator.shader(path, source);
            source = VisionShade.shader(path, source);
            source = SearchShade.shader(path, source);
            source = OpeningSource.library(path, source);
            source = TreeCards.library(path, source);
            source = Interior.shader(path, source);
            source = EclipseLightmap.library(path, source);
            source = NearGeometry.library(path, source);
            source = OverheadWeather.library(path, source);
            source = OverheadGrass.shader(path, source);
        }
    }

    @Patch(className = "viewpoint.platform.GlProgram", methodName = "use", strictMatch = false)
    public static final class InteriorProgramPatch {
        @Patch.OnExit
        public static void exit(@Patch.This Object program) {
            Interior.uniforms(program);
            OverheadWeather.uniforms(program);
            VisionShade.uniforms(program);
            SearchShade.uniforms(program);
        }
    }

    @Patch(className = "viewpoint.render.Meshes", methodName = "bindPage", strictMatch = false)
    public static final class CutawayAtlasIdentityPatch {
        @Patch.OnExit
        public static void exit(@Patch.AllArguments Object[] arguments) {
            OpeningFade.atlasBound(arguments);
        }
    }

    @Patch(className = "viewpoint.render.IrisGeometry", methodName = "begin", strictMatch = false)
    public static final class InteriorIrisPatch {
        @Patch.OnExit
        public static void exit(
                @Patch.Argument(1) Object program, @Patch.Argument(6) Object frame, @Patch.Argument(7) boolean shadow) {
            Interior.irisUniforms(program, frame, shadow);
        }
    }

    @Patch(className = "viewpoint.visibility.Rooms", methodName = "hides", strictMatch = false)
    public static final class InteriorUpperModelsPatch {
        @Patch.OnExit
        public static void exit(
                @Patch.Argument(0) float x,
                @Patch.Argument(1) float y,
                @Patch.Argument(2) float x2,
                @Patch.Argument(3) float y2,
                @Patch.Argument(4) int floor,
                @Patch.Return(readOnly = false) boolean result) {
            if (Interior.hideModel(x, y, x2, y2, floor)) {
                result = true;
            }
        }
    }
}
