#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform Projection { mat4 ProjMat; };
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};

// Skin-pixel coordinates: x right (+), y up (feet = 0, shoulders = 24), z backward (away from back = +).
layout(location=0) out vec2 capeUv;
layout(location=1) out vec3 seen;
layout(location=2) out vec3 normalView;
layout(location=3) flat out float faceSide;
layout(location=4) out vec2 lamp;

// Ribbon grid: 5 columns x 15 rows = 75 vertices.
// Faces: 70 outer + 70 inner + 28 side edges + 10 top/bottom edges = 178?
// Exact counts: cols=5 (4 quads wide), rows=15 (14 quads tall)
//  0..55   : outer (back) face   (4*14 = 56 quads)
// 56..111  : inner (front) face  (4*14 = 56 quads)
// 112..125 : left edge           (14 quads)
// 126..139 : right edge          (14 quads)
// 140..143 : top edge            (4 quads)
// 144..147 : bottom edge         (4 quads)
// Total = 148 quads (888 indices).
const int NX=5, NY=15;
const int Q_SIDE=(NX-1)*(NY-1); // 56
const float WIDTH=10., HEIGHT=16., THICK=0.85;

// TextureMat[0] = (base.rgb, style)
// TextureMat[1] = (primary.rgb, glow)
// TextureMat[2] = (highlight.rgb, hue_or_neg1)
// TextureMat[3] = (shine, hurt, light_packed, time)
// ColorModulator = (lean, lag, sway, twist)
// ModelOffset    = (scale, wind, flutter)

vec3 deform(float u, float v) {
    float scale=ModelOffset.x;
    float wind=ModelOffset.y;
    float flutter=ModelOffset.z;
    float time=TextureMat[3].w;

    float lean=ColorModulator.x;
    float lag=ColorModulator.y;
    float sway=ColorModulator.z;
    float twist=ColorModulator.w;

    // Vanilla mode (wind < 0): exact rigid PlayerCapeModel.setupAnim rotation about shoulder (0, 24, 2).
    if (wind<0.0) {
        float lx=(u-0.5)*WIDTH*scale;
        float ly=-v*HEIGHT*scale;
        float lz=0.0;
        // rotateX(lean): swings cape backward (+Z) as lean grows.
        float cx=cos(lean), sx=sin(lean);
        float y1=ly*cx + lz*sx;
        float z1=-ly*sx + lz*cx;
        // rotateZ(sway)
        float cz=cos(sway), sz=sin(sway);
        float x2=lx*cz - y1*sz;
        float y2=lx*sz + y1*cz;
        // rotateY(-sway)
        float cy=cos(-sway), sy=sin(-sway);
        float x3=x2*cy + z1*sy;
        float z3=-x2*sy + z1*cy;
        return vec3(x3, 24.0+y2, 2.0+z3);
    }

    // Normalized distance from pinned shoulder edge (0 = top, 1 = hem).
    float t=v;
    float t2=t*t;
    float x0=(u-0.5)*WIDTH*scale;
    float y0=-t*HEIGHT*scale;

    // Smooth travelling wave ripples across both length and width.
    float w1=sin(time*3.8 - t*4.2 + (u-0.5)*2.4);
    float w2=sin(time*6.3 - t*6.8 - (u-0.5)*3.2)*0.42;
    float w3=cos(time*2.1 - t*2.5)*0.35;
    float ripple=(w1+w2)*flutter*t2*(0.38+wind*0.48) + w3*wind*t2*0.62;

    // Smooth damped pendulum + S-curve whip angle along the cape spine.
    float angle=clamp(lean*t + lag*sin(t*3.14159)*0.55 + twist*(u-0.5)*t, 0.04, 1.48);
    // Subtle vertical shortening as the cloth swings back.
    float drop=cos(angle)*y0;
    float back=sin(angle)*(-y0) + ripple*scale;
    // Lateral sway from turning and gentle air drift.
    float side=(sway*t2 + sin(time*2.3-t*3.0)*wind*0.24*t2)*scale;

    // Slight inward/outward cup along edges so the cloth feels alive even when standing.
    float edgeWave=sin(time*4.5-t*5.0+(u-0.5)*4.0)*0.12*flutter*t;

    // Shoulder anchor: x=0, y=24, z=2.0 (right behind torso).
    return vec3(x0+side, 24.0+drop, 2.0+max(0.0, back)+edgeWave);
}

vec3 clothNormal(float u, float v) {
    float du=0.06, dv=0.04;
    vec3 pu=deform(clamp(u+du,0.,1.), v)-deform(clamp(u-du,0.,1.), v);
    vec3 pv=deform(u, clamp(v+dv,0.,1.))-deform(u, clamp(v-dv,0.,1.));
    // pu (+x right) x pv (-y down) points toward +z (away from back).
    vec3 n=cross(pv, pu);
    float l=length(n);
    return l<1e-5?vec3(0.,0.,1.):n/l;
}

vec2 lightAt(float both) { return vec2(floor(both/4096.), mod(both,4096.))/16.; }

void main() {
    int q=gl_VertexIndex/4;
    int c=gl_VertexIndex%4;
    // Quad corner order: 0=(0,0), 1=(1,0), 2=(1,1), 3=(0,1).
    vec2 k=vec2(c==1||c==2?1.:0., c>=2?1.:0.);

    float u, v, side=0., layer=1.;
    if (q<Q_SIDE) {
        int r=q/(NX-1), col=q%(NX-1);
        u=(float(col)+k.x)/float(NX-1);
        v=(float(r)+k.y)/float(NY-1);
        side=1.; layer=1.;
    } else if (q<Q_SIDE*2) {
        int qq=q-Q_SIDE;
        int r=qq/(NX-1), col=qq%(NX-1);
        u=(float(col)+k.x)/float(NX-1);
        v=(float(r)+k.y)/float(NY-1);
        side=-1.; layer=0.;
    } else if (q<Q_SIDE*2+(NY-1)) {
        int r=q-Q_SIDE*2;
        u=0.; v=(float(r)+k.y)/float(NY-1);
        layer=k.x; side=0.;
    } else if (q<Q_SIDE*2+(NY-1)*2) {
        int r=q-Q_SIDE*2-(NY-1);
        u=1.; v=(float(r)+k.y)/float(NY-1);
        layer=1.-k.x; side=0.;
    } else if (q<Q_SIDE*2+(NY-1)*2+(NX-1)) {
        int col=q-Q_SIDE*2-(NY-1)*2;
        u=(float(col)+k.x)/float(NX-1); v=0.;
        layer=k.y; side=0.;
    } else {
        int col=q-Q_SIDE*2-(NY-1)*2-(NX-1);
        u=(float(col)+k.x)/float(NX-1); v=1.;
        layer=1.-k.y; side=0.;
    }

    vec3 p=deform(u, v);
    vec3 n=clothNormal(u, v);
    // Offset inner surface toward player's back.
    if (layer<0.5) p-=n*THICK;

    vec4 mv=ModelViewMat*vec4(p,1.0);
    gl_Position=ProjMat*mv;
    seen=mv.xyz;
    capeUv=vec2(u, v);
    faceSide=side;
    normalView=normalize(mat3(ModelViewMat)*(side<0.0?-n:n));
    lamp=lightAt(TextureMat[3].z);
}
