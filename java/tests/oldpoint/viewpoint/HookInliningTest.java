package oldpoint.viewpoint;

import static net.bytebuddy.matcher.ElementMatchers.named;

import net.bytebuddy.ByteBuddy;
import net.bytebuddy.asm.Advice;
import net.bytebuddy.description.modifier.Ownership;
import net.bytebuddy.description.modifier.Visibility;
import net.bytebuddy.dynamic.ClassFileLocator;
import net.bytebuddy.dynamic.loading.ClassLoadingStrategy;
import net.bytebuddy.implementation.FixedValue;
import net.bytebuddy.jar.asm.AnnotationVisitor;
import net.bytebuddy.jar.asm.ClassReader;
import net.bytebuddy.jar.asm.ClassVisitor;
import net.bytebuddy.jar.asm.ClassWriter;
import net.bytebuddy.jar.asm.MethodVisitor;
import net.bytebuddy.jar.asm.Opcodes;
import net.bytebuddy.jar.asm.Type;

/** Executes production Hook bodies inlined into another package, as ZombieBuddy does at runtime. */
public final class HookInliningTest {
    private static final String PATCH = "Lme/zed_0xff/zombie_buddy/Patch$";
    private static final String ADVICE = "Lnet/bytebuddy/asm/Advice$";

    public static void main(String[] args) throws Exception {
        check("AimCamera$NativeCursorPatch", false);
        check("AimCamera$NativePanPatch", false);
        check("TerrainCamera$ThirdPatch", true);
        check("Bridge$OverheadCrosshairPatch", false);
        check("CameraBlend", false);
        check("UpperFloorObjects$PickPatch", false);
        check("Bridge$IsoToScreenXPatch", false);
        check("Bridge$IsoToScreenYPatch", false);
        check("CorpseMenuGuard$FetchPatch", false);
        check("Bridge$ZoomKeysPatch", false);
        check("BloodFxCompat$FieldPatch", false);
        check("BloodFxCompat$ReliefPatch", false);
        check("BloodFxCompat$SplatCutPatch", false);
        check("NearVegetationCompat$LeavesPatch", false);
        grassShaders();
        CameraBlendTest.run();
        WindowSurfaceTest.run();
        System.out.println("PASS 14 production Hooks inlined into a foreign package");
    }

    private static void grassShaders() throws Exception {
        var loader = Bridge.class.getClassLoader();
        var storage = Class.forName("viewpoint.render.GrassStorage", false, loader);
        var program = viewpoint.platform.GlProgram.class;
        storage.getDeclaredMethod("begin", int.class, boolean.class, program);
        storage.getDeclaredMethod("draw", program, int.class, boolean.class, int.class);
        var pass = Class.forName("viewpoint.render.GrassPass", false, loader);
        pass.getDeclaredMethod("draw", viewpoint.render.FrameContext.class,
                Class.forName("viewpoint.render.Targets", false, loader));
        pass.getDeclaredMethod("bands", int.class, int.class, double.class, double.class);
        for (String file : new String[]{"grass_blades.comp", "grass.vert"}) {
            try (var input = loader.getResourceAsStream("viewpoint/shaders/" + file)) {
                String original = new String(input.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                String patched = OverheadGrass.shader(file, original);
                if (file.endsWith(".comp")) {
                    for (String token : new String[]{"nearestGrass ? GRASS_NEAR : fromEye < uLodReach",
                            "nearestGrass ? 1.0 : shareAt(away)", "atomicAdd(draws[1], 1u)",
                            "uint queued = draws[1]", "if (!nearestGrass || outsideView(bladeCenter",
                            "tier = GRASS_FAR;", "if (!nearestGrass) { height *= smoothstep"}) {
                        if (!patched.contains(token)) {
                            throw new AssertionError("Missing grass shader branch: " + token);
                        }
                    }
                } else if (!patched.contains("? uOPGrassFarBase : uFirst")) {
                    throw new AssertionError("Missing fringe offset");
                }
                String marker = file.endsWith(".comp") ? "uOPOverheadGrass" : "uOPGrassNearLight";
                if (!patched.contains(marker) || !patched.equals(OverheadGrass.shader(file, patched))) {
                    throw new AssertionError("Grass shader patch failed: " + file);
                }
            }
        }
        System.out.println("PASS: Viewpoint grass storage and pass signatures and both grass shaders");
    }

    private static void check(String nestedName, boolean hasFrame) throws Exception {
        String name = "oldpoint.viewpoint." + nestedName;
        byte[] source;
        try (var input =
                HookInliningTest.class.getClassLoader().getResourceAsStream(name.replace('.', '/') + ".class")) {
            if (input == null) {
                throw new AssertionError("Missing production Hook: " + name);
            }
            source = input.readAllBytes();
        }
        ClassWriter output = new ClassWriter(0);
        new ClassReader(source)
                .accept(
                        new ClassVisitor(Opcodes.ASM9, output) {
                            @Override
                            public MethodVisitor visitMethod(
                                    int access, String name, String descriptor, String signature, String[] exceptions) {
                                return new MethodVisitor(
                                        Opcodes.ASM9,
                                        super.visitMethod(access, name, descriptor, signature, exceptions)) {
                                    @Override
                                    public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
                                        String mapped =
                                                switch (descriptor) {
                                                    case PATCH + "OnEnter;" -> ADVICE + "OnMethodEnter;";
                                                    case PATCH + "OnExit;" -> ADVICE + "OnMethodExit;";
                                                    default -> descriptor;
                                                };
                                        return new AnnotationVisitor(
                                                Opcodes.ASM9, super.visitAnnotation(mapped, visible)) {
                                            @Override
                                            public void visit(String name, Object value) {
                                                if (descriptor.equals(PATCH + "OnEnter;") && name.equals("skipOn")) {
                                                    if (Boolean.TRUE.equals(value)) {
                                                        super.visit(
                                                                "skipOn", Type.getType(Advice.OnNonDefaultValue.class));
                                                    }
                                                } else {
                                                    super.visit(name, value);
                                                }
                                            }
                                        };
                                    }

                                    @Override
                                    public AnnotationVisitor visitParameterAnnotation(
                                            int parameter, String descriptor, boolean visible) {
                                        String mapped =
                                                descriptor.equals(PATCH + "Return;")
                                                        ? ADVICE + "Return;"
                                                        : descriptor.equals(PATCH + "Argument;")
                                                                ? ADVICE + "Argument;"
                                                                : descriptor.equals(PATCH + "This;")
                                                                        ? ADVICE + "This;"
                                                                        : descriptor;
                                        return super.visitParameterAnnotation(parameter, mapped, visible);
                                    }
                                };
                            }
                        },
                        0);
        byte[] bytes = output.toByteArray();
        Class<?> advice =
                new ClassLoader(HookInliningTest.class.getClassLoader()) {
                    Class<?> define() {
                        return defineClass(name, bytes, 0, bytes.length);
                    }
                }.define();
        Class<?>[] probeTypes = switch (nestedName) {
            case "Bridge$ZoomKeysPatch" -> new Class<?>[0];
            case "BloodFxCompat$FieldPatch" -> new Class<?>[] {org.joml.Matrix4f.class, float.class, float.class,
                    float.class, double.class, double.class, double.class, boolean.class};
            case "BloodFxCompat$ReliefPatch" -> new Class<?>[] {Object.class, float.class, float.class};
            case "NearVegetationCompat$LeavesPatch" -> new Class<?>[] {
                    viewpoint.render.SceneData.class, viewpoint.platform.GlProgram.class};
            default -> null;
        };
        if (probeTypes != null) {
            var fixture = new ByteBuddy().subclass(Object.class).name("foreign.HookFixture")
                    .defineMethod("probe", void.class, Visibility.PUBLIC, Ownership.STATIC)
                    .withParameters(probeTypes)
                    .intercept(net.bytebuddy.implementation.StubMethod.INSTANCE)
                    .visit(Advice.to(advice, ClassFileLocator.Simple.of(name, bytes)).on(named("probe")))
                    .make().load(HookInliningTest.class.getClassLoader(), ClassLoadingStrategy.Default.WRAPPER)
                    .getLoaded();
            Object[] values = new Object[probeTypes.length];
            for (int i = 0; i < probeTypes.length; i++) {
                values[i] = java.lang.reflect.Array.get(java.lang.reflect.Array.newInstance(probeTypes[i], 1), 0);
            }
            fixture.getMethod("probe", probeTypes).invoke(null, values);
            return;
        }
        if (nestedName.equals("UpperFloorObjects$PickPatch")) {
            var type = zombie.iso.IsoObject.class;
            Class<?> fixture = new ByteBuddy().subclass(Object.class).name("viewpoint.interact.MouseTargetsFixture")
                    .defineMethod("object", type, Visibility.PUBLIC, Ownership.STATIC)
                    .withParameters(type)
                    .intercept(FixedValue.argument(0))
                    .visit(Advice.to(advice, ClassFileLocator.Simple.of(name, bytes)).on(named("object")))
                    .make().load(HookInliningTest.class.getClassLoader(), ClassLoadingStrategy.Default.WRAPPER)
                    .getLoaded();
            // Both a real return value and a square are required to reach the cross-package room check.
            var object = new zombie.iso.IsoObject();
            object.square = new zombie.iso.IsoGridSquare(null, null, 1, 1, 0);
            var topDown = CameraController.class.getDeclaredField("topDown");
            topDown.setAccessible(true);
            viewpoint.core.View.enabled = true;
            topDown.setBoolean(null, true);
            try {
                if (fixture.getMethod("object", type).invoke(null, object) != object) {
                    throw new AssertionError("No hidden room snapshot should leave the object selectable");
                }
            } finally {
                topDown.setBoolean(null, false);
                viewpoint.core.View.enabled = false;
            }
            return;
        }
        if (nestedName.equals("BloodFxCompat$SplatCutPatch")) {
            Class<?> fixture = new ByteBuddy().subclass(Object.class).name("bloodfx.GpuFixture")
                    .defineMethod("render", void.class, Visibility.PUBLIC, Ownership.STATIC)
                    .intercept(net.bytebuddy.implementation.StubMethod.INSTANCE)
                    .visit(Advice.to(advice, ClassFileLocator.Simple.of(name, bytes)).on(named("render")))
                    .make().load(HookInliningTest.class.getClassLoader(), ClassLoadingStrategy.Default.WRAPPER)
                    .getLoaded();
            var topDown = CameraController.class.getDeclaredField("topDown");
            topDown.setAccessible(true);
            fixture.getMethod("render").invoke(null);
            viewpoint.core.View.enabled = true;
            topDown.setBoolean(null, true);
            try {
                // Without Blood FX loaded the cut switches itself off instead of breaking the draw.
                fixture.getMethod("render").invoke(null);
                fixture.getMethod("render").invoke(null);
            } finally {
                topDown.setBoolean(null, false);
                viewpoint.core.View.enabled = false;
            }
            Object[] items = {"a", "b", "c", "d", "e"};
            Object[] held = new Object[5];
            int shown = BloodFxCompat.partition(items, 4, held, new boolean[] {true, false, true, false, false});
            if (shown != 2 || !java.util.Arrays.equals(items, new Object[] {"b", "d", "a", "c", "e"})) {
                throw new AssertionError("Shown splats must come first in order: " + java.util.Arrays.toString(items));
            }
            System.arraycopy(held, 0, items, 0, 4);
            if (!java.util.Arrays.equals(items, new Object[] {"a", "b", "c", "d", "e"})) {
                throw new AssertionError("Restore must give back the original order");
            }
            return;
        }
        if (nestedName.equals("CorpseMenuGuard$FetchPatch")) {
            Class<?> fixture = new ByteBuddy().subclass(Object.class).name("zombie.iso.CorpseMenuFetchFixture")
                    .defineMethod("fetch", void.class, Visibility.PUBLIC, Ownership.STATIC)
                    .withParameters(se.krka.kahlua.vm.KahluaTable.class, zombie.iso.IsoObject.class,
                            double.class, boolean.class)
                    .intercept(net.bytebuddy.implementation.StubMethod.INSTANCE)
                    .visit(Advice.to(advice, ClassFileLocator.Simple.of(name, bytes)).on(named("fetch")))
                    .make().load(HookInliningTest.class.getClassLoader(), ClassLoadingStrategy.Default.WRAPPER)
                    .getLoaded();
            var fetch = fixture.getMethod("fetch", se.krka.kahlua.vm.KahluaTable.class, zombie.iso.IsoObject.class,
                    double.class, boolean.class);
            // Not a corpse: the object is left alone.
            var object = new zombie.iso.IsoObject();
            fetch.invoke(null, null, object, 0.0, true);
            fetch.invoke(null, null, null, 0.0, true);
            if (object.spriteName != null) {
                throw new AssertionError("The corpse menu guard must not rename other objects");
            }
            return;
        }
        if (nestedName.startsWith("Bridge$IsoToScreen")) {
            Class<?> fixture = new ByteBuddy().subclass(Object.class)
                    .name("zombie.Lua.IsoToScreenFixture" + nestedName.substring(18))
                    .defineMethod("probe", float.class, Visibility.PUBLIC, Ownership.STATIC)
                    .withParameters(int.class, float.class, float.class, float.class)
                    .intercept(FixedValue.value(123f))
                    .visit(Advice.to(advice, ClassFileLocator.Simple.of(name, bytes)).on(named("probe")))
                    .make().load(HookInliningTest.class.getClassLoader(), ClassLoadingStrategy.Default.WRAPPER)
                    .getLoaded();
            var probe = fixture.getMethod("probe", int.class, float.class, float.class, float.class);
            var topDown = CameraController.class.getDeclaredField("topDown");
            topDown.setAccessible(true);
            for (boolean overhead : new boolean[] {false, true}) {
                viewpoint.core.View.enabled = overhead;
                topDown.setBoolean(null, overhead);
                try {
                    // No overhead frame captured yet, or not overhead: the vanilla position stands.
                    if (!Float.valueOf(123f).equals(probe.invoke(null, 0, 10f, 20f, 0f))
                            || !Float.valueOf(123f).equals(probe.invoke(null, 1, 10f, 20f, 0f))) {
                        throw new AssertionError("isoToScreen must keep the vanilla value without a projection: " + name);
                    }
                } finally {
                    topDown.setBoolean(null, false);
                    viewpoint.core.View.enabled = false;
                }
            }
            return;
        }
        if (nestedName.equals("CameraBlend")) {
            Class<?> fixture = new ByteBuddy().subclass(Object.class).name("viewpoint.BlendFixture")
                    .defineMethod("moved", boolean.class, Visibility.PUBLIC)
                    .withParameters(long.class, boolean.class)
                    .intercept(FixedValue.value(true))
                    .visit(Advice.to(advice, ClassFileLocator.Simple.of(name, bytes)).on(named("moved")))
                    .make().load(HookInliningTest.class.getClassLoader(), ClassLoadingStrategy.Default.WRAPPER)
                    .getLoaded();
            fixture.getMethod("moved", long.class, boolean.class).invoke(fixture.getConstructor().newInstance(), 1L, true);
            return;
        }
        Class<?>[] parameters = hasFrame ? new Class<?>[] {Object.class} : new Class<?>[0];
        Class<?> target =
                new ByteBuddy()
                        .subclass(Object.class)
                        .name("viewpoint.HookAccessFixture" + nestedName.replace('$', '_'))
                        .defineMethod("probe", boolean.class, Visibility.PUBLIC, Ownership.STATIC)
                        .withParameters(parameters)
                        .intercept(FixedValue.value(true))
                        .visit(Advice.to(advice, ClassFileLocator.Simple.of(name, bytes)).on(named("probe")))
                        .make()
                        .load(HookInliningTest.class.getClassLoader(), ClassLoadingStrategy.Default.WRAPPER)
                        .getLoaded();
        Object result =
                target.getMethod("probe", parameters).invoke(null, hasFrame ? new Object[] {null} : new Object[0]);
        if (!Boolean.TRUE.equals(result)) {
            throw new AssertionError("Unexpected inactive Hook result: " + name);
        }
        if (nestedName.equals("Bridge$OverheadCrosshairPatch")) {
            var controller = Class.forName("oldpoint.viewpoint.CameraController");
            var topDown = controller.getDeclaredField("topDown");
            topDown.setAccessible(true);
            viewpoint.core.View.enabled = true;
            topDown.setBoolean(null, true);
            try {
                if (!Boolean.FALSE.equals(target.getMethod("probe").invoke(null))) {
                    throw new AssertionError("Overhead must skip the centre crosshair drawing body");
                }
                viewpoint.input.FreeCam.active = true;
                if (!Boolean.TRUE.equals(target.getMethod("probe").invoke(null))) {
                    throw new AssertionError("Free camera must retain its original crosshair behavior");
                }
            } finally {
                topDown.setBoolean(null, false);
                viewpoint.core.View.enabled = false;
                viewpoint.input.FreeCam.active = false;
            }
        }
    }
}
