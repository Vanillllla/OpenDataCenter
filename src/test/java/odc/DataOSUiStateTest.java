package odc;

import java.util.*;

/** Offline regression checks for shared DataOS controls and network query serialization. */
public final class DataOSUiStateTest {
    private static int checks;
    private static void check(boolean v){checks++;if(!v)throw new AssertionError("DataOS UI check "+checks);}
    public static void main(String[] args){
        for(int w:new int[]{160,320,474,640,1024,1920,2560})for(int h:new int[]{120,180,240,264,360,480,720,1080}){
            DataOSUiState.WindowLayout l=new DataOSUiState.WindowLayout(w,h,474);
            float widthLimit=Math.min(1f,(w-12)/474f);
            float oldScale=Math.min(widthLimit,(h-12)/264f),taskScale=Math.min(widthLimit,(h-12)/384f);
            check(l.height>=312&&l.height<=540&&l.scale>0&&l.scale<=1);
            check(Math.abs(l.scale-(oldScale+taskScale)*.5f)<1e-6f);
            check(l.scale>=taskScale-1e-6f&&l.scale<=oldScale+1e-6f);
            check(474*l.scale<=w-12+.01&&l.height*l.scale<=h-12+.01);
            check(l.originX>=0&&l.originY>=0&&l.originX+474*l.scale<=w+.01&&l.originY+l.height*l.scale<=h+.01);
            check(DataOSUiState.TaskLayout.rows(l.height)>=6);
            check(DataOSUiState.TaskLayout.ROW_TOP+DataOSUiState.TaskLayout.rows(l.height)*16<=l.height-96);
            // The window calculation has no tab argument: switching all eight
            // sections (and resizing or reopening) must use the same geometry.
            for(int tab=0;tab<8;tab++){
                DataOSUiState.WindowLayout other=new DataOSUiState.WindowLayout(w,h,474);
                check(other.scale==l.scale&&other.height==l.height&&other.originX==l.originX&&other.originY==l.originY);
            }
        }
        for(int section=0;section<6;section++){
            int count=0;
            for(int type=0;type<38;type++)if(DataOSUiState.TaskLayout.typeInSection(section,type))count++;
            check(count==((section==0||section==5)?38:section==1?9:section==4?17:12));
            check(!DataOSUiState.TaskLayout.typeInSection(section,-1)&&!DataOSUiState.TaskLayout.typeInSection(section,38));
        }
        check(DataOSUiState.TaskLayout.matches(9,1,-1,0));
        check(DataOSUiState.TaskLayout.matches(9,1,9,1));
        check(!DataOSUiState.TaskLayout.matches(9,1,10,1));
        check(!DataOSUiState.TaskLayout.matches(9,1,9,2));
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
        // Equal primary values preserve a stable secondary ID, including descending sorting.
        List<Integer> nums=new ArrayList<>(Arrays.asList(4,1,5,0,2,3));nums.sort(DataOSUiState.ordered(Comparator.comparingInt((Integer i)->i%2),Comparator.naturalOrder(),false));check(nums.equals(Arrays.asList(0,2,4,1,3,5)));nums.sort(DataOSUiState.ordered(Comparator.comparingInt((Integer i)->i%2),Comparator.naturalOrder(),true));check(nums.equals(Arrays.asList(1,3,5,0,2,4)));
        DataOSUiState.History<UUID> nav=new DataOSUiState.History<>();UUID a=UUID.randomUUID(),b=UUID.randomUUID();nav.push(a);nav.push(b);check(nav.available());check(nav.pop().equals(b));check(nav.pop().equals(a));check(!nav.available());check(nav.pop()==null);for(int i=0;i<40;i++)nav.push(new UUID(0,i));for(int i=39;i>=8;i--)check(nav.pop().equals(new UUID(0,i)));check(!nav.available());
        System.out.println("DataOS UI state: "+checks+" checks passed");
    }
}
