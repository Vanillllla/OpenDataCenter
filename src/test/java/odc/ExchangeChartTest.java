package odc;
import java.util.*;
public final class ExchangeChartTest {
    static int checks;
    static void check(boolean b){checks++;if(!b)throw new AssertionError("Exchange chart "+checks);}
    public static void main(String[] args){
        List<ExchangeChart.Point> p=new ArrayList<>();
        ExchangeChart.Scale s=new ExchangeChart.Scale(p);check(s.max>s.min&&s.end>s.start);check(ExchangeChart.nearest(p,s,0,10,100)==-1);
        check(ExchangeChart.append(p,Collections.singletonList(new ExchangeChart.Point(6000,100000)),0));
        s=new ExchangeChart.Scale(p);check(s.max>100000&&s.min<100000);check(Double.isFinite(s.y(100000,10,100)));
        check(!ExchangeChart.append(p,Collections.singletonList(new ExchangeChart.Point(6000,200000)),1));check(p.size()==1);
        check(!ExchangeChart.append(p,Collections.singletonList(new ExchangeChart.Point(12000,0)),1));
        check(!ExchangeChart.append(p,Collections.singletonList(new ExchangeChart.Point(12000,90000)),0));
        check(ExchangeChart.append(p,Arrays.asList(new ExchangeChart.Point(12000,90000),new ExchangeChart.Point(36000,120000)),1));
        s=new ExchangeChart.Scale(p);check(s.min<90000&&s.max>120000);
        check(s.x(6000,10,100)==10&&s.x(36000,10,100)==110);
        check(Math.abs(s.x(12000,10,100)-30)<.001);check(s.y(120000,10,100)<s.y(90000,10,100));
        check(ExchangeChart.nearest(p,s,30,10,100)==1);check(ExchangeChart.nearest(p,s,0,10,100)==0);check(ExchangeChart.nearest(p,s,120,10,100)==2);
        check(ExchangeChart.time(12000).endsWith("12:00"));check(ExchangeChart.time(24000).endsWith("00:00"));
        for(int i=3;i<ExchangeMarket.MAX_POINTS;i++)p.add(new ExchangeChart.Point(36000+i*12000L,100000));
        check(!ExchangeChart.append(p,Collections.singletonList(new ExchangeChart.Point(Long.MAX_VALUE-1,100000)),p.size()));
        s=new ExchangeChart.Scale(p);check(Double.isFinite(s.x(p.get(p.size()-1).time,58,357)));
        // Port replacement and application close revoke existing offers even if the price is unchanged.
        ExchangeSession session=new ExchangeSession();UUID rev=UUID.randomUUID(),id=UUID.randomUUID();
        session.open(rev);check(session.isOpenFor(rev));check(!session.isOpenFor(UUID.randomUUID()));
        ExchangeSession.Quote q=session.issue(id,id,id,id,rev,true,1000,100000,1);
        session.invalidate();check(session.consume(q.token,id,id,id,id,rev,100000,1)==null);
        session.close();check(!session.isOpenFor(rev));
        System.out.println("PASS ExchangeChart: "+checks+" checks");
    }
}
