package odc;
import java.util.Arrays;
final class RackMeshCacheTest {
    private static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        int high=RackMeshCache.Mesh.packedLight(0x00010001),glow=RackMeshCache.Mesh.packedLight(0x00f000f0);
        RackMeshCache.Mesh m=new RackMeshCache.Mesh(new int[]{10,0,20,high,30,glow},2,1,high,glow);
        int a=0x00100020,b=0x00300040;
        check(Arrays.equals(m.lit(a,b),new int[]{10,RackMeshCache.Mesh.packedLight(a),20,RackMeshCache.Mesh.packedLight(b),30,glow}));
        check(m.lit(a,b)==m.lit(a,b));check(m.lit(b,a)[1]==RackMeshCache.Mesh.packedLight(b));check(m.lit(b,a)[5]==glow);
        RackMeshCache<String> c=new RackMeshCache<>(2,1000);c.put("a",m);c.put("b",m);check(c.get("a")==m);c.put("c",m);check(c.get("b")==null&&c.get("a")==m&&c.size()==2);
        c.clear();check(c.size()==0&&c.bytes()==0);
        RackMeshCache<String> tiny=new RackMeshCache<>(3,1);tiny.put("x",m);check(tiny.size()==0&&tiny.bytes()==0);
        System.out.println("RackMeshCacheTest OK");
    }
}
