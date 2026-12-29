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
        weave("NearVegetationCompat$ModelPatch", "world.Recipe", "model", 10);
        weave("Bridge$CutawayAtlasIdentityPatch", "render.Meshes", "bindPage", 2);
        weave("ViewpointVisibilityAdapter$RoomReadPatch", "visibility.Rooms", "read", 1);
        weave("TileVisibility$UploadPatch", "render.ChunkMeshData", "upload", 0);
        weave("TileVisibility$SurfacePatch", "render.SurfacePass", "gbuffer", 1);
        weave("TileVisibility$GlassPatch", "render.SurfacePass", "translucent", 2);
        weave("TileVisibility$CascadePatch", "render.CascadeLayers", "draw", 6);
        weave("NearShadow$CascadePatch", "render.ShadowPass", "cascade", 3);
        weave("TileVisibility$ShadowPatch", "render.Meshes", "draw", 4);
        weave("TileVisibility$CollectPatch", "render.Meshes", "collect", 3);
        weave("Bridge$TreeOutlineMaskPatch", "render.TargetOutline", "mask", 2);
        weave("Bridge$TreeOutlineWorldPatch", "render.TargetOutline", "world", 1);
        weave("Bridge$PlayerOutlineCompositePatch", "render.ModelPass", "endFrame", 0);
        grassShaders();
        atlasShaders();
        lampShaders();
        mistShaders();
        playerMask();
        profileSummary();
        midframeTiming();
        CameraBlendTest.run();
        WindowSurfaceTest.run();
        System.out.println("PASS 14 fixture hooks and 14 Viewpoint methods with production advice inlined");
    }

    private static void profileSummary() {
        String report = "65 fps | pack default | gpu ms shadow 1.78 (11.06)"
                + " | gpu parts ms/frame: world 1.32, grass 0.25, grass blades 0.04, glass water 0.00"
                + ", composite 0.14 (0.28 per run), taa 1.33, glass models 0.23"
                + " | render cpu ms shadow 0.60 (5.90) | draws/frame 1000 | main ms cache 0.20"
                + " | builds/frame 2.1 | builds by cause new 1 | rebuilds/frame 0.1"
                + " | main thread frame 33.33 ms (30 fps) | zombies loaded 43";
        String summary = CaptureCost.summary(report);
        if (!summary.contains("65 fps") || !summary.contains("grass 0.25, grass blades 0.04")
                || !summary.contains("render cpu ms") || !summary.contains("main thread frame")
                || !summary.contains("draws/frame 1000") || !summary.contains("builds by cause new 1")
                || !summary.contains("rebuilds/frame 0.1")
                || !summary.endsWith(" | gpu detail ms world 1.32, composite 0.14, taa 1.33, glass models 0.23")
                || !summary.contains("builds/frame") || summary.contains("zombies") || summary.contains("glass water")
                || !CaptureCost.summary(null).isEmpty() || !CaptureCost.summary("unknown layout").isEmpty()) {
            throw new AssertionError("VP timing summary incomplete or invalid");
        }
        String layers = " | cascade layers drawn/frame near 0.200, mid 0.150 (for box or sun 0.120, casters gone 0.030,"
                + " far world 0.000, casters settled 0.000); casters over them/frame near 5.0, mid 7.0";
        String parts = "70 fps | pack default | gpu ms shadow 2.30 air 1.30"
                + " | gpu parts ms/frame: near cascade 0.40, mid cascade 0.30, far cascade 0.16 (0.80 x 20%)"
                + ", lamp maps 0.25, headlight maps 0.09, air 1.05, sun air 0.35, sun air fill 0.05"
                + ", sun rooms 0.10, sun rooms bounds 0.01, air main 0.60 | render cpu ms air 5.10"
                + layers + " | unrelated section";
        String detail = " | gpu detail ms near cascade 0.40, mid cascade 0.30, far cascade 0.16"
                + ", lamp maps 0.25, headlight maps 0.09, air 1.05, sun air 0.35, sun rooms 0.10, air main 0.60";
        for (char decimal : new char[] {'.', ','}) {
            String timings = CaptureCost.summary(parts.replace('.', decimal));
            if (!timings.contains("gpu ms shadow 2.30 air 1.30".replace('.', decimal))
                    || !timings.contains("render cpu ms air 5.10".replace('.', decimal))
                    || !timings.endsWith((layers + detail).replace('.', decimal))) {
                throw new AssertionError("VP stage and component timings must stay separate: " + timings);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static void midframeTiming() throws Exception {
        // Use an isolated VP class with no generated frame. Its real fast return needs no OpenGL context.
        var loader = HookInliningTest.class.getClassLoader();
        var original = Class.forName("viewpoint.render.FrameGenPass", false, loader);
        var target = new ByteBuddy().redefine(original).visit(advice("MidframeCost").on(named("midframe")))
                .make().load(loader, ClassLoadingStrategy.Default.CHILD_FIRST).getLoaded();
        var midframe = target.getMethod("midframe");
        var field = CameraDrawing.class.getDeclaredField("drawing");
        field.setAccessible(true);
        var drawing = (ThreadLocal<CameraCapture.Snapshot>) field.get(null);
        try {
            drawing.set(CameraCapture.NORMAL);
            midframe.invoke(null);
            if (!MidframeCost.take().isEmpty()) {
                throw new AssertionError("Ordinary views must not contribute to overhead timings");
            }
            drawing.set(new CameraCapture.Snapshot(true, 0, 0, 0, 0, 0, 0, 0, 0, 0));
            midframe.invoke(null);
            midframe.invoke(null);
            if (!MidframeCost.take().endsWith(" calls=2") || !MidframeCost.take().isEmpty()) {
                throw new AssertionError("Each overhead midframe belongs to one reporting interval");
            }
        } finally {
            drawing.remove();
        }
        MidframeCost.record(1_250_000L);
        MidframeCost.record(3_000_000L);
        if (!MidframeCost.take().equals(" | midframe ms mean=2.125 max=3.000 calls=2")) {
            throw new AssertionError("Expected per-call mean and peak elapsed milliseconds");
        }
    }

    private static void atlasShaders() throws Exception {
        for (String file : new String[] {"far_shell.vert", "gbuffer_shell.frag", "far_shell.frag",
                "mesh.vert", "gbuffer.frag", "iris/far_shell_vertex.glsl", "iris/far_shell_fragment.glsl"}) {
            try (var input = HookInliningTest.class.getResourceAsStream("/viewpoint/shaders/" + file)) {
                String original = new String(input.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                String patched = OcclusionShaders.shader(file, original);
                String key = switch (file) {
                    case "far_shell.vert" -> "uOPAtlasPages[aDraw >> ATLAS_SLOT_SHIFT]";
                    case "gbuffer_shell.frag", "far_shell.frag" -> "uOPAtlasPages[vAtlas]";
                    default -> "uOPAtlasIdentity";
                };
                if (!patched.contains(key) || !patched.equals(OcclusionShaders.shader(file, patched))
                        || (file.equals("far_shell.frag") && !patched.contains("albedo *= oldPointRoomLight();"))) {
                    throw new AssertionError("Invalid atlas lookup or room lighting for " + file);
                }
            }
        }
    }

    private static void mistShaders() throws Exception {
        String file = "lib/distance.glsl";
        for (String pack : new String[] {"default", "somber"}) {
            String path = "/viewpoint/shaderpacks/" + pack + "/shaders/" + file;
            try (var input = HookInliningTest.class.getResourceAsStream(path)) {
                if (input == null) {
                    throw new AssertionError("Missing Viewpoint shader " + path);
                }
                String original = new String(input.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                String shader = OverheadWeather.library(file, original);
                String gate = "mistOpen(uOPWeatherActive > 0.5 ? uOPWeatherPlayer : uEye, pos)";
                if (shader.indexOf(gate) == shader.lastIndexOf(gate) || shader.contains("mistOpen(opEye, pos)")
                        || !shader.contains("mistDepth(mistHeight(opEye.y), view.y, opD)")
                        || !shader.contains("float h0 = mistHeight(opEye.y);")
                        || !shader.contains("d = distance(pos, opEye);")) {
                    throw new AssertionError("Unstable mist room test or incorrect ray depth in " + pack);
                }
            }
        }
    }

    private static void lampShaders() throws Exception {
        for (String file : new String[] {"lib/lamp_air.glsl", "volume.frag", "gbuffer.frag"}) {
            try (var input = HookInliningTest.class.getResourceAsStream("/viewpoint/shaders/" + file)) {
                String original = new String(input.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                if (file.equals("gbuffer.frag")) {
                    String shader = OcclusionShaders.shader(file, original);
                    int code = shader.indexOf("int indicator=int(opOpeningMax(vOPOpening).w)");
                    int light = shader.indexOf("oldPointSwitchPixel(indicator,vOPStructure-vOPObjectRoot)");
                    if (code < 0 || light < code
                            || !shader.contains("uOPInterior!=0 && vOPObjectKind==2 && vOPOpening>=0")
                            || !shader.contains("indicator>=9 ? vec3(205.0,40.0,24.0) : vec3(228.0,115.0,38.0)")
                            || shader.indexOf("glow=true;", light) < 0
                            || shader.indexOf("gAlbedo.rgb = gAlbedo.rgb*oldPointRoomLight();") < light) {
                        throw new AssertionError("Switch overlay escaped its model or room shading");
                    }
                    continue;
                }
                String shader = OverheadWeather.library(file, original);
                int start = shader.indexOf("bool oldPointFloatingLamp");
                int end = shader.indexOf("}", start);
                String call = file.equals("volume.frag") ? "oldPointFloatingLamp(uLightPos[i].xyz)"
                        : "oldPointFloatingLamp(lamp)";
                if (start < 0 || end <= start || !shader.contains(call) || shader.contains("oldPointSolidNear")
                        || shader.substring(start, end).contains("uDepth")
                        || !shader.substring(start, end).contains("uOPWeatherActive < 0.5")
                        || !shader.substring(start, end).contains("planIndoorsAt(lamp)")) {
                    throw new AssertionError("Indoor halo decision depends on depth jitter in " + file);
                }
            }
        }
    }

    private static void playerMask() throws Exception {
        String mask = PlayerOutline.shader("oldpoint_player_mask.frag", null);
        String include = "lib/model_textures.glsl";
        try (var stream = HookInliningTest.class.getResourceAsStream("/viewpoint/shaders/" + include)) {
            if (stream == null || !mask.contains(include) || !mask.contains("modelTexel(vTexture")
                    || mask.contains("uTextures[vTexture]")
                    || !new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)
                            .contains("vec4 modelTexel(int slot, vec2 uv, vec2 dx, vec2 dy)")) {
                throw new AssertionError("VP model texture lookup unavailable for player mask");
            }
        }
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

    private static void weave(String hook, String owner, String method, int arity) throws Exception {
        var target = Class.forName("viewpoint." + owner, false, HookInliningTest.class.getClassLoader());
        net.bytebuddy.matcher.ElementMatcher.Junction<net.bytebuddy.description.method.MethodDescription> matcher =
                named(method).and(net.bytebuddy.matcher.ElementMatchers.takesArguments(arity));
        var methods = new net.bytebuddy.description.type.TypeDescription.ForLoadedType(target).getDeclaredMethods();
        if (methods.filter(matcher).size() != 1) {
            throw new AssertionError("Missing or ambiguous Viewpoint target for " + hook);
        }
        var woven = new ByteBuddy().redefine(target).visit(advice(hook).on(matcher)).make().getBytes();
        if (!new String(woven, java.nio.charset.StandardCharsets.ISO_8859_1).contains("oldpoint/viewpoint/")) {
            throw new AssertionError("Missing inlined bridge for " + hook);
        }
    }

    private static Advice advice(String nestedName) throws Exception {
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
                                        String mapped = switch (descriptor) {
                                            case PATCH + "Return;" -> ADVICE + "Return;";
                                            case PATCH + "Argument;" -> ADVICE + "Argument;";
                                            case PATCH + "This;" -> ADVICE + "This;";
                                            case PATCH + "Local;" -> ADVICE + "Local;";
                                            default -> descriptor;
                                        };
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
        return Advice.to(advice, ClassFileLocator.Simple.of(name, bytes));
    }

    private static void check(String nestedName, boolean hasFrame) throws Exception {
        String name = "oldpoint.viewpoint." + nestedName;
        var patch = advice(nestedName);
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
                    .visit(patch.on(named("probe")))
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
                    .visit(patch.on(named("object")))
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
                    .visit(patch.on(named("render")))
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
                    .visit(patch.on(named("fetch")))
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
                    .visit(patch.on(named("probe")))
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
                    .visit(patch.on(named("moved")))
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
                        .visit(patch.on(named("probe")))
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
