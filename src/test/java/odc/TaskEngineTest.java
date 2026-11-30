package odc;
import java.util.*;
public final class TaskEngineTest {
    public static void main(String[] args) {
        // Every catalogue task uses the actual scheduler requirements, not installed hardware.
        for(int type=0;type<Workload.ALL.length;type++){
            Workload w=Workload.ALL[type];TaskEngine.Task t=new TaskEngine.Task(0,type);
            for(int n:new int[]{1,5,100}){
                Workload.Requirements p=w.preview(n);
                if(p.units!=n||p.cpu!=t.cpu*n||p.gpu!=t.gpus*n||p.ram!=t.ram*n||p.disk!=t.disk*n||p.io!=w.io*n||p.vramPerGpu!=(t.gpus==0?0:w.vram)||p.netTenths!=t.net*n||p.netReserved!=(t.net*n+9)/10)throw new AssertionError("preview type "+type+" units "+n);
            }
            if(w.preview(0).units!=1||w.preview(101).units!=100)throw new AssertionError("preview bounds");
        }
        Workload.Requirements mining=Workload.ALL[0].preview(5);
        if(mining.cpu!=5||mining.ram!=5||mining.gpu!=0||mining.disk!=0||mining.netTenths!=40||mining.netReserved!=4)throw new AssertionError("CPU mining preview");
        Workload.Requirements ai=Workload.ALL[20].preview(5);
        if(ai.gpu!=10||ai.vramPerGpu!=32||ai.ram!=640||ai.disk!=5120||ai.io!=7500||ai.netReserved!=8000)throw new AssertionError("AI preview");
        int[] parts=ServerSpecTest.minimal();
        parts[ServerSpec.CPU]=ServerSpecTest.model("InTroll CoreX 4770");
        parts[ServerSpec.PCIE]=ServerSpecTest.model("NoVideo Teslo M10");
        TaskEngine.Node node=new TaskEngine.Node(new UUID(0,1),0,32,parts);
        TaskEngine.Task job=new TaskEngine.Task(1,1);
        job.enabled=true;
        TaskEngine.Plan plan=TaskEngine.plan(Collections.singletonList(node),Collections.singletonList(job),new int[]{32},32,Collections.emptyMap(),Collections.emptySet());
        TaskEngine.Result r=plan.tasks.get(1);
        long expected=4L*Math.round(1.5*(TaskEngine.SCALE+3400+1333+8000+20*1033));
        if(r.units!=4 || r.cpu!=4 || r.ram!=4 || r.net!=320 || r.rate!=expected) throw new AssertionError("GPU mining units");
        if(Integer.bitCount(plan.gpu[0])!=4 || !plan.overload.isEmpty()) throw new AssertionError("GPU chip reservations and card power");
        job.unitLimit=5;job.strict=true;
        plan=TaskEngine.plan(Collections.singletonList(node),Collections.singletonList(job),new int[]{32},32,Collections.emptyMap(),Collections.emptySet());
        if(plan.tasks.get(1).units!=0 || plan.gpu[0]!=0 || plan.cpu[0]!=0) throw new AssertionError("strict rollback");
    }
}
