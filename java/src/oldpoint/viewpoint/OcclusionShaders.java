package oldpoint.viewpoint;

/** Shader source transformations for built-in and Iris paths, independent of capture and drawing state. */
final class OcclusionShaders {
    private OcclusionShaders() {}

    private static final String TERRAIN =
            CutawayData.SHADER
                    + """
        flat in float vOPSourceBase;
        flat in int vOPGeneratedRoof;
        flat in int vOPObjectKind;
        flat in vec3 vOPObjectRoot;
        uniform int uOPAtlasIdentity;
        in vec3 vOPStructure;
        in vec3 vOPLift;
        flat in float vOPTreeFade;
        flat in vec3 vOPPlantBase;
        uniform int uOPInterior;
        uniform int uOPRoundedWalls;
        uniform float uOPHiddenWallOpacity;
        uniform vec3 uOPOrigin;
        uniform float uOPFloor;
        uniform int uOPForeignUpperCount;
        uniform int uOPRoomShadeCount;
        uniform int uOPRoomShadeOffset;
        uniform vec3 uOPEye;
        float opRoomAt(vec2 tile) {
          for (int i=0;i<uOPRoomShadeCount;i++) {
            vec4 r=texelFetch(uOPData,uOPRoomShadeOffset+i*2);
            if (all(greaterThanEqual(tile,r.xy)) && all(lessThan(tile,r.zw)))
              return texelFetch(uOPData,uOPRoomShadeOffset+i*2+1).x;
          }
          return 1.0;
        }
        float oldPointRoomLight() {
          if (uOPInterior==0 || uOPRoomShadeCount==0) return 1.0;
          vec3 world=vOPStructure+uOPOrigin;
          if (world.y<uOPFloor-2.4494896-0.05 || world.y>=uOPFloor-0.015) return 1.0;
          vec2 tile=-world.xz;
          // Sample the visible side of a wall, even when both faces share a grid plane.
          if (vOPObjectKind==0 && abs(vNormal.y)<0.5 && (vFlags & FLAG_SINGLE_SIDED)!=0
              && (vFlags & (FLAG_BILLBOARD | FLAG_FACING))==0) {
            int axis=abs(vNormal.z)>=abs(vNormal.x)?1:0;
            float plane=round(tile[axis]);
            if (abs(tile[axis]-plane)<0.06) {
              vec2 eye=-(uOPEye+uOPOrigin).xz;
              tile[axis]=plane+(eye[axis]<plane?-0.02:0.02);
            }
          }
          return opRoomAt(tile);
        }
        uniform vec3 uOPPlayer;
        uniform vec3 uOPDirection;
        uniform int uOPRoomCount;
        uniform int uOPWallCount;
        uniform int uOPStructureWallCount;
        uniform int uOPBoundaryCount;
        // Fit the end silhouette to vanilla wallcutaways.png: horizontal
        // distances span a wall tile, heights span a storey. Separate radii
        // avoid treating that rectangular coordinate system as a square.
        float oldPointRoundedWallHeight(float along) {
          float x=clamp(along,0.0,1.0);
          float highHeight=1.0, lowHeight=0.1, leftX=0.125;
          float topWidth=0.125, topHeightRadius=0.08333333;
          float innerWidth=0.1875, innerHeight=0.08333333;
          float topHeight=lowHeight;
          float arcStartX=leftX-topWidth;
          if (x<arcStartX) {
            topHeight=highHeight;
          } else if (x<leftX) {
            float t=clamp((x-arcStartX)/topWidth,0.0,1.0);
            topHeight=highHeight-topHeightRadius+topHeightRadius*sqrt(max(0.0,1.0-t*t));
          } else if (x<leftX+innerWidth) {
            float t=clamp((x-(leftX+innerWidth))/innerWidth,-1.0,0.0);
            topHeight=lowHeight+innerHeight*(1.0-sqrt(max(0.0,1.0-t*t)));
          }
          return topHeight;
        }
        bool oldPointRoom(vec2 tile) {
          vec2 playerTile=-(uOPPlayer+uOPOrigin).xz;
          // Bound large rooms by a local exploration area, independent of zoom.
          if (any(greaterThan(abs(tile-playerTile),vec2(10.75)))) return false;
          for (int i=0;i<uOPRoomCount;i++) {
            vec4 r=opRoom(i);
            if (all(greaterThanEqual(tile,r.xy)) && all(lessThan(tile,r.zw))) return true;
          }
          return false;
        }
        uniform vec3 uOPViewRight;
        uniform vec3 uOPViewUp;
        uniform vec3 uOPViewForward;
        int oldPointOwnFace(vec2 tile) {
          if (abs(vNormal.y)>0.5) return 0;
          int kind=abs(vNormal.z)>=abs(vNormal.x)?1:2;
          vec2 eye=-(uOPEye+uOPOrigin).xz;
          for (int i=0;i<uOPBoundaryCount;i++) {
            vec4 r=opOccupied(i);
            if (int(abs(r.w))!=kind) continue;
            float plane=kind==1?tile.y-r.y:tile.x-r.x;
            float along=kind==1?tile.x-r.x:tile.y-r.y;
            if (abs(plane)>=0.06 || along < -0.01 || along>r.z+0.01) continue;
            float cameraAxis=kind==1?eye.y-r.y:eye.x-r.x;
            return cameraAxis*sign(r.w)<0.0?1:-1;
          }
          return 0;
        }

        void oldPointInterior() {
          if (uOPInterior == 0) return;
          // Discard furniture before the opening/fade branches. A black colour still writes depth.
          if (uOPRoomShadeCount>0 && vOPObjectKind!=0) {
            vec3 root=vOPObjectRoot+uOPOrigin;
            if (root.y>=uOPFloor-2.4494896-0.05 && root.y<uOPFloor-0.015
                && opRoomAt(-root.xz)<=0.001) discard;
            // A wall-mounted model's pivot can lie across the boundary from its visible face.
            if (oldPointRoomLight()<=0.001) discard;
          }
          if (vOPTreeFade>0.0 && fadeNoise()>=1.0-vOPTreeFade) discard;
          // Native underground rendering caps the displayed levels globally,
          // including streets and vegetation outside the occupied room.
          if (uOPFloor<=0.0 && (vOPSourceBase>=uOPFloor-0.015
              || vOPSourceBase < -99999.0 && (vOPStructure+uOPOrigin).y>=uOPFloor-0.015)) discard;
          if (vOPOpening>=0) {
            if (uOPRoomShadeCount>0 && vOPObjectKind==0
                && opRoomAt(opOpeningRoot(vOPOpening).xy)<=0.001) discard;
            // Use the same coverage and frame-noise convention as rigid models.
            if (fadeNoise()>=1.0-opOpeningMin(vOPOpening).w) discard;
            return;
          }
          vec3 world = vOPStructure + uOPOrigin;
          vec2 tile = -world.xz;
          // Never cut terrain at or below the player's walking floor, including
          // roads and lawns. Ignore vegetation and water altogether.
          if (world.y<=uOPFloor-2.4494896+0.05) return;
          ivec4 candidates=opSpatial(tile);
          for (int n=0;n<candidates.w;n++) {
            int roofIndex=opSpatialRule(candidates.z+n);
            int i=uOPStructureWallCount+roofIndex*2;
            if (uOPAtlasIdentity!=int(opFade(i))) continue;
            vec4 rect=opRoofRect(roofIndex);
            if (any(greaterThan(abs(vRect-rect),vec4(0.000002)))) continue;
            vec4 a=opWall(i);
            vec4 b=opWall(i+1);
            if (world.y>=a.z && world.y<=b.z
                && all(greaterThanEqual(tile,a.xy)) && all(lessThanEqual(tile,b.xy))) discard;
          }
          // Provenance identifies roof faces, hanging eaves and vertical gables
          // even when their material was borrowed from an ordinary wall.
          // The walking-floor guard above still preserves ground surfaces.
          bool generatedRoof=vOPGeneratedRoof!=0;
          // Far shells do not retain source floor. Clip upper fragments of
          // selected neighbouring buildings by height, preserving their base.
          if (vOPSourceBase < -99999.0 && world.y>=uOPFloor-0.015) {
            for (int i=0;i<uOPForeignUpperCount;i++) {
              vec4 r=opRoom(i);
              if (all(greaterThanEqual(tile,r.xy)) && all(lessThan(tile,r.zw))) discard;
            }
          }
          if ((generatedRoof || vOPSourceBase>=uOPFloor-0.015 || vOPSourceBase < -99999.0 && abs(vNormal.y)>0.5 && world.y>=uOPFloor-0.015)) {
            for (int i=0;i<uOPRoomCount;i++) {
              vec4 r=opRoom(i);
              if (all(greaterThanEqual(tile,r.xy)) && all(lessThan(tile,r.zw))) discard;
            }
          }
          // Water/decal surfaces on hidden upper floors must be removed before
          // the current-floor terrain protection is applied.
          if ((vFlags & (FLAG_WATER | FLAG_GRASS))!=0) return;
          // Some packs bake the glazing, trim and curtains into separate unbound meshes.
          // Keep the structural wall plane cut, including its base and rounded ends.
          float winHeight = world.y - (uOPFloor - 2.4494896);
          if (winHeight > 0.58 && winHeight < 2.36 && (vFlags & FLAG_BILLBOARD)==0) {
            for (int n=0;n<candidates.y;n++) {
              int wi=opSpatialRule(candidates.x+n);
              if (mod(texelFetch(uOPData,uOPWallOffset+wi*2+1).w,2.0)<0.5) continue;
              vec4 win=opWall(wi);
              vec2 local=tile-win.xy;
              if (win.w>1.5) local=local.yx;
              if (abs(local.y)>0.18 || local.x<0.01 || local.x>0.99) continue;
              if (abs(local.y)<0.06 && abs(vNormal.y)<0.5 && vOPObjectKind==0
                  && (local.x<0.14 || local.x>0.86
                      || winHeight<0.78 || winHeight>2.08)) continue;
              if (fadeNoise()>=0.5) discard;
              return;
            }
          }
          if (abs(vNormal.y)>0.5) return;
          if (vOPObjectKind!=0 || candidates.y==0) return;
          int ownFace=oldPointOwnFace(tile);

          // FLAG_GLASS also labels window-hole walls and transparent wall art.
          // Only a source matched by vOPOpening may bypass wall removal above.
          if ((vFlags & (FLAG_BILLBOARD | FLAG_FACING))!=0) return;
          // Reuse CPU obstruction selection for both wall treatments.
          if (abs(vNormal.y)>0.5) return;
          if ((vFlags & FLAG_SINGLE_SIDED)==0) return;
          float fade=0.0;
          for (int n=0;n<candidates.y;n++) {
            int i=opSpatialRule(candidates.x+n);
            vec4 w=opWall(i);
            bool north=w.w<1.5;
            float plane=north?abs(tile.y-w.y):abs(tile.x-w.x);
            float along=north?tile.x-w.x:tile.y-w.y;
            if (plane<0.06 && along>=-0.01 && along<=1.01
                && world.y>=w.z) {
              if (ownFace<0 && texelFetch(uOPData,uOPWallOffset+i*2+1).w<1.5) continue;
              float amount=opFade(i);
              if (uOPRoundedWalls!=0 && abs(w.z-(uOPFloor-2.4494896))<0.05) {
                // Switch straight to the selected profile; never sweep the
                // cut height down or back up the wall over time.
                vec2 ends=opWallEnds(i);
                float target=0.1;
                if (ends.x>0.5) target=max(target,oldPointRoundedWallHeight(along));
                if (ends.y>0.5) target=max(target,oldPointRoundedWallHeight(1.0-along));
                if (amount>0.0 && world.y>w.z+target*2.4494896) {
                  fade=1.0;
                }
              } else {
                fade=max(fade,amount);
              }
            }
          }
          // Leave the depth buffer clear. Only the translucent pass contributes wall colour.
          if (fade>0.0) {
        #ifdef OP_WALL_BLEND
            if (OP_WALL_BLEND && uOPHiddenWallOpacity>0.0) {
              opWallAlpha=uOPHiddenWallOpacity;
              return;
            }
        #endif
            discard;
          }
        }
        """;

    static String shader(String path, String source) {
        if (source == null || source.contains("void oldPointInterior()")) {
            return source;
        }
        // Both sprite and baked-wall samplers include this body. Preserve texture holes,
        // but admit opaque texels of selected walls into VP's existing translucent pass.
        if (path.equals("lib/sample_sprite_body.glsl")) {
            return source.replace("c.a >= uAlphaRange.y) discard;", """
                    (c.a >= uAlphaRange.y
                    #ifdef OP_WALL_BLEND
                      && opWallAlpha<=0.0
                    #endif
                    )) discard;
                    """);
        }
        boolean forward = path.equals("forward.frag");
        if (forward || path.equals("iris/mesh_fragment.glsl")) {
            String include = "#include \"lib/sample_sprite.glsl\"";
            String pass = forward ? "true" : "(uIrisTranslucent != 0)";
            source = source.replace(include, "#define OP_WALL_BLEND " + pass
                    + "\nfloat opWallAlpha=0.0;\n" + include);
            if (forward) {
                source = source.replace("c.a, fromEye); return;",
                                "opWallAlpha>0.0 ? c.a*opWallAlpha : c.a, fromEye); return;")
                        .replace("translucent(color, alpha, fromEye);",
                                "translucent(color, opWallAlpha>0.0 ? c.a*opWallAlpha : alpha, fromEye);");
            } else {
                source = source.replace("if (uIrisTranslucent == 0) c.a = 1.0;",
                        "if (uIrisTranslucent == 0) c.a = 1.0; else if (opWallAlpha>0.0) c.a *= opWallAlpha;");
            }
        }
        boolean terrainFragment =
                path.equals("gbuffer.frag")
                        || path.equals("forward.frag")
                        || path.equals("gbuffer_shell.frag")
                        || path.equals("far_shell.frag")
                        || path.equals("iris/mesh_fragment.glsl")
                        || path.equals("iris/far_shell_fragment.glsl")
                        || path.equals("puddle.frag");
        if (terrainFragment) {
            // Surface helpers can call this before TERRAIN is inserted near main.
            // GLSL requires a declaration before such calls.
            var version = java.util.regex.Pattern.compile("(?m)^\\s*#version[^\\r\\n]*").matcher(source);
            int declarationAt = version.find() ? version.end() : 0;
            source = source.substring(0, declarationAt) + "\nfloat oldPointRoomLight();\n"
                    + source.substring(declarationAt);
            // Preserve native room blackness only when that native feature is enabled.
            source =
                    source.replaceAll(
                                    "(gAlbedo = vec4\\([^;]+;)",
                                    "$1\n  gAlbedo.rgb = gAlbedo.rgb*oldPointRoomLight();")
                            .replace(
                                    "vec3 color = shade(",
                                    "s.albedo = s.albedo*oldPointRoomLight();\n  vec3 color = shade(")
                            .replace(
                                    "vec3 color = wetGround(",
                                    "s.albedo = s.albedo*oldPointRoomLight();\n  vec3 color = wetGround(");
            // Declare before the existing surface helpers as well as our cutaway.
            source =
                    source.replace("flat in vec4 vRect;", "flat in vec4 vRect;\nflat in int vOPOpening;")
                            .replace(
                                    "glassSolid(vFlags, vPos, vNormal)",
                                    "(vOPOpening>=0 ? false : glassSolid(vFlags, vPos, vNormal))")
                            .replace("glassFar(vPos, vNormal)", "(vOPOpening>=0 ? 0.0 : glassFar(vPos, vNormal))");
        }
        if (path.equals("lib/camera_clear.glsl") && !source.contains("uOPNoCameraClear")) {
            return source.replace("uniform vec4 uClearEye;", "uniform int uOPNoCameraClear;\nuniform vec4 uClearEye;")
                    .replace(
                            "if (uClearEye.w < 0.5 || kind == 2)",
                            "if (uOPNoCameraClear != 0 || uClearEye.w < 0.5 || kind == 2)");
        }
        // Geometry's depth bias is camera-distance dependent. Preserve the
        // unmodified position for structural classification in every path.
        if (path.equals("mesh.vert") || path.equals("iris/mesh_vertex.glsl")) {
            if (source.contains("out vec3 vOPStructure;")) {
                return source;
            }
            return source.replace(
                            "out vec3 vPos;",
                            "out vec3 vPos;\nout vec3 vOPStructure;\nout vec3 vOPLift;\nflat out float vOPTreeFade;\nflat out vec3 vOPPlantBase;\nflat out vec3 vOPObjectRoot;\nflat out int vOPObjectKind;\nflat out int vOPModelIndex;\nflat out float vOPSourceBase;\nflat out int vOPGeneratedRoof;"
                                    + OpeningLookup.SHADER)
                    .replace("vPos = pulled(v, uEye);", plantVaryings() + "\n  vPos = pulled(v, uEye);")
                    .replace(
                            "vPos = uIrisShadow == 0 ? pulled(v, uEye) : v.pos;",
                            plantVaryings() + "\n  vPos = uIrisShadow == 0 ? pulled(v, uEye) : v.pos;");
        }
        if (path.equals("far_shell.vert") || path.equals("iris/far_shell_vertex.glsl")) {
            if (source.contains("out vec3 vOPStructure;")) {
                return source;
            }
            return source.replace(
                            "out vec3 vPos;",
                            "out vec3 vPos;\nout vec3 vOPStructure;\nout vec3 vOPLift;\nflat out float vOPTreeFade;\nflat out vec3 vOPPlantBase;\nflat out vec3 vOPObjectRoot;\nflat out int vOPObjectKind;\nflat out int vOPModelIndex;\nflat out float vOPSourceBase;\nflat out int vOPGeneratedRoof;"
                                    + OpeningLookup.SHADER)
                    // 0.1.6 batches shell origins in records: the built-in and
                    // Iris shaders now use origin/shellOrigin instead of aOrigin.
                    .replaceAll(
                            "vPos = aPos \\+ (aOrigin|origin|shellOrigin)\\.xyz;",
                            "vOPGeneratedRoof = int((aFlags & 1073741824)!=0 && (aFlags & (FLAG_ROOTED | FLAG_STANDING))==0);\n  vOPSourceBase = -100000.0;\n  vOPTreeFade = 0.0;\n  vOPPlantBase = vec3(0.0);\n  vOPObjectRoot = vec3(0.0);\n  vOPObjectKind = 0;\n  vOPModelIndex = -1;\n  vOPStructure = aPos + $1.xyz;\n  vOPLift = vec3(0.0);\n  vPos = vOPStructure;")
                    .replace(
                            "vNormal =",
                            "vOPOpening = vOPGeneratedRoof!=0 ? -1 : oldPointOpeningIndex(vOPStructure,vOPObjectRoot,0,-1,aRect,aFlags);\n  vOPLift = vPos - vOPStructure;\n  vNormal =");
        }
        if (path.equals("gbuffer.frag")
                || path.equals("forward.frag")
                || path.equals("gbuffer_shell.frag")
                || path.equals("far_shell.frag")
                || path.equals("puddle.frag")) {
            return source.replace(
                    "void main() {",
                    TERRAIN + "\nvoid main() {\n  oldPointInterior();");
        }
        if (path.equals("iris/mesh_fragment.glsl")) {
            return source.replace("void prologue() {", TERRAIN + "\nvoid prologue() {")
                    .replace(
                            "  unpackMesh();",
                            "  unpackMesh();\n  oldPointInterior();")
                    .replace(
                            "return surface(uv);",
                            "vec4 opSurface=surface(uv); opSurface.rgb=opSurface.rgb*oldPointRoomLight(); return opSurface;");
        }
        if (path.equals("iris/far_shell_fragment.glsl")) {
            return source.replace(
                            "void prologue() {",
                            TERRAIN + "\nvoid prologue() {\n  oldPointInterior();")
                    .replace(
                            "return shellTexel;",
                            "return vec4(shellTexel.rgb*oldPointRoomLight(),shellTexel.a);")
                    .replace(
                            "return c * shellTexel.rgb;",
                            "return c * shellTexel.rgb * oldPointRoomLight();")
                    // A built near chunk still supplies detailed geometry in
                    // overhead mode even when the eye is outside the near radius.
                    .replace(
                            "length(vPos - uIrisEye) < uIrisNearKept &&",
                            "(uOPInterior != 0 || length(vPos - uIrisEye) < uIrisNearKept) &&");
        }
        return source;
    }

    private static String plantVaryings() {
        return """
            vOPStructure = vec3(-v.local.x, v.local.y + v.mesh.w, -v.local.z) + v.mesh.xyz;
            vOPLift = v.pos - vOPStructure;
            vOPSourceBase = v.mesh.w;
            vOPGeneratedRoof = int(uPlants==0 && uModels==0 && uCards==0 && (v.flags & 1073741824)!=0 && (v.flags & (FLAG_ROOTED | FLAG_STANDING))==0);
            vOPObjectRoot = v.opObjectRoot;
            vOPObjectKind = v.opObjectKind;
            vOPModelIndex = v.opModelIndex;
            vOPOpening = vOPGeneratedRoof!=0 ? -1 : oldPointOpeningIndex(vOPStructure,vOPObjectRoot,vOPObjectKind,vOPModelIndex,v.rect,v.flags);
            vOPTreeFade = 0.0;
            if (uPlants != 0 && (v.flags & FLAG_GRASS) == 0)
              vOPTreeFade = oldPointTreeFade(v.opObjectRoot,-1);
            else if (uModels != 0 && v.opModelIndex >= 0)
              vOPTreeFade = oldPointTreeFade(v.opObjectRoot,v.opModelIndex);
            vOPPlantBase = v.mesh.xyz;
            if (uPlants != 0) {
              int opSlot = (gl_VertexID / PLANT_VERTICES) * PLANT_TEXELS;
              vec2 opFoot0 = texelFetch(uPlantSlots, opSlot).xy;
              vec2 opFoot1 = texelFetch(uPlantSlots, opSlot + 1).xy;
              vOPPlantBase += vec3(opFoot0.x, opFoot0.y, opFoot1.x);
            }
            """;
    }
}
