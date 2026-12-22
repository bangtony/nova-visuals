#version 330
#extension GL_ARB_separate_shader_objects : require
layout(location=0) in vec3 viewPos;
layout(location=1) in vec3 normal;
layout(location=2) in vec4 tangent;
layout(location=3) in vec2 uv;
layout(location=4) in vec3 local;
layout(location=5) flat in vec4 settings;
layout(location=6) flat in vec2 lightUV;
uniform sampler2D WorldLight;
uniform sampler2D BladeColor;
uniform sampler2D BladeSurface;
uniform sampler2D GripColor;
uniform sampler2D GripSurface;
layout(location=0) out vec4 fragColor;

float strip(float d,float width) {
    float x = d / max(width, fwidth(d));
    return exp2(-x*x);
}

// A large cool key, a narrow grazing strip and a warmer bounce below.
// Reflection varies continuously across bevels and as the wrist rolls.
vec3 studio(vec3 r,float rough) {
    float horizon = smoothstep(-.46,.64,r.y);
    vec3 env=mix(vec3(.095,.078,.067),vec3(.58,.74,1.0),horizon);
    float w=rough*rough;
    float key=strip(r.y-.33*r.x-.37,.135+w*.52);
    float streak=strip(r.x+.52*r.y+.44,.031+w*.36);
    float edge=strip(r.y+.24*r.x+.64,.058+w*.21);
    float spot=pow(max(0.,dot(r,normalize(vec3(.43,.42,.79)))),mix(160.,12.,rough));
    return env+(vec3(.84,.92,1.)*(key*1.85+streak*3.6)+vec3(1.,.86,.69)*edge*1.7
                +vec3(6.,5.6,5.)*spot)*(1.-.9*rough);
}

void main() {
    int mat=int(settings.w+.5);
    vec3 v=settings.y>.5 ? vec3(0.,0.,1.) : normalize(-viewPos);
    vec3 n=normalize(normal);
    vec3 albedo=vec3(.70,.74,.80);
    float metal=.97,rough=.22,ao=1.;
    if (mat==0 || mat==1) {
        if (mat==1) { albedo=vec3(.15,.16,.18); metal=.03; rough=.49; }
        if (settings.x>float(mat)) {
            vec4 base=mat==0 ? texture(BladeColor,uv) : texture(GripColor,uv);
            vec4 data=mat==0 ? texture(BladeSurface,uv) : texture(GripSurface,uv);
            albedo=base.rgb;
            metal=base.a*(mat==0?.9:1.);
            rough=clamp(data.b*.86,.12,.92);
            ao=data.a;
            vec3 t=normalize(tangent.xyz-n*dot(n,tangent.xyz));
            vec2 xy=(data.rg*2.-1.)*(mat==0?.5:.3);
            n=normalize(mat3(t,cross(n,t)*tangent.w,n)*vec3(xy,sqrt(max(0.,1.-dot(xy,xy)))));
        }
    } else if (mat==2) {
        float a=smoothstep(-.19,-.025,local.x);
        albedo=mix(vec3(.35,.90,1.),vec3(.32,.37,.99),smoothstep(0.,.59,a));
        albedo=mix(albedo,vec3(.86,.32,.98),smoothstep(.52,1.,a));
        rough=.13;
    } else if (mat==3) {
        albedo=vec3(1.,.64,.28);
    } else if (mat==4) {
        albedo=vec3(.12,.13,.17); metal=.26; rough=.45;
    } else if (mat==5) {
        vec2 p=local.xy*100.;
        float line=(p.y+.26*sin(p.x*1.65+p.y)+.09*sin(3.3*p.x-p.y))*11.;
        float band=sin(line)*(1.-smoothstep(1.,3.,fwidth(line)));
        albedo=vec3(.32,.36,.43)+.09*band;
        rough=.29+.06*band;
    }
    // Filter glints over fine bevels as the surface turns edge-on.
    vec3 nx=dFdx(n),ny=dFdy(n);
    rough=sqrt(min(1.,rough*rough+min(.16,.30*(dot(nx,nx)+dot(ny,ny)))));
    if (dot(n,v)<0.) n=-n;
    vec3 base=pow(albedo,vec3(2.2));
    float ndv=clamp(dot(n,v),0.,1.);
    vec3 f0=mix(vec3(.042),base,metal);
    vec3 fresnel=f0+(1.-f0)*pow(1.-ndv,5.);
    vec3 r=reflect(-v,n);
    vec3 env=studio(r,rough);
    float key=max(0.,dot(n,normalize(vec3(-.48,.69,.61))));
    vec3 color=base*(1.-metal)*(.36+.89*key)+env*fresnel;
    if(mat==1) color+=vec3(.018)*studio(r,.22);
    color*=mix(.28,1.,ao);
    // Gentle highlight roll-off leaves dark grip detail intact.
    color=color*(1.+.18*color)/(1.+color);
    vec3 surface=pow(max(color,vec3(0.)),vec3(1./2.2));
    if (settings.y<.5) {
        // Use the very same lightmap as the sleeve, including dusk, torches
        // and night vision. Keep a restrained sky reflection on exposed steel.
        vec3 light=textureLod(WorldLight,lightUV,0.).rgb;
        float brightness=dot(light,vec3(.2126,.7152,.0722));
        float sky=lightUV.y*(1.-smoothstep(.28,.82,brightness));
        float edge=pow(1.-ndv,2.);
        light=mix(light,vec3(brightness),.38*sky*metal);
        float ribbon=strip(r.y+.43*r.x-.02,.075+.29*rough*rough);
        vec3 rim=vec3(.18,.21,.26)*sky*metal*(.50+.5*edge);
        rim+=vec3(.10,.12,.16)*sky*metal*smoothstep(.50,.83,surface.g);
        surface*=min(vec3(1.),light+rim);
        surface+=sky*metal*mix(.1,1.,ao)*vec3(.085,.117,.163)*
                 (ribbon*(1.-rough)+.55*edge);
    }
    fragColor=vec4(surface,1.);
}
