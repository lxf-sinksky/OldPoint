package oldpoint.viewpoint;

import org.joml.Vector3f;
import zombie.characters.IsoPlayer;
import zombie.core.Core;
import zombie.core.SpriteRenderer;
import zombie.iso.IsoWorld;
import zombie.iso.Vector2;
import zombie.ui.UIManager;
import zombie.vehicles.BaseVehicle;
import zombie.vehicles.VehiclePart;

/**
 * Vanilla BaseVehicle.renderUsableArea outlines the door or seat area the player can use, in the good highlight
 * colour. It draws iso debug lines, which the overhead view never shows. Draw the same
 * rectangles projected through the overhead camera.
 */
final class VehicleArea {
    /** Vanilla only lets a player use a vehicle part from a few tiles away; skip anything further. */
    private static final float REACH = 10;
    private static final float[] corners = new float[8];
    private static final Vector2 center = new Vector2();
    private static final Vector3f forward = new Vector3f();

    private VehicleArea() {}

    static void draw() {
        IsoPlayer player = IsoPlayer.getInstance();
        if (player == null || player.isDead() || !UIManager.visibleAllUi || !CameraController.topDownActive()
                || IsoWorld.instance == null || IsoWorld.instance.getCell() == null) {
            return;
        }
        for (BaseVehicle vehicle : IsoWorld.instance.getCell().getVehicles()) {
            if (vehicle != null && vehicle.getAlpha(IsoPlayer.getPlayerIndex()) != 0 && vehicle.getScript() != null
                    && Math.abs(vehicle.getX() - player.getX()) < REACH
                    && Math.abs(vehicle.getY() - player.getY()) < REACH) {
                drawFor(vehicle, player);
            }
        }
    }

    private static void drawFor(BaseVehicle vehicle, IsoPlayer player) {
        VehiclePart part = vehicle.getUseablePart(player);
        if (part == null) {
            return;
        }
        var area = vehicle.getScript().getAreaById(part.getArea());
        if (area == null || vehicle.areaPositionWorld(area, center) == null) {
            return;
        }
        var color = Core.getInstance().getGoodHighlitedColor();
        float r = color.getR();
        float g = color.getG();
        float b = color.getB();
        float floor = (float) Math.floor(vehicle.getZ());
        vehicle.getForwardVector(forward);
        rect(center.x, center.y, area.w, area.h / 2, floor, r, g, b);
        String id = part.getId();
        if (part.getDoor() != null && (id.contains("Left") || id.contains("Right"))) {
            // Vanilla also marks which end of the area the door hinges from.
            // Vanilla scales its forward vector here and keeps using it for the small rectangle.
            float scale = area.h / vehicle.getScript().getModelScale();
            forward.x *= scale;
            forward.z *= scale;
            float x = forward.x * area.h / 2;
            float y = forward.z * area.h / 2;
            if (id.contains("Front")) {
                rect(center.x + x, center.y + y, area.w, area.h / 8, floor, r, g, b);
            } else if (id.contains("Rear")) {
                rect(center.x - x, center.y - y, area.w, area.h / 8, floor, r, g, b);
            }
        }
    }

    /** CarController.drawRect: h along the vehicle's forward axis each way, w across it in total. */
    private static void rect(float x, float y, float w, float h, float floor, float r, float g, float b) {
        float fx = forward.x * h;
        float fy = forward.z * h;
        // forward x up: (-forward.z, 0, forward.x)
        float sx = -forward.z * w / 2;
        float sy = forward.x * w / 2;
        double z = Pointer.groundHeight(floor + 0.015);
        if (!Pointer.project(x + fx - sx, y + fy - sy, z, corners, 0)
                || !Pointer.project(x + fx + sx, y + fy + sy, z, corners, 2)
                || !Pointer.project(x - fx + sx, y - fy + sy, z, corners, 4)
                || !Pointer.project(x - fx - sx, y - fy - sy, z, corners, 6)) {
            return;
        }
        for (int i = 0; i < 4; i++) {
            int a = i * 2;
            int c = ((i + 1) % 4) * 2;
            SpriteRenderer.instance.renderlinef(
                    null, corners[a], corners[a + 1], corners[c], corners[c + 1], r, g, b, 0.9f, 2);
        }
    }
}
