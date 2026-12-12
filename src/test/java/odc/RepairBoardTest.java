package odc;

import static odc.RepairBoard.*;
import static odc.RepairCatalog.Element.*;

/** Exercise the real pixel templates and hit regions without a GL context. */
final class RepairBoardTest {
    static void check(){
        RepairBoardArt art=new RepairBoardArt(new int[W*H]);
        int[] installed=new int[W*H];
        for(Part part:Part.models()){
            if(part.index==0)continue;
            RepairBoard board=RepairBoard.of(part);
            if((board.openLayer()>0)!=RepairState.covered(part))throw new AssertionError("Cover "+part.id);
            int[] targets=new int[board.spots.length];
            boolean[] changed=new boolean[targets.length];
            for(int layer=0;layer<board.layers();layer++){
                art.paint(board,layer,0);
                System.arraycopy(art.pixels,0,installed,0,installed.length);
                art.paint(board,layer,-1L);
                for(int y=0;y<H;y++)for(int x=0;x<W;x++){
                    int hit=board.hit(layer,x,y);
                    if(hit<0||board.indexOf(hit)!=layer)continue;
                    targets[hit]++;
                    if(art.pixels[x+y*W]!=installed[x+y*W])changed[hit]=true;
                }
            }
            for(int i=0;i<targets.length;i++){
                Spot s=board.spots[i];
                String address=part.id+" / "+board.positions.get(i).id;
                if(targets[i]<36||s.x<0||s.y<0||s.x+s.w>W||s.y+s.h>H)
                    throw new AssertionError("Unreachable "+address);
                if(s.element!=BASE&&!changed[i])throw new AssertionError("Missing vacant pad "+address);
                if(s.element==FAN&&s.layer!=0)throw new AssertionError("Covered fan "+address);
            }
        }
    }
}
