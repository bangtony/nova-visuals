// The drop that the blue and the red ball make when they touch, as in the film: rings of glass and torn ribbons of both colors around one axis, a blue
// skin that opens in the middle, and small drops on the axis. The camera goes around it by half a turn. Lengths are halves of the height of the picture.
// Drop.x is the clock of the film: 2.03 they touch, 5.13 it is seen from its side, 6.3 the end.
const float LENS=4.2;
vec4 over(vec4 a,vec4 b) { return b+a*(1.0-b.a); }
/** From the space of the axis to the picture. */
vec3 seen(vec3 p) {
    vec3 v=vec3(Drop.y*p.x+Drop.z*p.z,p.y,Drop.z*p.x-Drop.y*p.z);
    return vec3(v.xy*LENS/(LENS-v.z),v.z);
}
/** A small ball of glass. */
vec4 bead(vec2 e,vec3 deep,vec3 pale,float px) {
    float r=length(e);
    if (r>1.0+px) return vec4(0.0);
    vec3 c=mix(pale,deep,smoothstep(0.35,0.95,r+0.25*e.y));
    c=mix(c,vec3(1.0),smoothstep(0.36,0.26,length(e-vec2(-0.30,0.36))));
    c=mix(c,vec3(0.92,1.0,1.0),smoothstep(0.16,0.05,abs(length(e+vec2(0.05,-0.05))-0.72))*smoothstep(0.1,0.7,e.x-e.y));
    float a=1.0-smoothstep(1.0-px,1.0+px,r);
    return vec4(c,1.0)*a;
}
/** One of the two balls that fall towards each other: hard colors that flow, a white heart. */
vec4 orb(vec2 e,bool blue,float px) {
    float r=length(e),time=Right.w;
    if (r>1.9) return vec4(0.0);
    vec3 n=vec3(e,sqrt(max(1.0-r*r,0.0)));
    float turn=time*(blue?1.5:-1.8),co=cos(turn),si=sin(turn);
    vec3 q=vec3(n.x*co-n.z*si,n.y,n.x*si+n.z*co);
    float flow=noise(q*1.9+vec3(time*0.6,3.0,blue?1.0:5.0))*0.7+noise(q*4.3-vec3(0.0,time,0.0))*0.3;
    vec3 deep=blue?vec3(0.02,0.10,0.86):vec3(0.86,0.20,0.20),mid=blue?vec3(0.16,0.55,1.0):vec3(1.0,0.52,0.48),pale=vec3(0.94,1.0,1.0);
    vec3 c=mix(deep,mid,smoothstep(0.40,0.46,flow+0.10*n.z));
    c=mix(c,pale,smoothstep(0.56,0.61,flow+0.16*n.z-0.10));
    c=mix(c,deep*0.8,smoothstep(0.80,0.93,r)*smoothstep(0.30,0.55,noise(vec3(e*3.0,time))));
    c=mix(c,vec3(1.0),smoothstep(0.20,0.14,length(e-vec2(-0.34,0.44))));
    float a=1.0-smoothstep(1.0-px,1.0+px,r),halo=exp(-max(r-1.0,0.0)*5.5)*0.45*smoothstep(1.9,1.2,r);
    vec4 light=vec4((blue?vec3(0.55,0.95,1.0):vec3(1.0,0.72,0.68)),1.0)*halo;
    return over(light,vec4(c,1.0)*a);
}
/** A piece of a ring at this angle, "v" across it from -1 to 1. */
vec4 ribbon(int kind,int i,vec2 dir,float v,float age,float px) {
    float s=float(i)*7.31+float(kind)*19.7,flow=Right.w*0.22;
    float n=noise(dir*(1.5+0.35*float(i))+vec2(s,flow)),m=noise(dir*4.6+vec2(flow*1.6,s)),k=noise(dir*2.1+vec2(s*1.7+3.0,flow*0.7));
    float wide=0.18+1.05*n*n+0.35*(m-0.4),edge=abs(v+0.7*(m-0.5));
    float torn=kind==0?0.20:(kind==1?0.35:0.29)+0.10*min(age,1.0);
    float a=smoothstep(wide+px,wide-px,edge)*smoothstep(torn-0.02,torn+0.02,n*0.62+m*0.38);
    if (a<=0.0) return vec4(0.0);
    float x=clamp(v/max(wide,0.1),-1.0,1.0),light=smoothstep(0.50,0.62,noise(dir*7.0+vec2(s,flow*2.0)))*smoothstep(0.20,0.08,abs(x+0.42+0.25*(m-0.5)));
    vec3 c;
    float body=1.0;
    if (kind==0) {
        if (i==1) {
            // The wide pink one, with a dark blue lining.
            c=mix(vec3(1.0,0.50,0.70),vec3(1.0,0.70,0.62),smoothstep(0.35,0.65,k));
            c=mix(c,vec3(0.03,0.07,0.62),smoothstep(0.62,0.72,x+0.5*(m-0.5)));
        } else if (i==2 || i==3) {
            // Clear glass.
            c=mix(vec3(0.10,0.50,0.98),vec3(0.62,0.95,1.0),smoothstep(0.38,0.60,k+0.25*x));
            body=0.62;
            light=max(light,smoothstep(0.60,0.66,noise(dir*13.0+vec2(s-v*1.4,flow*3.0)))*smoothstep(0.8,0.5,abs(x)));
        } else c=k>0.60?vec3(0.98,0.42,0.52):mix(vec3(0.01,0.05,0.60),vec3(0.04,0.20,0.98),0.5+0.5*x);
    } else if (kind==1) c=k>0.56?mix(vec3(0.80,0.24,0.34),vec3(0.98,0.50,0.52),0.5+0.5*x):mix(vec3(0.005,0.04,0.56),vec3(0.03,0.16,0.98),smoothstep(-0.7,0.6,x));
    else c=k>0.60?mix(vec3(0.16,0.10,0.55),vec3(0.50,0.42,0.98),0.5+0.5*x):mix(vec3(0.62,0.01,0.02),vec3(0.98,0.05,0.03),smoothstep(-0.7,0.5,x));
    c=mix(c,vec3(1.0),light);
    a*=max(body,light);
    return vec4(c,1.0)*a;
}
/** The rings of one drop. Each is the skin of a cone, and one half of it is nearer than the other one. */
vec4 rings(vec4 all,vec3 o,vec3 d,int kind,float start,bool front,float px) {
    for (int i=0;i<(kind==0?4:6);i++) {
        float age=Drop.x-start-(kind==0?0.13:0.19)*float(i);
        if (age<=0.0) continue;
        float R=(2.35-0.31*float(i))*age/(1.0+0.45*age);
        if (R>2.7) continue;
        float w=(0.018+0.030*hash(float(i)*3.1+float(kind)*11.0)+(kind==0 && i>0 && i<4?0.048:0.0))*smoothstep(0.0,0.25,age),h=0.055*cos(float(i)*2.1+float(kind)),m=1.15;
        float B=R+m*(o.x-h),a=dot(d.yz,d.yz)-m*m*d.x*d.x,b=dot(o.yz,d.yz)-m*d.x*B,c=dot(o.yz,o.yz)-B*B;
        if (abs(a)<1e-3) a=1e-3;
        float disc=b*b-a*c;
        if (disc<=0.0) continue;
        disc=sqrt(disc);
        float t1=(-b-disc)/a,t2=(-b+disc)/a,t=front?min(t1,t2):max(t1,t2);
        vec3 p=o+d*t;
        float v=(p.x-h)/w;
        if (t<=0.0 || abs(v)>1.7 || B+m*d.x*t<=0.0) continue;
        all=over(all,ribbon(kind,i,normalize(p.yz+1e-5),v,age,clamp(px/w,0.03,0.4)));
    }
    return all;
}
/** Everything of the drop at this place of the picture. "push" is how far the space behind it is bent. */
vec4 drop(vec2 q,float px,out vec2 push) {
    float c=Drop.x,s=Drop.y,k=Drop.z;
    push=vec2(0.0);
    vec4 all=vec4(0.0);
    if (c<2.0) return all;
    vec3 look=normalize(vec3(q,-LENS)),o=vec3(k*LENS,0.0,-s*LENS),d=vec3(s*look.x+k*look.z,look.y,k*look.x-s*look.z);
    // The plane of the rings.
    float t=abs(d.x)<1e-3?1e3:-o.x/d.x;
    vec2 flat1=(o+d*t).yz;
    float rho=length(flat1);
    vec2 dir=flat1/max(rho,1e-3);
    int kind=c<3.18?0:c<5.10?1:2;
    float start=kind==0?2.03:kind==1?3.14:5.02;
    if (t>0.0 && rho<4.0) {
        float bent=0.0;
        for (int i=0;i<4;i++) {
            float age=c-start-0.26*float(i);
            if (age<=0.0) continue;
            float e=(rho-(2.35-0.62*float(i))*age/(1.0+0.45*age))/0.16;
            bent+=e*exp(-e*e)*0.20/(1.0+age);
        }
        push=vec2(dir.y*k,dir.x)*bent;
    }
    if (kind==1) { if (c<3.75) all=rings(all,o,d,0,2.03,false,px)*(1.0-smoothstep(3.45,3.75,c)); }
    all=rings(all,o,d,kind,start,false,px);
    if (kind==2) all=rings(all,o,d,1,3.14,false,px);
    // The deep blue skin in the middle.
    if (t>0.0 && c>2.2 && c<3.62) {
        float rough=noise(dir*2.3+vec2(4.0,c))*0.6+noise(flat1*5.0+9.0)*0.4,big=0.68*smoothstep(2.15,3.15,c),hole=0.72*pow(smoothstep(2.86,3.62,c),1.3),soft=px*2.0/max(abs(k),0.2);
        float a=smoothstep(soft,-soft,rho-big*(0.86+0.28*rough))*(c>2.86?smoothstep(-soft,soft,rho-hole*(0.45+1.1*rough)):1.0);
        vec3 ink=mix(vec3(0.004,0.055,0.80),vec3(0.03,0.27,1.0),smoothstep(0.47,0.62,noise(flat1*2.6+vec2(c,2.0))));
        ink=mix(ink,vec3(0.002,0.02,0.42),smoothstep(0.80,0.98,rho/max(big*(0.86+0.28*rough),0.01))*0.7);
        all=over(all,vec4(ink,1.0)*a);
    }
    if (c>2.35 && c<3.5) {
        // Splashes that fly along with the glass.
        float age=c-2.29,there=smoothstep(2.35,2.5,c)*(1.0-smoothstep(3.25,3.5,c));
        for (int i=0;i<26;i++) {
            float n=float(i)*1.7,h1=hash(n),h2=hash(n+0.9),h3=hash(n+1.7),turn=h1*6.2831853,R=(1.75+0.8*(h2-0.4))*age/(1.0+0.45*age);
            vec3 p=seen(vec3((h3-0.25)*0.55*age,R*cos(turn),R*sin(turn)));
            float r=(0.010+0.026*h3*h3)*there;
            vec2 e=(q-p.xy)/max(r,1e-4);
            if (dot(e,e)<1.5) all=over(all,h2>0.80?bead(e,vec3(0.86,0.20,0.28),vec3(1.0,0.62,0.62),px/r):bead(e,vec3(0.03,0.22,0.86),vec3(0.35,0.80,1.0),px/r));
        }
    }
    if (c>3.42 && c<6.2) {
        // The drops on the axis. First they are still one thread.
        float there=smoothstep(3.42,3.62,c)*(1.0-smoothstep(6.02,6.2,c)),thread=1.0-smoothstep(4.25,4.75,c),reach=0.70*smoothstep(3.40,4.45,c);
        vec2 a=seen(vec3(-reach*0.55,0.0,0.0)).xy,b=seen(vec3(reach*0.75,0.0,0.0)).xy,ab=b-a;
        float u=clamp(dot(q-a,ab)/max(dot(ab,ab),1e-4),0.0,1.0),far=length(q-a-ab*u),fat=0.026*thread*there*(0.55+0.9*noise(vec2(u*9.0,c*2.0)));
        if (fat>0.002 && far<fat*1.3) {
            float v=(q.y-a.y-ab.y*u)/fat;
            vec3 ink=mix(vec3(0.06,0.25,0.95),vec3(0.95,0.40,0.45),smoothstep(0.35,0.75,u));
            ink=mix(ink,vec3(1.0),smoothstep(0.10,0.30,v)*smoothstep(0.85,0.65,v)*step(0.40,noise(vec2(u*14.0,c*3.0))));
            all=over(all,vec4(ink,1.0)*smoothstep(1.0+px/fat,1.0-px/fat,far/fat));
        }
        for (int i=0;i<9;i++) {
            float h1=hash(float(i)*2.9+1.0),x=(float(i)-4.0+0.5*(h1-0.5))/4.0*reach-0.05;
            vec2 p=seen(vec3(x,0.0,0.0)).xy;
            float r=(i==0 || i==8?0.062:0.014+0.026*h1*h1)*there*(i==0 || i==8?1.0:1.0-0.5*thread);
            vec2 e=(q-p)/max(r,1e-4);
            if (dot(e,e)>3.6) continue;
            all=over(all,i==0?orb(e,true,px/r):i==8?orb(e,false,px/r):bead(e,h1>0.5?vec3(0.82,0.16,0.22):vec3(0.05,0.22,0.86),vec3(0.85,0.90,1.0),px/r));
        }
    }
    if (kind==2) all=rings(all,o,d,1,3.14,true,px);
    all=rings(all,o,d,kind,start,true,px);
    if (kind==1 && c<3.75) {
        vec4 old=rings(vec4(0.0),o,d,0,2.03,true,px)*(1.0-smoothstep(3.45,3.75,c));
        all=over(all,old);
    }
    return all;
}
