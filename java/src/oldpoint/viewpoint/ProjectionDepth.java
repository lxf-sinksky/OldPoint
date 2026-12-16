package oldpoint.viewpoint;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import me.zed_0xff.zombie_buddy.Patch;
import org.joml.Matrix4f;
import viewpoint.core.Frame;
import viewpoint.platform.GlProgram;
import viewpoint.render.FrameContext;
import viewpoint.render.SceneData;
import viewpoint.render.WorldRenderer;
import viewpoint.upscale.UpscaleFrame;

/** Keeps overhead projection depth, reconstruction uniforms and temporal inputs on the same near plane. */
public final class ProjectionDepth {
    static final float NEAR = 2.0f;
    /** The far plane for every view whose ground stays within it. */
    static final float FAR = 400.0f;
    /** Upper bound when a flat view reaches far ground or the horizon; keeps distant depth precise. */
    static final float MAX_FAR = 2000.0f;
    private static final float MIN_GROUND_ANGLE = (float) Math.toRadians(0.5);

    private record Depth(float near, float far) {}

    private static final Map<SceneData, Depth> overheadScenes = Collections.synchronizedMap(new WeakHashMap<>());
    private static Field irisProjection;
    private static Field irisFar;
    private static Field irisValues;

    private ProjectionDepth() {}

    static boolean capture(Frame frame, boolean overhead) {
        if (overhead) {
            float near = NEAR;
            float far = far(CameraController.overheadPitch(),
                    Layout.distance(zombie.core.Core.getInstance().getScreenHeight(), zombie.core.Core.getTileScale(),
                            Zoom.factor()));
            depthRange(frame.scene.projection, near, far);
            Depth previous = overheadScenes.put(frame.scene, new Depth(near, far));
            return previous == null || previous.near() != near;
        } else {
            // Viewpoint has already rebuilt this reused frame's native projection before camera capture.
            overheadScenes.remove(frame.scene);
            return false;
        }
    }

    /**
     * The far plane for an overhead camera at this pitch and distance from the look target. It stays at FAR unless
     * the top edge of the view meets the ground beyond it, then reaches just past that ground, up to MAX_FAR.
     */
    static float far(float pitch, float distance) {
        if (!Float.isFinite(pitch) || !Float.isFinite(distance) || distance <= 0) {
            return FAR;
        }
        double height = distance * Math.sin(-pitch);
        double topEdge = -pitch - Layout.FOV / 2;
        if (topEdge < MIN_GROUND_ANGLE) {
            return MAX_FAR;
        }
        // Depth along the view axis where the top edge of the view meets the ground, plus a margin.
        double depth = height / Math.sin(topEdge) * Math.cos(Layout.FOV / 2);
        double wanted = depth * 1.1 + 20;
        return (float) Math.max(FAR, Math.min(MAX_FAR, wanted));
    }

    // VP restores its captured projection before each draw, even when drawing the same frame again.
    static void blendNear(SceneData scene, float desired) {
        Depth depth = overheadScenes.get(scene);
        if (depth == null) {
            return;
        }
        float near = Math.max(0.05f, Math.min(NEAR, desired));
        if (near != depth.near()) {
            overheadScenes.put(scene, new Depth(near, depth.far()));
        }
        if (near != NEAR) {
            depthRange(scene.projection, near, depth.far());
        }
    }

    private static Float near(FrameContext frame) {
        Depth depth = frame == null ? null : overheadScenes.get(frame.scene);
        return depth == null ? null : depth.near();
    }

    private static Float far(FrameContext frame) {
        Depth depth = frame == null ? null : overheadScenes.get(frame.scene);
        return depth == null ? null : depth.far();
    }

    static void depthRange(Matrix4f projection, float near, float far) {
        // Preserve FOV, aspect, camera distance and all screen-space projection coefficients exactly.
        projection.m22(-(far + near) / (far - near));
        projection.m32(-(2.0f * far * near) / (far - near));
    }

    public static void cameraUniforms(GlProgram program, FrameContext frame) {
        Float near = near(frame);
        Float far = far(frame);
        if (near != null && far != null && program.has("uCamera")) {
            program.set("uCamera", near, far, 1.0f / frame.scene.projection.m00(),
                    1.0f / frame.scene.projection.m11());
        }
    }

    public static void cameraUniforms(Object program, Object frame) {
        cameraUniforms((GlProgram) program, (FrameContext) frame);
    }

    private static void irisAccess(Object uniforms) throws ReflectiveOperationException {
        if (irisProjection == null) {
            Class<?> type = uniforms.getClass();
            Field projection = type.getDeclaredField("projection");
            Field far = type.getDeclaredField("far");
            Field values = type.getDeclaredField("values");
            projection.setAccessible(true);
            far.setAccessible(true);
            values.setAccessible(true);
            irisFar = far;
            irisValues = values;
            irisProjection = projection;
        }
    }

    public static void irisProjection(Object uniforms, FrameContext frame) {
        Float near = near(frame);
        if (near == null) {
            return;
        }
        try {
            irisAccess(uniforms);
            // Iris uses a longer scene far plane than the built-in path. Retain its original calculation.
            float extra = WorldRenderer.freeCamera
                    ? (float) Math.sqrt(frame.eyeX * frame.eyeX + frame.eyeY * frame.eyeY + frame.eyeZ * frame.eyeZ)
                    : 0;
            float far = irisFar.getFloat(uniforms) * 4.0f + extra;
            depthRange((Matrix4f) irisProjection.get(uniforms), near, far);
        } catch (ReflectiveOperationException error) {
            CompatibilityErrors.report(error);
        }
    }

    public static void irisCamera(Object uniforms, FrameContext frame) {
        Float selected = near(frame);
        if (selected == null) {
            return;
        }
        try {
            irisAccess(uniforms);
            Map<?, ?> values = (Map<?, ?>) irisValues.get(uniforms);
            float[] near = (float[]) values.get("near");
            if (near != null && near.length > 0) {
                near[0] = selected;
            }
        } catch (ReflectiveOperationException error) {
            CompatibilityErrors.report(error);
        }
    }

    public static UpscaleFrame upscale(FrameContext frame, UpscaleFrame original) {
        Float near = near(frame);
        Float far = far(frame);
        if (near == null || far == null || original == null) {
            return original;
        }
        // The upscaler depth input is written with uCamera's overhead near and far, so describe the same range.
        return new UpscaleFrame(original.jitterX(), original.jitterY(), original.motionScaleX(),
                original.motionScaleY(), original.reset(), original.frameMs(), near, far,
                original.fovY(), original.metresPerUnit(), original.sharpness(),
                original.matrices(), original.camera());
    }

    @Patch(className = "viewpoint.render.FrameContext", methodName = "camera", strictMatch = true)
    public static final class CameraPatch {
        @Patch.OnExit
        public static void exit(@Patch.This Object frame, @Patch.Argument(0) Object program) {
            ProjectionDepth.cameraUniforms(program, frame);
        }
    }

    @Patch(className = "viewpoint.render.PackStages", methodName = "uniforms", strictMatch = true)
    public static final class PackPatch {
        @Patch.OnExit
        public static void exit(@Patch.Argument(0) GlProgram program, @Patch.Argument(1) FrameContext frame) {
            ProjectionDepth.cameraUniforms(program, frame);
        }
    }

    @Patch(className = "viewpoint.render.IrisUniforms", methodName = "matrices", strictMatch = true)
    public static final class IrisProjectionPatch {
        @Patch.OnExit
        public static void exit(@Patch.This Object uniforms, @Patch.Argument(0) FrameContext frame) {
            ProjectionDepth.irisProjection(uniforms, frame);
        }
    }

    @Patch(className = "viewpoint.render.IrisUniforms", methodName = "camera", strictMatch = true)
    public static final class IrisCameraPatch {
        @Patch.OnExit
        public static void exit(@Patch.This Object uniforms, @Patch.Argument(0) FrameContext frame) {
            ProjectionDepth.irisCamera(uniforms, frame);
        }
    }

    @Patch(className = "viewpoint.render.VendorInputs", methodName = "describe", strictMatch = true)
    public static final class UpscalePatch {
        @Patch.OnExit
        public static void exit(@Patch.Argument(0) FrameContext frame,
                @Patch.Return(readOnly = false) UpscaleFrame result) {
            result = ProjectionDepth.upscale(frame, result);
        }
    }
}
