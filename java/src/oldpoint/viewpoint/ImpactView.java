package oldpoint.viewpoint;

import me.zed_0xff.zombie_buddy.Patch;
import org.joml.Vector3f;
import viewpoint.render.MousePick;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.iso.IsoGridSquare;

public final class ImpactView {
    private static final float H = 2.4494896f;
    private static final class Work {
        boolean picked;
        WindowSurface.Pane pane;
        final zombie.iso.Vector2 cursor = new zombie.iso.Vector2();
        final Vector3f origin = new Vector3f(), direction = new Vector3f(), floor = new Vector3f();
    }
    private static final ThreadLocal<Work> work = ThreadLocal.withInitial(Work::new);

    // Intersect the current ray at the depth of the visible surface, never reuse stale mouse XY.
    static boolean surface(IsoPlayer p, Vector3f origin, Vector3f dir, Vector3f out) {
        var hit = MousePick.hit;
        int mx=zombie.input.Mouse.getXA(), my=zombie.input.Mouse.getYA();
        if (GamepadAim.bound(p)) {
            var cursor=work.get().cursor;
            if (!Pointer.gamepadCursor(cursor)) return false;
            mx=Math.round(cursor.x);
            my=Math.round(cursor.y);
        }
        SceneInspector.request(mx, my);
        if (hit == null || hit.ask() == null
                || hit.ask().screenWidth() != zombie.core.Core.getInstance().getScreenWidth()
                || hit.ask().screenHeight() != zombie.core.Core.getInstance().getScreenHeight()
                || !Double.isFinite(hit.x()) || !Double.isFinite(hit.y())
                || Math.abs(hit.ask().x()-mx) > 3
                || Math.abs(hit.ask().y()-my) > 3
                || !Double.isFinite(hit.z()) || hit.z() < -32 || hit.z() > 32) return false;
        float t = ((float)hit.z()*H-origin.y)/dir.y;
        float x = origin.x+t*dir.x, y = origin.z+t*dir.z;
        if (!(t > 0 && Math.hypot(x-hit.x(), y-hit.y()) < 0.35 + Math.hypot(
                ImprovedAim.offsetX(), ImprovedAim.offsetY())*0.1)) return false;
        if (SceneInspector.surface(hit, origin, dir, out)) {
            work.get().pane = SceneInspector.selectedPane();
            return true;
        }
        // Grid walls lie near integral X or Y. Only constrain a spread sample on vertical surfaces.
        if (Math.abs(hit.z()-Math.rint(hit.z()))>.02 && (ImprovedAim.offsetX()!=0 || ImprovedAim.offsetY()!=0)) {
            double ex=Math.abs(hit.x()-Math.rint(hit.x())), ey=Math.abs(hit.y()-Math.rint(hit.y()));
            if (Math.min(ex,ey)<.08) {
                double dt=ex<ey ? (hit.x()-x)/dir.x : (hit.y()-y)/dir.z;
                if (Math.abs(dt)<2 && t+dt>0) {
                    out.set(x+(float)dt*dir.x,(float)hit.z()*H+(float)dt*dir.y,y+(float)dt*dir.z);
                    return true;
                }
            }
        }
        out.set(x, (float)hit.z()*H, y);
        return true;
    }

    static Vector3f point(IsoPlayer p) {
        Work w = work.get();
        w.pane = null;
        if (!Pointer.ballisticsRay(p.getZ(), w.origin, w.direction, w.floor)) return null;
        var c = p.getBallisticsController();
        if (c != null && c.getNumberOfCameraTargets()>0) {
            float[] h = c.getCameraTargets();
            if (h != null && h.length>=5 && Float.isFinite(h[2])) {
                float t = (h[2]-w.origin.y)/w.direction.y;
                if (t>0 && Math.hypot(w.origin.x+t*w.direction.x-h[1], w.origin.z+t*w.direction.z-h[3])<0.25)
                    return w.floor.set(h[1],h[2],h[3]);
            }
        }
        w.picked=surface(p,w.origin,w.direction,w.floor);
        return w.floor;
    }

    private record Shot(IsoPlayer player, Vector3f end, boolean surface, WindowSurface.Pane pane) {}
    private static volatile Shot last;
    static void capture(IsoPlayer p) {
        Work w=work.get();
        w.picked=false;
        var v = point(p);
        if (v == null) {
            last = null;
            return;
        }
        boolean surface = v == w.floor && (w.picked || (Math.abs(v.y/H - Math.rint(v.y/H)) < .002
                && p.getCell().getGridSquare((int)Math.floor(v.x), (int)Math.floor(v.z), Math.round(v.y/H)) != null));
        last = new Shot(p, new Vector3f(v.x, v.z, v.y/H), surface, w.pane);
    }
    public static void direct(Object controller,zombie.iso.Vector3 start,zombie.iso.Vector3 dir) {
        var p=IsoPlayer.getInstance();
        if (p==null || p.getBallisticsController()!=controller || !CameraController.topDownActive()
                || start==null || dir==null || Math.hypot(start.x-p.getX(),start.y-p.getY())>3) return;
        Shot s=last;
        float x,y,z;
        if (ImprovedAim.firing(p) && s!=null && s.player==p) {
            x=s.end.x; y=s.end.y; z=s.end.z;
        } else {
            if (!ImprovedAim.showing()) return;
            var pt=point(p);
            if (pt==null) return;
            x=pt.x; y=pt.z; z=pt.y/H;
        }
        float dx=x-start.x,dy=y-start.y,dz=z-start.z;
        if (Float.isFinite(dx+dy+dz) && dx*dx+dy*dy+dz*dz>.0001f) {
            dir.set(dx,dy,dz);
            dir.normalize();
        }
    }
    public static void submit(zombie.core.physics.BallisticsController c) {
        var p=IsoPlayer.getInstance();
        if (c==null || !ImprovedAim.firing(p) || p.getBallisticsController()!=c
                || c.getID()!=p.getID() || last==null || last.player!=p) return;
        var dir=c.getMuzzleDirection();
        direct(c,c.getMuzzlePosition(),dir);
        float len=(float)Math.sqrt(dir.x*dir.x+dir.y*dir.y+dir.z*dir.z*H*H);
        if (len>0 && Float.isFinite(len)) {
            zombie.core.physics.Bullet.updateBallisticsMuzzleAimDirection(p.getID(),dir.x/len,dir.z*H/len,dir.y/len);
            ImprovedAim.raySubmitted(p);
        }
    }
    @Patch(className="zombie.core.physics.BallisticsController",methodName="calculateMuzzlePosition",strictMatch=true)
    public static final class Direction {
        @Patch.OnExit public static void exit(@Patch.This Object c,@Patch.Argument(0) zombie.iso.Vector3 pos,
                @Patch.Argument(1) zombie.iso.Vector3 dir) { ImpactView.direct(c,pos,dir); }
    }
    @Patch(className="zombie.core.physics.BallisticsController",methodName="getTargets",strictMatch=true)
    public static final class Query {
        @Patch.OnEnter public static void enter(@Patch.This zombie.core.physics.BallisticsController c,
                @Patch.Argument(value=0,readOnly=false) float range) {
            ImpactView.submit(c);
            range=ImpactView.limit(c,range);
        }
    }
    public static float limit(zombie.core.physics.BallisticsController c,float range) {
        Shot s=last;
        if(c==null || s==null || !ImprovedAim.firing(s.player) || s.player.getBallisticsController()!=c || !s.surface) return range;
        var m=c.getMuzzlePosition();
        float d=new Vector3f(s.end).sub(m.x,m.y,m.z).mul(1,1,H).length();
        return Float.isFinite(d) ? Math.min(range,d+.02f) : range;
    }
    public static Vector3f endpoint(IsoGameCharacter actor,float range) {
        Shot s=last;
        if(s==null || s.player.getBallisticsController()==null || actor!=s.player || !ImprovedAim.firing(s.player) || !s.end.isFinite()) return null;
        var m=s.player.getBallisticsController().getMuzzlePosition();
        float d=new Vector3f(s.end).sub(m.x,m.y,m.z).mul(1,1,H).length();
        if(!(d>.001f && range>0)) return null;
        return d<=range ? s.end : new Vector3f(m.x,m.y,m.z).lerp(s.end,range/d);
    }
    @Patch(className="zombie.CombatManager",methodName="missedShot",strictMatch=true)
    public static final class Miss {
        @Patch.OnEnter public static void enter(@Patch.Argument(0) IsoGameCharacter actor,@Patch.Argument(1) float range,
                @Patch.Argument(value=2,readOnly=false) float x,@Patch.Argument(value=3,readOnly=false) float y,
                @Patch.Argument(value=4,readOnly=false) float z) {
            Vector3f p=ImpactView.endpoint(actor,range);
            if(p!=null) { x=p.x; y=p.y; z=p.z; }
        }
    }
    @Patch(className="zombie.CombatManager",methodName="addTracerEffect",strictMatch=true)
    public static final class Clear {
        @Patch.OnEnter(skipOn=true) public static boolean enter(@Patch.Argument(0) IsoGameCharacter actor,
                @Patch.Argument(1) float range) { return ImpactView.clear(actor,range); }
    }
    public static boolean clear(IsoGameCharacter actor,float range) {
        Vector3f end=endpoint(actor,range);
        if(end==null || zombie.network.GameClient.client) return false;
        zombie.iso.objects.IsoBulletTracerEffects.getInstance().addEffect(actor,range,end.x,end.y,end.z,null);
        return true;
    }
    static void reset() { last=null; }
    @Patch(className="zombie.CombatManager",methodName="addTracerEffect",strictMatch=true)
    public static final class Contact {
        @Patch.OnEnter public static void enter(@Patch.Argument(0) IsoGameCharacter actor,
                @Patch.Argument(1) float range,@Patch.Argument(value=2,readOnly=false) float x,@Patch.Argument(value=3,readOnly=false) float y,
                @Patch.Argument(value=4,readOnly=false) float z,@Patch.Argument(5) IsoGridSquare square) {
            if(square!=null) {
                Vector3f p=ImpactView.contact(actor,range,square);
                if(p!=null) { x=p.x; y=p.y; z=p.z; }
            }
        }
    }
    public static Vector3f contact(IsoGameCharacter actor,float range,IsoGridSquare square) {
        Vector3f end=endpoint(actor,range);
        if(end==null) return null;
        var m=last.player.getBallisticsController().getMuzzlePosition();
        Vector3f hit=PickTargets.impact(square,new Vector3f(m.x,m.z*H,m.y),new Vector3f(end.x,end.z*H,end.y));
        // Keep the pane at a shared edge, but preserve an earlier surface in the same square.
        if (last.pane != null && last.pane.window().getSquare() == square
                && end == last.end && (hit == null || hit.distanceSquared(end) <= 0.0025f)) {
            return end;
        }
        if(hit==null && last.surface && end==last.end && Math.abs(end.x-square.getX()-.5)<.55
                && Math.abs(end.y-square.getY()-.5)<.55 && Math.abs(end.z-square.getZ()-.5)<.55) hit=end;
        return hit;
    }
}
