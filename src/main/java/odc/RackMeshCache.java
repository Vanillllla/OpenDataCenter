package odc;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Iterator;
import java.nio.ByteOrder;

/** Pure CPU cache. Packed vertex data is owned by the render thread; no world or GPU handles. */
final class RackMeshCache<K> {
    static final class Mesh {
        private final int[] data;
        private final byte[] lighting;
        private final int stride,lightOffset;
        private int low=Integer.MIN_VALUE,high=Integer.MIN_VALUE;
        Mesh(int[] data,int stride,int lightOffset,int highMarker,int glowMarker){
            if(stride<=0||lightOffset<0||lightOffset>=stride||data.length%stride!=0)throw new IllegalArgumentException("vertex format");
            this.data=data;this.stride=stride;this.lightOffset=lightOffset;lighting=new byte[data.length/stride];
            for(int i=0;i<lighting.length;i++){int v=data[i*stride+lightOffset];lighting[i]=(byte)(v==glowMarker?2:v==highMarker?1:0);}
        }
        int vertices(){return lighting.length;}
        long bytes(){return 4L*data.length+lighting.length;}
        static int packedLight(int light){return ByteOrder.nativeOrder()==ByteOrder.LITTLE_ENDIAN?light:Integer.rotateLeft(light,16);}
        int[] lit(int lower,int upper){
            if(low==lower&&high==upper)return data;
            int lo=packedLight(lower),hi=packedLight(upper);
            for(int i=0;i<lighting.length;i++)if(lighting[i]!=2)data[i*stride+lightOffset]=lighting[i]==1?hi:lo;
            low=lower;high=upper;
            RenderStats.add(RenderStats.Metric.LIGHT_PATCHES,1);
            return data;
        }
    }
    private final int limit;
    private final long byteLimit;
    private final LinkedHashMap<K,Mesh> meshes=new LinkedHashMap<>(16,.75f,true);
    private long bytes;
    RackMeshCache(int limit,long byteLimit){if(limit<1||byteLimit<1)throw new IllegalArgumentException();this.limit=limit;this.byteLimit=byteLimit;}
    Mesh get(K key){Mesh m=meshes.get(key);RenderStats.add(m==null?RenderStats.Metric.CACHE_MISSES:RenderStats.Metric.CACHE_HITS,1);return m;}
    void put(K key,Mesh mesh){
        Mesh old=meshes.put(key,mesh);if(old!=null)bytes-=old.bytes();bytes+=mesh.bytes();
        Iterator<Map.Entry<K,Mesh>> it=meshes.entrySet().iterator();
        while(meshes.size()>limit||bytes>byteLimit){Map.Entry<K,Mesh> e=it.next();bytes-=e.getValue().bytes();it.remove();RenderStats.add(RenderStats.Metric.CACHE_EVICTIONS,1);}
    }
    void clear(){RenderStats.add(RenderStats.Metric.CACHE_EVICTIONS,meshes.size());meshes.clear();bytes=0;}
    int size(){return meshes.size();}
    long bytes(){return bytes;}
}
