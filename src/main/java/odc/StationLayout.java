package odc;

/** Shared station dimensions and exclusive directional connectors. */
final class StationLayout {
    private StationLayout(){}
    static int height(NetworkEquipment e){return e==NetworkEquipment.TOWER?5:2;}
    static int width(NetworkEquipment e){return e==NetworkEquipment.TOWER?2:1;}
    static int right(int quadrant){return quadrant&1;}
    static int forward(int quadrant){return (quadrant>>>1)&1;}
    static boolean port(int level,int quadrant,boolean rear,boolean left,boolean fiber){
        return level==0&&quadrant==0&&(fiber?left:rear);
    }
}
