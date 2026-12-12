package odc;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.item.ItemStack;
import static odc.RepairCatalog.*;
import static odc.RepairCatalog.Element.*;

/** Client templates. One persistent catalog address = one hit target, regardless of occupancy. */
final class RepairBoard {
    static final int W=240,H=144;
    private static final String COVER="layer_cover",SINK="layer_sink",BOARD="layer_board",
        BASE_LAYER="layer_base",MECHANISM="layer_mechanism";
    private static final Map<Integer,RepairBoard> CACHE=new HashMap<>();
    private static RepairCatalog catalog;
    final Part part;
    final List<Position> positions;
    final Spot[] spots;
    private final String[] layers;
    private final int exposed;

    static RepairBoard of(Part part){
        if(catalog!=RepairCatalog.current()){
            CACHE.clear();
            catalog=RepairCatalog.current();
        }
        return CACHE.computeIfAbsent(part.baseIndex(),i->new RepairBoard(Part.at(i)));
    }

    static final class Spot {
        final int layer,x,y,w,h;
        final Element element;
        Spot(Element e,int layer,int x,int y,int w,int h){
            this.element=e;this.layer=layer;this.x=x;this.y=y;this.w=w;this.h=h;
        }
        boolean round(){
            return element==CAPACITOR||element==PLATTER||element==BEARING||element==MOTOR||element==SEAL||element==FAN;
        }
        boolean contains(int px,int py){
            if(px<x||px>=x+w||py<y||py>=y+h)return false;
            if(!round())return true;
            int dx=2*(px-x)+1-w,dy=2*(py-y)+1-h;
            return dx*dx+dy*dy<=w*w;
        }
    }

    private RepairBoard(Part part){
        this.part=part;
        positions=catalog.layout(part);
        switch(part.kind){
            case GPU: layers=new String[]{COVER,SINK,BOARD,BASE_LAYER};break;
            case BOARD: layers=new String[]{BOARD,BASE_LAYER};break;
            case SSD: layers=new String[]{COVER,BOARD,BASE_LAYER};break;
            case HDD: layers=new String[]{COVER,MECHANISM};break;
            case PSU: case CPU: layers=new String[]{COVER,BOARD};break;
            case FAN: case CPU_COOLER: case GPU_COOLER: layers=new String[]{MECHANISM};break;
            default: layers=new String[]{BOARD};
        }
        exposed=part.kind==Part.Kind.GPU?2:layers[0].equals(COVER)?1:0;
        spots=new Spot[positions.size()];
        for(int i=0;i<spots.length;i++)spots[i]=place(positions.get(i));
    }

    int layers(){return layers.length;}
    int openLayer(){return exposed;}
    int indexOf(int position){return spots[position].layer;}
    String layer(int n){return layers[n];}
    boolean bare(int layer){return BASE_LAYER.equals(layers[layer]);}
    boolean visible(int layer,Spot spot){
        return spot.layer==layer||spot.element==BASE&&layer==exposed;
    }
    int hit(int layer,int x,int y){
        int base=-1;
        for(int i=0;i<spots.length;i++){
            Spot s=spots[i];
            if(!visible(layer,s)||!s.contains(x,y))continue;
            if(s.element==BASE||s.element==PLATTER)base=i;
            else return i;
        }
        return base;
    }

    private int count(Element e){
        int n=0;
        for(Position p:positions)if(p.element==e)n++;
        return n;
    }
    private Spot place(Position p){
        int i=p.number-1,n=count(p.element),l=exposed,b=layers.length-1;
        Element e=p.element;
        switch(part.kind){
            case BOARD:
                switch(e){
                    case BASE: return new Spot(e,b,38,6,164,132);
                    case CAPACITOR: return new Spot(e,l,65+18*i,13,14,14);
                    case MOSFET: return new Spot(e,l,67,33+19*i,14,15);
                    case REGULATOR: return new Spot(e,l,141,12,17,15);
                    case CHIPSET: return new Spot(e,l,134,91,25,25);
                    case SOCKET: return i==0?new Spot(e,l,57,76,68,7):new Spot(e,l,163,15,7,52);
                    default: break;
                }
                break;
            case GPU:
                switch(e){
                    case BASE: return new Spot(e,b,24,18,202,102);
                    case FAN: return new Spot(e,0,n==1?83:34+100*i,28,82,82);
                    case CAPACITOR: return new Spot(e,l,32,28+i*19,15,15);
                    case MOSFET: return new Spot(e,l,32,72+i*20,15,16);
                    case REGULATOR: return new Spot(e,l,186,55,26,26);
                    case GPU_DIE: return n==1?new Spot(e,l,94,45,48,48):new Spot(e,l,93+28*(i%2),44+26*(i/2),23,23);
                    case VRAM:
                        int pitch=240/n;
                        return new Spot(e,l,58+pitch/2-12+pitch*(i%(n/2)),i<n/2?23:97,24,17);
                    default: break;
                }
                break;
            case CPU:
                if(e==CPU_DIE)return new Spot(e,l,44,44,56,56);
                if(e==CONTACTS)return new Spot(e,l,136,30,84,84);
                break;
            case RAM:
                if(e==DRAM){
                    int pitch=208/n;
                    return new Spot(e,l,16+i*pitch+pitch/8,50,pitch*3/4,32);
                }
                if(e==CONTACTS)return new Spot(e,l,18,91,204,12);
                break;
            case HDD:
                if(e==PLATTER)return new Spot(e,l,35,27,90,90);
                if(e==MOTOR)return new Spot(e,l,65,57,30,30);
                if(e==DISK_IC)return new Spot(e,l,171,29,30,30);
                break;
            case SSD:
                if(e==BASE)return new Spot(e,b,40,25,160,94);
                if(e==NAND)return new Spot(e,l,50+43*(i%2),33+40*(i/2),36,32);
                if(e==DISK_IC)return new Spot(e,l,147,51,38,38);
                break;
            case NVME:
                if(e==BASE)return new Spot(e,b,10,41,212,62);
                if(e==NAND)return new Spot(e,l,29+i*32,51,27,42);
                if(e==DISK_IC)return new Spot(e,l,167,52,39,39);
                break;
            case PCIE:
                if(e==BASE)return new Spot(e,b,24,26,202,90);
                if(e==NAND)return new Spot(e,l,38+(i%4)*30,37+(i/4)*36,25,29);
                if(e==DISK_IC)return new Spot(e,l,170,62,34,34);
                if(e==REGULATOR)return new Spot(e,l,176,35,22,18);
                break;
            case NIC:
                if(e==BASE)return new Spot(e,b,46,29,152,84);
                if(e==SOCKET)return new Spot(e,l,47,47,39,41);
                if(e==NIC_IC)return new Spot(e,l,113,48,44,44);
                break;
            case PSU:
                if(e==FAN)return new Spot(e,0,49,22,100,100);
                if(e==FUSE)return new Spot(e,l,53,24,46,14);
                if(e==CAPACITOR)return new Spot(e,l,55+i*30,92,24,24);
                if(e==MOSFET)return new Spot(e,l,150+i*23,92,18,22);
                break;
            case FAN:
                if(e==BEARING)return new Spot(e,l,59,57,30,30);
                if(e==MOTOR)return new Spot(e,l,150,41,62,62);
                break;
            case CPU_COOLER: case GPU_COOLER:
                if(e==MOUNT)return new Spot(e,l,28+164*i,49,20,46);
                if(e==PIPE)return new Spot(e,l,52+124*i,24,12,96);
                if(e==FAN)return new Spot(e,l,72,24,96,96);
                if(e==SEAL)return new Spot(e,l,73+60*i,55,34,34);
                break;
            default: break;
        }
        throw new IllegalArgumentException("No repair target for "+part.id+" / "+p.id);
    }

    // One board texture and up to four magnified sprites (socket, tray and moving part).
    // Only the GL thread allocates images. Changing the zoom never rebuilds artwork.
    private static final class Image {
        final DynamicTexture texture=new DynamicTexture(W,H);
        final RepairBoardArt art=new RepairBoardArt(texture.getTextureData());
        Spot sprite;
        boolean vacant;
        void draw(int x,int y,int w,int h){
            GlStateManager.enableAlpha();
            GlStateManager.enableTexture2D();
            GlStateManager.color(1,1,1,1);
            GlStateManager.bindTexture(texture.getGlTextureId());
            Gui.drawScaledCustomSizeModalRect(x,y,0,0,Math.min(w,W),Math.min(h,H),w,h,W,H);
        }
    }
    private static Image surface;
    private static final Image[] DETAILS=new Image[4];
    private static int next;
    private static RepairBoard active;
    private static int view,focus,over;
    private static long missing,checked,bad,dead,upgrade,fits;
    private static final int[] backing=new int[W*H];

    void draw(int layer,ItemStack equipment,ItemStack selectedSpare,int selected,int hover){
        long blanks=0,inspected=0,damage=0,irreversible=0,modified=0,compatible=0;
        for(int i=0;i<spots.length;i++){
            if(!visible(layer,spots[i]))continue;
            Position pos=positions.get(i);
            long bit=1L<<i;
            Spare actual=RepairState.installed(equipment,pos);
            if(actual==null)blanks|=bit;
            else if(actual!=pos.factory)modified|=bit;
            if(actual!=null&&RepairState.checked(equipment,pos)){
                inspected|=bit;
                int fault=RepairState.visible(equipment,pos);
                if(fault!=0)damage|=bit;
                if(fault==RepairState.DEAD)irreversible|=bit;
            }
            if(selectedSpare!=null&&!selectedSpare.isEmpty()&&RepairState.fits(pos,selectedSpare))compatible|=bit;
        }
        boolean changed=active!=this||view!=layer||missing!=blanks;
        if(changed){
            if(surface==null)surface=new Image();
            active=this;view=layer;missing=blanks;
            surface.art.paint(this,layer,missing);
            System.arraycopy(surface.art.pixels,0,backing,0,backing.length);
        }
        if(changed||focus!=selected||over!=hover||checked!=inspected||bad!=damage||dead!=irreversible
                ||upgrade!=modified||fits!=compatible){
            focus=selected;over=hover;checked=inspected;bad=damage;dead=irreversible;upgrade=modified;fits=compatible;
            System.arraycopy(backing,0,surface.art.pixels,0,backing.length);
            for(int i=0;i<spots.length;i++){
                if(!visible(layer,spots[i]))continue;
                long bit=1L<<i;
                surface.art.mark(spots[i],(checked&bit)!=0,(bad&bit)!=0,(dead&bit)!=0,(upgrade&bit)!=0,
                    (fits&bit)!=0,i==selected,i==hover);
            }
            surface.texture.updateDynamicTexture();
        }
        surface.draw(0,0,W,H);
    }

    static void detail(Element element,int x,int y,int w,int h,boolean vacant){
        if(w<=0||h<=0)return;
        // The meter and iron share a magnifier. DIMM/PCIe slots and DIMM fingers
        // stay elongated, unlike an RJ45 socket and a CPU's array of pads.
        if(active!=null&&w<=h*2&&(element==SOCKET&&active.part.kind==Part.Kind.BOARD
                ||element==CONTACTS&&active.part.kind==Part.Kind.RAM)){
            int strip=Math.max(1,w/3);
            y+=(h-strip)/2;
            h=strip;
        }
        int sw=Math.min(W,w),sh=Math.min(H,h);
        for(Image image:DETAILS){
            if(image!=null&&image.sprite.element==element&&image.sprite.w==sw&&image.sprite.h==sh&&image.vacant==vacant){
                image.draw(x,y,w,h);
                return;
            }
        }
        Image detail=DETAILS[next];
        if(detail==null)detail=DETAILS[next]=new Image();
        next=(next+1)%DETAILS.length;
        detail.sprite=new Spot(element,0,0,0,sw,sh);
        detail.vacant=vacant;
        detail.art.clear();
        detail.art.component(detail.sprite,vacant);
        detail.texture.updateDynamicTexture();
        detail.draw(x,y,w,h);
    }
}
