#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform Projection { mat4 ProjMat; };
#include <nova_visuals:space.glsl>
layout(location=0) in vec3 Position;
layout(location=1) in vec2 Sprite;
layout(location=2) in vec4 Tint;
layout(location=3) in vec4 Light;  // how free, how much sun, how much it shines itself, and what it is
layout(location=4) in vec4 Motion; // its numbers and how it moves; the light of the lamps when it stands still
layout(location=0) out vec2 uv;
layout(location=1) out vec4 tint;
layout(location=2) out vec3 light;
layout(location=3) out vec3 world;
layout(location=4) flat out int kind;
layout(location=5) out float far;
layout(location=6) out vec3 lamp;

// The kinds and motions of SpaceScene.
const int HALO=2;
const int STILL=0,CROWN=1,FOX=2,BALL=3,RING=4,MOON=5,ROCK=6,WHALE=7,GRASS=8;
const int STATION=9,DISH=10,CLOTH=11,ROBOT=12,JELLY=13,FLOATS=14,GATE=15,SHARD=16;
const vec3 FOX_AT=vec3(-1.50,-.02,.45),FOX_HEAD=vec3(.03,.50,.06);

void main() {
    float t=seconds();
    kind=int(Light.w*255.+.5);
    vec3 m=floor(Motion.xyz*255.+.5),p=Position;
    int how=int(Motion.w*255.+.5);
    lamp=how==STILL?Motion.xyz:vec3(0.);
    if (how==CROWN) {
        // There is hardly any air: it only breathes.
        float k=Motion.y,a=m.x*.0246;
        p+=k*vec3(.045*sin(t*.55+a),.022*sin(t*.72+a*2.),.030*sin(t*.47+a*1.6))+(kind==0?0.:.010)*vec3(sin(t*2.1+a*7.),sin(t*1.7+a*9.),0.);
        lamp=vec3(.03,.10,.13);
        // The stem has light from the leaves, the more the closer it is to them.
        if (kind==0) lamp=vec3(.03,.10,.13)+vec3(.30,.66,1.10)*Motion.z*(.88+.12*sin(t*.7));
    } else if (how==GRASS) {
        float a=m.x*.0246;
        p.xz+=Motion.y*Motion.y*vec2(.055*sin(t*.9+a*3.),.035*sin(t*.73+a*5.));
        lamp=vec3(.02,.09,.10)*Motion.y;
    } else if (how==FOX) {
        // It sits and breathes, looks at the stars and back, and now and then an ear moves.
        vec3 q=p-FOX_AT;
        float breath=.5+.5*sin(t*1.35);
        if (m.x<.5) q.xz*=1.+.022*breath*smoothstep(.10,.30,q.y);
        else if (m.x>1.5 && m.x<2.5) { float k=Motion.y; q.xz=turn(k*k*(.16*sin(t*.83)+.09*sin(t*1.37+1.)))*q.xz; q.y+=.035*k*k*(.5+.5*sin(t*.83+.8)); }
        else {
            if (m.x>2.5) { float n=floor(t/3.7+m.y),f=fract(t/3.7+m.y)*3.7; q.y-=.030*Motion.z*step(hash(n+m.y*3.),.42)*smoothstep(0.,.05,f)*smoothstep(.22,.10,f); }
            // Its head stays for some seconds, then turns to something else.
            float x=t/5.3,n=floor(x),f=smoothstep(0.,.13,x-n);
            vec2 to=mix(vec2(hash(n),hash(n+40.)),vec2(hash(n+1.),hash(n+41.)),f);
            q-=FOX_HEAD;
            q.yz=turn(-.30*to.y*to.y)*q.yz;
            q.xz=turn(.75*(to.x-.5))*q.xz;
            q.xy=turn(.14*(to.y-.5))*q.xy;
            q+=FOX_HEAD+vec3(0.,.006*breath,0.);
        }
        p=q+FOX_AT;
        lamp=vec3(.05,.07,.10);
    } else if (how==BALL) {
        // Clouds of a world like the earth are a little faster than the land below them.
        p.xz=turn(t*(m.x>.5?.036:.030))*p.xz;
        p=lean(p)+GIANT;
    } else if (how==RING) {
        // Every stone has its own way, the inner ones are faster.
        float a=(m.x+m.y*256.)/65536.*TAU,k=Motion.z,r=GIANT_R*(1.36+.98*k),h=hash(m.x*3.+m.y*.71);
        p.yz=turn(t*(.15+.35*h)+h*40.)*p.yz;
        p.xy=turn(t*(.35*h-.1)+h*17.)*p.xy;
        a+=t*.050*pow(1.36/(1.36+.98*k),1.5);
        p+=vec3(cos(a)*r,(h-.5)*.16,sin(a)*r);
        p=lean(p)+GIANT;
    } else if (how==MOON) {
        p.xz=turn(-t*.030)*p.xz;
        p.xy=turn(.35)*p.xy;
        p+=moon();
    } else if (how==ROCK) {
        // A loose crowd of stones that drifts through the picture, each of them turns.
        float a=hash(m.x+.3),b=hash(m.x*1.7+4.),c=hash(m.x*2.3+9.),x=mod(a*104.+t*(.16+.20*b),104.)-52.;
        p.xy=turn(t*(.10+.25*c)+a*9.)*p.xy;
        p.yz=turn(t*(.07+.22*b)+c*9.)*p.yz;
        p=p*(.16+.75*c*c*c)+vec3(x,4.2+.085*x+7.*(b-.5)*(.5+a)+.4*sin(t*.11+a*9.),-46.-20.*c);
        if (abs(x)>50.) p.y=-90.;
    } else if (how==WHALE) {
        // Very seldom something large and gentle swims between the stars.
        float every=83.,n=floor(t/every+.62),own=(t/every+.62-n)*every,way=hash(n+6.)<.5?-1.:1.,beat=t*1.05;
        float bend=p.x-1.5;
        if (m.x>.5) {
            // The fins at its sides.
            float side=sign(p.z),w=abs(p.z)-.5;
            p.y+=-w*(.35+.42*sin(beat*.9+.6));
            p.x-=w*.35;
        }
        p.y+=(.030+.018*bend*bend)*sin(beat+p.x*.55)*(bend<0.?1.:.35);
        p.xy=turn(.10*sin(t*.21)+.06)*p.xy;
        p=vec3(way*(own*1.95-42.)+way*p.x*1.15,8.6+1.5*sin(own*.13+n)+p.y*1.15,-47.-3.*hash(n)+p.z*1.15);
        if (hash(n*2.3+1.)<.35 || own>43. || ModelViewMat[0].x<.5) p.y=-90.;
    }
#ifdef CAMP
    else if (how==STATION) {
        // It goes around the planet and turns slowly. Some of its lamps blink.
        p.xz=turn(t*.055)*p.xz;
        p.yz=turn(.38)*p.yz;
        p.xy=turn(.16)*p.xy;
        p+=vec3(-10.+9.*sin(t*.019),14.6+1.4*sin(t*.031),-62.);
    } else if (how==DISH) {
        // It listens to one part of the sky, then to another.
        const vec3 at=vec3(6.35,1.05,-3.10);
        float x=t/7.1,n=floor(x),f=smoothstep(0.,.30,x-n);
        p-=at;
        p.xz=turn(mix(hash(n),hash(n+1.),f)*1.5-.75)*p.xz;
        p+=at;
    } else if (how==CLOTH) {
        float w=Motion.y;
        p.z+=w*(.055*sin(t*1.7-w*5.)+.025*sin(t*2.9-w*9.));
        p.y+=w*.020*sin(t*1.5-w*4.);
    } else if (how==ROBOT) {
        // It hovers beside the players and looks at everybody. When many come it makes room for them.
        const vec3 at=vec3(-2.05,.02,.62),neck=vec3(0.,.50,0.);
        vec3 q=p-at;
        float x=t/3.9,n=floor(x),f=smoothstep(0.,.16,x-n),bob=.028*sin(t*1.7);
        if (m.x>.5) {
            vec2 to=mix(vec2(hash(n),hash(n+40.)),vec2(hash(n+1.),hash(n+41.)),f);
            q-=neck;
            if (m.x>1.5 && m.x<2.5) { float b=fract(t/4.3),k=smoothstep(0.,.02,b)*smoothstep(.055,.035,b); q.y=mix(q.y,.075,k*.86); }
            q.yz=turn(.30*(to.y-.35))*q.yz;
            q.xz=turn(1.10*(to.x-.5))*q.xz;
            q.xy=turn(.16*(to.y-.5))*q.xy;
            q+=neck;
        } else if (m.y>.5) q.y+=.035*sin(t*2.3+m.y*2.);
        q.y+=bob;
        p=q+at-vec3(2.05*TextureMat[2].x,0.,0.);
        lamp=vec3(.10,.13,.18);
    }
#endif
#ifdef MIRAGE
    else if (how==JELLY) {
        // It breathes: the bell becomes narrow and lifts it, and the threads follow.
        float n=m.x,big=.75+.55*hash(n*2.7),beat=t*(.85+.2*hash(n))+n*1.7,k=Motion.y,pulse=sin(beat-k*2.6);
        if (m.z<.5) { p.xz*=1.+.13*pulse*(.4+k); p.y*=1.-.10*pulse; }
        else {
            p.xz*=1.+.10*sin(beat-1.);
            p.x+=k*k*(.34*sin(beat*.6-k*3.1+m.z)+.12*sin(beat*1.3-k*6.));
            p.z+=k*k*.28*cos(beat*.55-k*2.7+m.z*1.3);
        }
        vec3 at=n<.5?vec3(-4.6,3.5,-9.):n<1.5?vec3(5.7,2.9,-7.4):n<2.5?vec3(-8.2,2.5,-15.):n<3.5?vec3(9.5,5.2,-17.):n<4.5?vec3(-13.,6.4,-26.):n<5.5?vec3(16.,3.6,-24.):vec3(11.5,2.3,-5.6);
        p=p*big+at+vec3(.9*sin(t*.071+n*2.),.45*sin(t*.093+n)+.10*sin(beat+.7),.6*cos(t*.057+n));
        light.b=0.;
    } else if (how==FLOATS) {
        p.y+=.014*sin(t*.9+m.x*1.3);
    } else if (how==GATE) {
        // The ring turns so slowly that one hardly sees it, and each of its parts breathes for itself.
        const vec3 at=vec3(0.,3.15,-10.);
        vec3 q=p-at;
        float a=m.x*.0246;
        q.xy+=normalize(q.xy)*(.07*sin(t*.42+a*3.));
        q.z+=.09*sin(t*.33+a*5.);
        q.xy=turn(t*.018)*q.xy;
        p=q+at;
    } else if (how==SHARD) {
        // The middle of it is hidden in the numbers of the glass: x and z in steps of an eighth, y in the third one.
        vec3 at=vec3((m.x-128.)*.125,m.z*.03125,-m.y*.125);
        vec3 q=p-at;
        q.xz=turn(t*(.10+.12*hash(m.x))+m.y)*q.xz;
        p=q+at+vec3(0.,.16*sin(t*(.35+.2*hash(m.y))+m.x),0.);
    }
#endif
    tint=Tint;
    light=Light.rgb;
#ifdef CAMP
    // Lamps that blink, each in its own time.
    if (how==STATION && m.y>.5) tint.rgb*=.18+1.1*smoothstep(.72,.80,sin(t*(1.1+.3*m.y)+m.y*2.));
#endif
#ifdef MIRAGE
    if (how==JELLY) light.b=Light.b*(.80+.30*sin(t*.9+m.x*1.7-Motion.y*3.));
    // The runes light up one after the other around the gate.
    if (how==GATE) {
        float beat=.55+.45*sin(t*.8+m.x*.074);
        if (kind==HALO) tint.rgb*=beat;
        else if (Light.b>.6) light.b=Light.b*beat;
    }
#endif
    if (how==CROWN && (light.b>.6 || kind==HALO)) {
        // The blossoms glow up and fade again, everyone in its own time.
        float beat=.5+.5*sin(t*(.75+.65*hash(m.x*1.7))+m.x*.83);
        beat=beat*beat*(3.-2.*beat);
        if (kind==HALO) tint.rgb*=.10+1.05*beat;
        else {
            light.b=.30+.70*beat;
            tint.rgb*=.86+.62*beat;
        }
    }
    uv=Sprite;
    if (kind==HALO) {
        p+=vec3(Sprite,.02);
        uv=sign(Sprite);
    }
    world=p;
    vec3 at=p+ModelOffset;
    far=-at.z;
    gl_Position=ProjMat*vec4(at,1.);
}