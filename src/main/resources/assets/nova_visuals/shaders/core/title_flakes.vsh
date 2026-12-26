#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform Projection { mat4 ProjMat; };
#include <nova_visuals:winter.glsl>
layout(location=0) out vec2 st;
layout(location=1) flat out vec4 paint; // the color, and how much of what is behind it is hidden
layout(location=2) flat out float soft;

// Lanterns, sparks and snow. Everything moves here, nothing is counted outside. The numbers of WinterScene: 830 of them before the snow.
const int LANTERNS=72,STEAM=LANTERNS+34,MAGIC=STEAM+230,TWINKLES=MAGIC+60,TRAIL=TWINKLES+90,SPARKS=830;
const int EACH=(SPARKS-TRAIL)/ROCKETS;
void light(vec3 color,float power) { paint=vec4(color*power,0.); }

void main() {
    int q=gl_VertexIndex/6,c=gl_VertexIndex%6;
    vec2 corner=vec2(c==1||c==2||c==4?1.:-1.,c==2||c==4||c==5?1.:-1.);
    float n=float(q),t=seconds(),a=hash(n),b=hash(n+317.),d=hash(n+911.),e=hash(n+53.),size=0.,turn=0.;
    st=corner;
    soft=0.;
    paint=vec4(0.);
    vec3 p=vec3(0.);
    float tall=1.;
    if (q<LANTERNS) {
        // Paper lanterns rise from behind the lake. Each has a wide soft light around it.
        float own=floor(n/2.),k=t*.017*(.8+.5*hash(own+7.))+hash(own),life=fract(k),place=own+floor(k)*40.;
        p=vec3((hash(place+1.)*2.-1.)*23.+.9*sin(t*.21+own),-.4+life*17.,-14.-14.*hash(place+2.));
        p.x+=.25*sin(t*.6+own*2.);
        float there=smoothstep(0.,.05,life)*smoothstep(1.,.85,life),flicker=.88+.12*sin(t*6.+own*5.)*sin(t*2.7+own);
        if (q%2==0) {
            size=1.25;
            soft=1.;
            light(vec3(1.,.50,.16),.42*there*flicker);
        } else {
            size=.17;
            tall=1.35;
            paint=vec4(mix(vec3(1.,.62,.24),vec3(1.,.88,.55),flicker)*there,there);
        }
    } else if (q<STEAM) {
        // The engine leaves its steam where it was.
        float own=(n-float(LANTERNS))/float(STEAM-LANTERNS),k=t*.42+own,life=fract(k),age=life/.42,way=driven(t-age,-.057);
        p=vec3(TREE_AT+vec2(cos(way),sin(way))*TRACK,0.).xzy+vec3(.14*sin(n*3.+age),1.32+1.1*sqrt(life)+.5*life,.14*cos(n*2.+age));
        size=.08+.30*life;
        float hide=.46*smoothstep(0.,.06,life)*(1.-life);
        paint=vec4(vec3(.80,.84,1.)*hide,hide);
    } else if (q<MAGIC) {
        // Two bands of light climb around the tree. Each grain has its own distance from them.
        float own=n-float(STEAM),band=mod(own,2.),life=fract(t*.045+floor(own/2.)/115.);
        float y=TREE_FOOT-.3+life*(TREE_TOP-TREE_FOOT+.8),w=band*TAU*.5+life*TAU*3.2+t*.35,r=cone(y)+.65+.08*sin(t*2.+n)+.18*(a-.5);
        p=vec3(TREE_AT.x+r*cos(w),y+.26*(b-.5)+.08*sin(t*1.7+n),TREE_AT.y+r*sin(w));
        size=mix(.022,.054,e*e)*(.7+.5*sin(t*(3.+4.*d)+n));
        light(mix(band<.5?vec3(1.,.82,.42):palette(floor(t*.2)+floor(life*5.)),vec3(1.),.30),1.05*smoothstep(0.,.08,life)*smoothstep(1.,.92,life));
        soft=.5;    } else if (q<TWINKLES) {
        // Crosses of light that appear on the tree and go.
        float k=t*(.32+.25*a)+b,life=fract(k),own=n+floor(k)*61.,y=TREE_FOOT+.2+(TREE_TOP-TREE_FOOT-.6)*(1.-sqrt(1.-hash(own))),w=TAU*(.05+.40*hash(own+9.));
        float r=cone(y)*1.08+.16;
        p=vec3(TREE_AT.x+r*cos(w),y,TREE_AT.y+r*sin(w));
        size=.30*sin(life*3.14159)*(.5+.6*hash(own+21.));
        light(vec3(1.,.95,.82),sin(life*3.14159));
        soft=2.;
    } else if (q<TRAIL) {
        // Gold dust falls behind the sleigh.
        float own=(n-float(TWINKLES))/float(TRAIL-TWINKLES),back=own*own*13.;
        vec3 on;
        p=circled(-2.75-back,on)+vec3((a-.5)*.3,.15+.40*(a-.5)*(1.+back*.12)-back*back*.006+.10*sin(t*3.+n),(b-.5)*.7);        size=mix(.020,.056,d)*(1.-.5*own);
        light(mix(vec3(1.,.86,.45),vec3(.70,.85,1.),own*.8),(1.-own)*(.55+.55*sin(t*(5.+6.*a)+n)));
        soft=.5;
    } else if (q<SPARKS) {
        int i=q-TRAIL,slot=min(i/EACH,ROCKETS-1),k=i-slot*EACH;
        vec2 lit=rocket(slot);
        vec3 top=rocketAt(lit.y),color=rocketColor(lit.y);
        float after=lit.x-RISE;
        soft=.5;
        if (lit.x>=0. && after<0.) {
            // The rocket and its tail.
            if (k<14) {
                float back=float(k)*.022,go=max(0.,(lit.x-back)/RISE),up=1.-(1.-go)*(1.-go);
                p=vec3(top.x+(1.-up)*(a-.5)*.4,mix(2.,top.y,up),top.z);
                size=.15*(1.-float(k)/16.);
                light(vec3(1.,.80,.48),go>0.?1.-float(k)/14.:0.);
            }
        } else if (after>=0. && after<2.6) {
            // A ball, a ring, or two balls in each other.
            float which=hash(lit.y+4.),z=1.-2.*(float(k)+.5)/float(EACH),w=float(k)*2.39996,out_=1.-exp(-after*2.7),wide=4.3+2.*hash(lit.y+6.);
            vec3 way=vec3(sqrt(1.-z*z)*vec2(cos(w),sin(w)),z).xzy;
            if (which>.70) way=normalize(vec3(cos(w),.32*sin(w),.9*sin(w)))*(.94+.12*a);
            else if (which>.38 && k%3==0) { way*=.48; color=mix(color,vec3(1.,.95,.85),.75); }
            p=top+way*wide*out_*(.94+.10*b)-vec3(0.,.42*after*after,0.);
            float end=smoothstep(2.5,.9,after);
            size=.20*(.45+.55*end);
            // At the end they crackle.
            float crackle=after>1.2?step(.45,hash(n+floor(t*14.))):1.;
            light(mix(vec3(1.),color,smoothstep(0.,.16,after)),1.6*end*crackle);
        }
    } else {
        // The snow is all around the camera, more of it far away. Gusts drive it.
        float far=.9+25.*pow(d,.72),wide=far*.78+.9,high=far*.62+1.9,wind=t*.42+1.7*sin(t*.19)+.6*sin(t*.47);
        float fall=(.62+.45*e)*(1.+.012*far);
        p=vec3((fract(a+(wind*(1.+.5*e)+.20*sin(t*(.7+e)+n))/(2.*wide))*2.-1.)*wide,-.5+fract(b-t*fall/high)*high,6.5-far);
        float close=smoothstep(3.6,1.1,far);
        // Close to the camera a flake is large and out of focus.
        size=mix(.009,.022,e*e)*(1.+.045*far)*(1.+.30*close);
        float hide=mix(.95,.55,close)*mix(1.,.5,smoothstep(8.,26.,far));
        // What falls next to the tree takes its color.
        vec3 color=mix(vec3(.90,.94,1.),mix(glowOfTree(),vec3(1.),.45),.55*exp(-pow(length(p.xz-TREE_AT)-4.,2.)*.20));
        paint=vec4(color*hide,hide);
        soft=.45*close;
        turn=t*(e-.5)*1.8+n;
    }
    vec2 r=corner*size*vec2(1.,tall);
    r=mat2(cos(turn),sin(turn),-sin(turn),cos(turn))*r;
    gl_Position=size<=0.?vec4(0.,0.,-2.,1.):ProjMat*vec4(p+ModelOffset+vec3(r,0.),1.);
}