package odc;
public final class ExternalWindowTest {
    private static int checks;
    private static void check(boolean ok,String message){checks++;if(!ok)throw new AssertionError(message);}
    public static void main(String[] args){
        Object a=new Object(),b=new Object(),unknown=new Object();
        TransformerCore.Input he=TransformerCore.Input.HE,fe=TransformerCore.Input.FE;
        ExternalWindow w=new ExternalWindow(100);
        w.add(a,60);w.add(b,80);
        check(w.offer(a,Long.MAX_VALUE,50,he,true)==1200,"simulated tier limit");
        check(w.paidWatts()==0&&!w.sufficient(),"simulation not paid");
        check(w.offer(unknown,100,50,he,false)==0,"unregistered source");
        check(w.offer(a,800,50,he,false)==800&&w.paidWatts()==40,"actual HE");
        check(w.offer(a,1000,100,fe,false)==200&&w.paidWatts()==60,"shared HE/FE tier limit");
        check(w.offer(a,1,50,he,false)==0,"no duplicate capacity");
        check(w.offer(b,1000,50,fe,false)==800&&w.sufficient(),"aggregate demand across transformers");
        check(w.paidWatts()==100&&w.offer(b,1,50,he,false)==0,"no excess draw");
        check(w.receipts.get(a).he==800&&w.receipts.get(a).fe==200,"unit accounting separate");
        w.close();check(w.offer(b,1,50,he,false)==0,"closed receipt cannot be reused");
        ExternalWindow next=new ExternalWindow(100);next.add(a,60);
        check(next.paidWatts()==0&&!next.sufficient(),"fresh window no carry");
        next.offer(a,Long.MAX_VALUE,50,he,false);check(!next.sufficient()&&next.paidWatts()==60,"partial supply");
        ExternalWindow round=new ExternalWindow(1);round.add(a,5);
        check(round.offer(a,10,333,he,false)==4&&round.paidWatts()==1&&round.sufficient(),"last unit rounding");
        ExternalWindow zero=new ExternalWindow(0);zero.add(a,100);
        check(zero.sufficient()&&zero.offer(a,100,50,fe,false)==0,"zero demand");
        ExternalWindow huge=new ExternalWindow(100000000);huge.add(a,100000000);
        check(huge.offer(a,Long.MAX_VALUE,1,he,false)==100000000000L&&huge.paidWatts()==100000000,"long HE units");
        for(int rate=1;rate<150;rate++)for(int demand=1;demand<80;demand++){
            ExternalWindow x=new ExternalWindow(demand);x.add(a,100);
            long u=x.offer(a,Long.MAX_VALUE,rate,fe,false);
            check(x.sufficient()&&x.paidWatts()==demand&&u*rate>=demand*1000L,"conservative conversion");
            check((u-1)*rate<demand*1000L,"minimal units");
        }
        // A topology edit can change the cell set without changing source identity.
        ExternalWindow edited=new ExternalWindow(100);
        edited.add(a,60);edited.add(b,80);
        edited.offer(a,1200,50,he,false);edited.offer(b,800,50,he,false);
        check(edited.claim(a)==null,"open window cannot be settled early");
        edited.close();
        java.util.Map<Object,ExternalWindow> index=ExternalWindow.bySource(java.util.Collections.singletonList(edited));
        check(index.get(a)==edited&&index.get(b)==edited&&index.get(unknown)==null,"source identity survives graph rebuild");
        ExternalWindow.Receipt first=index.get(a).claim(a),second=index.get(b).claim(b);
        check(first.mj==60000&&second.mj==40000,"split assigns only each surviving source's actual payment");
        check(edited.claim(a)==null&&edited.claim(b)==null,"receipt cannot be spent in two domains");
        ExternalWindow other=new ExternalWindow(20);other.add(unknown,30);other.offer(unknown,400,50,fe,false);other.close();
        ExternalWindow left=new ExternalWindow(70);left.add(a,100);left.offer(a,1400,50,he,false);left.close();
        index=ExternalWindow.bySource(java.util.Arrays.asList(left,other));
        check(index.get(a).claim(a).mj+index.get(unknown).claim(unknown).mj==90000,"merged grids sum independent paid receipts");
        check(index.get(b)==null,"removed source cannot fund new grid");
        ExternalWindow insufficient=new ExternalWindow(100);insufficient.add(a,100);insufficient.offer(a,200,50,he,false);insufficient.close();
        check(!insufficient.sufficient()&&insufficient.claim(a).mj==10000,"actual shortfall is not fabricated funding");
        // A temporary deficit delays the latch, but never changes paid energy.
        ExternalWindow brief=new ExternalWindow(100,0);brief.add(a,200);brief.offer(a,1000,50,he,false);
        try{brief.consecutiveShortfalls();throw new AssertionError("open window counted");}catch(IllegalStateException expected){checks++;}
        brief.close();check(brief.consecutiveShortfalls()==1&&brief.paidWatts()==50,"first deficit, actual paid watts only");
        ExternalWindow retry=new ExternalWindow(100,brief.consecutiveShortfalls());retry.add(a,200);retry.close();
        check(retry.consecutiveShortfalls()==2&&retry.paidWatts()==0,"second deficit remains unpaid");
        ExternalWindow recovered=new ExternalWindow(100,retry.consecutiveShortfalls());recovered.add(a,200);recovered.offer(a,2000,50,he,false);recovered.close();
        check(recovered.consecutiveShortfalls()==0&&recovered.sufficient(),"successful receipt resets deficit streak");
        ExternalWindow failed=new ExternalWindow(100,retry.consecutiveShortfalls());failed.add(a,200);failed.close();
        check(failed.consecutiveShortfalls()==3&&!failed.sufficient(),"third consecutive deficit reaches default trip threshold");
        ExternalWindow rebuilt=new ExternalWindow(100,0);rebuilt.add(a,200);rebuilt.close();
        check(rebuilt.consecutiveShortfalls()==1,"changed topology has fresh deficit evidence");
        ExternalWindow idle=new ExternalWindow(0,2);idle.close();check(idle.consecutiveShortfalls()==0,"zero demand resets deficit streak");
        System.out.println("ExternalWindow: "+checks+" checks passed");
    }
}
