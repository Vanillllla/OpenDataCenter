package odc;

import java.util.*;

/** Offline regression checks for shared DataOS controls and network query serialization. */
public final class DataOSUiStateTest {
    private static int checks;
    private static void check(boolean v){checks++;if(!v)throw new AssertionError("DataOS UI check "+checks);}
    private static void overlayBounds(int screenW,int screenH,int logicalW,int logicalH,float scale,int x,int y){
        DataOSUiState.OverlayBounds b=new DataOSUiState.OverlayBounds(x,y,logicalW,logicalH,scale);
        check(b.left==x&&b.top==y);
        check(b.width>=logicalW*(double)scale&&b.height>=logicalH*(double)scale);
        check(b.width-logicalW*(double)scale<1&&b.height-logicalH*(double)scale<1);
        check(b.left>=0&&b.top>=0&&b.left+b.width<=screenW&&b.top+b.height<=screenH);
        // Overlay columns wholly outside the advertised rectangle cannot intersect the painted window.
        check(b.left+b.width>=x+logicalW*(double)scale);
        check(b.top+b.height>=y+logicalH*(double)scale);
    }
    public static void main(String[] args){
        for(int w:new int[]{160,320,474,620,640,854,1024,1920,2560})for(int h:new int[]{100,120,180,240,320,360,480,720,1080}){
            DataOSUiState.WindowLayout d=new DataOSUiState.WindowLayout(w,h,474);
            overlayBounds(w,h,474,d.height,d.scale,d.originX,d.originY);
            DataOSUiState.NetworkWindowLayout n=new DataOSUiState.NetworkWindowLayout(w,h,620);
            float oldScale=Math.max(.1f,Math.min(1f,Math.min((w-8f)/620,(h-8f)/320f)));
            check(n.scale==oldScale&&n.height==Math.max(320,Math.min(480,(int)((h-8)/oldScale))));
            check(n.originX==(int)((w-620*oldScale)/2)&&n.originY==(int)((h-n.height*oldScale)/2));
            overlayBounds(w,h,620,n.height,n.scale,n.originX,n.originY);
        }
        DataOSUiState.OverlayBounds fractional=new DataOSUiState.OverlayBounds(9,7,474,321,.73f);
        check(fractional.width==347&&fractional.height==235);
        for(int w:new int[]{160,320,474,640,1024,1920,2560})for(int h:new int[]{120,180,240,264,360,480,720,1080}){
            DataOSUiState.WindowLayout l=new DataOSUiState.WindowLayout(w,h,474);
            float widthLimit=Math.min(1f,(w-12)/474f);
            float oldScale=Math.min(widthLimit,(h-12)/264f),taskScale=Math.min(widthLimit,(h-12)/384f);
            check(l.height>=312&&l.height<=540&&l.scale>0&&l.scale<=1);
            check(Math.abs(l.scale-(oldScale+taskScale)*.5f)<1e-6f);
            check(l.scale>=taskScale-1e-6f&&l.scale<=oldScale+1e-6f);
            check(474*l.scale<=w-12+.01&&l.height*l.scale<=h-12+.01);
            check(l.originX>=0&&l.originY>=0&&l.originX+474*l.scale<=w+.01&&l.originY+l.height*l.scale<=h+.01);
            check(DataOSUiState.TaskLayout.rows(l.height)>=8);
            int rows=DataOSUiState.TaskLayout.rows(l.height),bottom=DataOSUiState.TaskLayout.bottom(l.height);
            check(bottom==l.height-52);
            int rowHeight=DataOSUiState.TaskLayout.ROW_HEIGHT;
            check(DataOSUiState.TaskLayout.ROW_TOP+rows*rowHeight<=bottom);
            check(bottom-(DataOSUiState.TaskLayout.ROW_TOP+rows*rowHeight)<rowHeight);
            for(int count:new int[]{0,1,9,11,20,100}){
                int max=Math.max(0,count-rows);
                check(DataOSUiState.TaskLayout.clampScroll(l.height,count,-3)==0);
                check(DataOSUiState.TaskLayout.clampScroll(l.height,count,1000)==max);
                DataOSUiState.Scroll bar=new DataOSUiState.Scroll(DataOSUiState.TaskLayout.listHeight(l.height),DataOSUiState.TaskLayout.contentHeight(l.height,count));
                check(bar.max==max*rowHeight&&bar.position(max*rowHeight)==bar.room&&bar.value(bar.room)==max*rowHeight);
                for(int i=0;i<rows;i++){
                    int y=DataOSUiState.TaskLayout.ROW_TOP+i*rowHeight;
                    int expected=max+i<count?max+i:-1;
                    check(DataOSUiState.TaskLayout.rowAt(l.height,count,max,7,y)==expected);
                    check(DataOSUiState.TaskLayout.rowAt(l.height,count,max,455,y+rowHeight-1)==expected);
                }
                check(DataOSUiState.TaskLayout.rowAt(l.height,count,max,459,DataOSUiState.TaskLayout.ROW_TOP)==-1);
                check(DataOSUiState.TaskLayout.rowAt(l.height,count,max,7,DataOSUiState.TaskLayout.ROW_TOP+rows*rowHeight)==-1);
            }
            // The window calculation has no tab argument: switching all eight
            // sections (and resizing or reopening) must use the same geometry.
            for(int tab=0;tab<8;tab++){
                DataOSUiState.WindowLayout other=new DataOSUiState.WindowLayout(w,h,474);
                check(other.scale==l.scale&&other.height==l.height&&other.originX==l.originX&&other.originY==l.originY);
            }
        }
        int edge=DataOSUiState.TaskLayout.LEFT;
        for(int col=0;col<DataOSUiState.TaskLayout.COLUMNS;col++){
            check(DataOSUiState.TaskLayout.left(col)==edge);
            int width=DataOSUiState.TaskLayout.width(col);
            check(width>2*DataOSUiState.TaskLayout.PADDING);
            for(int x=edge;x<edge+width;x++)check(DataOSUiState.TaskLayout.columnAt(x)==col);
            edge+=width;
        }
        check(edge==DataOSUiState.TaskLayout.RIGHT&&DataOSUiState.TaskLayout.columnAt(edge)==-1);
        for(int i=0;i<100;i++)check(DataOSUiState.TaskLayout.scrollRows(DataOSUiState.TaskLayout.scrollPixels(i))==i);
        for(int section=0;section<6;section++)check(DataOSUiState.TaskLayout.catalogSection(section)==(section>=1&&section<=4));
        int[] tabs={0,1,2,3,5,4,6,7};
        for(int i=0;i<tabs.length;i++){
            int x=DataOSUiState.TAB_LEFT+i*DataOSUiState.TAB_STEP;
            check(DataOSUiState.tabId(i)==tabs[i]&&DataOSUiState.validTab(tabs[i]));
            check(DataOSUiState.tabAt(x,27)==tabs[i]&&DataOSUiState.tabAt(x+DataOSUiState.TAB_STEP-2,43)==tabs[i]);
            check(DataOSUiState.tabAt(x+DataOSUiState.TAB_STEP-1,43)==-1&&DataOSUiState.tabAt(x,44)==-1);
        }
        check(DataOSUiState.validTab(4)&&!DataOSUiState.validTab(-1)&&!DataOSUiState.validTab(8));
        check(DataOSUiState.tabAt(4,30)==-1&&DataOSUiState.tabAt(469,30)==-1);
        DataOSUiState.Query q=new DataOSUiState.Query("gpu","Pool GPU",1,0,true);
        check(q.encode().equals(DataOSUiState.Query.decode(q.encode()).encode()));
        check(q.accepts("GPU-01",11,"Pool GPU",true,true));
        check(!q.accepts("CPU-01",11,"Pool GPU",true,true));
        check(!q.accepts("GPU-01",11,"Pool CPU",true,true));
        check(!q.accepts("GPU-01",11,"Pool GPU",true,false));
        check(new DataOSUiState.Query("#11","",0,1,false).accepts("Other",11,"Pool",false,false));
        check(new DataOSUiState.Query("сервер","",2,1,false).accepts("СЕРВЕР",0,"Pool",false,false));
        check(new DataOSUiState.Query("","",3,1,false).accepts("X",0,"Pool",true,false));
        check(!new DataOSUiState.Query("","",3,1,false).accepts("X",0,"Pool",false,false));
        check(DataOSUiState.Query.decode("invalid").encode().equals(DataOSUiState.Query.defaults().encode()));
        check(DataOSUiState.Query.decode("\n\n-1\n999\n1").column==8);
        check(DataOSUiState.Query.decode("\n\n-1\n999\n1").power==0);
        check(DataOSUiState.edit("abc",'x',false,false,3).equals("abc"));
        check(DataOSUiState.edit("abc",'x',true,false,3).equals("ab"));
        check(DataOSUiState.edit("abc",'x',false,true,3).isEmpty());
        check(DataOSUiState.edit("abc",'\n',false,false,9).equals("abc"));
        check(DataOSUiState.hit(10,10,10,10,5,5));check(!DataOSUiState.hit(15,14,10,10,5,5));
        for(int view=1;view<=360;view+=7)for(int content=0;content<=9000;content+=113){DataOSUiState.Scroll s=new DataOSUiState.Scroll(view,content);check(s.thumb<=s.view&&s.thumb>=1);check(s.position(0)==0&&s.value(0)==0);check(s.position(s.max)==s.room);if(s.room>0)check(s.value(s.room)==s.max);check(s.value(-10)==0);check(s.value(s.room+20)<=s.max);int last=0;for(int i=0;i<=s.room;i++){int n=s.value(i);check(n>=last&&n<=s.max);last=n;}}
        // Both button rendering and hit handling use this same authorization policy.
        UUID quote=UUID.randomUUID(),sent=UUID.randomUUID();
        DataOSUiState.WalletControls both=new DataOSUiState.WalletControls(true,true,true,true,2500,10000,quote,null);
        check(both.canEdit()&&both.enabled(0,"2,5")&&both.enabled(1,"")&&both.enabled(2,"10"));
        check(!both.enabled(0,"2.501")&&both.enabled(2,"2.501"));
        check(!both.enabled(0,"")&&!both.enabled(2,"0")&&!both.enabled(2,"-1")&&!both.enabled(2,"1.0001"));
        check(!both.enabled(0,"1,2.3")&&!both.enabled(2,"999999999999999999999")&&!both.enabled(-1,"1"));
        DataOSUiState.WalletControls depositOnly=new DataOSUiState.WalletControls(true,true,false,true,0,5000,quote,null);
        check(depositOnly.canEdit()&&depositOnly.enabled(2,"5")&&!depositOnly.enabled(0,"1")&&!depositOnly.enabled(1,""));
        DataOSUiState.WalletControls withdrawOnly=new DataOSUiState.WalletControls(true,true,true,false,5000,0,quote,null);
        check(withdrawOnly.canEdit()&&withdrawOnly.enabled(0,"5")&&withdrawOnly.enabled(1,"")&&!withdrawOnly.enabled(2,"1"));
        DataOSUiState.WalletControls empty=new DataOSUiState.WalletControls(true,true,false,false,0,0,null,null);
        check(empty.owner&&!empty.canEdit()&&empty.blockReason().equals("NO_FUNDS"));
        for(DataOSUiState.WalletControls locked:Arrays.asList(
            new DataOSUiState.WalletControls(false,true,true,true,5000,5000,quote,null),
            new DataOSUiState.WalletControls(true,false,true,true,5000,5000,quote,null),
            new DataOSUiState.WalletControls(true,true,true,true,5000,5000,null,null),
            new DataOSUiState.WalletControls(true,true,true,true,5000,5000,quote,quote))){
            check(!locked.canEdit()&&!locked.enabled(0,"1")&&!locked.enabled(1,"")&&!locked.enabled(2,"1"));
        }
        check(new DataOSUiState.WalletControls(true,true,true,true,5000,5000,quote,sent).enabled(2,"1"));
        check(DataOSUiState.WalletControls.editAmount("1",',',false,false).equals("1."));
        check(DataOSUiState.WalletControls.editAmount("1.",'.',false,false).equals("1."));
        check(DataOSUiState.WalletControls.editAmount("1.",'5',false,false).equals("1.5"));
        check(DataOSUiState.WalletControls.editAmount("1.5",'x',false,false).equals("1.5"));
        check(DataOSUiState.WalletControls.editAmount("1.5",'x',true,false).equals("1."));
        DataOSUiState.CryptoLayout terminal=DataOSUiState.CryptoLayout.TERMINAL,laptop=DataOSUiState.CryptoLayout.LAPTOP;
        check(terminal.height==137&&laptop.height==181);
        check(terminal.transferY==54&&terminal.pagerY==82&&terminal.rowsY==97);
        check(laptop.transferY==98&&laptop.pagerY==126&&laptop.rowsY==141);
        check(terminal.transferY+16<=terminal.resultY&&terminal.resultY+9<=terminal.pagerY);
        check(terminal.pagerY+14<=terminal.rowsY&&terminal.rowsY+4*9<=terminal.height);
        check(DataOSUiState.WalletLayout.LEFT_CARD+DataOSUiState.WalletLayout.CARD_WIDTH<DataOSUiState.WalletLayout.RIGHT_CARD);
        check(DataOSUiState.WalletLayout.RIGHT_CARD+DataOSUiState.WalletLayout.CARD_WIDTH==451);
        check(DataOSUiState.WalletLayout.AMOUNT_X+DataOSUiState.WalletLayout.AMOUNT_W<DataOSUiState.WalletLayout.WITHDRAW_X);
        check(DataOSUiState.WalletLayout.WITHDRAW_X+DataOSUiState.WalletLayout.WITHDRAW_W<DataOSUiState.WalletLayout.ALL_X);
        check(DataOSUiState.WalletLayout.ALL_X+DataOSUiState.WalletLayout.ALL_W<DataOSUiState.WalletLayout.DEPOSIT_X);
        check(DataOSUiState.WalletLayout.DEPOSIT_X+DataOSUiState.WalletLayout.DEPOSIT_W==451);
        check(DataOSUiState.WalletLayout.CRYPTO_TOP>DataOSUiState.WalletLayout.PENALTIES+10);
        check(DataOSUiState.CryptoLayout.FILTER_TOP==389&&DataOSUiState.CryptoLayout.HISTORY_TOP==425);
        check(DataOSUiState.CryptoLayout.PANEL_TOP+terminal.height<DataOSUiState.CryptoLayout.FILTER_TOP);
        check(DataOSUiState.hit(5,54,5,terminal.transferY,130,16)&&!DataOSUiState.hit(5,98,5,terminal.transferY,130,16));
        for(int section=0;section<=5;section++){
            check(DataOSUiState.TaskPreviewLayout.available(section,true,false,false)==(section==1||section==2||section==4));
            check(!DataOSUiState.TaskPreviewLayout.available(section,true,true,false));
            check(!DataOSUiState.TaskPreviewLayout.available(section,true,false,true));
            check(!DataOSUiState.TaskPreviewLayout.available(section,false,false,false));
        }
        for(int h=312;h<=540;h++){
            int top=DataOSUiState.TaskPreviewLayout.top(h),rows=DataOSUiState.TaskPreviewLayout.detailRows(h,true);
            check(rows>=1&&53+rows*13<=top);
            check(top+DataOSUiState.TaskPreviewLayout.HEIGHT<h-27);
        }
        int sx=DataOSUiState.TaskPreviewLayout.SLIDER_X,sw=DataOSUiState.TaskPreviewLayout.SLIDER_WIDTH;
        check(DataOSUiState.TaskPreviewLayout.unitsAt(sx-100,100)==1);
        check(DataOSUiState.TaskPreviewLayout.unitsAt(sx+sw+100,100)==100);
        for(int n=1;n<=100;n++){
            int x=sx+4+(int)Math.round((n-1)*(sw-8)/99.0);
            check(DataOSUiState.TaskPreviewLayout.unitsAt(x,100)==n);
        }
        // Equal primary values preserve a stable secondary ID, including descending sorting.
        List<Integer> nums=new ArrayList<>(Arrays.asList(4,1,5,0,2,3));nums.sort(DataOSUiState.ordered(Comparator.comparingInt((Integer i)->i%2),Comparator.naturalOrder(),false));check(nums.equals(Arrays.asList(0,2,4,1,3,5)));nums.sort(DataOSUiState.ordered(Comparator.comparingInt((Integer i)->i%2),Comparator.naturalOrder(),true));check(nums.equals(Arrays.asList(1,3,5,0,2,4)));
        DataOSUiState.History<UUID> nav=new DataOSUiState.History<>();UUID a=UUID.randomUUID(),b=UUID.randomUUID();nav.push(a);nav.push(b);check(nav.available());check(nav.pop().equals(b));check(nav.pop().equals(a));check(!nav.available());check(nav.pop()==null);for(int i=0;i<40;i++)nav.push(new UUID(0,i));for(int i=39;i>=8;i--)check(nav.pop().equals(new UUID(0,i)));check(!nav.available());
        System.out.println("DataOS UI state: "+checks+" checks passed");
    }
}
