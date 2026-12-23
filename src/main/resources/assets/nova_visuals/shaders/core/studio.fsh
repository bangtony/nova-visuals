#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform Projection { mat4 ProjMat; };
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;    // the camera, it only looks up and down. [3] middle of the round room to the side, turn of the room,
                          // how much of the reflection in the wall is seen
    mat4 TextureMat;      // [0] time, height of the jump, turn of the player, where the reflection in the wall stands to the side,
                          // [1] middle of the room towards the camera and its radius, where the reflection stands behind, brightness,
                          // [2] color of the background, strength of the clouds,
                          // [3] light along the wall, reflections in the wall and in the floor
    vec4 ColorModulator;  // color of the light, and 1 in the light theme
    vec3 ModelOffset;     // the eye, in blocks. The player stands at zero
};
uniform sampler2D Mirror;  // the scene in the floor
uniform sampler2D Back;    // the scene in the wall
layout(location=0) in vec2 texCoord;
layout(location=0) out vec4 fragColor;

vec2 middle,spin; // of the room

float hash(vec2 s) {
    vec3 p=fract(s.xyx*vec3(.1031,.1030,.0973));
    p+=dot(p,p.yzx+33.33);
    return fract((p.x+p.y)*p.z);
}
// The brightness the player has chosen.
vec3 level(vec3 color,float light) {
    float b=TextureMat[1].w;
    vec3 day=b<1.?color*mix(.30,1.,b):mix(color,vec3(1.),(b-1.)*.7);
    return mix(color*b,day,light);
}
// Silky light in the color of the background, brightest above the floor.
vec3 silk(vec3 d,vec3 accent,float light,float time) {
    // The light stays behind the player, the clouds belong to the room.
    float side=exp(-d.x*d.x*3.);
    d.xz=vec2(d.x*spin.x-d.z*spin.y,d.x*spin.y+d.z*spin.x);
    vec3 p=d*vec3(3.6,5.5,3.6)+vec3(time*.012,0.,-time*.009);
    for (int i=0;i<4;i++) {
        float n=float(i);
        p+=.66/(1.+.4*n)*sin(p.zxy*(1.2+.45*n)+vec3(1.7,4.1,2.3)*(n+1.)+time*(i%2==0?-.04:.04));
    }
    float body=.5+.5*sin(dot(p,vec3(1.2,1.3,1.))),hue=.5+.5*sin(p.y*.9-p.z*1.2+1.3);
    float cloud=body*body*(.30+.70*hue)*TextureMat[2].w;
    float near=exp(-d.y*4.),low=exp(-d.y*1.9);
    // A neighbour of the color in the depth of the clouds.
    vec3 tone=TextureMat[2].rgb,deep=mix(tone,tone.gbr,.16);
    vec3 dark=.004+tone*.020+mix(deep,accent,.4)*(low*.042+near*side*.13)
             +mix(deep*.75,tone,clamp(hue*1.1-.1,0.,1.))*cloud*(.05+.15*low);
    vec3 bright=mix(mix(vec3(.75),tone,.34),mix(vec3(.95),tone,.09),low*sqrt(low));
    bright=mix(bright,mix(vec3(1.),tone,.18),min(1.,cloud*(.20+.30*low)));
    bright=mix(bright,vec3(1.),near*side*.55);
    return level(mix(dark,bright,light),light);
}
// Where a ray from inside of the room meets its round wall.
float wall(vec3 from,vec3 ray) {
    vec2 o=from.xz-middle,r=ray.xz;
    float a=max(dot(r,r),1e-8),b=dot(o,r),c=dot(o,o)-TextureMat[1].y*TextureMat[1].y;
    return (sqrt(max(b*b-a*c,0.))-b)/a;
}
vec3 paint(vec3 at,vec3 accent,float light,float time) {
    vec3 d=(at-vec3(middle.x,0.,middle.y))/TextureMat[1].y;
    return silk(normalize(d*vec3(1.,1.35,1.)),accent,light,time);
}
// Light runs along the edge between the wall and the floor. In some directions of the room it is brighter.
vec3 edge(vec3 color,vec2 n,float high,vec3 accent,float light) {
    float x=n.x*spin.x-n.y*spin.y,part=.86+.22*x*(4.*x*x-3.);
    float d=high/TextureMat[1].y,strip=(.34*exp(-d*70.)+.13*exp(-d*12.))*TextureMat[3].x*part;
    return mix(color+accent*strip,mix(color,mix(accent,vec3(1.),.35),min(1.,strip*1.1)),light);
}
// The floor under a reflection of this color.
vec3 ground(vec3 color,float light,float share) {
    vec3 own=level(mix(.006+TextureMat[2].rgb*.010,mix(vec3(.88),TextureMat[2].rgb,.12),light),light);
    return mix(own,color,share*min(1.,TextureMat[3].z*2.));
}
// The wall is glass before its own light. It shows the opposite side of the room and the floor that leads there.
vec3 glass(vec3 from,vec3 ray,float far,vec3 accent,float light,float time,float shine) {
    vec3 at=from+ray*far;
    vec3 color=paint(at,accent,light,time);
    float run=max(length(ray.xz),1e-3);
    vec2 n=(at.xz-middle)/TextureMat[1].y,go=ray.xz/run;
    // Inside of a circle a reflected ray runs along a chord.
    float chord=2.*TextureMat[1].y*max(0.,dot(go,n)),high=at.y+ray.y/run*chord;
    vec2 end=at.xz+(go-2.*dot(go,n)*n)*chord;
    // The opposite edge of the floor stays out of sight: the floor goes over into the wall without a second line.
    float soft=.30*TextureMat[1].y;
    vec3 seen=paint(vec3(end.x,sqrt(high*high+soft*soft),end.y),accent,light,time);
    if (high<0.) {
        seen=mix(seen,ground(seen,light,mix(.55,.72,light)),smoothstep(0.,1.,-high/soft));
        // A trace of shadow under the feet of the reflection.
        vec2 spot=from.xz-ray.xz*(from.y/ray.y),body=(spot-vec2(TextureMat[0].w,TextureMat[1].z))*3.4;
        seen*=1.-ModelViewMat[3].z*mix(.55,.26,light)*exp(-dot(body,body))/(1.+7.*TextureMat[0].y);
    }
    return edge(mix(color,seen,shine),n,at.y,accent,light);
}

void main() {
    middle=vec2(ModelViewMat[3].x,TextureMat[1].x);
    spin=vec2(cos(ModelViewMat[3].y),sin(ModelViewMat[3].y));
    vec3 accent=ColorModulator.rgb;
    float light=ColorModulator.a,time=TextureMat[0].x,hop=TextureMat[0].y;
    vec3 eye=ModelOffset;
    vec2 ndc=texCoord*2.-1.;
    vec3 view=vec3((ndc.x+ProjMat[2][0])/ProjMat[0][0],(ndc.y+ProjMat[2][1])/ProjMat[1][1],-1.);
    vec3 ray=normalize(transpose(mat3(ModelViewMat))*view);
    float far=wall(eye,ray),down=ray.y<-1e-4?eye.y/-ray.y:1e5;
    float shine=TextureMat[3].y*mix(1.03,.93,light),gloss=TextureMat[3].z*mix(1.,.88,light);
    vec3 color;
    if (far<down) {
        color=glass(eye,ray,far,accent,light,time,shine);
        vec4 seen=texture(Back,texCoord)*shine*ModelViewMat[3].z;
        color=color*(1.-seen.a)+seen.rgb;
        // Whatever goes through the wall ends there.
        gl_FragDepth=ProjMat[3][2]*length(view)/far;
    } else {
        gl_FragDepth=0.;
        vec3 spot=eye+ray*down,up=vec3(ray.x,-ray.y,ray.z);
        color=glass(spot,up,wall(spot,up),accent,light,time,shine);
        // The reflection in the wall is seen in the floor once more. It stands as far behind the wall as the player before it.
        vec3 q=mat3(ModelViewMat)*(spot+up*((TextureMat[1].z-spot.z)/min(up.z,-1e-3))-eye);
        vec2 uv=.5+.5*(vec2(ProjMat[0][0]*q.x,ProjMat[1][1]*q.y)/max(.1,-q.z)-vec2(ProjMat[2][0],ProjMat[2][1]));
        if (all(lessThan(abs(uv-.5),vec2(.5)))) {
            vec4 twice=texture(Back,uv)*shine*ModelViewMat[3].z*.85;
            color=color*(1.-twice.a)+twice.rgb;
        }
        // The floor is one still mirror. It only gets a little darker where you look straight down.
        float f=pow(1.+ray.y,6.);
        color=ground(color,light,mix(mix(.55,.72,light),1.,f));
        // A trace of shadow between the feet and their reflection.
        float c=cos(TextureMat[0].z),s=sin(TextureMat[0].z);
        vec2 body=mat2(c,s,-s,c)*spot.xz*vec2(3.1,4.4);
        color*=1.-mix(.50,.22,light)*exp(-dot(body,body))/(1.+7.*hop);
        vec4 seen=texture(Mirror,texCoord)*mix(gloss,1.,f*gloss);
        color=color*(1.-seen.a)+seen.rgb;
    }
    // Quieter corners.
    float corner=dot(ndc*vec2(.74,.66),ndc*vec2(.74,.66));
    color*=1.-mix(.34,.05,light)*smoothstep(.25,1.15,corner);
    // The steps of 8 bits would show on such soft light.
    color+=(hash(gl_FragCoord.xy)-.5)/170.;
    fragColor=vec4(clamp(color,0.,1.),1.);
}
