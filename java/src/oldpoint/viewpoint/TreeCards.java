package oldpoint.viewpoint;

/** Native folded cards share the exact CPU-selected IsoTree tiles with 3D trees. */
public final class TreeCards {
    private TreeCards() {}

    private static final String DATA =
            CutawayData.SHADER
                    + """
        uniform int uOPTreeEnabled;
        uniform int uOPTreeOffset;
        uniform vec4 uOPTreeGrid;
        uniform float uOPTreeFloor;
        uniform vec3 uOPTreeOrigin;
        float oldPointTreeFade(vec3 root, int model) {
          if (uOPTreeEnabled==0) return 0.0;
          vec3 world=root+uOPTreeOrigin;
          if (abs(world.y-uOPTreeFloor)>0.2) return 0.0;
          ivec2 cell=ivec2(floor(-world.xz))-ivec2(uOPTreeGrid.xy);
          ivec2 size=ivec2(uOPTreeGrid.zw);
          if (any(lessThan(cell,ivec2(0))) || any(greaterThanEqual(cell,size))) return 0.0;
          int index=2*(cell.y*size.x+cell.x);
          vec4 pair=texelFetch(uOPData,uOPTreeOffset+index/4);
          if (model>=0 && int(pair[index%4+1])!=model+1) return 0.0;
          return smoothstep(0.0,1.0,pair[index%4]);
        }
        """;

    public static String library(String path, String source) {
        if (source == null) {
            return null;
        }
        if (path.equals("lib/mesh_vertex.glsl") && !source.contains("float oldPointTreeFade")) {
            return source.replace("MeshVertex meshVertex(vec3 eye, vec3 viewer) {",
                            DATA + "\nMeshVertex meshVertex(vec3 eye, vec3 viewer) {")
                    .replace(
                            "v.local = vec3(-v.pos.x, v.pos.y - v.mesh.w, -v.pos.z);",
                            "if (uPlants!=0 && (v.flags & FLAG_GRASS)==0 && oldPointTreeFade(foot+v.mesh.xyz,-1)>=1.0) v.hidden=true;\n  v.local = vec3(-v.pos.x, v.pos.y - v.mesh.w, -v.pos.z);");
        }
        if (path.equals("shadow.vert") && !source.contains("uOPTreeMaskPass")) {
            return source.replace("void main() {", DATA + "\nuniform int uOPTreeMaskPass;\nvoid main() {")
                    .replace(
                            "  vAnchor = pos;",
                            """
                      if (uOPTreeMaskPass!=0 && (uPlants==0 || (vFlags & FLAG_GRASS)!=0 || oldPointTreeFade(foot+offset,-1)<1.0)) {
                        gl_Position=vec4(2.0,2.0,2.0,1.0); return;
                      }
                      vAnchor = pos;
                    """);
        }
        return source;
    }
}
