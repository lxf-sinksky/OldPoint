package oldpoint.viewpoint;

import static net.bytebuddy.matcher.ElementMatchers.named;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.bytebuddy.ByteBuddy;
import net.bytebuddy.asm.Advice;
import net.bytebuddy.dynamic.ClassFileLocator;
import net.bytebuddy.jar.asm.AnnotationVisitor;
import net.bytebuddy.jar.asm.ClassReader;
import net.bytebuddy.jar.asm.ClassVisitor;
import net.bytebuddy.jar.asm.ClassWriter;
import net.bytebuddy.jar.asm.MethodVisitor;
import net.bytebuddy.jar.asm.Opcodes;
import net.bytebuddy.jar.asm.Type;
import org.joml.Matrix4f;
import org.joml.Matrix4d;
import org.joml.Vector3f;
import org.joml.Vector4d;
import viewpoint.core.Frame;
import viewpoint.platform.VertexFormat;
import viewpoint.render.FrameContext;
import viewpoint.render.WorldRenderer;
import viewpoint.upscale.UpscaleFrame;
import zombie.core.TilePropertyAliasMap;
import zombie.core.properties.IsoPropertyType;
import zombie.iso.sprite.IsoSprite;

/** Real JOML and Viewpoint data classes; no GL context. Checks projection/reconstruction consistency. */
public final class ProjectionDepthTest {
    private static void placement() {
        float[] ray = {0.25f, 2.5f, 5, 0.6f, 0, -0.8f};
        var ground = Placement.ground(ray, 0, (x, y) -> 0.25, 0, 0);
        var table = Placement.trace(ray, ground, (x, y) -> 0.25, true, (x, y) -> x == 2 ? 0.5 : 0);
        var floor = Placement.trace(ray, ground, (x, y) -> 0.25, false, (x, y) -> 0);
        var stairs = Placement.trace(ray, ground, (x, y) -> 0.25, true, (x, y) -> Double.NaN);
        if (ground.x() != 3 || table.x() != 2 || table.y() != 2 || table.along() >= ground.along()
                || Math.abs(table.up() - 1.4747448) > 0.00001 || floor != ground || stairs != null) {
            throw new AssertionError("overhead surface selection");
        }
        float[] vertical = {-0.25f, -0.5f, 5, 0, 0, -1};
        var basement = Placement.ground(vertical, -1, (x, y) -> 0, 0, 0);
        var shelf = Placement.trace(vertical, basement, (x, y) -> 0, true, (x, y) -> 0.75);
        if (shelf.x() != -1 || shelf.y() != -1 || shelf.z() != -1 || Math.abs(shelf.up() + 0.6123724) > 1e-5) {
            throw new AssertionError("vertical ray in basement");
        }
        System.out.println("PASS: placement on raised terrain, table, floor, stair fallback and basement shelf");
    }

    public static void main(String[] args) throws Exception {
        placement();
        Frame frame = new Frame();
        frame.scene.projection.setPerspective(Layout.FOV, 16.0f / 9.0f, 0.05f, 400.0f);
        Matrix4f original = new Matrix4f(frame.scene.projection);
        FrameContext context = new FrameContext();
        context.scene = frame.scene;
        ProjectionDepth.capture(frame, true);
        Matrix4f adjusted = frame.scene.projection;
        close(adjusted.perspectiveNear(), 2.0f, 0.00001f);
        close(adjusted.perspectiveFar(), 400.0f, 0.02f);
        Matrix4f captured = new Matrix4f(adjusted);
        ProjectionDepth.blendNear(frame.scene, 0);
        close(adjusted.perspectiveNear(), 0.05f, 0.00001f);
        adjusted.set(captured);
        ProjectionDepth.blendNear(frame.scene, 10);
        close(adjusted.perspectiveNear(), 2.0f, 0.00001f);
        float[] before = original.get(new float[16]);
        float[] after = adjusted.get(new float[16]);
        for (int i = 0; i < 16; i++) {
            if (i != 10 && i != 14 && Float.floatToRawIntBits(before[i]) != Float.floatToRawIntBits(after[i])) {
                throw new AssertionError("Screen-space projection coefficient changed at " + i);
            }
        }
        Vector3f point = new Vector3f(1.4f, -2.0f, -57.0f);
        Vector3f ndc = adjusted.transformProject(new Vector3f(point));
        Vector3f recovered = new Matrix4f(adjusted).invert().transformProject(new Vector3f(ndc));
        if (recovered.distance(point) > 0.002f) {
            throw new AssertionError("Inverse projection does not recover the surface: " + recovered);
        }
        double oldGap = depthGap(original);
        double newGap = depthGap(adjusted);
        if (newGap / oldGap < 36.0 || newGap / oldGap > 44.0) {
            throw new AssertionError("Expected about 40x depth separation, got " + newGap / oldGap);
        }
        System.out.println("PASS: unchanged screen projection, inverse reconstruction and about 40x depth separation");

        float[] matrices = new float[64];
        float[] camera = new float[12];
        UpscaleFrame nativeInput = new UpscaleFrame(0.2f, -0.1f, 2560, 1440, true, 16, 0.05f, 400,
                Layout.FOV, 1.2247449f, 0.5f, matrices, camera);
        UpscaleFrame input = ProjectionDepth.upscale(context, nativeInput);
        close(input.near(), 2.0f, 0);
        // The upscaler depth is written with the overhead far plane, not Viewpoint's fixed 400.
        UpscaleFrame otherFar = ProjectionDepth.upscale(context, new UpscaleFrame(0.2f, -0.1f, 2560, 1440, true, 16,
                0.05f, 123.0f, Layout.FOV, 1.2247449f, 0.5f, matrices, camera));
        close(otherFar.far(), captured.perspectiveFar(), 0.02f);
        if (input.matrices() != matrices || input.camera() != camera || input.reset() != nativeInput.reset()
                || input.fovY() != nativeInput.fovY() || input.jitterX() != nativeInput.jitterX()
                || input.sharpness() != nativeInput.sharpness()) {
            throw new AssertionError("Upscaler metadata changed beyond near and far planes");
        }
        iris(context);
        ProjectionDepth.capture(frame, false);
        frame.scene.projection.set(original);
        if (ProjectionDepth.upscale(context, nativeInput) != nativeInput) {
            throw new AssertionError("Reused normal frame retained overhead state");
        }
        Frame other = new Frame();
        FrameContext normal = new FrameContext();
        normal.scene = other.scene;
        if (ProjectionDepth.upscale(normal, nativeInput) != nativeInput) {
            throw new AssertionError("Independent normal scene affected");
        }
        System.out.println("PASS: upscaler near and far, reused/independent normal scene isolation and Iris projection/history inputs");
        inline("CameraPatch", "viewpoint.render.FrameContext", "camera");
        inline("PackPatch", "viewpoint.render.PackStages", "uniforms");
        inline("IrisProjectionPatch", "viewpoint.render.IrisUniforms", "matrices");
        inline("IrisCameraPatch", "viewpoint.render.IrisUniforms", "camera");
        inline("UpscalePatch", "viewpoint.render.VendorInputs", "describe");
        inline("Bridge$SettingsTabsPatch", "viewpoint.platform.SettingsPages", "body");
        inline("HeldControllerAim$InputPatch", "zombie.characters.component.CharacterInputComponent",
                "isAimKeyDownInternal");
        floorOverlay();
        nearGamepadCursor();
        for (int height : new int[] {63, 128, 257, 512}) {
            int width = height / 2;
            int hotspotX = Math.round(557 - CursorScale.ringOffset(width, true));
            int hotspotY = Math.round(318 - CursorScale.ringOffset(height, false));
            close(hotspotX - width / 2 + width * 65.5f / 128, 557, 0.51f);
            close(hotspotY - height / 2 + height * 229f / 256, 318, 0.51f);
        }
        inline("FloorOverlayDepth$PackPlacementPatch", "viewpoint.world.PackGather", "place");
        inline("ControllerItemMenu$PanelScope", "viewpoint.interact.LootPanel", "render");
        inline("BackpackPanel$FocusedItem", "viewpoint.interact.LootMenu", "chosen");
        inline("ControllerItemMenu$FixedColumnWidth", "viewpoint.interact.LootPanel", "width");
        inline("ControllerLootNavigation$LeftPressed", "zombie.input.JoypadManager", "isLTPressed");
        inline("ControllerLootNavigation$RightPressed", "zombie.input.JoypadManager", "isRTPressed");
        inline("ControllerItemMenu$PanelOffset", "viewpoint.platform.LiveSettings$Number", "get");
        inline("ControllerItemMenu$PanelWidth", "zombie.core.Core", "getScreenWidth");
        inline("ControllerItemMenu$PanelHeight", "zombie.core.Core", "getScreenHeight");
        inline("ControllerItemMenu$ScalePatch", "viewpoint.interact.MenuStyle", "frame");
        inline("ControllerLootGroup$GroupPatch", "viewpoint.interact.LootTargets", "aimed");
        inline("ControllerLootGroup$SamePatch", "viewpoint.interact.LootTargets$Target", "same");
        float[] lootRay = new float[6];
        for (int i = 0; i < 8; i++) {
            float x = (float) Math.cos(i * Math.PI / 4);
            float y = (float) Math.sin(i * Math.PI / 4);
            ControllerItemMenu.facingRay(100, 200, -1, x, y, lootRay);
            close(lootRay[0], 100, 0);
            close(lootRay[1], 200, 0);
            close(lootRay[2], 1 - 2.4494896f, 0.00001f);
            close(lootRay[3] * y - lootRay[4] * x, 0, 0.00001f);
            close(lootRay[3] * lootRay[3] + lootRay[4] * lootRay[4] + lootRay[5] * lootRay[5], 1, 0.00001f);
            if (lootRay[5] >= 0) {
                throw new AssertionError("Controller interaction must look down towards nearby furniture");
            }
        }
        System.out.println("PASS: player-facing loot ray and controller menu patches inline into installed targets");
    }

    private static void nearGamepadCursor() {
        Frame frame = new Frame();
        int width = 1920;
        int height = 1080;
        float px = 8000;
        float py = 11000;
        float floor = 1;
        frame.scene.originX = -px;
        frame.scene.originY = 2.4494896f;
        frame.scene.originZ = -py;
        frame.eyeX = 2;
        frame.eyeZ = -1;
        frame.scene.projection.setPerspective(Layout.FOV, (float) width / height, 0.05f, 600);
        float[] center = new float[2];
        float[] screen = new float[2];
        var cursor = new zombie.iso.Vector2();
        for (int distance : new int[] {10, 88, 250}) {
            for (double yaw : new double[] {0, 1.2, 3.4}) {
                Pointer.snapshot(frame, (float) Math.cos(yaw) * distance, distance * 0.75f,
                        (float) Math.sin(yaw) * distance, 0, 0, 0, width, height, 0.35f);
                if (!Pointer.project(px, py, Pointer.groundHeight(floor), center, 0)) {
                    throw new AssertionError("Player is outside the test camera");
                }
                for (int i = 0; i < 8; i++) {
                    float x = (float) Math.cos(i * Math.PI / 4);
                    float y = (float) Math.sin(i * Math.PI / 4);
                    if (!GamepadAim.nearCursor(px, py, floor, x, y, screen, cursor)) {
                        throw new AssertionError("No nearby reticle");
                    }
                    float dx = cursor.x - center[0];
                    float dy = cursor.y - center[1];
                    close((float) ((dx * x + dy * y) / Math.hypot(dx, dy)), 1, 0.001f);
                    if (!Pointer.ground(floor, cursor.x, cursor.y, cursor)) {
                        throw new AssertionError("Reticle missed the player's floor");
                    }
                    close((float) Math.hypot(cursor.x - px, cursor.y - py), 1.5f, 0.002f);
                }
            }
        }
        System.out.println("PASS: nearby gamepad reticle stays 1.5 tiles away across zoom, rotation and stick bearings");
    }

    private static void floorOverlay() throws Exception {
        var properties = new HashMap<String, ArrayList<String>>();
        properties.put(IsoPropertyType.MOVE_TYPE.getName(), new ArrayList<>(List.of("FloorTile", "FloorRug")));
        TilePropertyAliasMap.instance.Generate(properties);

        Class<?> type = Class.forName("viewpoint.world.Recipe$Op");
        var constructor = type.getDeclaredConstructor();
        constructor.setAccessible(true);
        var flags = type.getDeclaredField("flags");
        flags.setAccessible(true);

        Object placement = constructor.newInstance();
        int original = VertexFormat.SINGLE_SIDED;
        flags.setInt(placement, original);
        IsoSprite carpet = new IsoSprite();
        carpet.getProperties().set(IsoPropertyType.MOVE_TYPE, "FloorTile");
        FloorOverlayDepth.PackPlacementPatch.exit(carpet, placement);
        if (flags.getInt(placement) != original) {
            throw new AssertionError("Base carpet must retain its original depth");
        }

        IsoSprite rug = new IsoSprite();
        rug.getProperties().set(IsoPropertyType.MOVE_TYPE, "FloorRug");
        FloorOverlayDepth.PackPlacementPatch.exit(rug, placement);
        if (flags.getInt(placement) != (original | VertexFormat.DECAL)) {
            throw new AssertionError("Packed rug must use the native decal depth and keep its other flags");
        }
        System.out.println("PASS: packed rugs use decal depth, base carpets keep their original depth");
    }

    private static double depthGap(Matrix4f projection) {
        // Compare the ideal separation of the actual float matrix coefficients, avoiding CPU float cancellation.
        // GPU rounding/rasterization and the visible flicker still require an in-game check.
        Matrix4d precise = new Matrix4d(projection);
        Vector4d a = precise.transform(new Vector4d(0, 0, -100, 1));
        Vector4d b = precise.transform(new Vector4d(0, 0, -100.02, 1));
        return Math.abs(a.z / a.w - b.z / b.w);
    }

    private static void iris(FrameContext context) throws Exception {
        Class<?> type = Class.forName("viewpoint.render.IrisUniforms");
        var constructor = type.getDeclaredConstructor();
        constructor.setAccessible(true);
        Object uniforms = constructor.newInstance();
        var projectionField = type.getDeclaredField("projection");
        projectionField.setAccessible(true);
        Matrix4f projection = (Matrix4f) projectionField.get(uniforms);
        projection.setPerspective(Layout.FOV, 16.0f / 9.0f, 0.05f, 1024.0f);
        float xScale = projection.m00(), yScale = projection.m11();
        ProjectionDepth.irisProjection(uniforms, context);
        close(projection.perspectiveNear(), 2.0f, 0.00001f);
        close(projection.perspectiveFar(), 1024.0f, 0.25f);
        close(projection.m00(), xScale, 0);
        close(projection.m11(), yScale, 0);
        var valuesField = type.getDeclaredField("values");
        valuesField.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<String, float[]> values = (Map<String, float[]>) valuesField.get(uniforms);
        values.put("near", new float[] {0.05f});
        ProjectionDepth.irisCamera(uniforms, context);
        close(values.get("near")[0], 2.0f, 0);
        WorldRenderer.freeCamera = true;
        context.eyeX = 30;
        context.eyeY = 40;
        try {
            ProjectionDepth.irisProjection(uniforms, context);
            close(projection.perspectiveFar(), 1074.0f, 0.25f);
        } finally {
            WorldRenderer.freeCamera = false;
        }
        FrameContext normal = new FrameContext();
        normal.scene = new Frame().scene;
        projection.setPerspective(Layout.FOV, 16.0f / 9.0f, 0.05f, 1024.0f);
        values.put("near", new float[] {0.05f});
        ProjectionDepth.irisProjection(uniforms, normal);
        ProjectionDepth.irisCamera(uniforms, normal);
        close(projection.perspectiveNear(), 0.05f, 0.00001f);
        close(values.get("near")[0], 0.05f, 0);
    }

    private static void close(float actual, float expected, float tolerance) {
        if (!Float.isFinite(actual) || Math.abs(actual - expected) > tolerance) {
            throw new AssertionError("Expected " + expected + ", got " + actual);
        }
    }

    private static void inline(String suffix, String targetName, String method) throws Exception {
        String name = suffix.contains("$")
                ? "oldpoint.viewpoint." + suffix : "oldpoint.viewpoint.ProjectionDepth$" + suffix;
        byte[] source;
        try (var in = ProjectionDepthTest.class.getClassLoader().getResourceAsStream(name.replace('.', '/') + ".class")) {
            source = in.readAllBytes();
        }
        ClassWriter writer = new ClassWriter(0);
        new ClassReader(source).accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
                    String[] exceptions) {
                return new MethodVisitor(Opcodes.ASM9,
                        super.visitMethod(access, name, descriptor, signature, exceptions)) {
                    @Override
                    public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
                        if (descriptor.equals("Lme/zed_0xff/zombie_buddy/Patch$OnEnter;")) {
                            return new AnnotationVisitor(Opcodes.ASM9,
                                    super.visitAnnotation("Lnet/bytebuddy/asm/Advice$OnMethodEnter;", visible)) {
                                @Override public void visit(String name, Object value) {
                                    if (name.equals("skipOn") && Boolean.TRUE.equals(value)) {
                                        super.visit("skipOn", Type.getType(Advice.OnNonDefaultValue.class));
                                    } else super.visit(name, value);
                                }
                            };
                        }
                        return super.visitAnnotation(descriptor.replace("Lme/zed_0xff/zombie_buddy/Patch$OnExit;",
                                "Lnet/bytebuddy/asm/Advice$OnMethodExit;"), visible);
                    }

                    @Override
                    public AnnotationVisitor visitParameterAnnotation(int parameter, String descriptor, boolean visible) {
                        return super.visitParameterAnnotation(parameter,
                                descriptor.replace("Lme/zed_0xff/zombie_buddy/Patch$", "Lnet/bytebuddy/asm/Advice$"),
                                visible);
                    }
                };
            }
        }, 0);
        byte[] bytes = writer.toByteArray();
        Class<?> advice = new ClassLoader(ProjectionDepthTest.class.getClassLoader()) {
            Class<?> define() {
                return defineClass(name, bytes, 0, bytes.length);
            }
        }.define();
        Class<?> target = Class.forName(targetName, false, ProjectionDepthTest.class.getClassLoader());
        new ByteBuddy().redefine(target)
                .visit(Advice.to(advice, ClassFileLocator.Simple.of(name, bytes)).on(named(method))).make();
    }
}
