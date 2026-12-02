package odc;
final class RenderStatsTest {
    private static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        RenderStats.add(RenderStats.Metric.DRAWS,5);check(RenderStats.total(RenderStats.Metric.DRAWS)==0);
        RenderStats.start();RenderStats.frame(1);RenderStats.frame(10000001);RenderStats.frame(30000001);
        check(Math.abs(RenderStats.fps()-66.6666667)<.001);check(RenderStats.meanMs()==15);
        RenderStats.add(RenderStats.Metric.VERTICES,8);RenderStats.add(RenderStats.Metric.DRAWS,1);
        String report=RenderStats.json();check(report.contains("\"p95_frame_ms\": 20.0"));check(report.contains("\"median_frame_ms\": 15.0"));check(report.contains("\"quads\": 2"));
        RenderStats.stop();RenderStats.add(RenderStats.Metric.DRAWS,1);check(RenderStats.total(RenderStats.Metric.DRAWS)==1);
        RenderStats.set(RenderStats.Layer.LAN,false);check(!RenderStats.visible(RenderStats.Layer.LAN));check(RenderStats.visible(RenderStats.Layer.POWER));
        RenderStats.particlePercent(0);check(!RenderStats.particles(new java.util.Random(1)));
        RenderStats.restore();check(RenderStats.visible(RenderStats.Layer.LAN));check(RenderStats.particles(new java.util.Random(1)));
        RenderStats.reset();check(RenderStats.fps()==0);check(RenderStats.json().contains("\"frame_intervals\": 0"));
        System.out.println("RenderStatsTest OK");
    }
}
