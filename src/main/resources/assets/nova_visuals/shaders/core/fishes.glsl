// Fish below the ice, made of small blocks from the pictures of FishArt. One step is such a block: x to the side, y down, z from the nose
// to the tail. Needs hash.
const vec2 FISH=vec2(38.,26.);
const float KINDS=5.,MIDDLE=13.;

/** How far the spine is to the side. The nose is nearly still, the tail swings. */
float spine(float z,float beat) {
    float u=z/FISH.x;
    return (.25+3.5*u*u)*sin(u*5.6-beat);
}
/** Goes through the picture from block to block. Color, and w is where the look meets the fish, or -1. Way: which side it is. */
vec4 meet(vec3 o,vec3 v,float kind,float beat,out vec3 way) {
    vec3 low=vec3(-10.,0.,0.),high=vec3(10.,FISH.y,FISH.x),a=(low-o)/v,b=(high-o)/v,near=min(a,b),back=max(a,b);
    float t=max(near.x,max(near.y,near.z)),last=min(back.x,min(back.y,back.z));
    way=t==near.y?vec3(0.,-sign(v.y),0.):vec3(0.,0.,-sign(v.z));
    if (t>last) return vec4(-1.);
    vec2 go=v.zy,from=o.zy,step_=sign(go),each=abs(1./go);
    vec2 cell=clamp(floor(from+go*(t+1e-4)),vec2(0.),FISH-1.);
    vec2 next=(cell+max(step_,0.)-from)/go;
    for (int i=0;i<66;i++) {
        float leave=min(min(next.x,next.y),last);
        vec4 c=texelFetch(Fishes,ivec2(cell+vec2(kind*FISH.x,0.)),0);
        if (c.a>.01) {
            // Sixteen steps of the alpha are half a block.
            float thick=c.a*255./32.,at=o.x-spine(cell.x+.5,beat),x=at+v.x*t;
            if (abs(x)<=thick) return vec4(c.rgb,t);
            float side=(sign(x)*thick-at)/v.x;
            if (side>t && side<=leave) {
                way=vec3(sign(x),0.,0.);
                return vec4(c.rgb,side);
            }
        }
        if (leave>=last) break;
        t=leave;
        if (next.x<next.y) {
            cell.x+=step_.x;
            next.x+=each.x;
            way=vec3(0.,0.,-step_.x);
        } else {
            cell.y+=step_.y;
            next.y+=each.y;
            way=vec3(0.,-step_.y,0.);
        }
        if (cell.x<0. || cell.y<0. || cell.x>=FISH.x || cell.y>=FISH.y) break;
    }
    return vec4(-1.);
}
/** What one sees through the ice at g when looking on in this way. Now and then a fish swims by, mostly alone, seldom with others. */
vec4 fish(vec2 g,vec2 into,float t,float far,vec3 deep) {
    if (far>13.) return vec4(0.);
    const float EVERY=34.;
    float number=floor(t/EVERY),luck=hash(vec2(number,5.)),speed=.62+.34*hash(vec2(number,17.));
    float since=t-number*EVERY-12.*hash(vec2(number,13.));
    // Not every time, and never at the same moment.
    if (luck>.68 || since<0.) return vec4(0.);
    float course=hash(vec2(number,3.))<.5?-1.:1.,crowd=hash(vec2(number,7.)),slant=(hash(vec2(number,19.))-.5)*.36;
    int many=crowd<.62?1:crowd<.84?2:crowd<.94?3:4;
    float kind=min(floor(hash(vec2(number,23.))*KINDS),KINDS-1.);
    vec4 result=vec4(0.);
    float first=9.;
    for (int i=0;i<many;i++) {
        float own=hash(vec2(number,20.+float(i))),other=hash(vec2(number+50.,float(i)));
        // The size of one of its blocks, then the place, and where it looks: the way it goes.
        float unit=.0225*(.82+.40*own),go=since*speed-5.6-float(i)*(.72+.45*other)+.16*sin(t*.6+own*9.);
        float lane=.5+1.1*hash(vec2(number,11.))+(other-.5)*1.3+slant*go,bow=.55+.25*other;
        vec3 at=vec3(course*go,-.42-.24*own-.04*sin(t*.5+other*9.),lane+.42*sin(go*bow+own*6.));
        vec2 ahead=normalize(vec2(course,slant+.42*bow*cos(go*bow+own*6.)));
        vec3 dir=vec3(into.x,-1.,into.y),from=vec3(g.x,0.,g.y)-at;
        vec3 miss=from-dir*(dot(from,dir)/dot(dir,dir));
        if (dot(miss,miss)>480.*unit*unit) continue;
        vec2 aside=vec2(-ahead.y,ahead.x);
        vec3 o=vec3(dot(from.xz,aside),-from.y,-dot(from.xz,ahead))/unit+vec3(0.,MIDDLE,FISH.x*.5),v=vec3(dot(dir.xz,aside),1.,-dot(dir.xz,ahead));
        v+=vec3(lessThan(abs(v),vec3(1e-4)))*2e-4;
        vec3 way;
        vec4 c=meet(o,v,kind,t*(4.2+2.*own)*(.7+speed*.5)+other*20.,way);
        float down=c.w*unit;
        if (c.w<=0. || down>=first) continue;
        first=down;
        // Every side has one light, as everywhere in the game. The water takes a little of the red.
        float side=way.y<-.5?1.16:way.y>.5?.60:abs(way.x)>.5?.96:.80,water=exp(-down*.6);
        vec3 lit=c.rgb*c.rgb*(.35+.65*c.rgb)*.35+c.rgb*.72;
        lit*=side*mix(vec3(.50,.84,1.),vec3(1.04,1.05,1.05),water);
        result=vec4(mix(deep*1.2,lit,.46+.50*water),smoothstep(13.,9.,far));
    }
    return result;
}
