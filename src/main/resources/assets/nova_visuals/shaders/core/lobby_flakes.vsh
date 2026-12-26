#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform Projection { mat4 ProjMat; };
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
layout(location=0) out vec2 st;
layout(location=1) flat out vec4 look; // opacity, softness, turn, smoke

const int PUFFS=26;
float hash(float n) { return fract(sin(n*127.1+3.7)*43758.5453); }
// Snow in the whole space of the picture, and the smoke of the cabin. Everything moves here, nothing is counted outside.
void main() {
    int q=gl_VertexIndex/6,c=gl_VertexIndex%6;
    vec2 corner=vec2(c==1||c==2||c==4?1.:-1.,c==2||c==4||c==5?1.:-1.);
    float n=float(q),t=TextureMat[0].x,a=hash(n),b=hash(n+317.),d=hash(n+911.),e=hash(n+53.);
    st=corner;
    vec3 p;
    float size;
    if (q<PUFFS) {
        float life=fract(t*.075+n/float(PUFFS));
        p=vec3(-4.5+life*1.5+.35*sin(t*.4+n)*life+(a-.5)*.4,8.1+life*3.6,-18.5+(b-.5)*.5);
        size=.22+.75*life;
        look=vec4(.34*smoothstep(0.,.10,life)*(1.-life),0.,0.,1.);
    } else {
        // More of it is far away.
        float far=1.1+21.*pow(d,.72),wide=far*.60+.8,high=far*.52+1.6;
        float fall=(.55+.40*e)*(1.+.012*far),wind=.34+.18*sin(t*.23);
        // The snow is around the camera, wherever that is.
        float back=TextureMat[3].w;
        p.z=6.-far+back;
        p.x=(fract(a+(t*wind+.18*sin(t*(.7+e)+n))/(2.*wide))*2.-1.)*wide;
        p.y=-.4+.22*back+fract(b-t*fall/high)*high;
        size=mix(.009,.021,e*e)*(1.+.045*far);
        // Close to the camera a flake is large and out of focus.
        float near=smoothstep(3.2,1.1,far);
        size*=1.+1.1*near;
        look=vec4(mix(.90,.26,near)*mix(1.,.55,smoothstep(8.,22.,far)),near,TextureMat[0].x*(e-.5)*1.6+n,0.);
    }
    vec2 r=corner*size;
    if (q>=PUFFS) r=mat2(cos(look.z),sin(look.z),-sin(look.z),cos(look.z))*r;
    gl_Position=ProjMat*vec4(p+ModelOffset+vec3(r,0.),1.);
}
