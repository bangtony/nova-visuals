#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;   // [0] the parallax, 1 for the own color instead of the violet night
    mat4 TextureMat;     // [0] seconds, lens, width by height, height in pixels, [1] how far the picture is moved, how bright, how much has
                         // come, [2] when a star falls, below 0 for none, and its numbers, [3] where the feet are, the player, its light, 1 for upside down
    vec4 ColorModulator; // the color of the light, and whether the player is there
    vec3 ModelOffset;    // the camera, above the mirror that is the ground
};
uniform sampler2D Clouds;
uniform sampler2D Player;
uniform sampler2D Mirror;
layout(location=0) in vec2 texCoord;
layout(location=0) out vec4 fragColor;

vec4 scene(vec2 at) { return textureLod(Player,at,0.); }

// The time starts again after 4096 seconds. Everything that moves makes whole turns in it.
const float ROUND=6.2831853/4096.;
float hash(vec2 p) {
    vec3 q=fract(p.xyx*.1031);
    q+=dot(q,q.yzx+33.33);
    return fract((q.x+q.y)*q.z);
}
/** The color with another hue. */
vec3 turned(vec3 c,float angle) {
    const vec3 grey=vec3(.57735);
    float s=sin(angle),k=cos(angle);
    return max(c*k+cross(grey,c)*s+grey*dot(grey,c)*(1.-k),0.);
}

/** Three numbers for a cell, which have nothing to do with the ones of its neighbors. */
vec3 dice(vec2 p) {
    vec3 q=fract(p.xyx*vec3(.1031,.1030,.0973));
    q+=dot(q,q.yxz+33.33);
    return fract((q.xxy+q.yzz)*q.zyx);
}
/**
 * Round stars. One can stand anywhere in its cell, even at the side, so the four cells around are asked, and no rows can be seen.
 * The large ones have a halo and fine rays.
 */
vec3 stars(vec2 at,mat2 upright,float cell,float share,float size,float rays,vec3 tint,float t) {
    vec2 first=floor(at/cell-.5);
    vec3 sum=vec3(0.);
    for (int i=0;i<4;i++) {
        vec2 c=first+vec2(i&1,i>>1);
        vec3 r=dice(c+cell*7.);
        if (r.z>share) continue;
        vec2 d=at-(c+r.xy)*cell;
        float far=length(d)/(cell*.5);
        if (far>=1.) continue;
        // The share is another one in every pixel, so only the edge between the full and the empty places may depend on it.
        float own=fract(r.z*137.),shine=fract(r.z*311.),there=smoothstep(share,share-.05,r.z);
        // The field turns, the rays do not.
        if (rays>0.) d=d*upright;
        float s=size*(.65+.75*own*own),q=dot(d,d)/(s*s),beat=.72+.28*sin(t*(.5+2.3*own)+own*90.);
        float light=exp(-q*1.1)+rays*(.055/(1.+q*.16)+.30*(exp(-abs(d.y)/s*2.6-abs(d.x)/s*.34)+exp(-abs(d.x)/s*2.6-abs(d.y)/s*.34)));
        // Most of them are weak, a few are bright.
        sum+=mix(tint,vec3(1.,.97,.94),fract(r.z*59.))*light*beat*there*(.16+1.10*shine*shine*shine)*(1.-far*far);
    }
    return sum;
}
/** The night turns around a place above the picture. What is nearer turns faster and follows the cursor further. */
vec3 field(vec2 at,vec2 pull,float turns,float move,float cell,float share,float size,float rays,vec3 tint,float t) {
    // Each field lies in another direction.
    float a=t*ROUND*turns+cell*1.7,s=sin(a),c=cos(a),pixel=max(TextureMat[0].w/1080.,.65);
    mat2 spin=mat2(c,-s,s,c);
    return stars(spin*((at-vec2(.45,2.1))*.5*TextureMat[0].w+pull*move*pixel),spin,cell*pixel,share,size*pixel,rays,tint,t);
}
/** The sky at a place in halves of the height of the picture. Its lower edge is the horizon. */
vec3 heaven(vec2 at,vec2 pull,vec3 A,bool mirrored) {
    float t=TextureMat[0].x,own=ModelViewMat[0].z,side=TextureMat[0].z,up=max(at.y,0.)/1.27;
    vec3 cold=turned(A,.62);
    // From the horizon to the top.
    vec3 low=mix(vec3(.172,.080,.290),mix(A,cold,.10)*.25+.03,own),haze=mix(vec3(.160,.073,.272),mix(A,cold,.18)*.22+.03,own);
    vec3 mild=mix(vec3(.146,.066,.252),mix(A,cold,.28)*.19+.03,own),plum=mix(vec3(.126,.057,.222),mix(A,cold,.45)*.16+.03,own);
    vec3 violet=mix(vec3(.100,.045,.182),mix(A,cold,.75)*.11+vec3(.022,.020,.050),own),night=mix(vec3(.062,.030,.122),cold*.055+vec3(.022,.020,.052),own);

    // Broad waves go through the colors, so the light is never quite still.
    float wave=.030*sin(at.x*1.7+t*ROUND*70.+pull.x*.3)+.022*sin(at.x*3.1-t*ROUND*113.+2.*up)+.016*sin(at.x*.8-t*ROUND*47.+1.);
    float moon=(at.x-(.62+.05*sin(t*ROUND*31.))*min(1.,side/1.78)-pull.x*.05)/1.15,light=exp(-moon*moon);
    float h=up*(1.+.24*(1.-light))+wave*smoothstep(0.,.30,up)*(1.+up);
    vec3 c=mix(low,haze,smoothstep(0.,.115,h));
    c=mix(c,mild,smoothstep(.05,.27,h));
    c=mix(c,plum,smoothstep(.19,.50,h));
    c=mix(c,violet,smoothstep(.38,.76,h));
    c=mix(c,night,smoothstep(.62,1.12,h));
    vec3 shine=vec3(0.);
    shine+=low*light*(.34*exp(-up*13.)+.26*exp(-up*4.5))*(.90+.10*sin(t*ROUND*157.));

    // The Milky Way rises on the left. Its gas flows upwards: two pictures of it take turns, each time another part.
    vec2 base=vec2(-1.22*min(1.,side/1.78),0.)+pull*vec2(.035,-.02),dir=normalize(vec2(.36,1.27));
    vec2 q=vec2(dot(at-base,dir),dot(at-base,vec2(dir.y,-dir.x)));
    q.y+=.05*sin(q.x*2.6-t*ROUND*83.)+.03*sin(q.x*5.1+t*ROUND*59.);
    float x=t/32.,k=fract(x),l=fract(x+.5),one=hash(vec2(floor(x),3.)),two=hash(vec2(floor(x+.5),7.));
    vec2 place=vec2(q.x/3.+.26,q.y/2.+.5),flow=vec2(-.150,.030*sin(q.x*2.));
    vec4 m=mix(textureLod(Clouds,place+flow*(k-.5)+vec2(.14*one,.10*one-.05),0.),
               textureLod(Clouds,place+flow*(l-.5)+vec2(.14*two,.10*two-.05),0.),abs(2.*k-1.));
    float broad=exp(-q.y*q.y/(.13+.16*m.a)),core=exp(-q.y*q.y/.035);
    float gas=m.r*(.16+broad*(.62+.75*core)),dust=m.b*(.20*broad+.62*core)*smoothstep(1.25,.35,abs(q.y));
    vec3 glow=mix(mix(vec3(.400,.190,.900),mix(cold,A,.35),own),mix(vec3(.620,.330,.960),mix(A,vec3(1.),.22),own),smoothstep(.85,.10,up));
    c*=1.-.42*dust*smoothstep(.02,.20,up);
    shine+=glow*gas*gas*.60*smoothstep(-.05,.22,up)*(1.-.55*dust);
    shine+=mix(glow,vec3(1.),.45)*m.g*broad*(.20+.55*core)*(1.-.6*dust)*smoothstep(.05,.30,up);

    // Many small stars, more of them in the Milky Way, and a few near ones.
    float clear=smoothstep(.015,.42,up);
    if (clear>0.) {
        // They gather in some places and leave others empty.
        float crowd=smoothstep(.15,.85,textureLod(Clouds,vec2(at.x*.21+.5,at.y*.33+.2)+pull*.002,0.).a);
        vec3 blue=mix(vec3(.62,.52,1.),mix(cold,vec3(1.),.45),own);
        vec3 points=field(at,pull,4.,3.,10.,.10+.36*crowd+.42*broad,.80,0.,blue,t)*(1.15+.95*broad);
        points+=field(at,pull,5.,7.,19.,.10+.34*crowd+.10*broad,1.05,0.,blue,t)*1.9;
        // In the mirror one could not tell these from the others.
        points+=field(at,pull,7.,13.,61.,.18+.30*crowd,1.50,mirrored?0.:.30,blue,t)*2.5;
        points+=field(at,pull,9.,22.,190.,.42,2.10,mirrored?0.:1.,vec3(.90,.88,1.),t)*2.4;
        shine+=points*clear*(1.-.45*dust);
    }
    // Thin clouds lie before the light.
    if (up<.30) {
        float lane=textureLod(Clouds,vec2(at.x*.105+.42+.10*sin(t*ROUND*29.)+pull.x*.004,up*1.9+.12),0.).a,
              fine=textureLod(Clouds,vec2(at.x*.16+.45-.14*sin(t*ROUND*37.)+pull.x*.008,up*4.2+.21),0.).r;
        float veil=smoothstep(.42,.90,lane*.62+fine*.48)*smoothstep(.29,.07,up)*smoothstep(0.,.018,up);
        c=mix(c,mix(plum,haze,.42+.35*light),veil*.55);
        shine+=low*veil*light*.16;
    }

    float fall=TextureMat[2].x;
    if (fall>=0.) {
        vec2 path=normalize(vec2(TextureMat[2].w,-.30)),d=(at-TextureMat[2].yz-path*fall*1.25)*540.;
        float along=-dot(d,path),across=dot(d,vec2(-path.y,path.x)),tail=330.*smoothstep(0.,.35,fall)+1.,r=clamp(along/tail,0.,1.);
        float line=exp(-across*across/mix(2.1,.45,r))*pow(1.-r,1.9)*smoothstep(-1.6,.4,along)+.34*exp(-dot(d,d)/34.);
        shine+=mix(vec3(1.),mix(vec3(.72,.58,1.),A,own),min(1.,r*1.4))*line*smoothstep(1.25,.75,fall)*1.7;
    }
    return 1.-(1.-min(c,1.))*exp(-shine);
}

void main() {
    // A picture for the menu is painted upside down.
    vec2 place=vec2(texCoord.x,TextureMat[3].w>0.?1.-texCoord.y:texCoord.y);
    vec4 player=vec4(0.);
    if (ColorModulator.a>0.) {
        // The player is painted larger than shown. Every pixel is the middle of all that lies in it: smooth, and still sharp.
        vec2 one=vec2(abs(dFdx(place.x)),abs(dFdy(place.y))),a=one*vec2(.33,.12),b=one*vec2(-.12,.33);
        player=.25*(scene(place+a)+scene(place-a)+scene(place+b)+scene(place-b));
    }
    if (player.a>.997) {
        fragColor=vec4(player.rgb,1.);
        return;
    }
    vec3 A=ColorModulator.rgb;
    vec2 pull=ModelViewMat[0].xy,screen=place*2.-1.;
    float t=TextureMat[0].x,lens=TextureMat[0].y,side=TextureMat[0].z;
    vec2 at=(screen+TextureMat[1].xy)*vec2(side,1.);
    vec3 color;
    if (at.y>=0.) color=heaven(at,pull,A,false);
    else {
        float below=-at.y/lens;
        vec2 ground=ModelOffset.xz+vec2(at.x/lens,-1.)*ModelOffset.y/below;
        // Slow swell on the mirror. Far away it is too fine to be seen one by one.
        float near=smoothstep(0.,.55,-at.y);
        vec2 swell=vec2(sin(ground.x*1.9+ground.y*.7+t*ROUND*620.)+.6*sin(ground.x*3.7-ground.y*1.3-t*ROUND*910.),
                        sin(ground.y*2.3+ground.x*.5+t*ROUND*760.)+.6*sin(ground.y*4.1-ground.x*.9-t*ROUND*540.))*near;
        color=heaven(vec2(at.x+swell.x*.008,max(0.,-at.y+swell.y*.013)),pull,A,true);
        // Darker than the sky, the more the steeper one looks into it.
        color*=mix(.74,.40,smoothstep(0.,.72,-at.y));
        color+=A*.010*swell.y*near;
        // The player stands on the head in it. The further from the feet, the softer.
        if (ColorModulator.a>0.) {
            float soft=clamp((TextureMat[3].x-place.y)*3.2,0.,1.);
            vec2 off=vec2(1./side,1.)*(.0005+.0034*soft),where=place+swell*vec2(.0016,.0010)*soft;
            vec4 seen=textureLod(Mirror,where,0.)*.28;
            seen+=(textureLod(Mirror,where+off*vec2(1.,.4),0.)+textureLod(Mirror,where+off*vec2(-1.,-.4),0.)
                  +textureLod(Mirror,where+off*vec2(-.4,1.),0.)+textureLod(Mirror,where+off*vec2(.4,-1.),0.))*.18;
            color=color*(1.-seen.a*.92)+seen.rgb*mix(.52,.30,soft);
        }
        // Light and shadow at the feet, and a ring that runs over the mirror when the player comes.
        float r=length(ground);
        color*=1.-.50*TextureMat[3].y*smoothstep(.55,.08,r);
        color+=mix(A,vec3(1.),.35)*exp(-r*r*1.1)*(.05*TextureMat[3].y+.55*TextureMat[3].z);
    }
    // The line where both meet.
    color=1.-(1.-color)*exp(-mix(vec3(.58,.44,1.),A,ModelViewMat[0].z)*(.085*exp(-abs(at.y)*95.)+.035*exp(-abs(at.y)*16.)));

    // Large soft grains rise from the mirror.
    for (int i=0;i<7;i++) {
        float n=float(i),h=hash(vec2(n,3.)),k=hash(vec2(n,31.)),go=fract(t*(48.+floor(k*60.))/4096.+h);
        vec2 to=vec2((2.*hash(vec2(n,71.))-1.)*side+.10*sin(t*ROUND*(130.+40.*n)+n),-.75+2.1*go)-pull*vec2(1.,-1.)*(.03+.05*k);
        float size=.007+.014*k,far=length(at-to);
        color+=(1.-color)*mix(vec3(.60,.42,1.),A,ModelViewMat[0].z)*exp(-far*far/(size*size)*2.6)*sin(go*3.14159)*(.10+.18*h);
    }

    vec2 edge=screen*vec2(.46,.50);
    color*=(1.-.42*dot(edge,edge))*TextureMat[1].w;
    // Brighter or darker without a hard white.
    color=1.-pow(max(1.-color,0.),vec3(TextureMat[1].z));
    // Less than one step of brightness, so that the soft colors have no rings.
    color+=(hash(gl_FragCoord.xy+fract(t)*61.)+hash(gl_FragCoord.yx+7.)-1.)/255.;
    fragColor=vec4(max(color,0.)*(1.-player.a)+player.rgb,1.);
}