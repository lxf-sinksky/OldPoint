package oldpoint.viewpoint;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.Field;
import java.security.ProtectionDomain;
import net.bytebuddy.jar.asm.ClassReader;
import net.bytebuddy.jar.asm.ClassVisitor;
import net.bytebuddy.jar.asm.ClassWriter;
import net.bytebuddy.jar.asm.MethodVisitor;
import net.bytebuddy.jar.asm.Opcodes;
import net.bytebuddy.jar.asm.Type;
import sun.misc.Unsafe;
import viewpoint.core.Frame;
import viewpoint.core.View;
import viewpoint.platform.GlProgram;
import viewpoint.render.FrameContext;
import viewpoint.render.WorldRenderer;
import zombie.characters.IsoPlayer;
import zombie.characters.Moodles.Moodles;
import zombie.characters.Stats;
import zombie.iso.IsoGridSquare;
import zombie.iso.LightingJNI;
import zombie.iso.weather.ClimateManager;
import zombie.scripting.objects.CharacterTrait;
import zombie.vehicles.BaseVehicle;

public final class VisionHeadingTest {
    private static final String LIGHTING = "zombie/iso/LightingJNI";
    private static final String SHADE = "oldpoint/viewpoint/VisionShade";
    private static final String PROGRAM = "viewpoint/platform/GlProgram";
    private static final String GAMEPAD = "oldpoint/viewpoint/GamepadAim";
    private static final boolean[] physicalButtons = new boolean[17];
    private static zombie.input.JoypadAxis1d heldAxis;
    private static zombie.input.JoypadButton heldButton;
    private static boolean nativeLookHeld;
    private static float stickLength = 1;
    private static double nativeHeading;
    private static float nativeCone;
    private static float shadeMode;
    private static float shadeHeading;
    private static float shadeHalfAngle;

    public static void premain(String options, Instrumentation instrumentation) {
        instrumentation.addTransformer(new ClassFileTransformer() {
            @Override
            public byte[] transform(ClassLoader loader, String type, Class<?> existingClass,
                    ProtectionDomain domain, byte[] bytes) {
                boolean lighting = LIGHTING.equals(type);
                boolean gamepad = GAMEPAD.equals(type);
                boolean nativeBinding = type.equals("zombie/characters/CharacterJoypadButtonBinding$Axis1dMinMaxBinding")
                        || type.equals("zombie/characters/CharacterJoypadButtonBinding$Axis2dMinMaxBinding")
                        || type.equals("zombie/characters/CharacterJoypadButtonBinding$JoypadButtonBinding");
                if (!lighting && !gamepad && !nativeBinding && !SHADE.equals(type)) {
                    return null;
                }
                ClassReader reader = new ClassReader(bytes);
                ClassWriter writer = new ClassWriter(reader, 0);
                reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
                    @Override
                    public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                            String[] exceptions) {
                        MethodVisitor method = super.visitMethod(access, name, descriptor, signature, exceptions);
                        String target = lighting ? "updatePlayer" : gamepad ? "distanceAimHeld"
                                : nativeBinding ? "isDown" : "uniforms";
                        if (!name.equals(target)) {
                            return method;
                        }
                        return new MethodVisitor(Opcodes.ASM9, method) {
                            @Override
                            public void visitMethodInsn(int opcode, String owner, String name, String descriptor,
                                    boolean isInterface) {
                                if (nativeBinding && (owner.equals("zombie/input/JoypadAxis1d")
                                        || owner.equals("zombie/input/JoypadAxis2d")
                                        || owner.equals("zombie/input/JoypadButton"))) {
                                    opcode = Opcodes.INVOKESTATIC;
                                    descriptor = "(L" + owner + ";" + descriptor.substring(1);
                                    owner = Type.getInternalName(VisionHeadingTest.class);
                                } else if (gamepad && owner.equals("viewpoint/platform/PadInput") && name.equals("sample")) {
                                    owner = Type.getInternalName(VisionHeadingTest.class);
                                } else if (gamepad && owner.equals("zombie/input/JoypadManager") && name.equals("isRBPressed")) {
                                    opcode = Opcodes.INVOKESTATIC;
                                    descriptor = "(L" + owner + ";" + descriptor.substring(1);
                                    owner = Type.getInternalName(VisionHeadingTest.class);
                                } else if (lighting && owner.equals(LIGHTING) && name.equals("playerSet")) {
                                    owner = Type.getInternalName(VisionHeadingTest.class);
                                } else if (!lighting && owner.equals(PROGRAM)
                                        && (name.equals("has") || name.equals("set"))) {
                                    opcode = Opcodes.INVOKESTATIC;
                                    owner = Type.getInternalName(VisionHeadingTest.class);
                                    descriptor = "(L" + PROGRAM + ";" + descriptor.substring(1);
                                }
                                super.visitMethodInsn(opcode, owner, name, descriptor, isInterface);
                            }
                        };
                    }
                }, 0);
                return writer.toByteArray();
            }
        });
    }

    public static void sample(int controller, boolean[] out) {
        if (controller != 0) {
            throw new AssertionError("Wrong controller sampled");
        }
        System.arraycopy(physicalButtons, 0, out, 0, physicalButtons.length);
    }

    public static float getValue(zombie.input.JoypadAxis1d axis, int controller) {
        if (controller != 0) {
            throw new AssertionError("Wrong native controller sampled");
        }
        return axis == heldAxis ? 1 : -1;
    }

    public static boolean isDown(zombie.input.JoypadButton button, int controller) {
        if (controller != 0) {
            throw new AssertionError("Wrong native controller sampled");
        }
        return button == heldButton;
    }

    public static boolean isRBPressed(zombie.input.JoypadManager manager, int controller) {
        if (controller != 0) {
            throw new AssertionError("Wrong native look controller sampled");
        }
        return nativeLookHeld;
    }

    public static float getLength(zombie.input.JoypadAxis2d axis, int controller) {
        if (controller != 0 || axis != zombie.input.JoypadAxis2d.RightStick) {
            throw new AssertionError("Wrong original-preset aiming stick sampled");
        }
        return stickLength;
    }

    public static void playerSet(float worldX, float worldY, float worldZ, float lookX, float lookY,
            boolean flag, boolean reanimated, boolean ghost, boolean shortSighted, float fatigue, float range,
            float cone) {
        nativeHeading = Math.atan2(lookY, lookX);
        nativeCone = cone;
    }

    public static boolean has(GlProgram program, String uniform) {
        return uniform.equals("uOPVisionMode");
    }

    public static void set(GlProgram program, String uniform, float value) {
        if (uniform.equals("uOPVisionMode")) {
            shadeMode = value;
        }
    }

    public static void set(GlProgram program, String uniform, float heading, float halfAngle) {
        if (uniform.equals("uOPVisionHeading")) {
            shadeHeading = heading;
            shadeHalfAngle = halfAngle;
        }
    }

    public static void set(GlProgram program, String uniform, float x, float y, float z) {}

    public static void set(GlProgram program, String uniform, float x, float y, float z, float fourth) {}

    public static void main(String[] args) throws Exception {
        Unsafe allocator = (Unsafe) field(Unsafe.class, "theUnsafe").get(null);
        TestPlayer player = (TestPlayer) allocator.allocateInstance(TestPlayer.class);
        player.controller = true;
        player.stats = new Stats();
        player.moodles = new Moodles(player);
        player.vehicle = (BaseVehicle) allocator.allocateInstance(BaseVehicle.class);
        BaseVehicle.Passenger driver = new BaseVehicle.Passenger();
        field(BaseVehicle.Passenger.class, "character").set(driver, player);
        Field seats = field(BaseVehicle.class, "passengers");
        Field speed = field(BaseVehicle.class, "jniSpeed");
        seats.set(player.vehicle, new BaseVehicle.Passenger[] {driver});
        speed.setFloat(player.vehicle, -10.0f);

        IsoPlayer.setInstance(player);
        IsoPlayer.players[0] = player;
        ClimateManager.getInstance().setDayLightStrength(1.0f);
        View.enabled = true;
        field(CameraController.class, "topDown").setBoolean(null, true);
        verifyGamepadReach(player);
        verifyHeldAim(player);
        verifyControllerMenu(player);
        verifyControllerCamera(player);
        VisionSystem.configure(true, 0);

        Frame frame = new Frame();
        FrameContext context = (FrameContext) field(WorldRenderer.class, "frame").get(null);
        context.scene = frame.scene;
        for (int tick = 0; tick < 32; tick++) {
            LightingJNI.updatePlayer(0);
        }
        if (args.length > 0 && args[0].equals("forward")) {
            speed.setFloat(player.vehicle, 10.0f);
            assertShadeMatchesNative("driver moving forward", frame, player, VisionShade.DARKEN);
            return;
        }
        assertShadeMatchesNative("driver reversing without manual look", frame, player, VisionShade.DARKEN);
        assertShadeMatchesNative("driver reversing with tint", frame, player, VisionShade.GRADE);
        player.aiming = true;
        assertShadeMatchesNative("driver reversing while aiming", frame, player, VisionShade.DARKEN);
        player.aiming = false;
        player.looking = true;
        assertShadeMatchesNative("driver reversing while looking manually", frame, player, VisionShade.DARKEN);
        player.looking = false;
        speed.setFloat(player.vehicle, -1.0f);
        assertShadeMatchesNative("driver at the reverse speed threshold", frame, player, VisionShade.DARKEN);
        speed.setFloat(player.vehicle, 10.0f);
        assertShadeMatchesNative("driver moving forward", frame, player, VisionShade.DARKEN);
        speed.setFloat(player.vehicle, -10.0f);
        seats.set(player.vehicle, new BaseVehicle.Passenger[] {null, driver});
        assertShadeMatchesNative("passenger in a reversing car", frame, player, VisionShade.DARKEN);
        System.out.println("PASS outside-field-of-view shading matches native lighting in seven driving scenarios");
    }

    private static void verifyControllerCamera(TestPlayer player) throws Exception {
        BaseVehicle savedVehicle = player.vehicle;
        Field topDown = field(CameraController.class, "topDown");
        Field fixed = field(CameraController.class, "nativeFixedView");
        Field orbit = field(CameraController.class, "orbitYaw");
        float savedYaw = orbit.getFloat(null);
        try {
            player.vehicle = null;
            Bridge.setControllerCameraPanel(true);
            if (!Bridge.controllerCameraPanelActive() || !Bridge.hideItemMenu()) {
                throw new AssertionError("Held L3 must own input and hide the loot menu");
            }
            if (GamepadAim.cursor(player, 1920, 1080, new zombie.iso.Vector2(), true)) {
                throw new AssertionError("L3 camera stick must not move the aim cursor");
            }
            player.controller = false;
            if (Bridge.controllerCameraPanelActive()) {
                throw new AssertionError("L3 panel must not affect keyboard input");
            }
            player.controller = true;
            topDown.setBoolean(null, false);
            if (Bridge.controllerCameraPanelActive()) {
                throw new AssertionError("L3 panel must not affect other camera modes");
            }
            topDown.setBoolean(null, true);
            Zoom.configure(30, 320, true, 50);
            for (int expected : new int[] {80, 130, 180, 230, 280, 320, 320}) {
                Zoom.controllerAdjust(1, .016, true);
                if (Math.abs(Zoom.renderedFactor() * 100 - expected) > .01) {
                    throw new AssertionError("L3 stepped zoom must respect configured range");
                }
            }
            for (int i = 0; i < 10; i++) {
                Zoom.controllerAdjust(-1, .016, true);
            }
            if (Math.abs(Zoom.renderedFactor() * 100 - 30) > .01) {
                throw new AssertionError("L3 zoom-in must stop at minimum");
            }
            fixed.setBoolean(null, false);
            CameraController.controllerOrbit(1, .1);
            if (orbit.getFloat(null) == savedYaw) {
                throw new AssertionError("L3 horizontal input must orbit");
            }
            fixed.setBoolean(null, true);
            float fixedYaw = orbit.getFloat(null);
            CameraController.controllerOrbit(-1, .1);
            if (orbit.getFloat(null) != fixedYaw) {
                throw new AssertionError("Fixed-view mode must prevent orbit");
            }
        } finally {
            Bridge.setControllerCameraPanel(false);
            player.controller = true;
            player.vehicle = savedVehicle;
            fixed.setBoolean(null, false);
            orbit.setFloat(null, savedYaw);
            viewpoint.input.Look.yaw = savedYaw;
            topDown.setBoolean(null, true);
            Zoom.configure(88, 600, false, 50);
        }
        System.out.println("PASS: L3 controller/overhead gate, input ownership, zoom limits and fixed-view orbit guard");
    }

    private static void assertShadeMatchesNative(String scenario, Frame frame, IsoPlayer player, int mode) {
        nativeHeading = Double.NaN;
        LightingJNI.updatePlayer(0);
        if (!Double.isFinite(nativeHeading)) {
            throw new AssertionError("No direction reached native lighting: " + scenario);
        }
        VisionSystem.coneResult(player, nativeCone, nativeCone);
        VisionSystem.capture(frame, player);
        shadeMode = Float.NaN;
        shadeHeading = Float.NaN;
        shadeHalfAngle = Float.NaN;
        VisionShade.configure(mode, 100);
        VisionShade.uniforms(null);
        if (shadeMode != mode) {
            throw new AssertionError("Outside-field-of-view shading was not enabled: " + scenario);
        }
        double delta = Math.toDegrees(Math.IEEEremainder(shadeHeading - nativeHeading, 2 * Math.PI));
        if (!(Math.abs(delta) < 0.01)) {
            throw new AssertionError(scenario + ": shade differs from native heading by " + delta + " degrees");
        }
        double expectedHalfAngle = Math.toRadians(90 * (1 + nativeCone));
        if (!(Math.abs(shadeHalfAngle - expectedHalfAngle) < 0.0001)) {
            throw new AssertionError("Outside-field-of-view shading changed the native aperture: " + scenario);
        }
        VisionSystem.Visual guide = VisionSystem.indicatorState(frame.scene);
        if (guide == null || !(Math.abs(guide.heading() - player.getLookAngleRadians()) < 0.0001)) {
            throw new AssertionError("The separate vision guide no longer follows the character: " + scenario);
        }
        System.out.println("PASS outside shading: " + scenario);
    }

    private static Field field(Class<?> type, String name) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void verifyGamepadReach(TestPlayer player) throws Exception {
        Frame frame = new Frame();
        frame.scene.projection.setPerspective(Layout.FOV, 16f / 9f, 0.05f, 400f);
        Pointer.snapshot(frame, 0, 100, 100, 0, 0, 0, 1920, 1080, 0);
        GamepadAim aim = (GamepadAim) field(GamepadAim.class, "local").get(null);
        var cursor = new zombie.iso.Vector2();
        // Exercise the real game's binding implementations, replacing only device reads.
        // Reproduce game aim on the mapped right trigger (RB in the user's config), VP aim on LT.
        var input = viewpoint.platform.PadInput.class;
        boolean[] down = (boolean[]) field(input, "down").get(null);
        boolean[] savedDown = down.clone();
        boolean savedActive = field(input, "buttonsActive").getBoolean(null);
        field(input, "buttonsActive").setBoolean(null, false);
        java.util.Arrays.fill(down, false);
        int aimButton = viewpoint.platform.PadBinds.AIM.chord().button();
        var precision = zombie.characters.CharacterJoypadButtonBinding.PrecisionAim;
        Field binding = field(precision.getClass(), "binding");
        Object savedBinding = binding.get(precision);
        player.precision = true;
        long time = 1_000_000_000L;
        try {
            for (int mapping = 0; mapping < 4; mapping++) {
                if (mapping == 0 || mapping == 3) {
                    precision.setDefault();
                } else if (mapping == 1) {
                    precision.setBinding(zombie.input.JoypadButton.LeftBump);
                } else {
                    // Exact assignment from vanilla gamepadBinding.presets.Original.
                    precision.setBinding(zombie.input.JoypadAxis2d.RightStick, .01f, 2f);
                }
                for (boolean held : new boolean[] {false, true, true, false, false}) {
                    // Deliberately disagree: VP's independent aim button must NOT drive overhead reach.
                    physicalButtons[aimButton] = !held;
                    heldAxis = held && mapping == 0 ? zombie.input.JoypadAxis1d.RightTrigger : null;
                    heldButton = held && mapping == 1 ? zombie.input.JoypadButton.LeftBump : null;
                    nativeLookHeld = held && (mapping == 2 || mapping == 3);
                    if (mapping == 2 && !precision.isDown(0)) {
                        throw new AssertionError("Original preset precision aim must remain down with the stick pushed");
                    }
                    if (viewpoint.platform.PadBinds.AIM.held()) {
                        throw new AssertionError("Test must reproduce stale VP input cache");
                    }
                    for (int i = 0; i < 8; i++) {
                        float x = (float) Math.cos(i * Math.PI / 4);
                        float y = (float) Math.sin(i * Math.PI / 4);
                        for (int tick = 0; tick < (held ? 400 : 1); tick++) {
                            time += 10_000_000L;
                            if (!aim.resolveStick(player, 1920, 1080, cursor, true, x, y, false, time)) {
                                throw new AssertionError("No stick cursor");
                            }
                        }
                        if (held) {
                            double edge = Math.min(Math.min(cursor.x, 1920 - cursor.x), Math.min(cursor.y, 1080 - cursor.y));
                            var ground = new zombie.iso.Vector2();
                            if (!Pointer.ground(player.getZ(), cursor.x, cursor.y, ground)) {
                                throw new AssertionError("Precision aim did not resolve to ground");
                            }
                            double reach = Math.hypot(ground.x - player.getX(), ground.y - player.getY());
                            if (reach > 24.003 || (Math.abs(edge - 32) > 0.02 && reach < 23.99)) {
                                throw new AssertionError("Unexpected range after sustained stick input: " + reach);
                            }
                        } else if (!Pointer.ground(player.getZ(), cursor.x, cursor.y, cursor)
                                || Math.abs(Math.hypot(cursor.x - player.getX(), cursor.y - player.getY()) - 1.5) > 0.002) {
                            throw new AssertionError("Released aim is not centred on the player");
                        }
                    }
                    if (held) {
                        float beforeX = cursor.x, beforeY = cursor.y;
                        var beforePan = new zombie.iso.Vector2();
                        GamepadAim.cameraPan(beforePan);
                        time += 10_000_000L;
                        if (!aim.resolveStick(player, 1920, 1080, cursor, false, 0, 0, false, time)) {
                            throw new AssertionError("Neutral stick dropped the shot cursor to vanilla");
                        }
                        var afterPan = new zombie.iso.Vector2();
                        GamepadAim.cameraPan(afterPan);
                        if (beforePan.getLength() < 0.01 || beforePan.x != afterPan.x || beforePan.y != afterPan.y) {
                            throw new AssertionError("Neutral stick must retain distant camera pan");
                        }
                        if (Math.abs(cursor.x - beforeX) > 0.01 || Math.abs(cursor.y - beforeY) > 0.01) {
                            throw new AssertionError("Neutral stick must hold the cursor at its last position");
                        }
                    }
                }
            }
            // Like vanilla getAimingMode, held precision aim keeps the melee and unarmed cursor on the near ring.
            player.melee = true;
            precision.setDefault();
            heldAxis = zombie.input.JoypadAxis1d.RightTrigger;
            for (int i = 0; i < 8; i++) {
                float x = (float) Math.cos(i * Math.PI / 4);
                float y = (float) Math.sin(i * Math.PI / 4);
                for (int tick = 0; tick < 400; tick++) {
                    time += 10_000_000L;
                    if (!aim.resolveStick(player, 1920, 1080, cursor, true, x, y, false, time)) {
                        throw new AssertionError("No melee stick cursor");
                    }
                }
                if (!Pointer.ground(player.getZ(), cursor.x, cursor.y, cursor)
                        || Math.abs(Math.hypot(cursor.x - player.getX(), cursor.y - player.getY()) - 1.5) > 0.002) {
                    throw new AssertionError("Melee precision aim left the near ring");
                }
            }
            // The look button with an R3 press pans the camera but neither locks a zombie nor frees the melee cursor.
            heldAxis = null;
            nativeLookHeld = true;
            GamepadAim.allowLock = true;
            for (int tick = 0; tick < 400; tick++) {
                time += 10_000_000L;
                if (!aim.resolveStick(player, 1920, 1080, cursor, true, 1, 0, tick % 2 == 0, time)) {
                    throw new AssertionError("No melee look cursor");
                }
            }
            if (field(GamepadAim.class, "manual").get(aim) != null) {
                throw new AssertionError("R3 locked a target with a melee weapon");
            }
            if (!Pointer.ground(player.getZ(), cursor.x, cursor.y, cursor)
                    || Math.abs(Math.hypot(cursor.x - player.getX(), cursor.y - player.getY()) - 1.5) > 0.002) {
                throw new AssertionError("Melee look button left the near ring");
            }
        } finally {
            GamepadAim.allowLock = false;
            player.melee = false;
            binding.set(precision, savedBinding);
            heldAxis = null;
            heldButton = null;
            nativeLookHeld = false;
            System.arraycopy(savedDown, 0, down, 0, down.length);
            java.util.Arrays.fill(physicalButtons, false);
            field(input, "buttonsActive").setBoolean(null, savedActive);
            player.precision = false;
        }
        System.out.println("PASS: Default, remapped button and Original stick-aim presets retain near ring on release and far reach on hold; melee stays near");
    }

    private static void verifyHeldAim(TestPlayer player) throws Exception {
        var precision = zombie.characters.CharacterJoypadButtonBinding.PrecisionAim;
        var aim = zombie.characters.CharacterJoypadButtonBinding.Aim;
        Field binding = field(precision.getClass(), "binding");
        Object savedPrecision = binding.get(precision), savedAim = binding.get(aim);
        BaseVehicle savedVehicle = player.vehicle;
        var input = new TestInput();
        player.input = input;
        input.setJoypadBind(0);
        player.vehicle = null;
        try {
            aim.setBinding(zombie.input.JoypadAxis2d.RightStick, .1f);
            for (int mapping = 0; mapping < 4; mapping++) {
                if (mapping == 0) {
                    precision.setBinding(zombie.input.JoypadAxis2d.RightStick, .01f, 2f);
                } else if (mapping == 1) {
                    precision.setBinding(zombie.input.JoypadButton.LeftBump);
                } else {
                    precision.setDefault();
                }
                stickLength = 0;
                nativeLookHeld = mapping == 0 || mapping == 3;
                heldButton = mapping == 1 ? zombie.input.JoypadButton.LeftBump : null;
                heldAxis = mapping == 2 ? zombie.input.JoypadAxis1d.RightTrigger : null;
                for (int frame = 0; frame < 300; frame++) {
                    if (!input.isAnyAimKeyDown()) {
                        throw new AssertionError("Held mapped aim cancelled at neutral stick: " + mapping);
                    }
                }
                nativeLookHeld = false;
                heldButton = null;
                heldAxis = null;
                if (input.isAnyAimKeyDown()) {
                    throw new AssertionError("Aim remained latched after physical release");
                }
            }
            precision.setBinding(zombie.input.JoypadAxis2d.RightStick, .01f, 2f);
            nativeLookHeld = true;
            input.setJoypadIgnoreAim(true);
            assertNoHeldAim(input, "UI ignores aim");
            input.setJoypadIgnoreAim(false);
            input.setJoypadIgnoreAimUntilCentered(true);
            assertNoHeldAim(input, "UI waiting for neutral");
            input.setJoypadIgnoreAimUntilCentered(false);
            input.setJoypadButtonsActive(false);
            assertNoHeldAim(input, "UI owns buttons");
            input.setJoypadButtonsActive(true);
            input.setIgnoreAimingInput(true);
            assertNoHeldAim(input, "game ignores aiming input");
            input.setIgnoreAimingInput(false);
            Bridge.setControllerCameraPanel(true);
            assertNoHeldAim(input, "L3 owns camera");
            Bridge.setControllerCameraPanel(false);
            field(CameraController.class, "topDown").setBoolean(null, false);
            assertNoHeldAim(input, "another camera mode");
            field(CameraController.class, "topDown").setBoolean(null, true);
            player.vehicle = savedVehicle;
            assertNoHeldAim(input, "vehicle must keep native posture");
            player.vehicle = null;
            player.controller = false;
            assertNoHeldAim(input, "keyboard player");
            player.controller = true;
            if (HeldControllerAim.resolve(new TestInput(), false)) {
                throw new AssertionError("Another character's input was modified");
            }
        } finally {
            binding.set(precision, savedPrecision);
            binding.set(aim, savedAim);
            stickLength = 1;
            nativeLookHeld = false;
            heldButton = null;
            heldAxis = null;
            player.vehicle = savedVehicle;
            player.controller = true;
            player.input = null;
            Bridge.setControllerCameraPanel(false);
            field(CameraController.class, "topDown").setBoolean(null, true);
        }
        System.out.println("PASS: held aim survives neutral stick, releases immediately, respects UI/camera/vehicle gates");
    }

    private static void assertNoHeldAim(TestInput input, String scenario) {
        if (input.isAnyAimKeyDown()) {
            throw new AssertionError("Held aim escaped its scope: " + scenario);
        }
    }

    private static final class TestInput extends zombie.characters.component.CharacterInputComponent {
        @Override public zombie.characters.CharacterInputMode getInputMode() {
            return zombie.characters.CharacterInputMode.GAMEPAD;
        }
        @Override public boolean isJoypadAimingAxisApplied() { return false; }
        @Override public boolean isAimKeyDownInternal() {
            return HeldControllerAim.resolve(this, super.isAimKeyDownInternal());
        }
    }

    private static void verifyControllerMenu(TestPlayer player) throws Exception {
        IsoPlayer previous = IsoPlayer.players[0];
        IsoPlayer.players[0] = player;
        Class<?> menu = Class.forName("viewpoint.interact.LootMenu");
        Field shown = field(menu, "shown");
        boolean previousShown = shown.getBoolean(null);
        shown.setBoolean(null, true);
        try {
            Bridge.setItemMenuEnabled(true);
            if (!Bridge.controllerItemMenuShown()) {
                throw new AssertionError("Controller panel must suppress prompts when native menu is shown");
            }
            Class<?> panel = Class.forName("viewpoint.interact.LootPanel");
            var offset = (viewpoint.platform.LiveSettings.Number) field(panel, "OFFSET_X").get(null);
            float saved = offset.get();
            ControllerItemMenu.beginPanel();
            if (ControllerItemMenu.screenSize(1920, true) != 1888
                    || ControllerItemMenu.offset(offset, saved) != 1
                    || ControllerItemMenu.offset(new Object(), 0.25f) != 0.25f
                    || offset.get() != saved) {
                throw new AssertionError("Panel placement must be scoped and must not mutate settings");
            }
            if (ControllerItemMenu.layoutHeight(1080, 180) - 180 != Math.round(1080 * 0.74f)
                    || ControllerItemMenu.layoutHeight(1080, 600) != 1016) {
                throw new AssertionError("Short menu must align to prompts, long menu must remain inside bottom margin");
            }
            Class<?> style = Class.forName("viewpoint.interact.MenuStyle");
            Field line = field(style, "line"), zoom = field(style, "zoom"), unit = field(style, "unit");
            int oldLine = line.getInt(null);
            float oldZoom = zoom.getFloat(null), oldUnit = unit.getFloat(null);
            ControllerItemMenu.enlarge();
            if (line.getInt(null) != Math.round(oldLine * 1.5f)
                    || zoom.getFloat(null) != oldZoom * 1.5f || unit.getFloat(null) != oldUnit * 1.5f) {
                throw new AssertionError("Controller panel words and spacing must grow together by 50 percent");
            }
            ControllerItemMenu.endPanel();
            if (line.getInt(null) != oldLine || zoom.getFloat(null) != oldZoom || unit.getFloat(null) != oldUnit) {
                throw new AssertionError("Menu scaling leaked into other VP panels");
            }
            if (ControllerItemMenu.screenSize(1920, true) != 1920
                    || ControllerItemMenu.offset(offset, saved) != saved) {
                throw new AssertionError("Panel placement leaked outside native menu drawing");
            }
            shown.setBoolean(null, false);
            if (Bridge.controllerItemMenuShown()) {
                throw new AssertionError("Prompts must return after the native menu closes");
            }
            player.controller = false;
            if (Bridge.controllerItemMenuActive()) {
                throw new AssertionError("Keyboard/mouse must keep native mouse targeting");
            }
            player.controller = true;
            field(CameraController.class, "topDown").setBoolean(null, false);
            if (Bridge.controllerItemMenuActive()) {
                throw new AssertionError("First/third person must retain native menu behavior");
            }
            field(CameraController.class, "topDown").setBoolean(null, true);
            Bridge.setItemMenuEnabled(false);
            if (Bridge.controllerItemMenuActive()) {
                throw new AssertionError("Disabled item menu must not activate controller targeting");
            }
            Bridge.setItemMenuEnabled(true);
            verifyControllerGrouping(player);
        } finally {
            ControllerItemMenu.endPanel();
            field(CameraController.class, "topDown").setBoolean(null, true);
            Bridge.setItemMenuEnabled(false);
            player.controller = true;
            shown.setBoolean(null, previousShown);
            IsoPlayer.players[0] = previous;
        }
        System.out.println("PASS: controller menu gate, prompt handoff and temporary panel placement");
    }

    @SuppressWarnings("unchecked")
    private static void verifyControllerGrouping(TestPlayer player) throws Exception {
        Unsafe allocator = (Unsafe) field(Unsafe.class, "theUnsafe").get(null);
        IsoGridSquare at = (IsoGridSquare) allocator.allocateInstance(IsoGridSquare.class);
        IsoGridSquare elsewhere = (IsoGridSquare) allocator.allocateInstance(IsoGridSquare.class);
        player.currentSquare = at;
        Class<?> target = Class.forName("viewpoint.interact.LootTargets$Target");
        var constructor = target.getDeclaredConstructor();
        constructor.setAccessible(true);
        var found = (java.util.List<Object>) field(Class.forName("viewpoint.interact.LootTargets"), "found").get(null);
        java.util.List<Object> previous = new java.util.ArrayList<>(found);
        found.clear();
        try {
            Object[] fixtures = new Object[4];
            for (int i = 0; i < fixtures.length; i++) {
                Object value = constructor.newInstance();
                var object = (zombie.iso.IsoObject) allocator.allocateInstance(zombie.iso.IsoObject.class);
                object.setSquare(i == 2 ? elsewhere : at);
                field(target, "kind").setInt(value, 2);
                field(target, "square").set(value, object.getSquare());
                field(target, "object").set(value, object);
                field(target, "locked").setBoolean(value, i == 3);
                var containers = (java.util.List<Object>) field(target, "containers").get(value);
                containers.add(allocator.allocateInstance(zombie.inventory.ItemContainer.class));
                fixtures[i] = value;
                found.add(value);
            }
            ControllerLootGroup.combine(fixtures[0]);
            var containers = (java.util.List<Object>) field(target, "containers").get(fixtures[0]);
            var object = (zombie.iso.IsoObject) field(target, "object").get(fixtures[0]);
            if (containers.size() != 2 || ControllerLootGroup.objects(object).size() != 2) {
                throw new AssertionError("Include same-square upper/lower containers, exclude other squares and locks");
            }
            ControllerLootGroup.combine(fixtures[0]);
            if (containers.size() != 2) {
                throw new AssertionError("Repeated grouping duplicated containers");
            }
            player.controller = false;
            if (!ControllerLootGroup.objects(object).isEmpty()) {
                throw new AssertionError("Keyboard input must never use square grouping");
            }
            if (ControllerLootGroup.same(fixtures[0], fixtures[0], true)
                    || !ControllerLootGroup.same(fixtures[0], fixtures[0], true)) {
                throw new AssertionError("Returning to mouse must invalidate the cached grouped target exactly once");
            }
        } finally {
            player.controller = true;
            player.currentSquare = null;
            ControllerLootGroup.combine(null);
            found.clear();
            found.addAll(previous);
        }
        System.out.println("PASS: same-square controller grouping, duplicate suppression and locked/other-square isolation");
    }

    private static final class TestPlayer extends IsoPlayer {
        zombie.characters.component.CharacterInputComponent input;
        @Override public zombie.characters.component.CharacterInputComponent getCharacterInputComponent() {
            return input;
        }
        boolean controller = true;
        @Override public zombie.characters.CharacterInputMode getInputMode() {
            return controller ? zombie.characters.CharacterInputMode.GAMEPAD : zombie.characters.CharacterInputMode.KEYBOARD;
        }
        @Override public boolean isLocalPlayer() { return true; }
        @Override public float getForwardDirectionX() { return 1; }
        @Override public float getForwardDirectionY() { return 0; }
        boolean precision;
        @Override public boolean isPrecisionAimKeyDown() { return precision; }
        // Allocated without constructors, so the default must be false: a ranged weapon unless melee is set.
        boolean melee;
        @Override public boolean isRangedWeaponEquipped() { return !melee; }
        @Override public int getJoypadBind() { return 0; }
        Stats stats;
        Moodles moodles;
        BaseVehicle vehicle;
        boolean aiming;
        boolean looking;
        IsoGridSquare currentSquare;

        private TestPlayer() { super(null); }

        @Override public Stats getStats() { return stats; }
        @Override public Moodles getMoodles() { return moodles; }
        @Override public BaseVehicle getVehicle() { return vehicle; }
        @Override public IsoGridSquare getSquare() { return null; }
        @Override public IsoGridSquare getCurrentSquare() { return currentSquare; }
        @Override public boolean isDead() { return false; }
        @Override public boolean isAiming() { return aiming; }
        @Override public boolean isLookingWhileInVehicle() { return looking; }
        @Override public boolean isGhostMode() { return false; }
        @Override public boolean isAlwaysDayCheat() { return false; }
        @Override public boolean hasTrait(CharacterTrait trait) { return false; }
        @Override public float getEffectiveFatigue() { return 0.0f; }
        @Override public float getDetectionRange() { return 2.0f; }
        @Override public float getLookAngleRadians() { return 0.4f; }
        @Override public float getWornItemsVisionMultiplier() { return 1.0f; }
    }
}
