package odc;

/** Metadata layout: low two bits facing, high two bits quadrant.
 * Positive local X runs from the input end to the output end. */
final class TransformerLayout {
    private TransformerLayout(){}
    static int part(int meta){return (meta>>>2)&3;}
    static int meta(int facing,int part){return (facing&3)|((part&3)<<2);}
    static int right(int part){return part&1;}
    static int up(int part){return (part>>>1)&1;}
    static boolean input(int part,boolean left){return part==0&&left;}
    static boolean output(int part,boolean right){return part==1&&right;}
    static boolean rearPort(int part,boolean rear,boolean fiber){return rear&&part==(fiber?0:1);}
}
