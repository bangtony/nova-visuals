// An arm or a leg that bends, see BodyBox.tube.
/** A tube that comes from one side into a joint and leaves it to the other one. It is round there, and its inner side ends in one crease. */
void bend(inout vec3 place,inout vec3 normal,vec3 joint,vec3 from,vec3 to,float s,float wide,vec3 beside) {
    float co=clamp(dot(from,to),-0.995,1.0),all=max(acos(co),0.01),a=all*clamp(0.5+0.5*s/wide,0.0,1.0),r=wide/tan(0.5*all);
    vec3 in1=to-from*dot(from,to);
    float l=length(in1);
    in1=l>1e-4?in1/l:normalize(cross(from,abs(from.y)<0.9?vec3(0.0,1.0,0.0):vec3(1.0,0.0,0.0)));
    vec3 along=from*cos(a)+in1*sin(a),mid=joint-from*wide+from*r*sin(a)+in1*r*(1.0-cos(a))+along*(s<-wide?s+wide:s>wide?s-wide:0.0);
    beside+=dot(beside,in1)*(in1*(cos(a)-1.0)-from*sin(a));
    normal+=dot(normal,in1)*(in1*(cos(a)-1.0)-from*sin(a));
    place=mid+beside;
    vec3 half1=normalize(from+to);
    float over=dot(place-joint,half1);
    if (s<0.0?over>0.0:over<0.0) place-=along*over/max(dot(along,half1),0.05);
}
