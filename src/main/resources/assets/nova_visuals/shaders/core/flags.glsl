// The flags of the languages, see Lang.CODES. A flag is 1.5 wide and 1 high, px is the size of a pixel there.
float flagCut(float d,float px) { return clamp(.5-d/px,0.,1.); }
vec3 flagBands(vec3 a,vec3 b,vec3 c,float at,float first,float second,float px) {
    return mix(mix(a,b,flagCut(first-at,px)),c,flagCut(second-at,px));
}
// A star of five points, one of them upright.
float flagStar(vec2 p,float r) {
    float a=atan(p.x,-p.y),part=1.25663706;
    a=abs(mod(a+part*.5,part)-part*.5);
    vec2 q=length(p)*vec2(cos(a),sin(a)),tip=vec2(r,0.),inner=.382*r*vec2(.809017,.587785),way=normalize(inner-tip);
    return dot(q-tip,vec2(way.y,-way.x));
}
vec3 flagStates(vec2 p,float px) {
    vec3 red=vec3(.725,.098,.247),blue=vec3(.047,.196,.424),white=vec3(.98);
    // Thirteen stripes, seven of them red.
    vec3 c=mix(white,red,flagCut((abs(mod(p.y*13.+.5,2.)-1.)-.5)/13.,px));
    vec2 field=vec2(.62,7./13.);
    float d=max(p.x-field.x,p.y-field.y),stars=0.;
    if (d<px) {
        // Fifty stars in nine rows. A small flag shows fewer and larger ones, or they would melt together.
        bool small_=px>.016;
        vec2 grid=small_?vec2(6.,6.):vec2(12.,10.),step_=field/grid,cell=p/step_;
        vec2 near=floor(cell+.5);
        if (mod(near.x+near.y,2.)>.5) {
            vec2 f=cell-near;
            near+=abs(f.x)*step_.x>abs(f.y)*step_.y?vec2(sign(f.x),0.):vec2(0.,sign(f.y));
        }
        if (near.x>.5 && near.y>.5 && near.x<grid.x-.5 && near.y<grid.y-.5) {
            vec2 q=p-near*step_;
            stars=small_?flagCut(length(q)-.036,px):flagCut(flagStar(q,.033),px);
        }
        c=mix(c,mix(blue,white,stars),flagCut(d,px));
    }
    return c;
}
vec3 flagPortugal(vec2 p,float px) {
    vec3 green=vec3(.016,.416,.220),red=vec3(.855,.161,.110),yellow=vec3(1.,.86,.10);
    vec3 c=mix(green,red,flagCut(.6-p.x,px));
    vec2 q=p-vec2(.6,.5);
    float r=length(q);
    c=mix(c,yellow,flagCut(abs(r-.225)-.026,px));
    c=mix(c,yellow,flagCut(abs(length(q*vec2(1.,2.6))-.225)-.040,px)*step(r,.235));
    c=mix(c,yellow,flagCut(abs(q.x)-.016,px)*step(r,.235));
    // The shield is straight above and round below.
    vec2 s=vec2(abs(q.x),q.y+.02);
    float shield=s.y<.03?max(s.x-.135,-.15-s.y):length(vec2(s.x,s.y-.03))-.135;
    c=mix(c,vec3(1.),flagCut(shield-.014,px));
    c=mix(c,red,flagCut(shield,px));
    c=mix(c,vec3(1.),flagCut(shield+.048,px));
    vec2 d=vec2(s.x,abs(q.y));
    float dots=min(length(q)-.021,min(length(vec2(s.x-.052,q.y))-.021,length(vec2(q.x,abs(q.y)-.056))-.021));
    return mix(c,vec3(0.,.20,.60),flagCut(dots,px));
}
vec3 flagColor(int language,vec2 p,float px) {
    vec3 white=vec3(.97);
    if (language==0) return flagStates(p,px);
    if (language==1) return mix(vec3(0.,.341,.718),vec3(1.,.843,0.),flagCut(.5-p.y,px));
    if (language==2) return flagBands(white,vec3(0.,.224,.651),vec3(.835,.169,.118),p.y,1./3.,2./3.,px);
    if (language==3) return flagBands(vec3(.667,.082,.106),vec3(.945,.749,0.),vec3(.667,.082,.106),p.y,.25,.75,px);
    if (language==4) return flagPortugal(p,px);
    return mix(white,vec3(.863,.078,.235),flagCut(.5-p.y,px));
}
