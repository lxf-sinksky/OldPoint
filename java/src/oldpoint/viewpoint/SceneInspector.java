package oldpoint.viewpoint;

import java.util.Locale;
import org.joml.Vector3f;
import viewpoint.packs.ModelPacks;
import viewpoint.packs.PackBind;
import viewpoint.render.MousePick;
import viewpoint.render.PackModel;
import viewpoint.world.TileMesh;
import viewpoint.world.TileMeshes;
import viewpoint.world.WorldMesher;
import zombie.core.Core;
import zombie.core.SpriteRenderer;
import zombie.core.Translator;
import zombie.input.Mouse;
import zombie.iso.IsoMovingObject;
import zombie.iso.IsoObject;
import zombie.iso.IsoWorld;
import zombie.ui.TextManager;
import zombie.ui.UIFont;
import zombie.ui.UIManager;

/** Read-only UI overlay. No native selection, highlight flags or interaction caches are changed. */
final class SceneInspector {
    private static final float H = 2.4494896f;
    private static long nextScan;
    private static int lastX, lastY;
    private static String coordinates, label, details;
    private static Box box;
    private static boolean estimated;
    private static final zombie.iso.Vector2 cursor = new zombie.iso.Vector2();
    private static MousePick.Hit cachedHit;
    private static Match cachedMatch;
    private static long expires;

    private record Match(IsoObject object, TileMesh mesh, PackBind pack, zombie.core.textures.Texture texture,
            WindowSurface.Pane pane) {}

    static void clear() {
        cachedHit = null;
        cachedMatch = null;
        box = null;
        nextScan = 0;
    }

    static void request(int x, int y) {
        int w = Core.getInstance().getScreenWidth(), h = Core.getInstance().getScreenHeight();
        var ask = MousePick.ask;
        if (ask == null || ask.x() != x || ask.y() != y || ask.screenWidth() != w || ask.screenHeight() != h) {
            MousePick.ask = new MousePick.Ask(x, y, w, h);
        }
    }

    private static Match match(MousePick.Hit hit) {
        long now = System.nanoTime();
        if (now >= expires || !hit.equals(cachedHit)
                || cachedMatch != null && cachedMatch.pane != null && !cachedMatch.pane.valid()) {
            cachedMatch = find(hit);
            cachedHit = hit;
            expires = now + 50_000_000L;
        }
        return cachedMatch;
    }

    // A model box is useful for the inspector but does not describe a visible surface.
    static boolean surface(MousePick.Hit hit, Vector3f origin, Vector3f direction, Vector3f out) {
        if (IsoWorld.instance == null || IsoWorld.instance.getCell() == null) {
            return false;
        }
        Match selected = match(hit);
        if (selected != null && selected.pane != null) {
            return selected.pane.project(origin, direction, out);
        }
        if (selected == null || selected.mesh == null || selected.object.getSquare() == null
                || !selected.texture.isReady()) {
            return false;
        }
        float distance = PickTargets.surfaceDistance(selected.mesh, selected.texture, selected.object,
                origin, direction);
        if (!Float.isFinite(distance) || distance <= 0) {
            return false;
        }
        out.set(origin).fma(distance, direction);
        return true;
    }

    static WindowSurface.Pane selectedPane() {
        return cachedMatch == null ? null : cachedMatch.pane;
    }

    static void draw(boolean debug) {
        if (!CameraController.topDownActive() || !UIManager.visibleAllUi || IsoWorld.instance == null
                || IsoWorld.instance.getCell() == null) {
            return;
        }
        int x = Mouse.getXA(), y = Mouse.getYA();
        if (ImprovedAim.showing()) {
            if (!ImprovedAim.cursor(cursor)) {
                return;
            }
            x = Math.round(cursor.x);
            y = Math.round(cursor.y);
        } else if (!debug) {
            return;
        }
        int w = Core.getInstance().getScreenWidth(), h = Core.getInstance().getScreenHeight();
        if (x < 0 || y < 0 || x >= w || y >= h) {
            return;
        }
        request(x, y);
        var hit = MousePick.hit;
        if (hit == null || hit.ask() == null || hit.ask().screenWidth() != w || hit.ask().screenHeight() != h
                || hit.ask().x() != x || hit.ask().y() != y || !Double.isFinite(hit.x())
                || !Double.isFinite(hit.y()) || !Double.isFinite(hit.z())) {
            return;
        }
        long now = System.nanoTime();
        if (now >= nextScan) {
            nextScan = now + 50_000_000L;
            lastX = x;
            lastY = y;
            Match selected = match(hit);
            if (debug) {
                inspect(hit, selected);
            } else {
                coordinates = null;
            }
        }
        if (!debug || coordinates == null || x != lastX || y != lastY) {
            return;
        }
        if (box != null) {
            box.draw();
        }
        int top = h / 8;
        int step = TextManager.instance.getFontHeight(UIFont.Medium) + 3;
        line(top, coordinates);
        line(top + step, label);
        if (details != null) {
            line(top + 2 * step, details);
        }
    }

    private static void line(int y, String text) {
        var font = TextManager.instance;
        font.DrawString(UIFont.Medium, 25, y + 1, text, 0, 0, 0, 1);
        font.DrawString(UIFont.Medium, 24, y, text, box == null || estimated ? 1 : 0.3,
                estimated ? 0.8 : 1, estimated ? 0.2 : 1, 1);
    }

    private static void inspect(MousePick.Hit hit, Match match) {
        coordinates = String.format(Locale.ROOT, "X %.3f   Y %.3f   Z %.3f", hit.x(), hit.y(), hit.z());
        box = null;
        estimated = false;
        details = null;
        if (match == null) {
            label = Translator.getText("UI_OldPoint_PickUnknown");
            return;
        }
        var obj = match.object;
        var sprite = obj.getSprite();
        if (match.pane != null) {
            var p = match.pane.point();
            coordinates = String.format(Locale.ROOT, "X %.3f   Y %.3f   Z %.3f", p.x, p.z, p.y / H);
        }
        estimated = match.pack != null;
        String kind = Translator.getText(estimated ? "UI_OldPoint_PickBounds" : "UI_OldPoint_PickSurface");
        label = kind + "   " + obj.getObjectName() + "   " + (sprite.getName() == null ? "" : sprite.getName());
        details = Translator.getText("UI_OldPoint_PickSprite") + " " + sprite.id
                + "   " + Translator.getText("UI_OldPoint_PickIndex") + " " + obj.getObjectIndex();
        box = new Box();
        box.include(match);
    }

    private static Match find(MousePick.Hit hit) {
        var cell = IsoWorld.instance.getCell();
        int x = (int) Math.floor(hit.x()), y = (int) Math.floor(hit.y()), z = (int) Math.floor(hit.z());
        Vector3f point = new Vector3f((float) hit.x(), (float) hit.z() * H, (float) hit.y());
        Vector3f direction = new Vector3f(hit.dirX(), hit.dirUp(), hit.dirY()).normalize();
        if (!direction.isFinite()) {
            return null;
        }
        var pane = WindowSurface.find(hit, point, direction);
        if (pane != null) {
            return new Match(pane.window(), null, null, null, pane);
        }
        Match best = null;
        float error = 0.08f;
        for (int level = z; level >= z - 1; level--) {
            for (int i = 0; i < 9; i++) {
                var square = cell.getGridSquare(x + i % 3 - 1, y + i / 3 - 1, level);
                if (square == null || Interior.blackRoom(null, square.getX(), square.getY(), level)) {
                    continue;
                }
                Object list = SquareObjects.of(square);
                for (int n = 0, count = SquareObjects.size(list); n < count; n++) {
                    IsoObject obj = SquareObjects.get(list, n);
                    if (obj == null || obj instanceof IsoMovingObject || obj.getSquare() != square
                            || obj.getSprite() == null || obj.getSprite().solidfloor) {
                        continue;
                    }
                    var sprite = obj.getSprite();
                    PackBind pack = ModelPacks.bind(sprite);
                    if (pack != null && pack.model.state() == PackModel.RESIDENT) {
                        if (best == null && PickTargets.packDistance(pack, obj, point, direction) <= 0.01f) {
                            best = new Match(obj, null, pack, null, null);
                        }
                        continue;
                    }
                    if (WorldMesher.hasModel(obj)) {
                        continue;
                    }
                    var texture = sprite.getTextureForCurrentFrame(obj.getDir(), obj);
                    if (texture == null || !texture.isReady()) {
                        continue;
                    }
                    TileMesh mesh = TileMeshes.get(sprite, texture, null);
                    float score = PickTargets.surfaceError(mesh, texture, obj, hit);
                    if (score < error) {
                        best = new Match(obj, mesh, null, texture, null);
                        error = score;
                    }
                }
            }
        }
        return best;
    }

    private static final class Box {
        private final float[] screen = new float[2];
        private float left = Float.POSITIVE_INFINITY, top = Float.POSITIVE_INFINITY;
        private float right = Float.NEGATIVE_INFINITY, bottom = Float.NEGATIVE_INFINITY;

        void include(Match match) {
            if (match.pane != null) {
                var pane = match.pane;
                for (int i = 0; i < 4; i++) {
                    float inset = WindowSurface.inset(pane.tall());
                    float along = (i & 1) == 0 ? inset : 1 - inset;
                    float height = i < 2 ? WindowSurface.bottom(pane.tall()) : WindowSurface.top(pane.tall());
                    add(pane.x() + (pane.north() ? along : 0), pane.y() + (pane.north() ? 0 : along),
                            pane.z() * H + height);
                }
                return;
            }
            var square = match.object.getSquare();
            float x = square.getX() + 0.5f, y = square.getY() + 0.5f;
            float z = square.getZ() * H + WorldMesher.rise(match.object);
            PackBind pack = match.pack;
            if (pack == null) {
                float[] v = match.mesh.data;
                for (int i = 0; i + 7 < v.length; i += 8) {
                    add(x + v[i], y + v[i + 2], z + v[i + 1]);
                }
                return;
            }
            // Invert the model-space transform used by PickTargets.packDistance.
            float[] bounds = pack.model.bounds();
            boolean turns = PackBind.turns(match.object.getSprite());
            float c = turns ? pack.cos : 1, s = turns ? pack.sin : 0;
            for (int i = 0; i < 8; i++) {
                float a = bounds[(i & 1) * 3] * pack.scale;
                float b = bounds[1 + ((i >> 1) & 1) * 3] * pack.scale;
                float d = bounds[2 + (i >> 2) * 3] * pack.scale;
                add(x + pack.x - c * a + s * d, y + pack.y - s * a - c * d, z + pack.z + b);
            }
        }

        void add(float x, float y, float height) {
            if (Pointer.project(x, y, height / H, screen, 0)) {
                left = Math.min(left, screen[0]);
                right = Math.max(right, screen[0]);
                top = Math.min(top, screen[1]);
                bottom = Math.max(bottom, screen[1]);
            }
        }

        void draw() {
            if (left > right || top > bottom) {
                return;
            }
            edge(left, top, right, top);
            edge(right, top, right, bottom);
            edge(right, bottom, left, bottom);
            edge(left, bottom, left, top);
        }

        void edge(float x, float y, float u, float v) {
            SpriteRenderer.instance.renderlinef(null, x, y, u, v, estimated ? 1 : 0.3f,
                    estimated ? 0.8f : 1, estimated ? 0.2f : 1, 0.95f, 2);
        }
    }
}
