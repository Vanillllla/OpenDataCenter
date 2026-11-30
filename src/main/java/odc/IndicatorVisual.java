package odc;

/** Visual-only lamp palette and precise 16x16 indicator locations.
 * No block light, power, or ticking state is changed here. */
final class IndicatorVisual {
    static final int FULL_LIGHT=240;
    private static final int[] NONE={}, PORTS={3,3,7,3,11,3}, TERMINAL={12,12}, RELAY={12,3};
    private IndicatorVisual(){}
    static boolean lit(String name){
        return "led_on".equals(name)||"led_activity".equals(name)||
            "power_lamp_green".equals(name)||"power_lamp_red".equals(name)||
            "net_led_on".equals(name);
    }
    /** Only the viewing face of an active screen is emissive; monitor edges keep ordinary lighting. */
    static boolean litFace(String name,boolean front){
        return lit(name)||front&&("terminal_screen_on".equals(name)||"net_cabinet_screen".equals(name)||"laptop_screen".equals(name));
    }
    static int[] pixels(String name){
        if("terminal_lower_on".equals(name))return TERMINAL;
        if("net_ports_1_on".equals(name)||"net_ports_2_on".equals(name)||"net_ports_3_on".equals(name))return PORTS;
        if("relay_closed".equals(name)||"relay_open".equals(name))return RELAY;
        return NONE;
    }
}
