package odc;

import java.util.Arrays;
import java.util.Locale;

/** No Minecraft/client classes: safe to reference from shared packet and particle code.
 * All writers are on the logical client thread. Disabled path does not sample the clock. */
final class RenderStats {
    enum Metric { RACKS, SERVERS, VERTICES, DRAWS, RACK_NS, HARDWARE_NS, GEOMETRY_NS, DOOR_NS, TILE_PACKETS, REBUILD_REQUESTS, PARTICLES, CACHE_HITS, CACHE_MISSES, CACHE_EVICTIONS, STATIC_MESH_BUILDS, INDICATOR_MESH_BUILDS, DOOR_MESH_BUILDS, MESH_BUILD_NS, VISUAL_SNAPSHOTS, VISUAL_SLOT_REBUILDS, LIGHT_PATCHES, SKIPPED_REBUILD_REQUESTS, BATCHED_SUBMISSIONS, PARTICLES_SKIPPED, LOD_SWITCHES, OMITTED_DETAILS, SIMPLIFIED_QUADS }
    enum Layer { RACK, SERVERS, SWITCHES, LAN, POWER, PDU, HOSES, MANIFOLD, LEDS, DOOR, DOOR_ANIMATION, PARTICLES }
    private static final long[] totals=new long[Metric.values().length];
    private static final int LIMIT=120000;
    private static final long[] frames=new long[LIMIT];
    private static final double NS=1e9;
    static boolean active;
    static String graphicsProfile="HIGH",graphicsSettings="{}";
    private static final long[] lodRenders=new long[5],lodHits=new long[5],lodMisses=new long[5];
    static void lod(int level,boolean switched){if(active){lodRenders[level]++;if(switched)add(Metric.LOD_SWITCHES,1);}}
    static void lodCache(int level,boolean hit){if(active)(hit?lodHits:lodMisses)[level]++;}
    static boolean overlay;
    private static int disabled, particlePercent=100, size, next;
    private static long last, count, sum, min, max;
    private RenderStats(){}
    static int layerMask(){return disabled;}
    private static long cacheBytes;private static int cacheEntries;
    static void cacheSize(int entries,long bytes){cacheEntries=entries;cacheBytes=bytes;}
    static boolean visible(Layer layer){return (disabled&(1<<layer.ordinal()))==0;}
    static void set(Layer layer,boolean on){if(on)disabled&=~(1<<layer.ordinal());else disabled|=1<<layer.ordinal();}
    static void restore(){disabled=0;particlePercent=100;}
    static int particlePercent(){return particlePercent;}
    static void particlePercent(int percent){if(percent<0||percent>100)throw new IllegalArgumentException("0..100");particlePercent=percent;}
    static boolean particles(java.util.Random random){return visible(Layer.PARTICLES)&&(particlePercent==100||particlePercent>0&&random.nextInt(100)<particlePercent);}
    static void start(){reset();active=true;}
    static void stop(){active=false;last=0;}
    static void reset(){Arrays.fill(totals,0);Arrays.fill(lodRenders,0);Arrays.fill(lodHits,0);Arrays.fill(lodMisses,0);size=next=0;last=count=sum=max=0;min=Long.MAX_VALUE;}
    static void frame(long now){
        if(!active)return;
        if(last!=0&&now>last){
            long dt=now-last;frames[next]=dt;next=(next+1)%LIMIT;if(size<LIMIT)size++;
            count++;sum+=dt;min=Math.min(min,dt);max=Math.max(max,dt);
        }
        last=now;
    }
    static void breakFrames(){last=0;}
    static void add(Metric m,long n){if(active)totals[m.ordinal()]+=n;}
    static long begin(){return active?System.nanoTime():0;}
    static long elapsed(long start){return start==0?0:System.nanoTime()-start;}
    static void end(Metric m,long start){if(start!=0)add(m,elapsed(start));}
    static long total(Metric m){return totals[m.ordinal()];}
    static double fps(){return sum==0?0:count*NS/sum;}
    static double meanMs(){return count==0?0:sum/1e6/count;}
    static String brief(){return String.format(Locale.ROOT,"ODC %s | %.1f FPS | %.2f ms | racks %d | quads %d | draws %d",
        active?"recording":"stopped",fps(),meanMs(),total(Metric.RACKS),total(Metric.VERTICES)/4,total(Metric.DRAWS));}
    static String json(){
        long[] sorted=Arrays.copyOf(frames,size);Arrays.sort(sorted);
        StringBuilder b=new StringBuilder("{\n");
        field(b,"frame_intervals",count);field(b,"percentile_window",size);field(b,"avg_fps",fps());field(b,"mean_frame_ms",meanMs());
        field(b,"median_frame_ms",size==0?0:(sorted[(size-1)/2]/2.0+sorted[size/2]/2.0)/1e6);
        field(b,"p95_frame_ms",percentile(sorted,.95));field(b,"p99_frame_ms",percentile(sorted,.99));
        field(b,"min_fps",max==0?0:NS/max);field(b,"max_fps",count==0?0:NS/min);
        for(Metric m:Metric.values())field(b,m.name().toLowerCase(Locale.ROOT),total(m));
        field(b,"quads",total(Metric.VERTICES)/4);
        long hits=total(Metric.CACHE_HITS),misses=total(Metric.CACHE_MISSES);
        field(b,"cache_hit_rate",hits+misses==0?0:(double)hits/(hits+misses));
        field(b,"cache_bytes",cacheBytes);field(b,"cache_entries",cacheEntries);
        field(b,"gpu_buffers",0);field(b,"gpu_buffers_freed",0);
        field(b,"particle_percent",particlePercent);
        for(int i=0;i<5;i++){field(b,"lod"+i+"_renders",lodRenders[i]);field(b,"lod"+i+"_cache_hits",lodHits[i]);field(b,"lod"+i+"_cache_misses",lodMisses[i]);}
        b.append("  \"graphics_profile\": \"").append(graphicsProfile).append("\",\n");
        b.append("  \"graphics_settings\": ").append(graphicsSettings).append(",\n");
        b.append("  \"disabled_layers\": [");boolean first=true;
        for(Layer l:Layer.values())if(!visible(l)){if(!first)b.append(", ");b.append('"').append(l.name().toLowerCase(Locale.ROOT)).append('"');first=false;}
        return b.append("]\n}\n").toString();
    }
    private static double percentile(long[] a,double p){return a.length==0?0:a[(int)Math.ceil(a.length*p)-1]/1e6;}
    private static void field(StringBuilder b,String key,Number value){b.append("  \"").append(key).append("\": ").append(value).append(",\n");}
}
