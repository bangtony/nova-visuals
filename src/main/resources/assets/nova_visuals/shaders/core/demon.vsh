#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform Projection { mat4 ProjMat; };
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
layout(location=0) in vec4 Position;
layout(location=1) in vec4 UV0;
layout(location=2) in vec4 Bones;
layout(location=3) in vec4 Weights;
layout(location=4) in vec4 Lean; // how the skin rises to the right and up, and how its slack does
layout(location=0) out vec2 uv;
layout(location=1) out vec2 cloth;
layout(location=2) out vec3 worn;
layout(location=3) out vec3 seen;
layout(location=4) out float reach;
layout(location=6) out vec2 lamp;
layout(location=5) out vec3 skin; // the way the skin faces, in the view

// Made from tools/demon_wings.bbmodel. Angles are in radians, lengths in units of the model.
// <pack_wings.py>
const int BONES=11;
const int PARENT[BONES]=int[](-1,0,0,2,2,4,5,2,7,0,9);
const vec3 HINGE[BONES]=vec3[](vec3(1.2346,-.8333,1.), vec3(1.2346,-.8333,1.), vec3(9.4753,5.4938,1.), vec3(11.1728,14.3519,1.), vec3(11.1728,14.3519,1.6), vec3(22.6852,19.2901,2.6648), vec3(31.8518,18.9506,3.4007), vec3(11.1728,14.3519,1.6), vec3(30.,6.4815,3.3345), vec3(8.858,2.9321,1.6), vec3(21.9753,-10.1852,3.1768));
// Per bone: the middle, then cosine and sine of four waves.
const vec3 BEAT[99]=vec3[](
    vec3(.0517,-.5384,-.0817), vec3(.0376,-.4898,.1998), vec3(-.1727,.0703,-.0079), vec3(.0315,.0434,-.0233), vec3(.0081,-.0386,.0157), vec3(-.0012,-.0044,.0004), vec3(.0044,-.0019,-.0024), vec3(.0005,.0031,-.0035), vec3(.0009,-.005,.0033),
    vec3(-.0226,.2815,-.0253), vec3(-.014,.2409,-.1369), vec3(.0749,-.0424,.02), vec3(-.0126,-.0124,.0126), vec3(0.,.0211,-.0135), vec3(-.0029,.0126,-.007), vec3(-.0054,-.0093,.0063), vec3(.0007,.0022,-.0014), vec3(0.,.0032,-.0019),
    vec3(0.,.0303,.0069), vec3(0.,.0359,.0143), vec3(0.,-.2815,-.0928), vec3(0.,.0415,-.0027), vec3(0.,.0079,.0032), vec3(0.,.016,.0001), vec3(0.,.0003,.0006), vec3(0.,.0096,.0002), vec3(0.,.0001,-.0004),
    vec3(.0218,0.,0.), vec3(-.0164,0.,.0738), vec3(-.0738,0.,-.0574), vec3(.0473,0.,-.0086), vec3(0.,0.,0.), vec3(-.0011,0.,.0049), vec3(.0049,0.,.0038), vec3(0.,0.,0.), vec3(0.,0.,0.),
    vec3(0.,.0326,-.1337), vec3(0.,.0387,-.0872), vec3(0.,-.181,.2079), vec3(0.,.0204,.0397), vec3(0.,-.0002,.0176), vec3(0.,.0081,.0007), vec3(0.,-.0058,-.0016), vec3(0.,.0038,0.), vec3(0.,-.001,-.0025),
    vec3(0.,.0329,-.0972), vec3(0.,.0602,-.087), vec3(0.,-.2402,.1211), vec3(0.,.0297,.0229), vec3(0.,.0074,.0137), vec3(0.,.0076,.0041), vec3(0.,-.0036,-.0027), vec3(0.,.0088,.0017), vec3(0.,.0022,-.0026),
    vec3(0.,.0246,-.019), vec3(0.,.0801,-.0627), vec3(0.,-.2236,.0428), vec3(0.,.0271,.0074), vec3(0.,.0265,.0076), vec3(0.,.0063,.0012), vec3(0.,-.0109,.0006), vec3(0.,.0065,.0009), vec3(0.,.0076,.0007),
    vec3(0.,.0254,-.0433), vec3(0.,.0582,-.0275), vec3(0.,-.201,.0696), vec3(0.,.0203,.0137), vec3(0.,.0075,.009), vec3(0.,.0111,.0024), vec3(0.,-.0023,-.0014), vec3(0.,.0057,.0001), vec3(0.,-.0003,-.0017),
    vec3(0.,.0232,-.009), vec3(0.,.0915,-.0482), vec3(0.,-.237,.0217), vec3(0.,.0344,.0014), vec3(0.,.0254,.0087), vec3(0.,.0067,.0009), vec3(0.,-.0126,.0008), vec3(0.,.0064,.0012), vec3(0.,.0088,.0003),
    vec3(0.,.0247,.0349), vec3(0.,.0998,.0342), vec3(0.,-.2235,-.124), vec3(0.,.0167,-.0227), vec3(0.,.0106,-.0097), vec3(0.,.0117,-.0025), vec3(0.,-.0004,.0006), vec3(0.,.0056,-.0034), vec3(0.,.0005,.0013),
    vec3(0.,.0186,.0242), vec3(0.,.1127,.0416), vec3(0.,-.2269,-.0406), vec3(0.,.0222,-.0085), vec3(0.,.0284,-.0034), vec3(0.,.009,-.0012), vec3(0.,-.0135,-.001), vec3(0.,.0011,-.0002), vec3(0.,.0083,-.0004));
const float AIR[9]=float[](.5474,.1426,3.0489,-.1526,-.1098,.0568,-.0123,-.024,-.0083);
// </pack_wings.py>

// From the model to the pixels of a skin: x to the right and z backwards for somebody behind the player, the feet at y=0.
const float SCALE=.72;
const vec3 PLACE=vec3(.35,20.9,2.25);
const vec3 SHOULDER=vec3(1.,20.,2.2);

mat3 turn(vec3 r) {
    vec3 c=cos(r),s=sin(r);
    return mat3(c.z,s.z,0., -s.z,c.z,0., 0.,0.,1.)*mat3(c.y,0.,-s.y, 0.,1.,0., s.y,0.,c.y)*mat3(1.,0.,0., 0.,c.x,s.x, 0.,-s.x,c.x);
}
// Light of the world, eased on the processor: block and sky in one number.
vec2 lightAt(float both) { return vec2(floor(both/4096.),mod(both,4096.))/16.; }
/** From the light at the body to the light next to the tip of this wing. */
vec2 lampFor(vec3 p) {
    return mix(lightAt(TextureMat[3].x),lightAt(p.x>0.?TextureMat[3].y:TextureMat[3].w),clamp((abs(p.x)-2.)/(17.*ColorModulator.z),0.,1.));
}
void main() {
    float t=ColorModulator.x*6.2831853;
    float wave[8];
    for(int h=0;h<4;h++) {
        wave[2*h]=cos(t*float(h+1));
        wave[2*h+1]=sin(t*float(h+1));
    }
    // Every bone carries the ones after it, from the shoulder to the claws.
    mat3 turned[BONES];
    vec3 moved[BONES];
    for(int b=0;b<BONES;b++) {
        vec3 r=vec3(0.);
        for(int i=0;i<8;i++) r+=BEAT[b*9+i+1]*wave[i];
        mat3 own=turn(BEAT[b*9]+ColorModulator.y*r);
        vec3 shift=HINGE[b]-own*HINGE[b];
        int above=PARENT[b];
        turned[b]=above<0?own:turned[above]*own;
        moved[b]=above<0?shift:turned[above]*shift+moved[above];
    }
    float air=0.;
    for(int i=0;i<8;i++) air+=AIR[i+1]*wave[i];
    air=AIR[0]+ColorModulator.y*air;
    vec3 rest=Position.xyz;
    // The loose skin between the fingers fills with air and ripples a little towards its edge.
    float ripple=3.*t-.62*rest.x+.45*rest.y,bulge=air+.32*ColorModulator.y*sin(ripple);
    vec3 facing=vec3(-Lean.xy-Lean.zw*bulge-UV0.z*.32*ColorModulator.y*cos(ripple)*vec2(-.62,.45),1.);
    rest.z+=UV0.z*bulge;
    vec3 p=vec3(0.),n=vec3(0.);
    for(int i=0;i<4;i++) {
        int b=int(Bones[i]+.5);
        p+=Weights[i]*(turned[b]*rest+moved[b]);
        n+=Weights[i]*(turned[b]*facing);
    }
    p=p*SCALE+PLACE;
    p=(p-SHOULDER)*ColorModulator.z+SHOULDER;
    p.z+=ColorModulator.w;
    p.x*=Position.w;
    n.x*=Position.w;
    skin=mat3(ModelViewMat)*n;
    lamp=lampFor(p);
    uv=UV0.xy;
    cloth=UV0.zw;
    worn=p;
    reach=length(Position.xyz-HINGE[0])/36.;
    vec4 view=ModelViewMat*vec4(p,1.);
    seen=view.xyz;
    gl_Position=ProjMat*view;
}
