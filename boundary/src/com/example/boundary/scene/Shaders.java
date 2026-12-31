package com.example.boundary.scene;

/** All GLSL. Kept to plain ES 1.00 with mediump-safe maths so it runs on every Fire TV GPU. */
final class Shaders {

    private static final String SKINNING =
            "attribute vec3 aPos; attribute vec3 aNrm; attribute vec4 aBone; attribute vec4 aWgt; attribute vec2 aUv;\n"
                    + "uniform mat4 uVP; uniform vec4 uBones[63];\n"
                    + "vec4 r0,r1,r2;\n"
                    + "void bones(){ int a=int(aBone.x+0.5)*3; int b=int(aBone.y+0.5)*3; int c=int(aBone.z+0.5)*3;\n"
                    + " r0=uBones[a]*aWgt.x+uBones[b]*aWgt.y+uBones[c]*aWgt.z;\n"
                    + " r1=uBones[a+1]*aWgt.x+uBones[b+1]*aWgt.y+uBones[c+1]*aWgt.z;\n"
                    + " r2=uBones[a+2]*aWgt.x+uBones[b+2]*aWgt.y+uBones[c+2]*aWgt.z; }\n";

    /** Players, bat, ball and stumps. Atlas: R = shading, G = trim mask, B = accent mask. */
    static final String SKIN_VS = SKINNING
            + "uniform vec3 uPal[24]; uniform vec3 uEye; uniform vec4 uUv;\n"
            + "varying vec2 vUv; varying vec3 vN; varying vec3 vV; varying vec3 vA; varying vec3 vB; varying vec3 vC; varying float vG;\n"
            + "void main(){ bones(); vec4 p=vec4(aPos,1.0);\n"
            + " vec3 w=vec3(dot(r0,p),dot(r1,p),dot(r2,p));\n"
            + " vN=vec3(dot(r0.xyz,aNrm),dot(r1.xyz,aNrm),dot(r2.xyz,aNrm));\n"
            + " vV=normalize(uEye-w); vUv=aUv*uUv.xy+uUv.zw;\n"
            + " int m=int(aBone.w+0.5)*3; vA=uPal[m]; vB=uPal[m+1]; vC=uPal[m+2];\n"
            + " vG=(m==12)?0.55:((m==18)?0.8:((m==9)?0.12:0.03));\n"
            + " gl_Position=uVP*vec4(w,1.0); }";

    private static final String LIGHT =
            "uniform vec4 uLit; uniform vec3 uSun; uniform vec3 uSky; uniform vec3 uGnd;\n"
                    + "vec3 lit(vec3 base,vec3 n,vec3 v,float ao,float g){\n"
                    + " vec4 d=max(vec4(n.x+n.z,n.z-n.x,-n.x-n.z,n.x-n.z)*0.56+n.y*0.60,0.0);\n"
                    + " vec3 c=base*(dot(d,uLit)*uSun+mix(uGnd,uSky,n.y*0.5+0.5));\n"
                    + " float f=1.0-max(dot(n,v),0.0); f=f*f*f;\n"
                    + " vec3 h=normalize(v+vec3(-0.56,0.60,-0.56)); float s=max(dot(n,h),0.0); s*=s; s*=s; s*=s; s*=s;\n"
                    + " vec3 h2=normalize(v+vec3(0.56,0.60,0.56)); float t=max(dot(n,h2),0.0); t*=t; t*=t; t*=t; t*=t;\n"
                    + " return (c+vec3(0.55,0.66,0.85)*f*(0.16+g*0.4)+uSun*(s*uLit.z+t*uLit.x)*1.16*g)*ao; }\n";

    static final String SKIN_FS = "precision mediump float;\n"
            + "varying vec2 vUv; varying vec3 vN; varying vec3 vV; varying vec3 vA; varying vec3 vB; varying vec3 vC; varying float vG;\n"
            + "uniform sampler2D uTex;\n" + LIGHT
            + "void main(){ vec3 m=texture2D(uTex,vUv).rgb; vec3 b=mix(mix(vA,vB,m.g),vC,m.b*(1.0-m.g));\n"
            + " gl_FragColor=vec4(sqrt(lit(b*b,normalize(vN),normalize(vV),m.r*1.35,vG)),1.0); }";

    /** The printed name and number on a shirt. */
    static final String DECAL_FS = "precision mediump float;\n"
            + "varying vec2 vUv; varying vec3 vN; varying vec3 vV; varying vec3 vA; varying vec3 vB; varying vec3 vC; varying float vG;\n"
            + "uniform sampler2D uTex;\n" + LIGHT
            + "void main(){ vec4 t=texture2D(uTex,vUv); if(t.a<0.03) discard;\n"
            + " gl_FragColor=vec4(sqrt(lit(t.rgb*t.rgb,normalize(vN),normalize(vV),0.96,0.02)),t.a); }";

    /** Flattens a player along a light ray onto the turf. */
    static final String SHADOW_VS = SKINNING + "uniform vec3 uRay;\n"
            + "void main(){ bones(); vec4 p=vec4(aPos,1.0); vec3 w=vec3(dot(r0,p),dot(r1,p),dot(r2,p));\n"
            + " float h=max(w.y,0.0); gl_Position=uVP*vec4(w.x-uRay.x*h,0.024,w.z-uRay.z*h,1.0); }";

    static final String SHADOW_FS = "precision mediump float; uniform vec4 uCol; void main(){ gl_FragColor=uCol; }";

    static final String STATIC_VS = "attribute vec3 aPos; attribute vec4 aCol; attribute vec2 aUv; uniform mat4 uVP; uniform vec3 uEye; uniform vec4 uUv; uniform float uHaze;\n"
            + "varying vec2 vUv; varying vec4 vC; varying float vF;\n"
            + "void main(){ vUv=aUv*uUv.xy+uUv.zw; vC=aCol; vF=1.0-exp(-distance(aPos,uEye)*uHaze); gl_Position=uVP*vec4(aPos,1.0); }";

    static final String STATIC_FS = "precision mediump float; varying vec2 vUv; varying vec4 vC; varying float vF; uniform sampler2D uTex; uniform vec3 uFog; uniform float uGlow; uniform vec3 uTint;\n"
            + "void main(){ vec3 t=texture2D(uTex,vUv).rgb; float e=max(vC.a,uGlow); vec3 c=t*vC.rgb*(1.0+uGlow)*mix(uTint,vec3(1.0),e);\n"
            + " gl_FragColor=vec4(mix(c,uFog,vF*(1.0-0.75*e)),1.0); }";

    /** Trees and buildings: pictures with see-through parts, standing upright. */
    static final String CUT_FS = "precision mediump float; varying vec2 vUv; varying vec4 vC; varying float vF; uniform sampler2D uTex; uniform vec3 uFog; uniform vec3 uTint;\n"
            + "void main(){ vec4 t=texture2D(uTex,vUv); if(t.a<0.40) discard; gl_FragColor=vec4(mix(t.rgb*vC.rgb*uTint,uFog,vF),1.0); }";

    /** Spectators: a share of the strips jumps to its feet as the noise level rises. */
    static final String CROWD_VS = "attribute vec3 aPos; attribute vec4 aCol; attribute vec2 aUv; uniform mat4 uVP; uniform vec3 uEye; uniform float uTime; uniform float uLoud; uniform float uHaze;\n"
            + "varying vec2 vUv; varying vec3 vC; varying float vF;\n"
            + "void main(){ float up=step(aCol.a,uLoud); vUv=vec2(aUv.x,aUv.y+0.5*up);\n"
            + " vec3 p=aPos; float b=sin(uTime*(5.5+3.0*aCol.a)+aCol.a*40.0);\n"
            + " p.y+=up*(0.12+0.16*max(b,0.0))+(1.0-up)*0.018*b;\n"
            + " vC=aCol.rgb; vF=1.0-exp(-distance(p,uEye)*uHaze); gl_Position=uVP*vec4(p,1.0); }";

    static final String CROWD_FS = "precision mediump float; varying vec2 vUv; varying vec3 vC; varying float vF; uniform sampler2D uTex; uniform vec3 uFog; uniform vec3 uTint;\n"
            + "void main(){ vec4 t=texture2D(uTex,vUv); if(t.a<0.42) discard; gl_FragColor=vec4(mix(t.rgb*vC*1.22*uTint,uFog,vF),1.0); }";

    static final String GROUND_VS = "attribute vec3 aPos; uniform mat4 uVP; uniform vec3 uEye; uniform float uHaze; varying vec2 vM; varying vec2 vD; varying float vF;\n"
            + "void main(){ vM=aPos.xz/156.0+0.5; vD=aPos.xz*0.40; vF=1.0-exp(-distance(aPos,uEye)*uHaze); gl_Position=uVP*vec4(aPos,1.0); }";

    static final String GROUND_FS = "precision mediump float; varying vec2 vM; varying vec2 vD; varying float vF; uniform sampler2D uTex; uniform sampler2D uDet; uniform vec3 uFog; uniform vec3 uTint;\n"
            + "void main(){ vec3 g=texture2D(uTex,vM).rgb; vec3 d=texture2D(uDet,vD).rgb; gl_FragColor=vec4(mix(g*d*2.0*uTint,uFog,vF),1.0); }";

    static final String PITCH_FS = "precision mediump float; varying vec2 vUv; varying vec4 vC; varying float vF; uniform sampler2D uTex; uniform vec3 uFog; uniform vec3 uTint;\n"
            + "void main(){ vec4 t=texture2D(uTex,vUv); float w=smoothstep(0.80,0.94,t.b);\n"
            + " gl_FragColor=vec4(mix(t.rgb*mix(uTint,vec3(1.0),w),uFog,vF),t.a); }";

    /** Camera-facing sprites; uCh picks a channel of fx.png as the shape. */
    static final String FX_VS = "attribute vec3 aPos; attribute vec4 aCol; attribute vec2 aUv; uniform mat4 uVP; varying vec2 vUv; varying vec4 vC;\n"
            + "void main(){ vUv=aUv; vC=aCol; gl_Position=uVP*vec4(aPos,1.0); }";

    static final String FX_FS = "precision mediump float; varying vec2 vUv; varying vec4 vC; uniform sampler2D uTex; uniform vec4 uCh;\n"
            + "void main(){ float a=dot(texture2D(uTex,vUv),uCh); gl_FragColor=vec4(vC.rgb,vC.a*a); }";

    private Shaders() {
    }
}
