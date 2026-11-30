package odc;

import java.util.*;

/** Pure chart geometry. Observations use their real timestamps, not equal-spaced sample indices. */
final class ExchangeChart {
    static final class Point {
        final long time,rate;
        Point(long time,long rate){this.time=time;this.rate=rate;}
    }
    static final class Scale {
        final long start,end,min,max;
        Scale(List<Point> points){
            if(points.isEmpty()){start=0;end=1;min=0;max=1;return;}
            start=points.get(0).time;end=Math.max(start+1,points.get(points.size()-1).time);
            long lo=Long.MAX_VALUE,hi=0;
            for(Point p:points){lo=Math.min(lo,p.rate);hi=Math.max(hi,p.rate);}
            long pad=Math.max(1,(hi-lo)/10);if(lo==hi)pad=Math.max(1,hi/100);
            min=Math.max(0,lo-pad);max=Math.max(min+1,hi+pad);
        }
        double x(long time,int left,int width){return left+width*((double)(time-start)/(end-start));}
        double y(long rate,int top,int height){return top+height*(1-(double)(rate-min)/(max-min));}
        long axisRate(int index,int divisions){return min+(max-min)*index/divisions;}
    }
    static int nearest(List<Point> points,Scale s,double x,int left,int width){
        if(points.isEmpty()||width<=0)return -1;
        double target=s.start+(s.end-s.start)*Math.max(0,Math.min(1,(x-left)/width));
        int lo=0,hi=points.size()-1;
        while(lo<hi){int m=(lo+hi)/2;if(points.get(m).time<target)lo=m+1;else hi=m;}
        return lo>0&&target-points.get(lo-1).time<=points.get(lo).time-target?lo-1:lo;
    }
    static boolean append(List<Point> target,List<Point> page,int offset){
        if(offset!=target.size()||target.size()+page.size()>ExchangeMarket.MAX_POINTS)return false;
        long last=target.isEmpty()?-1:target.get(target.size()-1).time;
        for(Point p:page){if(p.time<=last||p.rate<=0||p.rate>1000000000L)return false;last=p.time;}
        target.addAll(page);return true;
    }
    static String time(long clock){long minutes=Math.floorMod(clock,24000L)*1440/24000;return (clock/24000+1)+" / "+String.format(Locale.ROOT,"%02d:%02d",minutes/60,minutes%60);}
}
