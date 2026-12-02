package odc;
import java.io.*;
import java.nio.file.*;
import java.util.*;
/** Immutable client preferences, independent of world and balance. */
final class GraphicsOptions {
    enum Profile { ULTRA,HIGH,MEDIUM,LOW,CUSTOM }
    enum Option {
        DETAIL(0,4,1),LOD(0,1,1),NEAR(4,128,4),MID(8,192,4),FAR(12,256,4),DISTANT(16,512,4),
        LAN(0,2,1),POWER(0,2,1),HOSES(0,2,1),CONNECTORS(0,2,1),VOLUME_LEDS(0,1,1),GLOW(0,1,1),
        LED_ANIMATION(0,1,1),FAN_ANIMATION(0,1,1),SCREEN_ANIMATION(0,1,1),DOOR_ANIMATION(0,1,1),
        PARTICLES(0,100,25),PARTICLE_DISTANCE(8,128,8),STATIC_GLOW_DETAIL(0,1,1),STATIC_MODEL_DETAIL(0,1,1);
        final int min,max,step;
        Option(int min,int max,int step){this.min=min;this.max=max;this.step=step;}
    }
    final Profile profile;
    private final int[] values,distances;
    private GraphicsOptions(Profile p,int[] a){
        profile=p;values=a.clone();
        for(Option o:Option.values())values[o.ordinal()]=Math.max(o.min,Math.min(o.max,values[o.ordinal()]));
        int last=0;
        for(Option o:new Option[]{Option.NEAR,Option.MID,Option.FAR,Option.DISTANT}){int i=o.ordinal();values[i]=Math.max(last+4,values[i]);last=values[i];}
        distances=new int[]{get(Option.NEAR),get(Option.MID),get(Option.FAR),get(Option.DISTANT)};
    }
    static GraphicsOptions preset(Profile p){
        if(p==Profile.CUSTOM)p=Profile.HIGH;
        int[] a={0,1,8,16,32,64,0,0,0,0,1,1,1,1,1,1,50,48,1,1};
        if(p==Profile.ULTRA){a[2]=16;a[3]=32;a[4]=64;a[5]=128;a[16]=100;a[17]=64;}
        if(p==Profile.MEDIUM){a[0]=1;a[6]=a[7]=a[8]=a[9]=1;a[10]=0;a[16]=25;a[17]=32;a[18]=a[19]=0;}
        if(p==Profile.LOW){a[0]=2;a[2]=4;a[3]=8;a[4]=16;a[5]=32;a[6]=a[7]=a[8]=a[9]=2;a[10]=0;a[12]=a[13]=a[14]=a[15]=0;a[16]=0;a[17]=16;a[18]=a[19]=0;}
        return new GraphicsOptions(p,a);
    }
    int get(Option o){return values[o.ordinal()];}
    boolean on(Option o){return get(o)!=0;}
    GraphicsOptions with(Option o,int n){int[] a=values.clone();a[o.ordinal()]=n;return new GraphicsOptions(Profile.CUSTOM,a);}
    GraphicsOptions cycle(Option o,boolean back){int n=get(o)+(back?-o.step:o.step);return with(o,n>o.max?o.min:n<o.min?o.max:n);}
    int lod(double squared,int previous){
        int floor=get(Option.DETAIL);if(!on(Option.LOD))return floor;
        if(!Double.isFinite(squared)||squared<0)squared=0;
        if(previous<floor||previous>4){int n=0;while(n<4&&squared>=square(distances[n]))n++;return Math.max(floor,n);}
        int n=previous;while(n<4&&squared>=square(distances[n]*1.10))n++;
        while(n>floor&&squared<square(distances[n-1]*.90))n--;return n;
    }
    private static double square(double n){return n*n;}
    int quality(Option o,int lod){return Math.max(get(o),Math.min(2,lod));}
    static GraphicsOptions load(Path path)throws IOException{
        if(!Files.exists(path))return preset(Profile.HIGH);
        Properties p=new Properties();try(InputStream in=Files.newInputStream(path)){p.load(in);}
        Profile profile;try{profile=Profile.valueOf(p.getProperty("profile","HIGH"));}catch(IllegalArgumentException ex){profile=Profile.HIGH;}
        if(profile!=Profile.CUSTOM)return preset(profile);
        int[] a=preset(Profile.HIGH).values.clone();
        for(Option o:Option.values())try{a[o.ordinal()]=Integer.parseInt(p.getProperty(o.name(),Integer.toString(a[o.ordinal()])));}catch(NumberFormatException ignored){}
        return new GraphicsOptions(profile,a);
    }
    String reportJson(){
        StringBuilder b=new StringBuilder("{");boolean first=true;
        for(Option o:Option.values()){if(!first)b.append(',');first=false;b.append('"').append(o.name().toLowerCase(Locale.ROOT)).append("\":").append(get(o));}
        return b.append('}').toString();
    }
    void save(Path path)throws IOException{
        Properties p=new Properties();p.setProperty("profile",profile.name());
        for(Option o:Option.values())p.setProperty(o.name(),Integer.toString(get(o)));
        Path parent=path.toAbsolutePath().getParent();Files.createDirectories(parent);Path tmp=Files.createTempFile(parent,"odc-graphics-",".tmp");
        try{try(OutputStream out=Files.newOutputStream(tmp)){p.store(out,"OpenDataCenter client graphics");}
            try{Files.move(tmp,path,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
            catch(AtomicMoveNotSupportedException ex){Files.move(tmp,path,StandardCopyOption.REPLACE_EXISTING);}
        }finally{Files.deleteIfExists(tmp);}
    }
}
