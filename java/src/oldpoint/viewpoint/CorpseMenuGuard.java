package oldpoint.viewpoint;

import me.zed_0xff.zombie_buddy.Patch;
import zombie.iso.IsoObject;
import zombie.iso.objects.IsoDeadBody;

/**
 * With a shovel or broom in the inventory, the game's world menu code compares each clicked object's
 * sprite name with burnt floor names. A corpse's sprite has no name, so building any menu for a corpse
 * threw a NullPointerException: OldPoint's overhead right-click, and Viewpoint's look-at menu.
 * An empty name fails that check harmlessly, keeps the corpse's own options, and is removed afterwards.
 */
public final class CorpseMenuGuard {
    private static IsoDeadBody named;

    private CorpseMenuGuard() {}

    public static void enter(IsoObject object) {
        if (object instanceof IsoDeadBody body && body.spriteName == null && body.getSprite() != null
                && body.getSprite().getName() == null) {
            body.spriteName = "";
            named = body;
        }
    }

    public static void exit(IsoObject object) {
        IsoDeadBody body = named;
        if (body != null && body == object) {
            if ("".equals(body.spriteName)) {
                body.spriteName = null;
            }
            named = null;
        }
    }

    @Patch(className = "zombie.iso.ISWorldObjectContextMenuLogic", methodName = "fetch", strictMatch = true)
    public static final class FetchPatch {
        @Patch.OnEnter
        public static void enter(@Patch.Argument(1) IsoObject object) {
            CorpseMenuGuard.enter(object);
        }

        @Patch.OnExit(onThrowable = Throwable.class)
        public static void exit(@Patch.Argument(1) IsoObject object) {
            CorpseMenuGuard.exit(object);
        }
    }
}
