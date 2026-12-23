// Friends shares Home's draw call and clock. The cutouts come from the page painter.
const vec2 FRIENDS_SIZE=vec2(1484.,1190.);

vec3 fireflies(vec2 p,vec3 c,float density) {
    vec2 tile=floor(p/62.);
    float id=hash(tile);
    vec2 q=mod(p,62.)-vec2(12.+38.*id,11.+40.*hash(tile+3.));
    q+=vec2(wave(5.,id),wave(7.,2.*id))*density;
    float l=dot(q,q),pulse=.55+.45*wave(13.,id);
    return c+(vec3(.94,.72,.46)+density*vec3(.006,-.005,-.024))*pulse*
        (exp(-.018*l)*.23+step(max(abs(q.x),abs(q.y)),1.+density*.11));
}

// Each ridge has its own depth. The nearest two carry irregular tiers of spruce.
float treeline(float x,float spacing,float seed) {
    float cell=floor(x/spacing),h=hash(cell+seed);
    float d=abs(fract(x/spacing)-.5+(h-.5)*.28);
    return spacing*(.85+.8*h)*max(0.,1.-d*2.04+.15*fract(d*7.));
}

// A folded letter glides along the dashed arc towards the house.
vec3 letter(vec3 c,vec2 p,float span) {
    float t=fract(seconds/8.);
    float x=p.x/span;
    float a=TURN*(x-.17);
    float y=256.-44.*sin(a)-34.*x;
    float fade=smoothstep(.02,.20,t)*(1.-smoothstep(.82,.99,t));
    if (x<t && x>t-.42 && abs(p.y-y)<2.3 && fract(p.x/22.)<.50)
        c=mix(c,vec3(1.,.87,.65),fade*.78*(1.-(t-x)/.42));
    vec2 q=p-vec2(span*t,256.-44.*sin(TURN*(t-.17))-34.*t);
    if (dot(q,q)>1600.) return c;
    float slope=(-44.*TURN*cos(TURN*(t-.17))-34.)/span;
    q=mat2(1.,-slope,slope,1.)*q*inversesqrt(1.+slope*slope);
    c+=vec3(1.,.74,.45)*.25*fade*exp(-dot(q,q)*.0025);
    float d=29.-q.x;
    if (d>=0. && d<56. && q.y>-.36*d && q.y<.36*d && (d<36. || abs(q.y)>(d-36.)*.66))
        c=mix(c,q.y<-.07*d?hex(0xfff9da):q.y<.10*d?hex(0x9e80ab):hex(0xffbd89),fade);
    return c;
}

// Pixel cloud banks drift on different depth planes. All offsets loop with the 64-second clock.
float cloudBank(vec2 p,float span,float base,float phase) {
    float a=TURN*(floor(p.x/10.)*10./span+phase);
    float height=base+28.*sin(a)+14.*sin(3.*a+1.)+8.*sin(7.*a+2.);
    return p.y-8.*floor(height/8.);
}

// Small satellite islands. The distant colours are softened by the sky between them and the viewer.
vec3 islet(vec3 sky,vec2 p,float scale,float phase,float haze) {
    p/=scale;
    if (abs(p.x)>77. || p.y< -96. || p.y>170.) return sky;
    vec2 b=floor(p*.2)*5.;
    float x=b.x,y=b.y;
    float stripe=hash(floor(x/10.)+phase);
    vec3 col=sky;
    float ridge=5.*floor(abs(x)*.04);
    float base=61.-abs(x)*.68+14.*stripe;
    if (abs(x)<68. && y>=ridge && y<base) {
        col=mix(hex(0x354572),hex(0x806176),stripe);
        if (y<ridge+16.) col=mix(hex(0x537262),hex(0x46887c),stripe);
        if (y<ridge+7.) col=hex(0x9acb78);
    }
    if (x>=10. && x<=20. && y>=0.) {
        float flow=fract(y/46.+x*.23-seconds*1.5);
        col=mix(hex(0x58c7ef),hex(0xd8fcff),smoothstep(.65,.95,flow));
        col=mix(col,sky,smoothstep(51.,164.,y));
    }
    for (int i=0;i<3;i++) {
        float dx=abs(x-(i==0?-40.:i==1?-10.:44.));
        float h=i==1?85.:i==0?53.:42.;
        if (dx<5. && y<=ridge && y> -h) col=hex(0x24435e);
        if (y>=-h && y<=-12. && dx<5.+.20*(h+y)-mod(y+100.,20.)*.23)
            col=mix(hex(0x164263),hex(0x279082),step(.5,stripe)*.6+.35*step(y, -h*.63));
    }
    return mix(col,sky,haze);
}

vec4 skylands() {
    bool full=hover>.75,chat=hover>.4 && !full;
    vec2 size=vec2(full?1484.:982.,chat?186.:436.);
    float dusk=smoothstep(.15,.88,.5-.5*sin(extra*TURN/24000.));
    vec2 p=place+pair*.55;
    if (chat) p.y+=123.;
    float h=smoothstep(-60.,383.,p.y);
    vec3 c=mix(mix(hex(0x204e9b),hex(0x74d4f8),h),mix(hex(0x161742),hex(0x857dc2),h),dusk);
    if (dusk>.01) c=mix(c,fireflies(p,c,0.),dusk*(1.-h));
    float lightX=size.x*(full?.49:.48);
    vec2 sun=p-vec2(lightX,92.);
    float rays=.5+.5*sin(sun.x*.04+sun.y*.023+wave(2.,0.));
    c+=mix(vec3(1.,.85,.5),vec3(.47,.58,1.),dusk)*
        (exp(-dot(sun,sun)*.000043)*.73+rays*.065*exp(-abs(sun.x)/280.));
    float radius=length(floor(sun/4.)*4.+2.);
    if (radius<36.) c=mix(hex(0xfff8ca),hex(0xe4faff),dusk);

    vec3 shade=mix(hex(0x83b8e9),hex(0x544a9c),dusk);
    vec3 pearl=mix(hex(0xfffaef),hex(0xb0a4ee),dusk);
    // High wisps, then a bank of puffy clouds below the flight path.
    vec2 high=floor((p+vec2(10.*wave(2.,.2),0.))/vec2(10.,7.));
    float wisp=sin(TURN*(high.x/53.+seconds/64.))+sin(TURN*(high.x/26.5+high.y*.078+seconds/32.));
    if (abs(high.y-18.)<2.+wisp || abs(high.y-10.)<.8+wisp*.85)
        c=mix(c,pearl,clamp(wisp*.19,.0,.31));
    float back=cloudBank(p,475.,240.,seconds/64.);
    if (back>=0.) c=mix(pearl,shade,.3+.5*smoothstep(4.,69.,back));
    float center=size.x-(full?355.:267.);
    vec2 land=place+pair*1.35;
    if (chat) land.y+=106.;
    c=islet(c,land-vec2(center-308.,202.+6.*wave(4.,.2)),.85,7.,.31);
    if (full) c=islet(c,land-vec2(560.,126.+5.*wave(6.,.5)),.53,2.,.47);
    float front=cloudBank(land,624.,304.,seconds/32.+.35);
    if (front>=0.) c=mix(pearl,shade,.10+.6*smoothstep(4.,64.,front));
    if (full) c=islet(c,land-vec2(303.,277.+9.*wave(5.,.1)),.86,4.,.27);
    float low=cloudBank(place+pair*2.,783.,395.,seconds/32.);
    if (!chat && low>=0.) c=mix(pearl,shade,.06+.68*smoothstep(2.,58.,low));
    // Keep the player name, counts and chat controls on the quiet side of the sky.
    float veil=1.-smoothstep(.08,.68,place.x/size.x);
    c=mix(c,hex(0x122144),.73*veil+.15*veil*smoothstep(255.,420.,place.y));
    if (chat) c*=.57;
    vec2 uv=place+vec2(FRIENDS_SIZE.x-size.x,0.);
    if (!chat) {
        vec2 bob=vec2(5.*wave(5.,.22),9.*wave(9.,.0))-pair*.65;
        if (full) c=letter(c,place-vec2(146.,0.),center-190.);
        if (place.x>center-237.) {
            uv-=bob;
            vec2 smoke=place-bob-vec2(center+69.,39.);
            if (abs(smoke.x)<70. && smoke.y<4.) {
                for (int i=0;i<3;i++) {
                    float t=fract(seconds*.375+float(i)/3.);
                    vec2 s=smoke-vec2(23.*t*t,-42.*t);
                    float d=max(abs(s.x),abs(s.y));
                    c=mix(c,hex(0xffdebc),.58*(1.-t)*step(d,4.+7.*t));
                }
            }
        }
    }
    vec4 art=textureLod(Sampler0,clamp(uv,vec2(1.),vec2(1483.,size.y-1.))/FRIENDS_SIZE,0.);
    if (!chat && place.x>size.x-(full?586.:502.)) {
        art.rgb*=mix(vec3(1.06,.96,.94),vec3(.79,.77,1.),dusk);
        if (art.r>art.b*1.5 && art.g>.61) art.rgb*=1.12+.065*wave(34.,0.);
    }
    return card(mix(c,art.rgb,art.a),size,.50);
}

// A moonlit glade. Pine tiers leave a window of open sky over the hearth.
vec3 clearing(vec2 p) {
    vec2 sky=p+pair*.32;
    vec2 moon=floor((sky-vec2(257.,131.))/4.)*4.;
    vec3 c=mix(hex(0x10112c),hex(0x435999),smoothstep(-12.,300.,sky.y));
    float veil=sin(sky.x*.016+wave(3.,.4))*.53+.47*sin(sky.x*.033+wave(7.,0.));
    float ribbon=(sky.y-195.-veil*54.)*.015;
    c+=vec3(.03,.29,.21)*exp(-ribbon*ribbon)*(.64+.36*sin(sky.x*.054+wave(8.,.21)));
    c+=vec3(.29,.32,.47)*exp(-dot(moon,moon)/4300.);
    if (length(moon)<32. && length(moon-vec2(-12.,-10.))>29.) c=hex(0xfff5cd);
    else if (sky.y<320.) c=fireflies(sky,c,1.);
    for (int i=0;i<3;i++) {
        float k=float(i);
        vec2 t=floor((p+pair*(.6+k*.52))/5.)*5.;
        float edge=pow(abs(t.x-240.)/255.,2.);
        float line=324.+k*44.-edge*154.+sin(t.x*.021+k)*15.;
        if (t.y>line-treeline(t.x,48.+k*18.,k+20.))
            c=i==0?hex(0x244672):i==1?hex(0x163657):hex(0x0e213a);
    }
    // Tall foreground firs frame the little clearing.
    vec2 b=floor((p+pair*2.)/6.)*6.;
    float dx=abs(abs(b.x-240.)-207.);
    float y=b.y-78.-step(240.,b.x)*38.;
    if (dx<10. && y>0.) c=hex(0x0a1727);
    if (y>0. && dx<7.+.36*y-.28*mod(y,49.))
        c=mix(hex(0x0a1727),hex(0x123241),.7*step(.74,fract(y/49.)));
    vec2 tile=floor(p/vec2(14.,7.));
    if (p.y>450.+12.*hash(tile.x)) {
        c=hex(0x101824)+vec3(.05,.075,.056)*hash(tile);
        float shadow=length((p-vec2(p.x<240.?108.:372.,538.))/vec2(105.,24.));
        c*=.42+.58*smoothstep(.6,1.1,shadow);
        c*=1.-smoothstep(523.,720.,p.y)*.72;
    }
    return c;
}

vec3 flames(vec3 c,vec2 q,float power) {
    // Three interlocking tongues, quantized in the plane of the fire.
    vec2 v=floor(q/6.)*6.+3.;
    float h=-v.y/power;
    if (h<0. || h>144. || abs(v.x)>60.) return c;
    float sway=wave(47.,h/137.)*7.+wave(73.,h/83.)*4.;
    float u=v.x+sway*(.3+h*.012);
    float outer=108.+19.*wave(71.,.0)-abs(u)*2.54;
    outer=max(outer,79.+19.*wave(59.,.3)-abs(u+27.)*3.1);
    outer=max(outer,64.+18.*wave(86.,.7)-abs(u-30.)*3.3);
    if (h<outer) c=hex(0xff5521);
    if (h<outer*.75) c=hex(0xffa725);
    if (h<outer*.48) c=hex(0xffeb72);
    if (h<outer*.26) c=hex(0xfffada);
    return c;
}

vec4 camp() {
    vec2 p=place,uv=p;
    float pulse=smoothstep(0.,.16,extra)*(1.-smoothstep(.21,1.68,extra));
    float flicker=.93+.068*wave(59.,0.)+.052*wave(90.,.75);
    vec2 q=p-vec2(240.,555.);
    float power=1.+pulse*.54;
    vec3 c=clearing(p);
    if (p.y>195. && p.y<575.) c=mix(c,fireflies(p+pair,c,8.),smoothstep(195.,235.,p.y)*(1.-smoothstep(525.,575.,p.y)));
    if (p.y>134. && p.y<350.) {
        float side=step(240.,p.x);
        float weight=1.-smoothstep(292.,350.,p.y);
        uv.y+=weight*(wave(12.,side*.35)*3.6+pair.y*.28+4.*pulse);
        uv.x+=weight*(pair.x*.32+wave(6.,side*.5)*2.);
    }
    // The text and figures are part of the same cached sheet.
    vec4 art=textureLod(Sampler0,(uv+vec2(1004.,458.))/FRIENDS_SIZE,0.);
    vec3 amber=vec3(1.,.365,.064);
    if (p.y>133. && p.y<610.) {
        vec2 r=(q+vec2(0.,46.*power))/vec2(158.,202.);
        float falloff=smoothstep(143.,199.,p.y)*(1.-smoothstep(550.,610.,p.y));
        float bounce=exp(-dot(r,r))*flicker*power*falloff;
        c+=amber*.62*bounce;
        art.rgb=art.rgb*vec3(.93,.84,.89)+amber*bounce*.45;
        c=mix(c,art.rgb,art.a);
        c=flames(c,q,power);
        c+=amber*.41*exp(-dot(r,r)*6.)*power*falloff;
    } else {
        if (p.y>610.) {
            float d=rounded(p-vec2(99.,619.),vec2(282.,80.),27.);
            float over=1.-smoothstep(0.,6.,length(pair-vec2(0.,8.8)));
            c=mix(c,hex(0x673536),cut(d)*(.55+.27*over));
            c+=vec3(.66,.34,.13)*cut(abs(d)-1.2)*(.6+.35*over);
        }
        c=mix(c,art.rgb,art.a);
    }
    if (abs(q.x)<163. && q.y<0. && q.y> -347.) {
        // Stratified particles in independent, looping lanes.
        vec2 cell=floor((q+vec2(165.,0.))/vec2(30.,70.));
        float id=hash(cell);
        float t=fract(seconds*.75+id);
        vec2 s=mod(q+vec2(165.,0.),vec2(30.,70.))-vec2(15.+8.*wave(18.,id),70.*(1.-t));
        float spread=1.-smoothstep(24.,111.,abs(q.x));
        float strength=spread*(1.-smoothstep(95.,340.,-q.y))*(1.+pulse*.68);
        if (pulse>0.) {
            float burst=fract(id+.83*extra);
            vec2 spark=mod(q+vec2(165.,0.),vec2(30.,70.))-vec2(15.+11.*wave(22.,id),70.*(1.-burst));
            c+=vec3(1.,.68,.18)*strength*pulse*sin(burst*3.14159)*exp(-dot(spark,spark)/11.);
        }
        c+=vec3(1.,.49,.12)*strength*sin(t*3.14159)*(step(max(abs(s.x),abs(s.y)),2.5)+.48*exp(-dot(s,s)/69.));
        if (extra<1.75) {
            float t=extra/1.75;
            vec2 heart=(q-vec2(8.*wave(11.,0.),-146.-164.*t))/(5.+4.*pulse);
            vec2 d=floor(vec2(abs(heart.x),heart.y));
            if (d.x<5. && d.y>=-3.+step(d.x,.5)+step(4.,d.x) && d.y<=4.-d.x)
                c=mix(c,d.y< -1. && d.x==2.?hex(0xffede0):hex(0xff5266),pulse);
        }
    }
    return card(c,vec2(480.,732.),.6);
}

vec4 panorama() {
    if (hover>.1 && hover<.4) return camp();
    return skylands();
}
