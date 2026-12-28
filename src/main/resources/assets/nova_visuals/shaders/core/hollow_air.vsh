#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:hollow.glsl>
layout(location=0) out vec2 uv;
// 0 a shadow, 1 a stroke of lightning, 2 the star, 3 its long streak, 4 a thin ring with sparks on it, 5 a streak of light, 6 the shine of an eye,
// 7 a square pixel, 8 a curtain of light, 9 a wave over the ground; a number of its own, its age, how much of it is there
layout(location=1) flat out vec4 look;
layout(location=2) out float along;
layout(location=3) flat out vec3 tint;
// As in HollowStage.
const int SHADOWS=2,EYES=2,STAR=2,PULSES=4,HAND=18,HANDS=7,STREAM=150,CHIPS=60,TREE=24,TREES=9,MUZZLE=4,EATEN=260,EMBERS=230,CURTAINS=34,ENDS=3,STRANDS=12,DROPS=44,SPRAY=120;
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
/** Any place on the part of the victim that the ball takes. */
vec3 onBody(float s) {
    float x=hash(s+1.0)-0.5,y=hash(s+2.0),z=hash(s+3.0)-0.5,i=hash(s);
    return i<0.4?bone(13,vec3(0.6+3.4*(x+0.5),-1.0-10.0*y,z*4.8)):bone(i<0.7?15:17,vec3(x*4.8,-6.0*y,z*4.8));
}
/** The upper and the lower edge of the bite at this place across the chest. See hollow_body. */
vec3 rim(float x,float z,bool upper) {
    float e=sqrt(max(54.8-(x-7.0)*(x-7.0),0.0));
    return bone(13,vec3(x,(upper?18.0+e:18.0-e)-24.0,z));
}
vec3 bloodLight(vec3 p) { return Light.rgb+vec3(0.55,0.45,0.45)*max(1.0-0.8*Light.g,0.0)+0.45*ballLight(p,normalize(Eye.xyz-p)); }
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
    wide*=clamp(distance(Eye.xyz,mix(a,b,0.5))/1.5,0.22,1.6);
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
    tint=vec3(0.75,0.22,1.30);
    gl_Position=vec4(0.0,0.0,-1.0,1.0);
    vec3 side=normalize(cross(vec3(0.0,1.0,0.0),Way.xyz)),up=vec3(0.0,1.0,0.0),place=vec3(0.0),no=vec3(0.0);
    float time=Right.w,seed=From.w*61.0;
    bool waits=Core.w>0.0 && Light.w<0.0,flies=Core.w>0.0 && Light.w>=0.0;
    if (id<SHADOWS) {
        // Below both, where nothing else throws a shadow.
        float there=(id==0?Shown.x:Shown.z*(1.0-smoothstep(0.1,0.35,Shown.y)))*(1.0-Feet.z);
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
        vec4 eye=id==0?EyeR:EyeL;
        if (eye.w<=0.0 || Feet.w<=0.0) return;
        float far=distance(Eye.xyz,eye.xyz);
        place=eye.xyz+normalize(Eye.xyz-eye.xyz)*min(0.05,far*0.3)+(Right.xyz*st.x+Up.xyz*st.y)*(0.10+0.10*Feet.w)*(1.0+0.12*far);
        tint=vec3(0.16,0.55,1.40);
        look=vec4(6.0,0.0,0.0,eye.w*0.34*min(Feet.w,1.6)*smoothstep(0.1,1.4,far+0.3));
    } else if ((id-=EYES)<STAR) {
        // The light in the hand: rays that stand still, and one long streak that flashes with every ring. It outshines the hand.
        if (!waits) return;
        vec3 at=Core.xyz+normalize(Eye.xyz-Core.xyz)*min(0.30,0.4*distance(Eye.xyz,Core.xyz));
        float s=star();
        if (id==0) {
            // Nearly as high as the picture of a film. In the world it has a size of its own.
            place=at+(Right.xyz*st.x+Up.xyz*st.y)*min(0.64*distance(Eye.xyz,at),1.40);
            look=vec4(2.0,s,0.0,1.0);
        } else {
            float flash=max(1.0-smoothstep(0.03,0.16,mod(Power.z,RING)),clamp(s-1.0,0.0,1.0));
            float wide=min(0.43*distance(Eye.xyz,at),0.95);
            place=at+(Right.xyz*st.x*(0.9+1.3*flash)+Up.xyz*st.y*(0.012+0.030*flash))*wide;
            look=vec4(3.0,0.0,0.0,0.45*min(s*1.5,1.0)+0.75*flash);
        }
    } else if ((id-=STAR)<PULSES) {
        // One ring after the other goes out of the light.
        if (!waits) return;
        float life=RING*float(PULSES),t=Power.z/life-float(id)/float(PULSES),age=fract(t);
        if (t<0.0) return;
        // As large as this, in blocks.
        along=0.05+0.86*life*pow(age,0.92);
        place=Core.xyz+(Right.xyz*st.x+Up.xyz*st.y)*along;
        look=vec4(13.0,floor(t)*3.0+float(id)*7.0,age,smoothstep(0.0,0.04,age)*(1.0-smoothstep(0.55,1.0,age)));
    } else if ((id-=PULSES)<HAND*HANDS) {
        // Lightning in all directions. It jumps to another way many times in a second.
        if (!flies) return;
        int n=id/HANDS,k=id%HANDS;
        float h=hash(float(n)*3.7+seed),beat=floor(time*(14.0+6.0*h)+h*9.0),s=float(n)*5.13+beat*7.77+seed,h1=hash(s),h2=hash(s+2.0);
        if (h1<0.22) return;
        vec3 way=turned(s+5.0);
        way=normalize(way-Way.xyz*dot(way,Way.xyz)*0.4+normalize(Eye.xyz-Core.xyz)*0.15);
        float len=Core.w*(0.55+1.9*h2*h2);
        vec3 a=Core.xyz+way*Core.w*0.96,b=a+way*len;
        float ground=Way.w;
        if (n%3==0) {
            // Down to the ground, once it is as large as that.
            if (Core.w<0.6*Power.w) return;
            float turn=h2*TAU;
            b=vec3(Core.x+cos(turn)*Core.w*1.7,ground+0.03,Core.z+sin(turn)*Core.w*1.7);
            a=Core.xyz+normalize(b-Core.xyz)*Core.w*0.96;
            len=distance(a,b);
        }
        b.y=max(b.y,ground+0.03);
        float wide=(0.060+0.045*h2)*min(Core.w*1.6,1.0)*(1.0-0.6*float(k)/float(HANDS));
        place=stroke(jag(a,b,k,HANDS,s,len*0.17),jag(a,b,k+1,HANDS,s,len*0.17),st,wide,no);
        look=vec4(1.0,h1,0.0,1.0-0.35*float(k)/float(HANDS));
    } else if ((id-=HAND*HANDS)<STREAM) {
        // The blue ball drinks the light around it, the red one throws it out.
        bool blue=(id&1)==0;
        vec4 ball=blue?Blue:Red;
        if (ball.w<=0.0) return;
        float s=float(id)*1.71+seed,h1=hash(s),h2=hash(s+1.3),life=0.40+0.35*h2,t=time/life+h1,age=fract(t),n=floor(t);
        vec3 way=turned(s+n*3.1),turnway=normalize(cross(way,normalize(Eye.xyz-ball.xyz)+0.01));
        float u=blue?1.0-age:age,r=ball.w*(1.05+(blue?4.6*u*u:3.8*u)),r2=ball.w*(1.05+(blue?4.6*(u+0.13)*(u+0.13):3.8*max(u-0.13,0.0)));
        float bent=blue?1.1:0.35;
        vec3 a=ball.xyz+(way*cos(u*bent)+turnway*sin(u*bent))*r,b=ball.xyz+(way*cos((u+0.13)*bent)+turnway*sin((u+0.13)*bent))*r2,d=b-a;
        float len=max(length(d),1e-4);
        d/=len;
        place=mix(a,b,0.5+0.5*st.y)+beside(d,a)*st.x*(0.004+0.007*h2);
        tint=blue?vec3(0.30,0.80,1.60):vec3(1.60,0.40,0.30);
        look=vec4(5.0,h2,0.0,sin(3.14159*age)*0.95);
    } else if ((id-=STREAM)<CHIPS) {
        // The last moment before the shot: the light is nearly gone, and splinters of it hang around the hand.
        float age=(Light.w+0.36)/0.36,s=float(id)*2.7+seed,h1=hash(s),h2=hash(s+1.0);
        if (!waits || age<=0.0) return;
        vec3 at=Core.xyz+turned(s+4.3)*(0.06+(0.10+0.27*h1)*(1.0-pow(1.0-age,2.5)));
        place=at+(Right.xyz*st.x+Up.xyz*st.y)*(0.003+0.0075*h2*h2);
        tint=mix(vec3(0.95,0.60,1.50),vec3(1.5,1.4,1.6),step(0.45,h2));
        look=vec4(7.0,0.0,0.0,smoothstep(0.0,0.15,age)*(0.35+0.65*step(0.35,hash(s+floor(time*20.0)))));
    } else if ((id-=CHIPS)<TREE*TREES) {
        // Over the ground below the ball, like the roots of a tree.
        if (!flies || Core.w<0.6*Power.w) return;
        int n=id/TREES,k=id%TREES,trunk=n/3,branch=n%3;
        float h=hash(float(trunk)*3.3+seed),beat=floor(time*(9.0+3.0*h)+h*4.0),s=float(trunk)*8.7+beat*4.1+seed;
        float ground=Way.w,turn=(float(trunk)+0.7*hash(s))/8.0*TAU,len=(0.7+1.5*hash(s+1.0))*Core.w*1.35;
        vec3 way=vec3(cos(turn),0.0,sin(turn)),mid=Core.xyz;
        vec3 at=vec3(mid.x,ground+0.025,mid.z)+way*Core.w*0.55,end=at+way*len,a=at,b=end;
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
        p.y=q.y=ground+0.025;
        place=stroke(p,q,st,(branch==0?0.080:0.057)*min(Core.w*1.6,1.0)*(1.0-0.6*float(k)/float(TREES)),up);
        look=vec4(1.0,h,0.0,0.35+0.65*hash(s+5.0));
    } else if ((id-=TREE*TREES)<MUZZLE) {
        // The air is torn open where it is shot, and the ground feels it.
        float late=0.05*float(id),age=(Light.w-late)/(id==3?0.65:0.34),k=1.0-pow(1.0-clamp(age,0.0,1.0),3.0);
        if (age<=0.0 || age>=1.0) return;
        if (id==3) {
            place=vec3(From.x,Feet.x+0.05,From.z)-Way.xyz*0.9+vec3(st.x,0.0,st.y)*(0.5+5.5*k);
            look=vec4(9.0,2.0,age,0.8);
        } else {
            place=From.xyz+Way.xyz*(0.1+(0.6+1.1*float(id))*k)+(side*st.x+up*st.y)*(0.25+(2.3-0.45*float(id))*k);
            look=vec4(4.0,3.0+float(id),age,1.0-age);
        }
    } else if ((id-=MUZZLE)<EATEN) {
        // The victim, pixel by pixel, is pulled along into the light.
        float s=float(id)*1.93+seed,h1=hash(s),h2=hash(s+1.3),h3=hash(s+3.9),begin=0.02+0.36*h1,age=Shown.y-begin,life=0.45+0.55*h2;
        if (Shown.y<=0.0 || age<=0.0 || age>life || Shown.z<=0.0) return;
        vec3 p=onBody(s+11.0),v=Way.xyz*(1.4+5.0*h3)+any(s+5.0)*1.3+vec3(0.0,0.9,0.0);
        p+=v*age*(0.4+age*1.3);
        float size=(0.018+0.026*h2)*(1.0-0.7*age/life);
        place=p+(Right.xyz*st.x+Up.xyz*st.y)*size;
        bool red=Bite.z>0.5 && h2>0.45;
        tint=red?vec3(0.62,0.02,0.04):mix(vec3(1.05,0.25,1.45),vec3(1.6,1.35,1.7),step(0.62,h3));
        look=vec4(red?12.0:7.0,0.0,0.0,smoothstep(0.0,0.05,age)*(1.0-age/life));
    } else if ((id-=EATEN)<EMBERS) {
        // Out of the furrow, long after the ball is gone.
        float s=float(id)*2.41+seed,h1=hash(s),h2=hash(s+1.3),h3=hash(s+3.9),h4=hash(s+6.1),far=0.3+pow(h1,1.5)*min(Fly.y+0.01,24.0);
        if (Fly.y<=0.6 || Fly.y<far+0.4 || Fly.z<=0.0) return;
        float life=0.8+1.3*h2,t=time/life+h3,age=fract(t),n=floor(t);
        vec3 p=vec3(From.x,Way.w,From.z)+Way.xyz*far+aside(far)+side*(hash(s+n*1.7)-0.5)*Power.w*1.7;
        p+=up*(0.03+1.5*age*(0.4+h4))+vec3(sin(time*2.0+h1*30.0),0.0,cos(time*1.7+h2*30.0))*0.10*age;
        float size=0.012+0.020*h4*h4;
        place=p+(Right.xyz*st.x+Up.xyz*st.y)*size*(1.0-0.6*age);
        tint=mix(vec3(0.80,0.16,1.40),vec3(1.5,0.8,1.6),step(0.75,h4));
        // None of them right before the lens.
        look=vec4(7.0,0.0,0.0,smoothstep(0.0,0.1,age)*(1.0-age)*Fly.z*smoothstep(0.7,1.6,distance(Eye.xyz,p)));
    } else if ((id-=EMBERS)<CURTAINS) {
        // High curtains of light over the way of the ball.
        float s=float(id)*4.7+seed,h1=hash(s),h2=hash(s+1.3),far=0.8+(float(id)+h1)/float(CURTAINS)*min(Fly.y,26.0),age=Shown.y+0.25-far*0.012;
        if (Fly.y<=far+0.5 || age<=0.0 || Fly.z<=0.0) return;
        float there=smoothstep(0.0,0.18,age)*exp(-max(age-0.25,0.0)*1.15)*Fly.z;
        vec3 at=vec3(From.x,Way.w,From.z)+Way.xyz*far+aside(far)+side*(h2-0.5)*Power.w*1.7;
        place=at+beside(up,at)*st.x*(0.10+0.34*h2)+up*(0.5+0.5*st.y)*(2.2+6.5*h1);
        look=vec4(8.0,s,age,there*0.50);
    } else if ((id-=CURTAINS)<ENDS) {
        if (Burst.w<=0.0) return;
        float age=Burst.w/(id==0?1.3:1.0),k=1.0-pow(1.0-clamp(age,0.0,1.0),3.0);
        if (id==2) {
            // A pillar up to the sky.
            age=Burst.w/1.9;
            if (age>=1.0) return;
            vec3 at=vec3(Burst.x,Way.w,Burst.z);
            place=at+beside(up,at)*st.x*Fly.w*(0.42*(1.0-age)+0.10)+up*(0.5+0.5*st.y)*Fly.w*9.0;
            look=vec4(8.0,3.7,age,(1.0-age)*smoothstep(0.0,0.05,age)*1.15);
        } else {
            if (age>=1.0) return;
            if (id==0) place=vec3(Burst.x,Way.w+0.06,Burst.z)+vec3(st.x,0.0,st.y)*Fly.w*(0.5+3.6*k);
            else place=Burst.xyz+(Right.xyz*st.x+Up.xyz*st.y)*Fly.w*(0.6+3.0*k);
            look=vec4(id==0?9.0:4.0,5.0,age,id==0?0.9:1.0-age);
        }
    } else {
        // The blood of the victim. It belongs to no ball and gives no light.
        id-=ENDS;
        float age=Shown.y-0.22,there=Shown.z*(1.0-smoothstep(0.55,1.0,Ground.w));
        if (Bite.z<0.5 || age<=0.0 || there<=0.0 || Ground.w>=1.0) return;
        float s=float(id)*2.93+seed+5.0,h1=hash(s),h2=hash(s+1.3),h3=hash(s+3.9),h4=hash(s+6.1),ground=Way.w;
        vec3 feet=vec3(From.x,ground,From.z)+Way.xyz*(Bite.y+0.15),red=mix(vec3(0.36,0.006,0.016),vec3(0.58,0.016,0.030),h4);
        if (id<STRANDS) {
            // Threads that hang down over the hole and get longer.
            vec3 a=rim(0.3+3.5*(float(id)+0.6*h1)/float(STRANDS),(h2-0.5)*3.4,true);
            float len=min((0.05+0.30*h3*h3)*smoothstep(0.1+0.6*h1,2.4+0.6*h1,age)*(1.0+0.12*sin(time*2.3+h1*20.0)),max(a.y-ground,0.0));
            float wide=0.011+0.010*h4;
            vec3 p=a-up*(0.5-0.5*st.y)*(len+wide);
            place=p+beside(up,p)*st.x*wide;
            tint=red*bloodLight(p);
            along=(len+wide)/wide;
            look=vec4(10.0,0.0,0.0,there);
        } else if ((id-=STRANDS)<DROPS) {
            // Drops that fall from both edges.
            float life=0.55+0.75*h2,t=age/life+h1,n=floor(t),f=fract(t)*life,k=hash(s+n*3.7);
            if (n<1.0) return;
            vec3 a=rim(0.3+3.6*k,(hash(s+n*1.9)-0.5)*3.6,h3>0.35);
            float high=max(a.y-0.10-ground,0.01),down=sqrt(high/5.2);
            if (f<down) {
                float v=10.4*f;
                a.y-=0.10+5.2*f*f;
                place=a+beside(up,a)*st.x*0.011+up*st.y*(0.013+0.006*v);
                look=vec4(12.0,0.0,0.0,there);
            } else {
                float r=0.018+0.020*k;
                place=vec3(a.x,ground+0.014,a.z)+vec3(st.x,0.0,st.y)*r;
                look=vec4(12.0,0.0,0.0,there*(1.0-smoothstep(0.7,1.0,f/life)));
            }
            tint=red*bloodLight(place);
        } else if ((id-=DROPS)<SPRAY) {
            // What the ball has torn out flies after it and stays where it lands.
            vec3 v=Way.xyz*(0.4+3.4*h1*h1)-side*(h2*1.9-0.75)+up*(0.4+2.6*h3),a=feet+up*(0.75+0.65*h4)-side*(0.10+0.25*h2);
            float late=0.10*hash(s+8.0),f=max(age-late,0.0),y=a.y-ground,land=(v.y+sqrt(v.y*v.y+2.0*11.0*y))/11.0,size=0.012+0.024*hash(s+9.0);
            if (f<=0.0) return;
            vec3 p=a+v*min(f,land);
            p.y-=5.5*min(f,land)*min(f,land);
            if (f<land) place=p+(Right.xyz*st.x+Up.xyz*st.y)*size;
            else {
                p=(floor(vec3(p.x,0.0,p.z)*32.0)+0.5)/32.0;
                place=vec3(p.x,ground+0.012+0.002*h4,p.z)+vec3(st.x,0.0,st.y)*size*1.5;
            }
            tint=red*0.85*bloodLight(place);
            look=vec4(12.0,0.0,0.0,there);
        } else {
            float r=0.85*(1.0-exp(-max(age-0.5,0.0)*0.55));
            if (r<=0.01) return;
            place=feet-side*0.22+up*0.010+vec3(st.x,0.0,st.y)*r;
            tint=vec3(0.30,0.005,0.014)*bloodLight(feet);
            look=vec4(11.0,seed,r,there);
        }
    }
    if (look.w<=0.003) return;
    gl_Position=ToClip*vec4(place,1.0);
}
