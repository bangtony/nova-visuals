#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:chidori.glsl>
layout(location=0) out vec2 uv;
// 0 a shadow, 1 a stroke of lightning, 2 the heart of it, 3 the light behind the hand, 4 a ring, 5 a spark, 6 the shine of an eye, 7 its streak, 8 dust;
// a number of its own, its age, how much of it is there
layout(location=1) flat out vec4 look;
layout(location=2) out float along;
// As in ChidoriStage.
const int SHADOWS=2,EYES=6,HAND=18,HANDS=7,ARCS=5,ARC=12,TAIL=19,BODY=22,BODIES=8,TREE=24,TREES=9,LANCE=7,LANCES=14,RINGS=4,SPARKS=420,DUST=70;
const float TAU=6.2831853;
vec3 beside(vec3 way,vec3 p) {
    vec3 s=cross(way,Eye.xyz-p);
    return s*inversesqrt(max(dot(s,s),1e-8));
}
vec3 any(float s) { return vec3(hash(s),hash(s+17.3),hash(s+41.9))*2.0-1.0; }
vec3 turned(float s) { return normalize(any(s)+vec3(0.001,0.002,0.003)); }
vec3 bone(int i,vec3 p) {
    vec4 q=vec4(p,1.0);
    return vec3(dot(Rows[3*i],q),dot(Rows[3*i+1],q),dot(Rows[3*i+2],q));
}
/** Any place on the body of the victim. */
vec3 onBody(float s) {
    int i=int(hash(s)*9.99);
    float x=hash(s+1.0)-0.5,y=hash(s+2.0),z=hash(s+3.0)-0.5;
    return i==0?bone(12,vec3(x*8.6,y*8.0,z*8.6)):i==1?bone(13,vec3(x*8.6,-12.0*y,z*4.8)):bone(12+i,vec3(x*4.8,-6.0*y,z*4.8));
}
/** A place on a jagged way between two others. Both ends stay where they are. */
vec3 jag(vec3 a,vec3 b,int k,int all,float s,float wild) {
    float u=float(k)/float(all);
    return mix(a,b,u)+any(s+float(k)*2.31)*wild*sqrt(max(u*(1.0-u)*4.0,0.0));
}
/** One straight piece of lightning. Its light goes on around both ends. */
vec3 stroke(vec3 a,vec3 b,vec2 st,float wide,vec3 up) {
    vec3 d=b-a;
    float len=max(length(d),1e-5);
    d/=len;
    vec3 mid=mix(a,b,0.5+0.5*st.x);
    // Right before the eye it would be a beam.
    wide*=clamp(distance(Eye.xyz,mix(a,b,0.5))/1.5,0.22,1.0);
    vec3 s=dot(up,up)>0.5?normalize(cross(d,up)+1e-6):beside(d,mid);
    uv=vec2(st.x*(0.5*len/wide+1.0),st.y);
    along=0.5*len/wide;
    return mid+d*st.x*wide+s*st.y*wide;
}
void main() {
    int id=gl_VertexIndex/4,c=gl_VertexIndex%4;
    vec2 st=vec2(c==1||c==2?1.0:-1.0,c>=2?1.0:-1.0);
    uv=st;
    along=0.0;
    look=vec4(0.0);
    gl_Position=vec4(0.0,0.0,-1.0,1.0);
    vec3 side=normalize(cross(vec3(0.0,1.0,0.0),Way.xyz)),up=vec3(0.0,1.0,0.0),place=vec3(0.0),no=vec3(0.0);
    float time=Right.w,seed=Contact.w*61.0;
    bool shines=Ball.w>0.0;
    if (id<SHADOWS) {
        // Below both, where nothing else throws a shadow.
        float there=(id==0?Shown.x:Shown.z*(1.0-Ground.w))*(1.0-Feet.z);
        if (there<=0.0) return;
        int b=3*(12*id+1),l=3*(12*id+8),m=3*(12*id+9);
        // Nobody sees the own body out of its eyes.
        if (dot(Rows[b].xyz,Rows[b].xyz)==0.0) return;
        vec3 body=vec3(Rows[b].w,Rows[b+1].w,Rows[b+2].w),r=vec3(Rows[l].w,Rows[l+1].w,Rows[l+2].w),e=vec3(Rows[m].w,Rows[m+1].w,Rows[m+2].w);
        vec3 mid=body*0.34+r*0.33+e*0.33;
        float ground=id==1?Way.w:Feet.x,high=max(min(r.y,e.y)-ground-0.36,0.0);
        vec2 long1=body.xz-0.5*(r.xz+e.xz);
        float len=length(long1);
        vec2 dir=len>0.01?long1/len:vec2(1.0,0.0);
        vec2 p=dir*st.x*(0.46+0.55*len)+vec2(-dir.y,dir.x)*st.y*0.44;
        place=vec3(mid.x+p.x,ground+0.015,mid.z+p.y);
        look=vec4(0.0,0.0,0.0,0.50*there*exp(-high*1.5));
    } else if ((id-=SHADOWS)<EYES) {
        if (id<4) {
            // The red shine of both eyes, and a streak of light through them while they open.
            vec4 eye=(id&1)==0?EyeR:EyeL;
            if (eye.w<=0.0 || Sight.x<=0.0) return;
            float far=distance(Eye.xyz,eye.xyz),strong=min(Sight.w,3.2);
            vec3 near=eye.xyz+normalize(Eye.xyz-eye.xyz)*min(0.05,far*0.3);
            if (id<2) {
                // Close by, the eye itself is what one looks at.
                place=near+(Right.xyz*st.x+Up.xyz*st.y)*(0.055+0.075*strong)*(1.0+0.12*far);
                look=vec4(6.0,0.0,0.0,eye.w*(0.16+0.22*strong)*smoothstep(0.1,1.4,far+0.35*strong));
            } else {
                float k=exp(-max(Sight.x-0.02,0.0)*5.0)*smoothstep(0.0,0.03,Sight.x);
                if (k<0.02) return;
                place=near+Right.xyz*st.x*(0.25+0.85*k)+Up.xyz*st.y*0.016*(0.4+k);
                look=vec4(7.0,0.0,0.0,eye.w*k*0.9);
            }
        } else if (id==4) {
            // The wave of the awakening, over the ground around the player.
            float age=Sight.x/0.75,k=1.0-pow(1.0-clamp(age,0.0,1.0),3.0);
            if (age<=0.0 || age>=1.0 || Feet.y>0.5) return;
            vec3 mid=0.5*(EyeR.xyz+EyeL.xyz);
            place=vec3(mid.x,Feet.x+0.06,mid.z)+vec3(st.x,0.0,st.y)*(0.4+7.5*k);
            look=vec4(4.0,9.0,age,0.8);
        } else {
            // The hand catches fire.
            float age=Power.w/0.34;
            if (age<=0.0 || age>=1.0 || !shines) return;
            place=Ball.xyz+(Right.xyz*st.x+Up.xyz*st.y)*(0.2+1.7*(1.0-pow(1.0-age,3.0)));
            look=vec4(4.0,1.0,age,0.8);
        }
    } else if ((id-=EYES)<1) {
        if (!shines) return;
        vec3 to=normalize(Eye.xyz-Ball.xyz);
        // It lies before the hand, not in it. Once the hand is through the body it stands dark before the light.
        place=Ball.xyz+to*(Light.w>0.0?-0.17:min(0.14,0.4*distance(Eye.xyz,Ball.xyz)))+(Right.xyz*st.x+Up.xyz*st.y)*Ball.w*6.5;
        look=vec4(2.0,Feet.y,0.0,min(Power.x*(1.0+0.65*Feet.y),1.6));
    } else if ((id-=1)<HAND*HANDS) {
        // Strokes out of the hand. They jump to another way many times in a second.
        if (!shines) return;
        int n=id/HANDS,k=id%HANDS;
        float h=hash(float(n)*3.7+seed),beat=floor(time*(15.0+6.0*h)+h*9.0),s=float(n)*5.13+beat*7.77+seed;
        float h1=hash(s),h2=hash(s+2.0);
        // Not every one is there every time, and some of them are only pieces.
        if (h1<0.24 || n%3==0 && hash(s+float(k)*1.9)<0.36) return;
        vec3 way=turned(s+5.0);
        way=normalize(way+0.35*way*0.0+normalize(Eye.xyz-Ball.xyz)*0.25);
        float len=Ball.w*(2.6+7.5*h2*h2)*(n<4?1.45:1.0);
        vec3 a=Ball.xyz+way*Ball.w*0.55,b=a+way*len;
        float ground=Shown.x>0.0?Feet.x:Way.w;
        if (n<6 && Shown.y<0.0 && Ball.y-ground<1.7) {
            // Down to the ground, where the hand runs along.
            vec2 off=(vec2(hash(s+8.0),hash(s+9.0))-0.5)*1.9;
            b=vec3(Ball.x+off.x,ground+0.02,Ball.z+off.y);
            len=distance(a,b);
        }
        float wide=(0.035+0.030*h2)*(0.55+0.45*Ball.w/0.135)*(1.0-0.55*float(k)/float(HANDS));
        place=stroke(jag(a,b,k,HANDS,s,len*0.17),jag(a,b,k+1,HANDS,s,len*0.17),st,wide,no);
        look=vec4(1.0,h1,0.0,(1.0-0.35*float(k)/float(HANDS))*min(Power.x+0.2,1.25));
    } else if ((id-=HAND*HANDS)<ARCS*ARC) {
        // Wide bows around the hand, torn into pieces, as they are drawn in the film.
        if (!shines || Shown.y>0.1) return;
        int n=id/ARC,k=id%ARC;
        float h=hash(float(n)*9.1+seed),beat=floor(time*11.0+h*5.0),s=float(n)*4.71+beat*3.3+seed;
        if (hash(s)<0.25 || hash(s+float(k)*1.37)<0.30) return;
        vec3 a=turned(s+1.0),axis=normalize(mix(a,normalize(Eye.xyz-Ball.xyz),0.72)),x=normalize(cross(axis,abs(axis.y)<0.8?vec3(0.0,1.0,0.0):vec3(1.0,0.0,0.0))),y=cross(axis,x);
        float r=Ball.w*(2.6+4.2*hash(s+2.0)),from=TAU*hash(s+3.0),span=1.1+1.6*hash(s+4.0);
        vec3 p[2];
        for (int i=0;i<2;i++) {
            float u=float(k+i)/float(ARC),t=from+span*u;
            p[i]=Ball.xyz+(x*cos(t)+y*sin(t))*r*(0.75+0.55*u)+any(s+float(k+i)*1.9)*r*0.045;
        }
        place=stroke(p[0],p[1],st,0.030+0.020*h,no);
        look=vec4(1.0,h,0.0,0.95*sin(3.14159*(float(k)+0.5)/float(ARC))+0.15);
    } else if ((id-=ARCS*ARC)<TAIL) {
        // What the running hand leaves in the air.
        if (!shines || Feet.w<=0.0 || Light.w>0.12) return;
        vec3 p=Trail[id+(st.x>0.0?1:0)].xyz;
        int i=id+(st.x>0.0?1:0);
        vec3 way=Trail[max(i-1,0)].xyz-Trail[min(i+1,19)].xyz;
        if (dot(way,way)<1e-6) return;
        float u=float(i)/19.0;
        place=p+beside(normalize(way),p)*st.y*Ball.w*(1.7-1.1*u);
        along=u;
        look=vec4(3.0,0.0,0.0,smoothstep(0.0,0.15,Feet.w)*(1.0-smoothstep(0.0,0.12,Light.w)));
    } else if ((id-=TAIL)<BODY*BODIES) {
        // Around the victim: from one place of the body to another one, and out into the air.
        if (Light.w<=0.0 || Power.y<=0.02 || Shown.z<=0.0) return;
        int n=id/BODIES,k=id%BODIES;
        float h=hash(float(n)*2.9+seed),beat=floor(time*(12.0+7.0*h)+h*7.0),s=float(n)*6.31+beat*5.9+seed;
        if (hash(s)>Power.y*(1.0-Ground.w)*0.95) return;
        vec3 a=n%3==0 && Shown.y<0.0?Contact.xyz:onBody(s+1.0),b=onBody(s+7.0);
        float wild=0.10;
        if (n>=13) {
            vec3 way=turned(s+3.0);
            way.y=abs(way.y)*0.8;
            b=a+way*(0.45+1.15*hash(s+4.0)*Power.y)*(Power.z>0.0 && Power.z<0.4?1.7:1.0);
            wild=0.17;
        }
        place=stroke(jag(a,b,k,BODIES,s,wild),jag(a,b,k+1,BODIES,s,wild),st,(0.024+0.024*hash(s+6.0))*(n>=13?1.25-0.7*float(k)/float(BODIES):1.0),no);
        look=vec4(1.0,h,0.0,0.55+0.6*Power.y);
    } else if ((id-=BODY*BODIES)<TREE*TREES) {
        // Over the ground, like the roots of a tree: a trunk and two branches of it.
        if (Light.w<=0.0 || Shown.y>0.5) return;
        int n=id/TREES,k=id%TREES,trunk=n/3,branch=n%3;
        float h=hash(float(trunk)*3.3+seed),beat=floor(time*(8.0+3.0*h)+h*4.0),s=float(trunk)*8.7+beat*4.1+seed;
        float grown=0.25+0.75*smoothstep(0.0,0.9,Light.w)+(Power.z>0.0?1.1*(1.0-exp(-Power.z*18.0)):0.0);
        float turn=(float(trunk)+0.7*hash(s))/8.0*TAU,len=(0.8+1.9*hash(s+1.0))*grown;
        vec3 way=vec3(cos(turn),0.0,sin(turn)),at=vec3(Contact.x,Way.w+0.025,Contact.z),end=at+way*len;
        vec3 a=at,b=end;
        float t=s;
        if (branch>0) {
            int from=2+2*branch;
            a=jag(at,end,from,TREES,s,len*0.13);
            float off=turn+(branch==1?0.75:-0.85)*(0.7+0.6*hash(s+2.0));
            b=a+vec3(cos(off),0.0,sin(off))*len*(0.55-0.12*float(branch));
            t=s+30.0*float(branch);
            len*=0.6;
        }
        vec3 p=jag(a,b,k,TREES,t,len*0.13),q=jag(a,b,k+1,TREES,t,len*0.13);
        p.y=q.y=Way.w+0.025;
        float there=(0.35+0.65*hash(s+5.0))*Power.y*(1.0-smoothstep(0.0,0.5,Shown.y));
        place=stroke(p,q,st,(branch==0?0.060:0.042)*(1.0-0.6*float(k)/float(TREES)),up);
        look=vec4(1.0,h,0.0,there);
    } else if ((id-=TREE*TREES)<LANCE*LANCES) {
        // The discharge goes out of the back, far behind the victim.
        if (Power.z<=0.0 || Power.z>0.55) return;
        int n=id/LANCES,k=id%LANCES;
        float h=hash(float(n)*2.1+seed),beat=floor(time*26.0+h),s=float(n)*3.9+beat*6.1+seed;
        float reach=8.0*(1.0-exp(-Power.z*16.0))*(0.55+0.45*h),there=1.0-smoothstep(0.16,0.55,Power.z);
        vec3 p[2];
        for (int i=0;i<2;i++) {
            float u=float(k+i)/float(LANCES);
            p[i]=Contact.xyz+Way.xyz*(0.12+reach*u)+(side*(hash(s+float(k+i)*1.7)-0.5)+up*(hash(s+float(k+i)*2.9+4.0)-0.5))*(0.16+0.95*u*u+0.35*u);
            p[i].y=max(p[i].y,Way.w+0.05);
        }
        place=stroke(p[0],p[1],st,(n==0?0.26:0.085)*(1.0-0.55*float(k)/float(LANCES)),no);
        look=vec4(1.0,h,0.0,there*1.3);
    } else if ((id-=LANCE*LANCES)<RINGS) {
        float late=id==1?0.06:0.0,age=id==0?Light.w/0.30:(Power.z-late)/(id==3?0.55:0.40),k=1.0-pow(1.0-clamp(age,0.0,1.0),3.0),size;
        if (age<=0.0 || age>=1.0) return;
        vec3 at=Contact.xyz,a=side,b=up;
        if (id==0) size=0.2+1.1*k;
        else if (id==1) { size=0.3+1.7*k; at+=Way.xyz*(0.5+2.4*k); }
        else if (id==2) { size=0.3+1.2*k; at+=Way.xyz*(0.2+0.8*k); }
        else { size=0.4+4.2*k; at.y=Way.w+0.05; a=vec3(1.0,0.0,0.0); b=vec3(0.0,0.0,1.0); }
        place=at+(a*st.x+b*st.y)*size;
        look=vec4(4.0,2.0+float(id),age,id==3?0.55:0.8);
    } else if ((id-=RINGS)<SPARKS) {
        float s=float(id)*1.37+seed,h1=hash(s),h2=hash(s+1.3),h3=hash(s+3.9),h4=hash(s+6.1),h5=hash(s+8.7);
        vec3 p,v;
        float size=0.006+0.012*h4*h4,there,stretch=0.028;
        if (id<110) {
            // They fall out of the hand all the time.
            if (!shines) return;
            float life=0.22+0.30*h5,t=Power.w+h4*life,age=mod(t,life),n=floor(t/life),born=Power.w-age;
            if (born<0.0 || Shown.y>0.1 && h1>0.25) return;
            vec3 way=turned(s+n*3.1);
            v=way*(1.0+3.4*h2*h2)+vec3(0.0,0.6,0.0);
            // The hand has gone on since then.
            vec3 at=Feet.w>0.0 && Light.w<0.0?Trail[int(clamp(age/0.0105,0.0,19.0))].xyz:Ball.xyz;
            p=at+way*Ball.w*0.8+v*age-vec3(0.0,3.2*age*age,0.0);
            v.y-=6.4*age;
            there=1.0-age/life;
        } else if (id<260) {
            // Out of the wound as long as the hand is in it.
            if (Light.w<=0.0 || Shown.y>0.2) return;
            float life=0.20+0.34*h5,t=Light.w+h4*life,age=mod(t,life),n=floor(t/life),born=Light.w-age;
            if (born<0.0 || Shown.y>0.0 && age<Shown.y) return;
            float turn=h1*TAU+n*2.4,sign1=hash(s+n)<0.62?1.0:-1.0;
            vec3 out1=side*cos(turn)+up*sin(turn);
            v=out1*(0.5+1.9*h2)+Way.xyz*sign1*(1.2+4.2*h3)*(0.6+0.6*Power.y)+vec3(0.0,0.7,0.0);
            p=Contact.xyz+Way.xyz*sign1*0.14+v*age-vec3(0.0,4.0*age*age,0.0);
            v.y-=8.0*age;
            there=1.0-age/life;
        } else if (id<350) {
            if (Power.z<=0.0) return;
            float age=Power.z,life=0.40+0.80*h5;
            if (age>life) return;
            float turn=h1*TAU,slow=(1.0-exp(-age*3.4))/3.4;
            v=(side*cos(turn)+up*sin(turn))*(1.0+4.0*h2*h2)+Way.xyz*(10.0*h4-1.5);
            p=Contact.xyz+v*slow-vec3(0.0,2.2*age*age,0.0);
            p.y=max(p.y,Way.w+0.02);
            v*=exp(-age*3.4);
            size*=1.5;
            there=1.0-age/life;
        } else {
            // Out of the body that burns away.
            float begin=0.04+0.80*h5,age=(Ground.w-begin)*1.05;
            if (Ground.w<=0.0 || age<0.0 || age>0.55) return;
            p=onBody(s+11.0);
            v=vec3((h2-0.5)*0.6,0.8+1.3*h4,(h3-0.5)*0.6);
            p+=v*age+vec3(sin(age*9.0+h1*30.0),0.0,cos(age*8.0+h2*30.0))*0.24*age;
            stretch=0.012;
            there=smoothstep(0.0,0.06,age)*(1.0-age/0.55);
        }
        float fast=length(v);
        vec3 way=v/max(fast,1e-3);
        place=p+way*st.y*(size+fast*stretch*0.55)+beside(way,p)*st.x*size;
        look=vec4(5.0,h5,0.0,there);
    } else {
        id-=SPARKS;
        float s=float(id)*2.17+seed+90.0,h1=hash(s),h2=hash(s+1.3),h3=hash(s+3.9),h4=hash(s+6.1);
        vec3 at;
        float age,life=0.55+0.55*h3,strong=0.42,ground=Way.w,fast=1.0;
        // Behind the first steps, below the blow and where the body falls.
        if (id<26) {
            float born=0.62*h4;
            age=Feet.w-born;
            at=Trail[0].xyz;
            if (Light.w>0.0 && Feet.w-Light.w<born) return;
            // The place where the runner was then: the same way back along the run.
            at=vec3(Contact.x,Feet.x,Contact.z)-Way.xyz*(0.75+5.2*pow(max(1.0-born/0.75,0.0),1.32));
            ground=Feet.x;
            fast=0.7;
        } else if (id<50) {
            age=Power.z;
            at=Contact.xyz;
            strong=0.55;
            fast=2.1;
        } else {
            age=Shown.y-0.44;
            at=bone(13,vec3(0.0,-4.0,0.0));
            if (Rows[39].x==0.0 && Rows[40].x==0.0) return;
        }
        if (age<=0.0 || age>=life) return;
        float turn=h1*TAU,k=1.0-exp(-age*3.6);
        vec3 p=vec3(at.x,ground+0.05+0.12*h2,at.z)+vec3(cos(turn),0.22+0.35*h2,sin(turn))*k*(0.35+0.75*h4)*fast;
        place=p+(Right.xyz*st.x+Up.xyz*st.y)*(0.12+0.42*k*(0.5+h3));
        look=vec4(8.0,s,age/life,strong*(1.0-age/life)*smoothstep(0.0,0.08,age));
    }
    if (look.w<=0.003) return;
    gl_Position=ToClip*vec4(place,1.0);
}
