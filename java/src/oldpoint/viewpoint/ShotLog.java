package oldpoint.viewpoint;

import java.util.ArrayDeque;
import zombie.characters.IsoZombie;
import zombie.core.Translator;
import java.util.LinkedHashSet;
import me.zed_0xff.zombie_buddy.Patch;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.characters.BodyDamage.BodyPartType;
import zombie.inventory.types.HandWeapon;
import zombie.iso.IsoObject;
import zombie.iso.objects.IsoWorldInventoryObject;
import zombie.vehicles.BaseVehicle;

/** Collect results within one synchronous combat resolution on the game thread. */
public final class ShotLog {
    private static boolean enabled;
    private static IsoPlayer shooter;
    private static final LinkedHashSet<String> hits = new LinkedHashSet<>();
    private static final ArrayDeque<String> completed = new ArrayDeque<>();

    private static final java.util.LinkedHashMap<IsoZombie, Result> targets = new java.util.LinkedHashMap<>();

    private static final class Result {
        float before = Float.NaN;
        float input;
        float returned;
        String reaction;
        boolean ignored;
        final LinkedHashSet<String> parts = new LinkedHashSet<>();
    }

    @Patch(className = "zombie.characters.IsoZombie", methodName = "Hit", strictMatch = false)
    public static final class ZombieHit {
        @Patch.OnEnter
        public static void enter(@Patch.This IsoZombie target, @Patch.Argument(1) IsoGameCharacter attacker,
                @Patch.Argument(2) float input, @Patch.Argument(3) boolean ignored) {
            ShotLog.snapshot(target, attacker, input, ignored);
        }

        @Patch.OnExit
        public static void exit(@Patch.This IsoZombie target, @Patch.Return(readOnly = true) float result) {
            ShotLog.returned(target, result);
        }
    }

    public static void returned(IsoZombie target, float value) {
        if (shooter == null) return;
        Result result = targets.get(target);
        if (result != null) result.returned += value;
    }

    public static void snapshot(IsoZombie target, IsoGameCharacter attacker, float input, boolean ignored) {

        if (shooter == null || shooter != attacker) return;
        Result result = targets.computeIfAbsent(target, key -> new Result());
        result.input += input;
        result.ignored |= ignored;
        if (Float.isNaN(result.before)) result.before = target.getHealth();
    }

    private static String amount(float value) {
        int n = Math.round(value * 1000);
        return n / 1000 + "." + Integer.toString(1000 + n % 1000).substring(1);
    }

    private static void appendTarget(IsoZombie target, Result result) {
        String line = "ID " + target.getID() + "  " + (!result.parts.isEmpty() ? String.join("/", result.parts)
                : result.reaction == null ? Translator.getText("UI_OldPoint_ShotRegionUnknown")
                : Translator.getText("UI_OldPoint_ShotReaction") + " " + result.reaction);
        float hp = Math.max(0, target.getHealth());
        if (Float.isFinite(result.before)) {
            line += "  " + Translator.getText("UI_OldPoint_ShotDamage") + " " + amount(Math.max(0, result.before - hp));
        }
        System.out.println("[OldPoint shot] id=" + target.getID() + " parts=" + result.parts
                + " reaction=" + result.reaction + " before=" + result.before + " after=" + target.getHealth() + " input=" + result.input
                + " ignored=" + result.ignored + " returned=" + result.returned + " dead=" + target.isDead());
        hits.add(line + "  " + (target.isDead() ? Translator.getText("UI_OldPoint_ShotDead")
                : Translator.getText("UI_OldPoint_ShotHealth") + " " + amount(hp)));
    }

    private ShotLog() {}

    static void configure(boolean value) {
        enabled = value;
        if (!value) {
            shooter = null;
            hits.clear();
            targets.clear();
            completed.clear();
        }
    }

    public static void begin(IsoGameCharacter attacker, HandWeapon weapon) {
        ImprovedAim.beginShot(attacker, weapon);
        shooter = null;
        if (enabled && attacker instanceof IsoPlayer player && player == IsoPlayer.getInstance()
                && weapon != null && weapon.isRanged() && !player.isDoShove()
                && !player.isPerformingShoveAnimation() && !player.isRangedWeaponEmpty()) {
            hits.clear();
            targets.clear();
            shooter = player;
        }
    }

    @Patch(className = "zombie.CombatManager", methodName = "processTargetedHit")
    public static final class TargetedHit {
        @Patch.OnEnter
        public static void enter(@Patch.Argument(1) IsoGameCharacter attacker,
                @Patch.Argument(2) IsoGameCharacter target, @Patch.Argument(3) zombie.core.physics.RagdollBodyPart part) {
            ShotLog.recordPart(attacker, target, part);
        }
    }

    @Patch(className="zombie.CombatManager",methodName="createCombatData",strictMatch=true)
    public static final class Reaction {
        @Patch.OnEnter public static void enter(@Patch.Argument(0) HandWeapon weapon,
                @Patch.Argument(1) IsoGameCharacter attacker,@Patch.Argument(2) IsoGameCharacter target,
                @Patch.Argument(3) zombie.core.physics.RagdollBodyPart part) {
            ShotLog.reaction(attacker,target,part);
        }
    }
    public static void reaction(IsoGameCharacter attacker,IsoGameCharacter target,zombie.core.physics.RagdollBodyPart part) {
        if (shooter==null || shooter!=attacker || !(target instanceof IsoZombie z) || part==null) return;
        Result r=targets.get(z);
        if (r!=null && r.parts.isEmpty()) r.reaction=regionName(part);
    }

    public static void recordPart(IsoGameCharacter attacker, IsoGameCharacter target, zombie.core.physics.RagdollBodyPart part) {
        if (shooter == null || shooter != attacker || !(target instanceof zombie.characters.IsoZombie) || part == null) return;
        String name=regionName(part);
        if(name!=null) targets.computeIfAbsent((IsoZombie)target,key->new Result()).parts.add(name);
    }
    private static String regionName(zombie.core.physics.RagdollBodyPart part) {
        BodyPartType region = switch (part) {
            case BODYPART_HEAD -> BodyPartType.Head;
            case BODYPART_SPINE -> BodyPartType.Torso_Upper;
            case BODYPART_PELVIS -> BodyPartType.Torso_Lower;
            case BODYPART_LEFT_UPPER_LEG -> BodyPartType.UpperLeg_L;
            case BODYPART_RIGHT_UPPER_LEG -> BodyPartType.UpperLeg_R;
            case BODYPART_LEFT_LOWER_LEG -> BodyPartType.LowerLeg_L;
            case BODYPART_RIGHT_LOWER_LEG -> BodyPartType.LowerLeg_R;
            case BODYPART_LEFT_UPPER_ARM -> BodyPartType.UpperArm_L;
            case BODYPART_RIGHT_UPPER_ARM -> BodyPartType.UpperArm_R;
            case BODYPART_LEFT_LOWER_ARM -> BodyPartType.ForeArm_L;
            case BODYPART_RIGHT_LOWER_ARM -> BodyPartType.ForeArm_R;
            default -> null;
        };
        return region==null ? null : BodyPartType.getDisplayName(region);
    }
    public static void object(IsoObject object) {
        if (shooter == null || object == null) {
            return;
        }
        String id = object.getSpriteName();
        if (object instanceof IsoWorldInventoryObject placed && placed.getItem() != null) {
            id = placed.getItem().getFullType();
        } else if (object instanceof BaseVehicle vehicle) {
            id = vehicle.getScriptName();
        }
        hits.add(id == null ? object.getObjectName() : id);
    }

    public static void finish() {
        ImprovedAim.endShot();
        if (shooter != null) {
            if (completed.size() == 16) {
                completed.removeFirst();
            }
            targets.forEach(ShotLog::appendTarget);
            targets.clear();
            completed.addLast(String.join(", ", hits));
            shooter = null;
        }
    }

    static String poll() {
        return completed.pollFirst();
    }

    @Patch(className = "zombie.CombatManager", methodName = "attackCollisionCheck")
    public static final class Attack {
        @Patch.OnEnter
        public static void enter(@Patch.Argument(0) IsoGameCharacter player, @Patch.Argument(1) HandWeapon weapon) {
            ShotLog.begin(player, weapon);
        }

        @Patch.OnExit(onThrowable = Throwable.class)
        public static void exit() {
            ShotLog.finish();
        }
    }

    @Patch(className = "zombie.CombatManager", methodName = "addTargetHitObject")
    public static final class ObjectHit {
        @Patch.OnEnter
        public static void enter(@Patch.Argument(1) IsoObject target) {
            ShotLog.object(target);
        }
    }
}
