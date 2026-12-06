package odc;
final class TransformerBufferTest {
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static ExternalWindow input(Object source,long rated,TransformerBuffer b,int rate,long units){
        ExternalWindow w=ExternalWindow.charging(0);w.add(source,rated);
        w.offerBuffered(source,b,rated,units,rate,TransformerCore.Input.FE,false);w.close();return w;
    }
    public static void main(String[] args){
        Object a=new Object(),other=new Object();long rated=5000;
        TransformerBuffer b=new TransformerBuffer();
        check(b.saved()==0&&b.discharge(rated,rated)==0,"new transformer empty");
        check(TransformerBuffer.capacity(5000)==75000000L&&TransformerBuffer.capacity(25000)==375000000L&&TransformerBuffer.capacity(100000)==1500000000L,"tier capacities");
        ExternalWindow w=ExternalWindow.charging(0);w.add(a,rated);
        long limit=rated*1000;
        check(w.offerBuffered(a,b,rated,Long.MAX_VALUE,50,TransformerCore.Input.HE,true)==limit/50&&b.saved()==0,"simulate cannot charge");
        check(w.offerBuffered(other,b,rated,1000,50,TransformerCore.Input.FE,false)==0,"unknown source");
        check(w.offerBuffered(a,b,rated,limit/100,50,TransformerCore.Input.HE,false)==limit/100,"actual HE charge");
        check(w.offerBuffered(a,b,rated,Long.MAX_VALUE,100,TransformerCore.Input.FE,false)==limit/200,"FE shares rate");
        check(b.saved()==limit&&w.offerBuffered(a,b,rated,1,50,TransformerCore.Input.FE,false)==0,"combined nominal input cap");
        w.close();ExternalWindow.Receipt r=w.claim(a);
        check(r.mj==limit&&w.claim(a)==null&&b.saved()==limit,"claim is statistics only");
        check(w.offerBuffered(a,b,rated,1000,50,TransformerCore.Input.FE,false)==0,"closed input");
        for(int i=1;i<15;i++)input(a,rated,b,50,Long.MAX_VALUE);
        check(b.saved()==TransformerBuffer.capacity(rated),"15 charging seconds at idle");
        input(a,rated,b,50,Long.MAX_VALUE);check(b.saved()==TransformerBuffer.capacity(rated),"capacity bounded");
        for(int i=0;i<15;i++)check(b.discharge(rated*2,rated)==rated,"rated output for 15 cycles");
        check(b.saved()==0&&b.discharge(rated,rated)==0,"no energy after 15 cycles");
        b.restore(TransformerBuffer.capacity(rated));
        for(int i=0;i<30;i++)check(b.discharge(rated/2,rated)==rated/2,"half load for 30 cycles");
        check(b.saved()==0,"30 seconds at half load");
        b.restore(12345678L);TransformerBuffer restored=new TransformerBuffer();restored.restore(b.saved());
        check(restored.saved()==12345678L&&restored.discharge(1000,rated)==1000&&restored.saved()==11345678L,"persisted reserve and debit");
        b.restore(-1);check(b.saved()==0,"invalid negative NBT");
        b.restore(Long.MAX_VALUE);check(b.saved()==TransformerBuffer.capacity(TransformerCore.MAX_WATTS),"global NBT clamp");
        check(b.clamp(rated)&&b.saved()==TransformerBuffer.capacity(rated),"lower rating clamps");
        b.restore(0);input(a,rated,b,333,1);check(b.saved()==333&&b.discharge(1,rated)==0,"fractional joules conserved");
        input(a,rated,b,333,3);check(b.saved()==1332&&b.discharge(1,rated)==1&&b.saved()==332,"partial joules accumulate");
        TransformerBuffer second=new TransformerBuffer();second.restore(TransformerBuffer.capacity(rated));b.restore(2000000);
        long remaining=6000;long supplied=b.discharge(remaining,rated);remaining-=supplied;supplied+=second.discharge(remaining,rated);
        check(supplied==6000&&b.saved()==0&&second.saved()==TransformerBuffer.capacity(rated)-4000000,"multiple sources only debit shared demand");
        check(TransformerBuffer.nextShortfalls(2,true)==0&&TransformerBuffer.nextShortfalls(2,false)==3,"actual shortage streak");
        check(TransformerUiState.fill(0,1500000000,100)==0&&TransformerUiState.fill(750000000,1500000000,100)==50&&TransformerUiState.fill(Integer.MAX_VALUE,1500000000,100)==100,"large GUI values");
        // Input persists independently of live/virtual settlement, even when
        // no tasks consume energy. Sampling or toggling does not renew quota.
        ExternalWindow.InputCycle cycle=new ExternalWindow.InputCycle();b.restore(0);
        check(GridProtection.canRecharge(GridProtection.ON)&&GridProtection.canRecharge(GridProtection.TRIPPED)&&!GridProtection.canRecharge(GridProtection.OFF),"tripped input recoverable, manual OFF stays isolated");
        check(cycle.offer(a,b,rated,21,Long.MAX_VALUE,50,TransformerCore.Input.HE,true)==limit/50&&b.saved()==0,"HE demand available before any grid receipt");
        check(cycle.offer(a,b,rated,21,limit/100,50,TransformerCore.Input.HE,false)==limit/100,"charge while idle");
        check(cycle.sample().he==limit/100&&cycle.sample().he==0,"statistics sampled exactly once");
        check(cycle.offer(a,b,rated,30,Long.MAX_VALUE,100,TransformerCore.Input.FE,false)==limit/200,"sampling does not reset combined rate cap");
        check(cycle.offer(a,b,rated,40,1,50,TransformerCore.Input.HE,false)==0,"same epoch exhausted");
        check(cycle.offer(a,b,rated,41,Long.MAX_VALUE,50,TransformerCore.Input.HE,false)==limit/50,"next epoch replenishes input");
        check(b.saved()==2*limit,"actual input conserved");
        ExternalWindow.InputCycle restoredCycle=new ExternalWindow.InputCycle();restoredCycle.restore(cycle.epoch(),cycle.used());
        check(restoredCycle.offer(a,b,rated,45,1,50,TransformerCore.Input.HE,false)==0,"reload in same epoch cannot renew input quota");
        cycle.unload();
        check(cycle.offer(a,b,rated,46,1,50,TransformerCore.Input.HE,false)==0,"reused tile preserves quota");
        check(cycle.offer(a,b,rated,1201,Long.MAX_VALUE,50,TransformerCore.Input.HE,false)==limit/50,"reload needs no old graph window");
        check(b.saved()==3*limit&&cycle.sample().he==limit/50,"reload cannot credit missed cycles");
        check(b.discharge(rated,rated)==rated&&b.saved()==2*limit,"real buffered energy funds output");
        System.out.println("TransformerBufferTest OK");
    }
}
