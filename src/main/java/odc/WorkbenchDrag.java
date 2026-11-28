package odc;

import java.util.BitSet;

/** Client/server share vanilla's three-stage drag protocol, but commit each
 * NBT-backed slot only after rechecking its live hardware constraints. */
final class WorkbenchDrag {
    private final BitSet selected=new BitSet();
    private int mode=-1,count;
    void reset(){mode=-1;count=0;selected.clear();}
    boolean begin(int mode,int count,boolean creative){
        reset();
        if(count<=0||mode<0||mode>2||mode==2&&!creative)return false;
        this.mode=mode;this.count=count;return true;
    }
    boolean active(int mode,int count){return this.mode>=0&&this.mode==mode&&this.count==count;}
    boolean add(int slot,int limit){
        if(mode<0||slot<0||slot>=limit)return false;
        if(selected.get(slot))return true;
        if(mode!=2&&selected.cardinality()>=count)return false;
        selected.set(slot);return true;
    }
    int[] slots(){return selected.stream().toArray();}
    int amount(int room,int remaining){
        if(mode<0||room<=0||selected.isEmpty())return 0;
        int each=mode==2?room:mode==1?1:count/selected.cardinality();
        return Math.max(0,Math.min(room,Math.min(each,mode==2?room:remaining)));
    }
    boolean creative(){return mode==2;}
}
