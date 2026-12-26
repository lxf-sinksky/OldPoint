package oldpoint.viewpoint;

import me.zed_0xff.zombie_buddy.Patch;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import viewpoint.core.Frame;
import viewpoint.render.ChunkMeshData;
import viewpoint.render.FrameContext;
import viewpoint.render.SceneData;
import viewpoint.visibility.Edges;
import viewpoint.visibility.Owner;
import viewpoint.world.ChunkCache;
import zombie.characters.IsoPlayer;
import zombie.inventory.ItemContainer;
import zombie.iso.IsoGridSquare;
import zombie.iso.IsoObject;
import zombie.iso.objects.IsoDeadBody;
import zombie.iso.objects.IsoWorldInventoryObject;

/**
 * Vanilla tints the container selected in the loot window (mouse wheel or button), but Viewpoint only outlines
 * what the cursor is on, and only when it finds an action for it. Outline an aimed object Viewpoint left bare
 * (crafting workstations), and otherwise the selected loot container.
 */
public final class LootHighlight {
    private static volatile IsoObject selected;
    private static boolean failed;
    private static final int MAX_EXTRAS = 48;
    /** Containers Proximity Inventory shows together, sent from Lua on each loot window update. */
    private static volatile List<IsoObject> extras = List.of();
    private static final ArrayList<IsoObject> pending = new ArrayList<>();
    private static final Map<SceneData, List<Target>> extraTargets = Collections.synchronizedMap(new WeakHashMap<>());
    private static Method world;
    private static boolean drawingExtra, extrasFailed;
    private static Target saved;

    record Target(ChunkMeshData mesh, int owner, int square, int object) {}

    private LootHighlight() {}

    /** Called from Lua with the loot window's container object, or null when none should show. */
    public static void select(Object object) {
        selected = object instanceof IsoObject isoObject && !(object instanceof IsoPlayer) ? isoObject : null;
    }

    /** Lua: start a new list of extra loot containers. Lua runs on one thread, so the list needs no lock. */
    public static void beginExtras() {
        pending.clear();
    }

    public static void addExtra(Object object) {
        if (pending.size() < MAX_EXTRAS && object instanceof IsoObject isoObject && !(object instanceof IsoPlayer)
                && !(object instanceof IsoWorldInventoryObject)) {
            pending.add(isoObject);
        }
    }

    public static void endExtras() {
        extras = pending.isEmpty() ? List.of() : List.copyOf(pending);
    }

    /** The mesh, owner and object index Viewpoint's outline needs for a world object, or null. */
    static Target target(IsoObject object) {
        IsoGridSquare square = object.getSquare();
        if (square == null) {
            return null;
        }
        boolean body = object instanceof IsoDeadBody;
        int index = square.getObjects().indexOf(object);
        if (index < 0 && !body) {
            return null;
        }
        int local = Math.floorMod(square.getY(), 8) * 8 + Math.floorMod(square.getX(), 8);
        int kind = body || object.getSprite() == null ? 0 : Edges.ownerKind(object, object.getSprite());
        int owner = Owner.of(local, kind == Owner.NONE ? Owner.CONTENTS : kind);
        return new Target(ChunkCache.meshOn(square), owner, Owner.square(owner),
                body ? Owner.BODIES : Owner.object(local, index));
    }

    /** Game thread: resolve this frame's extra containers, so the drawing thread only reads them. */
    private static void captureExtras(Frame frame) {
        List<IsoObject> list = extras;
        if (extrasFailed || list.isEmpty()) {
            extraTargets.remove(frame.scene);
            return;
        }
        ArrayList<Target> targets = new ArrayList<>(list.size());
        try {
            for (IsoObject object : list) {
                Target t = target(object);
                if (t != null && t.mesh() != null) {
                    targets.add(t);
                }
            }
        } catch (RuntimeException | LinkageError error) {
            extrasFailed = true;
            System.out.println("[OldPoint] extra loot container outlines disabled: " + error);
            targets.clear();
        }
        if (targets.isEmpty()) {
            extraTargets.remove(frame.scene);
        } else {
            extraTargets.put(frame.scene, List.copyOf(targets));
        }
    }

    private static void set(SceneData scene, Target t) {
        scene.targetMesh = t.mesh();
        scene.targetOwner = t.owner();
        scene.targetSquare = t.square();
        scene.targetObject = t.object();
    }

    /** Before Viewpoint's outline mask: with nothing aimed, aim it at the first extra so the pass runs. */
    public static void beforeMask(FrameContext frame) {
        saved = null;
        if (drawingExtra || !CameraController.topDownActive() || frame.scene.targetMesh != null) {
            return;
        }
        List<Target> targets = extraTargets.get(frame.scene);
        if (targets == null || targets.isEmpty()) {
            return;
        }
        SceneData scene = frame.scene;
        saved = new Target(scene.targetMesh, scene.targetOwner, scene.targetSquare, scene.targetObject);
        set(scene, targets.get(0));
    }

    public static void afterMask(FrameContext frame) {
        if (saved != null) {
            set(frame.scene, saved);
            saved = null;
        }
    }

    public static boolean drawingExtra() {
        return drawingExtra;
    }

    /** After Viewpoint outlines its target, draw each other extra container into the same mask. */
    public static void afterWorld(Object renderer, FrameContext frame) {
        if (drawingExtra || extrasFailed || !CameraController.topDownActive()) {
            return;
        }
        List<Target> targets = extraTargets.get(frame.scene);
        if (targets == null || targets.isEmpty()) {
            return;
        }
        SceneData scene = frame.scene;
        Target original = new Target(scene.targetMesh, scene.targetOwner, scene.targetSquare, scene.targetObject);
        drawingExtra = true;
        try {
            if (world == null) {
                world = renderer.getClass().getDeclaredMethod("world", FrameContext.class);
                world.setAccessible(true);
            }
            for (Target t : targets) {
                if (t.equals(original)) {
                    continue;
                }
                set(scene, t);
                world.invoke(renderer, frame);
            }
        } catch (ReflectiveOperationException | RuntimeException error) {
            extrasFailed = true;
            System.out.println("[OldPoint] extra loot container outlines disabled: " + error);
        } finally {
            set(scene, original);
            drawingExtra = false;
        }
    }

    public static void apply(Frame frame) {
        if (failed || frame == null || !CameraController.topDownActive()) {
            return;
        }
        captureExtras(frame);
        // Viewpoint drops its outline when it finds no action for the aimed object (crafting
        // workstations), although a click still reaches it. Outline the aimed object first.
        ItemContainer container = ControllerLootNavigation.worldContainer();
        IsoObject active = container == null ? null : container.getParent();
        if (container != null && container.getContainingItem() != null) {
            active = container.getContainingItem().getWorldItem();
        }
        boolean switchModel = active != null && !(active instanceof IsoPlayer)
                && frame.lootVehicle == null && frame.lootCharacter == null;
        if (switchModel && active == frame.lootObject) {
            return;
        }
        IsoObject hovered = switchModel ? active : MouseInteraction.picked();
        IsoObject object = hovered != null ? hovered : selected;
        if (object == null) {
            return;
        }
        SceneData scene = frame.scene;
        boolean hovering = frame.lootObject != null
                || frame.lootSquare != null
                || frame.lootVehicle != null
                || frame.lootCharacter != null
                || scene.targetSquare >= 0;
        if (hovering && !switchModel) {
            return;
        }
        try {
            IsoGridSquare square = object.getSquare();
            if (square == null) {
                return;
            }
            if (object instanceof IsoWorldInventoryObject item) {
                // Loose items (a bag on the floor) are outlined through their own model.
                if (item.getItem() == null) {
                    return;
                }
                frame.lootSquare = square;
                frame.lootObject = null;
                scene.targetMesh = null;
                scene.targetSquare = -1;
                scene.targetObject = -1;
                frame.lootItems.clear();
                frame.lootItems.add(item.getItem());
                return;
            }
            boolean body = object instanceof IsoDeadBody;
            int index = square.getObjects().indexOf(object);
            if (index < 0 && !body) {
                return;
            }
            int local = Math.floorMod(square.getY(), 8) * 8 + Math.floorMod(square.getX(), 8);
            int kind = body || object.getSprite() == null ? 0 : Edges.ownerKind(object, object.getSprite());
            int owner = Owner.of(local, kind == Owner.NONE ? Owner.CONTENTS : kind);
            frame.lootSquare = square;
            frame.lootItems.clear();
            frame.lootObject = object;
            scene.targetMesh = ChunkCache.meshOn(square);
            scene.targetOwner = owner;
            scene.targetSquare = Owner.square(owner);
            scene.targetObject = body ? Owner.BODIES : Owner.object(local, index);
        } catch (RuntimeException | LinkageError error) {
            failed = true;
            System.out.println("[OldPoint] loot container highlight disabled: " + error);
        }
    }

    @Patch(className = "viewpoint.interact.LootMenu", methodName = "snapshot", strictMatch = false)
    public static final class SnapshotPatch {
        @Patch.OnExit
        public static void exit(@Patch.Argument(0) Object frame) {
            LootHighlight.apply((Frame) frame);
        }
    }
}
