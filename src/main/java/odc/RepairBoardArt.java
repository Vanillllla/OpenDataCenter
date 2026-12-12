package odc;

import java.util.Arrays;
import static odc.RepairBoard.*;
import static odc.RepairCatalog.Element.*;
import odc.RepairCatalog.Element;

/** Pixel artwork shared by the inspection view and the magnifier. No GL calls or world access. */
final class RepairBoardArt {
    private static final int BLACK=0x08131b,INK=0x111f2a,SLATE=0x233541,STEEL=0x526878,
        EDGE=0x829aa5,SILVER=0xaac0c6,LIGHT=0xe0f3f0,WHITE=0xffffff,PCB=0x14574d,
        VIA=0x477f67,TRACE=0x257263,COPPER=0xb56735,GOLD=0xe7ab50,BRASS=0xffdb82,
        AQUA=0x50e4d7,TEAL=0x209c99,GREEN=0x52ff95,RED=0xff575e,BLUE=0x5bcaff;
    final int[] pixels;
    RepairBoardArt(int[] pixels){this.pixels=pixels;}
    void clear(){Arrays.fill(pixels,0);}
    private void dot(int x,int y,int c){
        if(x>=0&&x<W&&y>=0&&y<H)pixels[x+y*W]=0xff000000|c;
    }
    private void rect(int x,int y,int w,int h,int c){
        if(w<=0||h<=0||x>=W||x+w<=0)return;
        int left=Math.max(0,x),right=Math.min(W,x+w);
        for(int r=Math.max(0,y);r<Math.min(H,y+h);r++)
            Arrays.fill(pixels,r*W+left,r*W+right,0xff000000|c);
    }
    private void line(int x,int y,int u,int v,int c){
        int n=Math.max(Math.abs(x-u),Math.abs(y-v));
        if(n==0){dot(x,y,c);return;}
        for(int i=0;i<=n;i++)dot(x+(u-x)*i/n,y+(v-y)*i/n,c);
    }
    private void frame(int x,int y,int w,int h,int c){
        rect(x,y,w,1,c);rect(x,y+h-1,w,1,c);rect(x,y,1,h,c);rect(x+w-1,y,1,h,c);
    }
    private void bevel(int x,int y,int w,int h,int c,int shine,int shade){
        rect(x,y,w,h,shade);
        rect(x,y,w-1,h-1,shine);
        rect(x+1,y+1,w-2,h-2,c);
    }
    private void cut(int x,int y,int w,int h,int inset,int c){
        for(int r=0;r<h;r++){
            int d=Math.max(0,inset-Math.min(r,h-r-1));
            rect(x+d,y+r,w-2*d,1,c);
        }
    }
    private void disk(int x,int y,int r,int c){
        for(int j=-r;j<=r;j++){
            int d=(int)Math.sqrt(r*r-j*j);
            rect(x-d,y+j,2*d+1,1,c);
        }
    }
    private void ring(int x,int y,int r,int c){
        for(int j=-r;j<=r;j++){
            int d=(int)Math.round(Math.sqrt(r*r-j*j));
            dot(x+d,y+j,c);dot(x-d,y+j,c);dot(x+j,y+d,c);dot(x+j,y-d,c);
        }
    }
    private void bolt(int x,int y){
        disk(x,y,3,BLACK);disk(x,y,2,EDGE);
        rect(x-1,y,3,1,INK);rect(x,y-1,1,3,INK);dot(x-1,y-1,LIGHT);
    }
    private void bolts(int x,int y,int dx,int dy){
        bolt(x,y);bolt(x+dx,y);bolt(x,y+dy);bolt(x+dx,y+dy);
    }

    void paint(RepairBoard board,int layer,long missing){
        clear();
        Part p=board.part;
        boolean cover=layer==0&&board.openLayer()>0,bare=board.bare(layer);
        switch(p.kind){
            case GPU:
                card(24,18,202,102,105);
                if(cover)shroud();
                else if(layer==1){
                    fins(29,22,192,94);
                    for(int i=0;i<3;i++){
                        int y=35+32*i;
                        bevel(34,y,180,7,COPPER,BRASS,INK);rect(37,y+2,174,2,GOLD);
                    }
                    bevel(100,48,46,43,STEEL,SILVER,INK);
                    bevel(106,54,34,31,COPPER,BRASS,INK);bolts(103,51,39,36);
                }else{
                    bevel(187,16,30,12,INK,STEEL,BLACK);
                    for(int x=190;x<=213;x+=6)bevel(x,19,5,6,BLACK,STEEL,SLATE);
                    for(int y=29;y<=99;y+=12)bevel(52,y,9,10,SLATE,EDGE,INK);
                    bolts(81,50,73,37);
                    for(int x=162;x<=170;x+=4)for(int y=47;y<89;y+=6)resistor(x,y);
                }
                break;
            case BOARD: motherboard(p);break;
            case RAM:
                pcb(9,40,222,63);
                for(int x=23;x<215;x+=7)resistor(x,86);
                bolts(14,46,211,39);
                break;
            case CPU: cpu(cover);break;
            case NVME:
                pcb(10,41,212,62);
                disk(13,72,8,GOLD);disk(13,72,6,BLACK);
                for(int x=158;x<165;x+=4)for(int y=52;y<92;y+=5)resistor(x,y);
                for(int y=46;y<98;y+=3)if(y!=82)bevel(216,y,14,2,GOLD,BRASS,COPPER);
                break;
            case SSD:
                shell(34,18,172,108);
                if(cover)label(57,36,125,72);
                else pcb(40,25,160,94);
                sata(70,119);
                break;
            case PCIE:
                card(24,26,202,90,81);
                for(int y=37;y<101;y+=5)resistor(161,y);
                for(int y=41;y<92;y+=12)bevel(212,y,7,9,SLATE,EDGE,INK);
                break;
            case HDD:
                shell(26,13,188,118);
                if(cover)label(50,30,140,84);
                else{
                    cut(31,19,178,106,11,STEEL);
                    cut(33,21,174,102,10,INK);
                    disk(80,72,47,BLACK);pcb(165,24,41,95);
                    for(int y=73;y<111;y+=6)for(int x=174;x<197;x+=7)resistor(x,y);
                }
                sata(89,124);
                break;
            case NIC:
                card(46,29,152,84,56);
                for(int i=0;i<3;i++)bevel(91,44+17*i,13,12,SLATE,STEEL,BLACK);
                for(int i=0;i<2;i++)bevel(173,46+24*i,12,19,SILVER,LIGHT,STEEL);
                break;
            case PSU: psu(cover);break;
            case FAN:
                cut(18,16,112,112,8,BLACK);cut(20,18,108,108,7,SLATE);
                fan(74,72,50);bolts(26,24,96,96);
                for(int x=132;x<148;x+=4)rect(x,72,2,1,STEEL);
                for(int i=0;i<3;i++){
                    line(168+9*i,95,168+9*i,114,i==0?GOLD:i==1?RED:STEEL);
                    line(168+9*i,114,186+5*i,126,i==0?GOLD:i==1?RED:STEEL);
                }
                bevel(181,124,20,9,SILVER,LIGHT,STEEL);
                break;
            case CPU_COOLER: case GPU_COOLER: cooler(p);break;
            default: break;
        }
        int shown=bare?board.openLayer():layer;
        for(int i=0;i<board.spots.length;i++){
            Spot s=board.spots[i];
            if(s.layer!=shown||s.element==BASE||s.element==MOTOR&&p.kind==Part.Kind.HDD)continue;
            component(s,bare||(missing&(1L<<i))!=0);
        }
        if(p.kind==Part.Kind.HDD&&!cover){
            for(int i=0;i<board.spots.length;i++)if(board.spots[i].element==MOTOR)
                component(board.spots[i],(missing&(1L<<i))!=0);
            // Pivot and tapered read arm over the platter.
            for(int j=-5;j<=5;j++)line(144,93+j,108,57+j/3,j<0?SILVER:EDGE);
            line(140,90,116,65,STEEL);bevel(105,54,6,6,GOLD,BRASS,INK);
            disk(144,93,15,BLACK);disk(144,93,13,STEEL);disk(144,93,10,SILVER);bolt(144,93);
        }
    }

    private void resistor(int x,int y){
        rect(x,y,3,2,EDGE);rect(x+1,y,1,2,SLATE);
    }
    private void pcb(int x,int y,int w,int h){
        bevel(x,y,w,h,PCB,VIA,BLACK);
        frame(x+2,y+2,w-4,h-4,TRACE);
        // Groups of parallel tracks with offset vias, kept below the solder mask.
        for(int u=x+6;u<x+w-20;u+=26)for(int i=0;i<5;i++){
            int a=u+i*3,v=y+6+((u-x)/26%3)*7+i*2;
            line(a,v,a,y+h/2-5,TRACE);line(a,y+h/2-5,a+8,y+h/2+3,TRACE);
            line(a+8,y+h/2+3,a+8,y+h-8-i*2,TRACE);
            dot(a,v,VIA);dot(a+8,y+h-8-i*2,VIA);
        }
        for(int u=x+10;u<x+w-12;u+=8)rect(u,y+h-5,3,1,VIA);
        bolts(x+5,y+5,w-11,h-11);
    }
    private void card(int x,int y,int w,int h,int pins){
        pcb(x,y,w,h);
        bevel(x-6,y-5,7,h+14,EDGE,LIGHT,STEEL);
        bevel(x-12,y-6,13,4,SILVER,LIGHT,STEEL);
        for(int v=y+7;v<y+h-7;v+=5)rect(x-5,v,4,2,SLATE);
        contacts(x+17,y+h,pins,9);
    }
    private void contacts(int x,int y,int w,int h){
        int pitch=Math.max(3,Math.min(w/14,h/4)),key=w/(pitch*3);
        for(int i=0;i<w/pitch;i++)if(i!=key){
            int left=x+i*pitch;
            rect(left,y,pitch-1,h,COPPER);
            rect(left,y,pitch-1,h*4/5,GOLD);rect(left,y,1,h*4/5,BRASS);
        }
    }
    private void shell(int x,int y,int w,int h){
        cut(x,y,w,h,8,BLACK);cut(x+1,y+1,w-2,h-2,7,SILVER);
        cut(x+2,y+3,w-4,h-5,7,EDGE);cut(x+5,y+6,w-10,h-11,6,STEEL);
        bolts(x+8,y+8,w-17,h-17);
    }
    private void label(int x,int y,int w,int h){
        bevel(x,y,w,h,SILVER,LIGHT,SLATE);
        rect(x+3,y+3,w-6,17,SLATE);
        for(int i=0;i<3;i++)for(int j=0;j<4;j++)line(x+6+9*i+j,y+15,x+12+9*i+j,y+7,AQUA);
        for(int i=0;i<5;i++)rect(x+6,y+25+i*5,w/2-i%2*13,2,STEEL);
        for(int i=0;i<15;i++)rect(x+w-47+i*3,y+24,1+i%2,24,INK);
        rect(x+6,y+h-13,w-12,7,LIGHT);
        for(int i=10;i<w-10;i+=8)rect(x+i,y+h-11,4,3,STEEL);
    }
    private void sata(int x,int y){
        bevel(x,y,98,11,INK,EDGE,BLACK);
        for(int i=0;i<22;i++)rect(x+3+i*4+(i>=7?5:0),y+3,2,6,GOLD);
    }
    private void fins(int x,int y,int w,int h){
        rect(x,y,w,h,BLACK);
        for(int i=1;i<w-1;i+=4)bevel(x+i,y+1,3,h-2,STEEL,EDGE,SLATE);
    }
    private void shroud(){
        cut(25,18,201,102,9,EDGE);cut(26,19,199,100,9,SLATE);
        cut(30,22,191,94,12,INK);
        for(int i=0;i<6;i++)for(int j=0;j<3;j++)
            line(39+i*28+j,104,75+i*28+j,33,SLATE);
        for(int i=0;i<3;i++){
            rect(41+23*i,21,20,3,i==2?TEAL:AQUA);
            rect(141+23*i,114,20,3,i==0?TEAL:AQUA);
        }
        bolts(34,26,181,85);
    }
    private void motherboard(Part p){
        pcb(38,6,164,132);
        for(int i=0;i<4;i++)bevel(35,18+i*14,22,11,EDGE,SILVER,INK);
        for(int i=0;i<p.sockets;i++){
            int x=p.sockets==1?103:87+i*38;
            bevel(x,32,34,35,STEEL,LIGHT,INK);
            bevel(x+3,35,28,29,BLACK,SLATE,SILVER);
            for(int u=x+5;u<x+30;u+=2)for(int v=37;v<63;v+=2)dot(u,v,GOLD);
            bevel(x+11,43,12,13,SLATE,INK,EDGE);
            rect(x+32,36,2,26,LIGHT);rect(x+31,62,5,2,SILVER);
        }
        for(int i=1;i<p.ramSlots;i++){
            int x=168+i*4;
            bevel(x,15,3,52,i%2==0?SLATE:TEAL,STEEL,BLACK);
            rect(x,16,3,3,SILVER);rect(x,63,3,3,SILVER);
        }
        for(int i=1;i<p.pciSlots;i++){
            int y=77+i*8;
            bevel(57,y,68,5,SLATE,EDGE,BLACK);rect(60,y+2,61,1,INK);
            rect(69,y+1,2,3,STEEL);
        }
        for(int i=0;i<p.m2Slots;i++){
            bevel(131,74+i*7,8,5,INK,STEEL,BLACK);
            rect(140,75+i*7,23,1,VIA);rect(161,74+i*7,3,3,GOLD);
        }
        for(int i=0;i<p.sataSlots;i++)bevel(171+i%2*10,82+i/2*8,9,7,SLATE,TEAL,BLACK);
    }
    private void cpu(boolean cover){
        if(!cover){
            pcb(21,21,102,102);pcb(130,24,96,96);
            for(int y=32;y<114;y+=5){resistor(34,y);resistor(106,y);}
            return;
        }
        pcb(61,13,118,118);
        cut(71,23,98,98,12,BLACK);cut(72,24,96,96,11,LIGHT);
        cut(74,26,92,92,10,EDGE);cut(75,27,90,89,9,SILVER);
        for(int i=0;i<4;i++)rect(95,66+i*6,48-i*5,2,STEEL);
        for(int j=0;j<3;j++)rect(94+j*7,51,5,9,SLATE);
        for(int i=0;i<7;i++)rect(65,126-i,7-i,1,BRASS);
    }
    private void psu(boolean cover){
        shell(37,12,166,120);
        if(cover){
            cut(42,17,156,110,7,SLATE);
            for(int y=25;y<122;y+=5)rect(157,y,34,3,BLACK);
            bevel(162,49,26,44,INK,EDGE,BLACK);bevel(168,55,14,15,TEAL,LIGHT,SLATE);
            for(int i=0;i<3;i++)rect(167+i*6,78,3,8,SILVER);
            bolts(46,21,147,102);
        }else{
            pcb(44,18,152,108);
            for(int i=0;i<2;i++){
                int x=55+i*48;
                bevel(x,48,37,32,SLATE,EDGE,INK);
                bevel(x+4,44,29,40,GOLD,BRASS,COPPER);
                for(int y=47;y<81;y+=4)rect(x+5,y,27,1,COPPER);
                rect(x+12,44,12,40,INK);
            }
            fins(151,27,35,54);
        }
    }
    private void cooler(Part p){
        bevel(36,59,168,26,STEEL,SILVER,BLACK);
        if(p.liquidCooling()||p.kind==Part.Kind.GPU_COOLER){
            int h=p.kind==Part.Kind.GPU_COOLER?74:112,y=72-h/2;
            shell(50,y,140,h);
            cut(57,y+7,126,h-14,8,SLATE);
            for(int i=0;i<4;i++){
                rect(66,y+10+i*3,108,2,i%2==0?TEAL:0x146977);
                rect(66,144-y-12-i*3,108,2,i%2==0?TEAL:0x146977);
            }
            for(int x=111;x<130;x+=4)rect(x,53,2,38,COPPER);
        }else{
            fins(50,19,140,106);
            bevel(53,15,134,6,STEEL,SILVER,BLACK);bevel(53,123,134,6,STEEL,SILVER,BLACK);
            bolts(68,18,104,108);
        }
    }

    void component(Spot s,boolean vacant){
        int x=s.x,y=s.y,w=s.w,h=s.h,cx=x+w/2,cy=y+h/2,r=Math.min(w,h)/2-1;
        if(vacant){
            if(s.round()){
                disk(cx,cy,r,BLACK);ring(cx,cy,r,EDGE);ring(cx,cy,r*2/3,STEEL);
                disk(cx,cy,Math.max(1,r/6),GOLD);
            }else{
                bevel(x,y,w,h,INK,BLACK,EDGE);
                int pitch=Math.max(3,Math.min(w,h)/7);
                for(int u=x+2;u<x+w-2;u+=pitch)for(int v=y+2;v<y+h-2;v+=pitch)
                    rect(u,v,pitch/2,pitch/2,COPPER);
                frame(x+2,y+2,w-4,h-4,STEEL);
            }
            return;
        }
        if(s.element==null){
            shell(x,y,w,h);
            for(int i=x+w/4;i<x+w*3/4;i+=5)rect(i,y+h/3,2,h/3,INK);
            return;
        }
        switch(s.element){
            case BASE:
                pcb(x,y,w,h);
                for(int i=0;i<4;i++)frame(cx-w/5+i*2,cy-h/4+i*2,w*2/5-i*4,h/2-i*4,VIA);
                break;
            case CPU_DIE: case GPU_DIE:
                bevel(x,y,w,h,INK,EDGE,BLACK);
                for(int i=3;i<w-3;i+=4){rect(x+i,y+2,2,2,GOLD);rect(x+i,y+h-4,2,2,GOLD);}
                bevel(x+4,y+4,w-8,h-8,SLATE,EDGE,BLACK);
                bevel(x+6,y+6,w-12,h-12,0x236579,AQUA,0x102e4c);
                for(int i=8;i<w-8;i+=5)rect(x+i,y+8,2,h-16,0x297589);
                for(int j=0;j<3;j++)
                    line(x+7+j,cy+3,cx+j,y+7,0x65b4c6);
                rect(cx,y+7,1,h-14,0x123c59);
                rect(x+7,cy,w-14,1,0x123c59);
                break;
            case CAPACITOR:
                disk(cx,cy,r,BLACK);disk(cx,cy-1,r-1,TEAL);
                disk(cx,cy-r/6,r*4/5,LIGHT);disk(cx,cy-r/6,r*2/3,SILVER);
                for(int i=-1;i<=1;i+=2)
                    line(cx-r/3,cy-r/6+i*r/3,cx+r/3,cy-r/6-i*r/3,STEEL);
                break;
            case MOSFET:
                for(int i=1;i<=3;i++)bevel(x+w*i/4-w/13,y+h/2,Math.max(2,w/7),h/2,EDGE,LIGHT,STEEL);
                bevel(x+w/6,y,2*w/3,h/3,EDGE,SILVER,INK);
                disk(cx,y+h/7,Math.max(1,h/10),INK);
                bevel(x,y+h/4,w,h/2,SLATE,STEEL,BLACK);
                rect(x+w/5,cy,w/2,1,EDGE);break;
            case FUSE:
                bevel(x,y+h/6,w,h*2/3,0x39657a,LIGHT,STEEL);
                line(x,cy,x+w/2,cy-h/6,GOLD);line(x+w/2,cy-h/6,x+w-1,cy,GOLD);
                bevel(x,y,w/5,h,SILVER,LIGHT,STEEL);bevel(x+w-w/5,y,w/5,h,SILVER,LIGHT,STEEL);
                break;
            case CONTACTS:
                if(w>h*2)contacts(x,y,w,h);
                else{
                    int pitch=Math.max(4,w/18);
                    bevel(x,y,w,h,0x113839,VIA,BLACK);
                    for(int i=2;i<w-pitch;i+=pitch)for(int j=2;j<h-pitch;j+=pitch)
                        if(Math.abs(i-w/2)>w/6||Math.abs(j-h/2)>h/6)
                            bevel(x+i,y+j,pitch-1,pitch-1,GOLD,BRASS,COPPER);
                    for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++)resistor(cx-1+i*6,cy+j*6);
                }
                break;
            case SOCKET: socket(x,y,w,h);break;
            case FAN: fan(cx,cy,r);break;
            case PLATTER:
                disk(cx,cy,r,EDGE);
                for(int i=-r+1;i<r;i++)for(int j=-r+1;j<r;j++){
                    if(i*i+j*j>=(r-1)*(r-1))continue;
                    int band=(int)(Math.abs(Math.sin(Math.atan2(j,i)*2+.6))*6);
                    dot(cx+i,cy+j,band==5?LIGHT:band>2?SILVER:band>0?EDGE:STEEL);
                }
                for(int i=r-2;i>r/4;i-=8)ring(cx,cy,i,EDGE);
                disk(cx,cy,r/4,INK);
                break;
            case MOTOR:
                disk(cx,cy,r,BLACK);disk(cx,cy,r-1,STEEL);ring(cx,cy,r-2,SILVER);
                for(int i=0;i<10;i++){
                    int u=cx+(int)(r*.65*Math.cos(Math.PI*i/5)),v=cy+(int)(r*.65*Math.sin(Math.PI*i/5));
                    disk(u,v,r/6,COPPER);disk(u,v,Math.max(1,r/9),GOLD);
                }
                disk(cx,cy,r/2,INK);disk(cx,cy,r/3,EDGE);bolt(cx,cy);break;
            case BEARING:
                disk(cx,cy,r,EDGE);disk(cx,cy,r-2,INK);
                for(int i=0;i<8;i++){
                    int u=cx+(int)(r*.65*Math.cos(Math.PI*i/4)),v=cy+(int)(r*.65*Math.sin(Math.PI*i/4));
                    disk(u,v,r/5,SILVER);dot(u-1,v-1,LIGHT);
                }
                disk(cx,cy,r/2,SILVER);disk(cx,cy,r/3,BLACK);break;
            case SEAL:
                disk(cx,cy,r,BLACK);ring(cx,cy,r-1,SILVER);ring(cx,cy,r*3/4,TEAL);
                disk(cx,cy,r/2,0x13566b);ring(cx,cy,r/2,AQUA);break;
            case MOUNT:
                cut(x,y,w,h,4,SLATE);cut(x+2,y+2,w-4,h-4,3,SILVER);
                bevel(x+2,cy-h/6,w-4,h/3,EDGE,LIGHT,STEEL);
                bolt(cx,y+h/5);bolt(cx,y+h*4/5);break;
            case PIPE:
                int width=Math.max(5,Math.min(w,h/4));
                bevel(cx-width/2,y,width,h,COPPER,GOLD,BLACK);
                rect(cx-width/4,y+2,width/4,h-4,BRASS);
                bevel(cx-width/2,y+4,width,5,GOLD,BRASS,COPPER);
                bevel(cx-width/2,y+h-9,width,5,GOLD,BRASS,COPPER);break;
            default: chip(s.element,x,y,w,h);
        }
    }

    private void socket(int x,int y,int w,int h){
        if(w>h*2){
            bevel(x,y,w,h,EDGE,LIGHT,INK);
            rect(x+3,y+h/3,w-7,h/3,BLACK);
            for(int i=4;i<w-6;i+=3)dot(x+i,y+h/3,GOLD);
            rect(x+w/4,y+1,2,h-2,EDGE);rect(x+w-4,y,4,h,SILVER);
        }else if(h>w*2){
            bevel(x,y,w,h,TEAL,AQUA,BLACK);
            rect(x+w/3,y+3,w/3,h-6,INK);
            for(int i=5;i<h-4;i+=3)dot(x+w/3,y+i,GOLD);
            rect(x,y,w,4,LIGHT);rect(x,y+h-4,w,4,LIGHT);
        }else{
            bevel(x,y,w,h,EDGE,LIGHT,BLACK);bevel(x+3,y+3,w-6,h-6,SLATE,STEEL,SILVER);
            rect(x+w/5,y+h/4,w*3/5,h/2,BLACK);rect(x+w/3,y+h/2,w/3,h/3,BLACK);
            for(int i=0;i<8;i++)rect(x+w/5+(i+1)*w/15,y+h/4,1,h/4,GOLD);
            rect(x+4,y+4,5,3,AQUA);rect(x+w-9,y+4,5,3,GOLD);
        }
    }
    private void chip(Element e,int x,int y,int w,int h){
        boolean memory=e==NAND||e==VRAM||e==DRAM;
        for(int i=2;i<w-1;i+=3){
            rect(x+i,y,1,3,SILVER);rect(x+i,y+h-3,1,3,SILVER);
        }
        if(!memory)for(int j=2;j<h-1;j+=3){
            rect(x,y+j,3,1,SILVER);rect(x+w-3,y+j,3,1,SILVER);
        }
        bevel(x+2,y+2,w-4,h-4,INK,STEEL,BLACK);
        rect(x+4,y+4,2,2,SILVER);
        if(memory){
            rect(x+w/4,y+h/2,w/2,1,EDGE);
            rect(x+w/4,y+h/2+2,w/3,1,STEEL);
            if(e==NAND)for(int i=0;i<3;i++)rect(x+w/4+i*3,y+h*2/3,2,3,STEEL);
        }else{
            bevel(x+w/4,y+h/4,w/2,h/2,SLATE,EDGE,BLACK);
            if(e==CHIPSET||e==NIC_IC)for(int i=w/4+1;i<w*3/4;i+=3)
                rect(x+i,y+h/4+1,1,h/2-2,STEEL);
            else rect(x+w/3,y+h/2,w/3,1,TEAL);
        }
    }

    private void fan(int x,int y,int r){
        disk(x,y,r,BLACK);ring(x,y,r-1,STEEL);ring(x,y,r-3,SLATE);
        for(int i=4-r;i<=r-4;i++)for(int j=4-r;j<=r-4;j++){
            double radius=Math.sqrt(i*i+j*j)/r;
            if(radius>.9||radius<.21)continue;
            double phase=Math.atan2(j,i)*9/(2*Math.PI)+radius*radius*.82;
            phase-=Math.floor(phase);
            if(phase<.84-radius*.31)dot(x+i,y+j,phase<.06?SILVER:phase<.18?EDGE:phase<.42?STEEL:SLATE);
        }
        disk(x,y,r/3,BLACK);disk(x,y,r/3-2,SLATE);ring(x,y,r/3-2,TEAL);
        for(int i=-1;i<=1;i++)line(x-2+i*3,y+2,x+1+i*3,y-2,AQUA);
    }

    private void outline(Spot s,int distance,int c){
        if(s.round())ring(s.x+s.w/2,s.y+s.h/2,s.w/2+distance,c);
        else frame(s.x-distance,s.y-distance,s.w+distance*2,s.h+distance*2,c);
    }
    void mark(Spot s,boolean checked,boolean bad,boolean dead,boolean upgraded,boolean fits,
              boolean selected,boolean hover){
        int x=s.x,y=s.y,w=s.w,h=s.h;
        if(checked)outline(s,0,bad?RED:GREEN);
        if(fits)outline(s,1,GREEN);
        if(selected)outline(s,2,BRASS);
        if(hover)outline(s,selected?3:fits?2:1,WHITE);
        // The small white fiducial also distinguishes real targets from printed decoration.
        int mx=s.round()?x+w/2:x+3;
        rect(mx-3,y-1,6,3,BLACK);
        rect(mx-2,y,4,1,bad?RED:checked?GREEN:LIGHT);
        if(upgraded){rect(x+w-6,y-1,7,5,BLACK);rect(x+w-5,y+1,5,1,BLUE);rect(x+w-3,y,1,3,BLUE);}
        if(dead){
            int cx=x+w/2,cy=y+h/2;
            if(s.element==PLATTER)cx-=w/3;
            disk(cx,cy,6,BLACK);
            for(int i=-1;i<=1;i++){
                line(cx-3+i,cy-3,cx+3+i,cy+3,RED);
                line(cx-3+i,cy+3,cx+3+i,cy-3,RED);
            }
        }
    }
}
