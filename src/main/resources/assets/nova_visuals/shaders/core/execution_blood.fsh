#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:execution.glsl>
layout(location=0) in vec2 uv;
layout(location=1) in vec3 place;
layout(location=2) flat in vec4 look;
layout(location=3) flat in vec3 normal;
layout(location=0) out vec4 fragColor;
// How deep the blood is here, below 0 outside.
float deep(vec2 p) {
    float seed=look.y*91.0;
    if (look.x>2.5) return 0.80-length(p)+0.34*(noise(p*2.3+seed)-0.5)+0.16*(noise(p*5.7+seed)-0.5)+0.07*(noise(p*13.0+seed)-0.5);
    if (look.x>0.5) return splat(p,seed,look.x>1.5?look.w:0.0,look.x>1.5?0.0:0.6);
    if (look.w<0.5) {
        // A lump that turns over and never is quite round.
        float turn=atan(p.y,p.x);
        vec2 c=vec2(cos(turn),sin(turn));
        return 0.88-length(p)*(1.0+0.75*noise(c*1.6+seed)+0.35*noise(c*3.7+seed*1.3+look.z*3.0));
    }
    // A thread that swings, gets thin and tears into beads.
    float y=p.y,swing=0.62*(noise(vec2(y*1.7+seed,look.z*5.0))-0.5)*(1.0-0.3*y);
    float bead=noise(vec2(y*3.4+seed*3.1,look.z*2.5)),fine=noise(vec2(y*9.0+seed*1.7,3.0));
    float wide=(look.w<1.5?0.16+0.62*bead*bead:0.95*bead*bead*bead+0.10*fine-0.05)*sqrt(max(0.0,1.0-y*y))*(0.45+0.55*smoothstep(-1.0,0.5,y));
    return wide-abs(p.x-swing);
}
void main() {
    float d=deep(uv),edge=max(fwidth(d),1e-4),alpha=smoothstep(0.0,edge*1.3,d-(1.0-min(1.0,Aim.w*3.0))*0.5);
    if (alpha<0.01) discard;
    bool flies=look.x<0.5;
    vec3 n=normal,to=normalize(Eye.xyz-place);
    // Nowhere is it equally thick: thin blood is bright and lets the ground through, thick blood is almost black.
    float thick;
    if (flies) {
        vec3 side=normalize(cross(Up.xyz,to));
        n=normalize(to*0.7+side*uv.x*0.9+Up.xyz*uv.y*0.6);
        thick=clamp(smoothstep(0.0,0.55,d)*0.8+0.7*(look.y-0.5),0.0,1.0);
    } else {
        float cloud=noise(uv*2.1+look.y*37.0)*0.65+noise(uv*6.3+look.y*11.0)*0.35;
        thick=clamp(smoothstep(0.0,0.42,d)*0.55+(cloud-0.42)*1.1+(look.x>2.5?0.42:0.10),0.0,1.0);
        // The rim stays when the middle has run off.
        thick=max(thick,0.75*smoothstep(0.0,0.03,d)*smoothstep(0.10,0.04,d));
        vec2 slope=vec2(dFdx(d+0.10*cloud),dFdy(d+0.10*cloud))/edge;
        n=normalize(n+(Right.xyz*slope.x+Up.xyz*slope.y)*0.16*(1.0-smoothstep(0.0,0.30,d)));
    }
    float dry=flies?0.0:smoothstep(3.0,26.0,look.z)*(look.x>2.5?0.6:1.0);
    vec3 base=mix(vec3(0.45,0.013,0.010),vec3(0.115,0.003,0.005),thick);
    base=mix(base,vec3(0.150,0.018,0.014)*(1.25-0.6*thick),dry);
    vec3 light=lightAt(n,place),r=reflect(-to,n);
    float sun=max(dot(r,normalize(vec3(0.35,0.8,0.45))),0.0);
    float shine=(flies?0.65*look.y*pow(sun,22.0):(look.x>2.5?0.16:0.34*thick)*pow(sun,look.x>2.5?120.0:60.0))
            +0.12*smoothstep(0.35,0.95,r.y)*thick*(0.3+0.7*pow(1.0-max(dot(to,n),0.0),3.0));
    vec3 color=base*light+vec3(1.0,0.93,0.90)*shine*(1.0-0.75*dry)*Light.rgb;
    alpha*=flies?mix(0.72,0.97,thick):mix(0.74,0.97,thick);
    fragColor=vec4(color*alpha,alpha);
}
