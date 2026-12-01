package odc;
/** Single catalogue for rack equipment, rendering and the bandwidth graph. All speeds are Mb/s. */
final class SwitchLimits {
    private SwitchLimits(){}
    static final class Model {
        final String id; final int ports,total,port,power;
        Model(String id,int ports,int total,int port,int power){this.id=id;this.ports=ports;this.total=total;this.port=port;this.power=power;}
    }
    // Ordering and port geometry are part of the installed item identity.
    private static final String[] IDS={null,"switch_basic","switch_pro","switch_2p_100","switch_2p_500",
        "switch_2p_1000","switch_2p_10000","switch_4p_1000","switch_4p_10000","switch_8p_10000","switch_8p_50000"};
    private static final int[] PORTS={0,4,8,2,2,2,2,4,4,8,8};
    static int count(){return IDS.length-1;}
    static String id(int tier){return IDS[tier];}
    static int physicalPorts(int tier){return PORTS[tier];}
    static Model model(int tier){return tier>0&&tier<IDS.length?Infrastructure.current().switchModel(tier):null;}
    static int tier(String model){if(model==null)return 0;for(int i=1;i<IDS.length;i++)if(("odc:"+IDS[i]).equals(model))return i;return 0;}
    static int ports(int tier){Model m=model(tier);return m==null?0:m.ports;}
    static int totalMbps(int tier){Model m=model(tier);return m==null?0:m.total;}
    static int portMbps(int tier){Model m=model(tier);return m==null?0:m.port;}
    static int power(int tier){Model m=model(tier);return m==null?0:m.power;}
    static String panel(int tier){int n=ports(tier);return n==2?"switch_panel_2port":n==4?"switch_panel_1":"switch_panel_2";}
    static String label(int tier){Model m=model(tier);return m==null?"-":m.ports+"P / "+m.total+" Mb/s";}
}
