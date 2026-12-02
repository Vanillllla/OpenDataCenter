package odc;
import java.nio.file.*;
final class GraphicsOptionsTest {
    private static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        GraphicsOptions h=GraphicsOptions.preset(GraphicsOptions.Profile.HIGH);
        check(h.lod(63,-1)==0&&h.lod(64,-1)==1&&h.lod(256,-1)==2&&h.lod(1024,-1)==3&&h.lod(4096,-1)==4);
        check(h.lod(64,0)==0&&h.lod(80,0)==1&&h.lod(60,1)==1&&h.lod(50,1)==0);
        GraphicsOptions low=GraphicsOptions.preset(GraphicsOptions.Profile.LOW);
        check(low.lod(0,-1)==2&&low.get(GraphicsOptions.Option.PARTICLES)==0&&!low.on(GraphicsOptions.Option.FAN_ANIMATION));
        GraphicsOptions custom=h.with(GraphicsOptions.Option.NEAR,128).with(GraphicsOptions.Option.LOD,0).with(GraphicsOptions.Option.DETAIL,3);
        check(custom.get(GraphicsOptions.Option.MID)>custom.get(GraphicsOptions.Option.NEAR)&&custom.lod(100000,0)==3);
        check(h.quality(GraphicsOptions.Option.POWER,0)==0&&h.quality(GraphicsOptions.Option.POWER,4)==2&&low.quality(GraphicsOptions.Option.LAN,0)==2);
        Path root=Files.createTempDirectory("odc-graphics-test"),p=root.resolve("graphics.properties");
        try{custom.save(p);GraphicsOptions loaded=GraphicsOptions.load(p);check(loaded.profile==GraphicsOptions.Profile.CUSTOM);
            for(GraphicsOptions.Option o:GraphicsOptions.Option.values())check(custom.get(o)==loaded.get(o));
            low.save(p);check(GraphicsOptions.load(p).profile==GraphicsOptions.Profile.LOW);
        }finally{Files.deleteIfExists(p);Files.deleteIfExists(root);}
        System.out.println("GraphicsOptionsTest OK");
    }
}
