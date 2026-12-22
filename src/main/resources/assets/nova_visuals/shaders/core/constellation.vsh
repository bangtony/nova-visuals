#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:constellation_motion.glsl>
layout(location=0) out vec2 uv;
layout(location=1) out vec3 local;
layout(location=2) flat out vec4 info;  // kind, seed, brightness, age or length
layout(location=3) flat out vec4 extra; // depends on the kind

const int LINK_MOTES=14, STAR_MOTES=6;
vec3 eyeSpace(vec3 p) { return mat3(ModelViewMat)*around(p); }

// 0 while the figure holds together, 1 when its stars have flown apart. A line then falls into sparks.
float loose(int l,vec3 line) {
    int i=int(link[l].x+.5),j=int(link[l].y+.5);
    float rest=max(distance(star[i].xyz,star[j].xyz),.2);
    return smoothstep(.18,.95,1.1*abs(length(line)/rest-1.)+.085*length(speed(i)+speed(j)));
}
// Light runs along a line from one star to the other.
float stream(int l) { return seed(float(l)+401.).x>.5?1.:-1.; }

void hide() { gl_Position=vec4(0.,0.,-2.,1.); }
void sprite(vec3 mid,vec2 corner,float radius,float spin) {
    float c=cos(spin),s=sin(spin);
    uv=corner;
    mid.xy+=mat2(c,-s,s,c)*corner*radius*SCALE;
    gl_Position=ProjMat*vec4(mid,1.);
}
void strip(vec3 a,vec3 b,vec2 corner,float halfWidth) {
    vec3 axis=b-a;
    axis/=max(length(axis),1e-4);
    // The menu preview has no perspective.
    vec3 side=cross(axis,ProjMat[3][3]>.5?vec3(0.,0.,1.):normalize(a+b));
    side/=max(length(side),1e-4);
    gl_Position=ProjMat*vec4((corner.x<0.?a:b)+side*corner.y*halfWidth*SCALE,1.);
}

void main() {
    int stars=int(TextureMat[3].x+.5),links=int(TextureMat[3].y+.5);
    int n=gl_VertexIndex%4,id=gl_VertexIndex/4;
    vec2 corner=vec2(n==1||n==2?1.:-1.,n>=2?1.:-1.);
    uv=corner;
    local=vec3(0.);
    info=extra=vec4(0.);

    int backdrop=STYLE==1?stars:STYLE==2?1:0;
    if(id<backdrop) {
        float b=FINALE<0.?0.:max(boom(),0.);
        if(STYLE==1) {
            // Clouds of gas gather around the stars and are blown apart at the end.
            vec3 r=seed(float(id)+211.);
            float age=NOW-star[id].w-FLIGHT*.7;
            float a=smoothstep(0.,1.4,age)*present(id)*held(id)*(1.-smoothstep(0.,1.1,b));
            if(a<.004) { hide(); return; }
            info=vec4(4.,r.x,a,age);
            vec3 p=star[id].xyz+drift[id].xyz-.05*speed(id)+vec3((r.xy-.5)*.35,-.22);
            p+=normalize(p)*b*.9;
            sprite(eyeSpace(p),corner,(.62+.34*r.y)*(1.+.7*b),r.z*TAU+NOW*.05);
        } else {
            float open=smoothstep(0.,2.2,NOW-star[0].w-.3);
            float a=smoothstep(0.,.6,FADE)*held(0)*(1.-smoothstep(0.,.75,b));
            if(a*open<.004) { hide(); return; }
            info=vec4(5.,0.,a,open);
            extra=vec4(charge(),0.,0.,0.);
            float grow=(1.80+.03*sin(NOW*.8))*(.86+.14*open)*(1.+.55*(1.-exp(-4.*b)));
            gl_Position=ProjMat*vec4(eyeSpace(vec3(corner*grow,0.)+vec3(0.,.46,-.62)),1.);
        }
        return;
    }
    id-=backdrop;

    if(id<links) {
        int i=int(link[id].x+.5),j=int(link[id].y+.5);
        float grow=clamp((NOW-link[id].z)/GROW,0.,1.);
        float shown=smoothstep(0.,.35,grow);
        grow=grow*grow*grow*(grow*(grow*6.-15.)+10.);
        float hold=min(held(i),held(j));
        grow*=hold;
        shown*=smoothstep(0.,.25,hold);
        float b=FINALE<0.?0.:max(boom(),0.);
        float a=present(i)*present(j)*(1.-smoothstep(0.,.5,b));
        if(grow<=0. || a<.004) { hide(); return; }
        vec3 p=place(i,0.),q=place(j,0.),line=q-p;
        float len=length(line);
        // Leave a little room around the stars, as on a printed star chart.
        vec3 from=p+line/len*min(.075+.045*spark[i].w,len*.3);
        vec3 to=q-line/len*min(.075+.045*spark[j].w,len*.3);
        to=mix(from,to,grow);
        strip(eyeSpace(from),eyeSpace(to),corner,.13);
        info=vec4(1.,seed(float(id)+401.).x,a*shown,distance(from,to));
        // The bright tip melts into the star instead of switching off.
        extra=vec4(.8*(1.-smoothstep(.72,1.,grow))*hold,b,charge(),loose(id,line));
        uv=vec2(corner.x*.5+.5,corner.y);
        local=corner.x<0.?from:to;
        return;
    }
    id-=links;

    if(id<links*LINK_MOTES) {
        // Glints drift along the lines. In the finale they are what the lines break into.
        int l=id/LINK_MOTES;
        vec3 r=seed(float(id)+701.),q=seed(float(id)+1901.);
        int i=int(link[l].x+.5),j=int(link[l].y+.5);
        bool blown=FINALE>BOOM;
        float b=FINALE<0.?0.:max(boom(),0.),age=NOW-link[l].z-GROW*(.4+.6*r.x);
        // Stop drifting at the start of the finale, so that nothing jumps when it breaks.
        float drift=FINALE<0.?NOW:NOW-FINALE;
        float spot=fract(r.x+drift*(.07+.09*r.y)*stream(l));
        float spin=NOW*(.5+r.z)+q.x*TAU;
        vec3 from=place(i,0.),to=place(j,0.),p=mix(from,to,spot);
        float apart=loose(l,to-from);
        p+=(.012+.05*q.y+.13*q.y*apart)*vec3(cos(spin),sin(spin),cos(spin*.7))*(1.+2.*b);
        p+=(q-.5)*vec3(1.9,1.7,1.9)*(1.-exp(-2.8*b))-vec3(0.,.32*b*b,0.);
        float a=smoothstep(0.,.6,age),life=1.+1.9*q.z;
        if(blown) a*=1.-smoothstep(life*.35,life,b);
        else a*=present(i)*present(j)*held(i)*held(j);
        a*=smoothstep(0.,.12,spot)*(1.-smoothstep(.88,1.,spot));
        float shine=.5+.5*sin(NOW*(3.+5.*r.z)+r.y*TAU);
        shine*=shine;
        a*=mix(.18+.82*shine,.45+.55*shine,smoothstep(0.,.1,b));
        a*=.75+.9*wave(p)+charge();
        if(a<.004) { hide(); return; }
        info=vec4(2.,r.y,a,0.);
        sprite(eyeSpace(p),corner,(.021+.030*q.x*q.x)*(1.+.8*smoothstep(0.,.1,b)),.785*step(.6,r.z));
        return;
    }
    id-=links*LINK_MOTES;

    if(id<stars*STAR_MOTES) {
        // Dust shed by a star on its way in and out, then small orbits around it.
        int i=id/STAR_MOTES;
        vec3 r=seed(float(id)+3301.),q=seed(float(id)+4507.);
        float t=NOW-star[i].w;
        float back=(.05+.42*r.x)*(1.-smoothstep(FLIGHT,FLIGHT+.7,t)*step(FINALE,BOOM));
        vec3 p=place(i,back);
        float spin=NOW*(1.1+1.4*r.y)*(r.z>.5?1.:-1.)+q.x*TAU;
        float settle=smoothstep(FLIGHT*.5,FLIGHT+.5,t);
        vec3 orbit=vec3(cos(spin),sin(spin)*(.35+.6*q.y),sin(spin));
        p+=orbit*mix(.035,.10+.10*q.z,settle)*spark[i].w+(q-.5)*.22*(1.-settle);
        float a=smoothstep(.02,.12,t-back)*present(i)*(.4+.6*r.y)*(.6+.4*sin(NOW*6.+r.x*TAU));
        if(a<.004) { hide(); return; }
        info=vec4(2.,r.y,a,0.);
        sprite(eyeSpace(p),corner,.018+.022*q.y,.785*step(.5,r.z));
        return;
    }
    id-=stars*STAR_MOTES;

    if(id<stars) {
        // A meteor tail between two moments of the same path.
        float lag=FINALE>BOOM?.20*(1.-smoothstep(.5,1.6,boom())):.13;
        vec3 head=place(id,0.),end=place(id,lag);
        float a=present(id)*smoothstep(.05,.55,distance(head,end))*smoothstep(0.,.25,NOW-star[id].w);
        if(a<.004) { hide(); return; }
        strip(eyeSpace(end),eyeSpace(head),corner,.075*spark[id].w);
        uv=vec2(corner.x*.5+.5,corner.y);
        info=vec4(3.,0.,a,0.);
        return;
    }
    id-=stars;

    if(id<stars) {
        vec3 r=seed(float(id)+3.);
        float a=present(id);
        if(a<.004) { hide(); return; }
        float t=NOW-star[id].w-FLIGHT;
        // One continuous swell: small in flight, a gentle bloom on arrival, then rest.
        float born=smoothstep(0.,.28,t+FLIGHT);
        float bloom=smoothstep(-.30,.10,t)*exp(-2.6*max(t,0.));
        float pop=mix(.45,1.,smoothstep(-.55,.05,t))+.62*bloom;
        float twinkle=.84+.16*sin(NOW*(1.7+2.6*r.y)+r.x*TAU)*sin(NOW*(.9+r.z)+r.y*TAU);
        float bright=twinkle*pop*(1.+1.1*wave(star[id].xyz)+1.5*charge());
        float size=spark[id].w*(.70+.30*pop)*(1.+.55*charge())*(1.-.45*homeward(id,NOW));
        info=vec4(0.,r.x,a*born,bright);
        extra=vec4(max(t,0.),step(0.,t),spark[id].w,0.);
        sprite(eyeSpace(place(id,0.)),corner,.40*size,.10*sin(NOW*.35+r.z*TAU));
        return;
    }
    id-=stars;

    // The flash and the ring of the finale.
    float b=boom();
    if(FINALE<0. || (id==0?b>.9:b<0. || b>1.1)) { hide(); return; }
    vec3 heart=vec3(0.,.35,-.3);
    if(id==0) {
        info=vec4(6.,0.,smoothstep(0.,BOOM,FINALE)*exp(-5.2*max(b,0.)),b);
        sprite(eyeSpace(heart),corner,2.5,0.);
    } else {
        info=vec4(7.,0.,1.-smoothstep(.15,1.,b),b);
        gl_Position=ProjMat*vec4(eyeSpace(heart+vec3(corner*3.1,0.)),1.);
    }
}
