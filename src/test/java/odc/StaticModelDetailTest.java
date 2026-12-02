package odc;
final class StaticModelDetailTest {
    private static void check(boolean yes){if(!yes)throw new AssertionError();}
    public static void main(String[] args){
        String metal="odc:blocks/transformer_case_metal";
        double[] min={4.2,5.5,.35},max={4.85,14.5,.35};
        check(StaticModelDetail.omit("transformer_t1",metal,0,0,min,max));
        check(StaticModelDetail.omit("transformer_t1",metal,0,90,new double[]{15.65,5.5,4.2},new double[]{15.65,14.5,4.85}));
        check(!StaticModelDetail.omit("transformer_t1",metal,2,0,min,max));
        check(!StaticModelDetail.omit("transformer_t1","odc:blocks/power_lamp_green",0,0,min,max));
        check(!StaticModelDetail.omit("transformer_t1",metal,0,0,new double[]{2.6,5.5,.35},new double[]{3.25,14.5,.35}));
        check(StaticModelDetail.omit("liquid_chiller_t2",metal,0,0,new double[]{.45,6,2.25},new double[]{.45,6.62,13.75}));
        check(!StaticModelDetail.omit("liquid_chiller_t2",metal,0,0,new double[]{0,4.8,4.8},new double[]{0,11.2,11.2}));
        check(StaticModelDetail.omit("network_terminal_t3",metal,1,0,new double[]{12.1,7,.3},new double[]{12.8,10.6,.3}));
        System.out.println("StaticModelDetailTest OK");
    }
}
