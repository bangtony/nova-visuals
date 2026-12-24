package nova.visuals;

import java.nio.ByteBuffer;

/** Run with -ea. The first burst frame must include stars still flying in or returning. */
public final class ConstellationFinaleTest {
    public static void main(String[] args) {
        var data=ByteBuffer.allocate(ConstellationFigure.BYTES);
        int links=2*ConstellationFigure.MAX_STARS*16;
        int leave=links+ConstellationFigure.MAX_LINKS*16;
        for(int count=5;count<=ConstellationFigure.MAX_STARS;count++) {
            for(int hits=1;hits<=count;hits++) {
                var shape=new ConstellationFigure(count*31L+hits);
                shape.add(0,.2f,.1f,0);
                shape.fill(hits,0);
                assert shape.alive==hits && shape.stars==hits;
                shape.write(data);
                assert data.getFloat((hits-1)*16+12)<=.221f;
                if(hits>1) shape.retire(.3f);
                shape.complete(count,.31f);
                assert shape.alive==count && shape.stars==count;
                assert shape.links>=count-1 && shape.links<=ConstellationFigure.MAX_LINKS;
                shape.write(data);
                for(int i=0;i<count;i++) {
                    assert .31f-data.getFloat(i*16+12)>=ConstellationFigure.FLIGHT-.0001f;
                    assert data.getFloat(leave+4*i)>.31f;
                }
                for(int i=0;i<shape.links;i++) assert .31f-data.getFloat(links+i*16+8)>=.799f;
            }
        }
        System.out.println("PASS full constellation at every star limit, including one-shot kills and healing");
    }
}
