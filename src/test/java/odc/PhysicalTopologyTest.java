package odc;

import java.util.*;
import static odc.PhysicalTopology.Kind;
import static odc.PhysicalTopology.Type;

public final class PhysicalTopologyTest {
    static int checks;
    static void check(boolean yes,String message){checks++;if(!yes)throw new AssertionError(message);}
    static PhysicalTopology.Pos p(int x,int y,int z){return new PhysicalTopology.Pos(x,y,z);}
    static PhysicalTopology.Device d(int id,Type type,PhysicalTopology.Pos p,int cap,UUID parent){return new PhysicalTopology.Device(new UUID(0,id),type,type.name()+id,"Model",p,0,cap,-1,true,parent,0,0);}
    static void put(PhysicalTopology t,PhysicalTopology.Pos p,Kind k,PhysicalTopology.Device... d){t.put(p,new PhysicalTopology.Cell(k,Arrays.asList(d)));}
    public static void main(String[] args){
        // Four cabinet cells are one LAN device, with a single rear-facing WAN port.
        for(int direction=2;direction<6;direction++){
            PhysicalTopology cabinet=new PhysicalTopology();
            PhysicalTopology.Pos base=p(0,0,0);
            PhysicalTopology.Device gw=d(100,Type.TERMINAL,base,1000,null);
            cabinet.put(base,new PhysicalTopology.Cell(Kind.TERMINAL,Collections.singletonList(gw),1<<direction));
            int dx=direction==4?-1:direction==5?1:0,dz=direction==2?-1:direction==3?1:0;
            PhysicalTopology.Pos cable=p(dx,0,dz),source=p(dx*2,0,dz*2),wrong=p(-dx,0,-dz),wrongSource=p(-dx*2,0,-dz*2);
            PhysicalTopology.Device good=d(101,Type.RADIO,source,500,null),bad=d(102,Type.RADIO,wrongSource,500,null);
            put(cabinet,cable,Kind.FIBER);put(cabinet,source,Kind.ANTENNA,good);
            put(cabinet,wrong,Kind.FIBER);put(cabinet,wrongSource,Kind.ANTENNA,bad);
            PhysicalTopology.Pos side=p(dz,0,-dx),upper=p(0,1,0),upperSide=p(dz,1,-dx);
            for(PhysicalTopology.Pos q:Arrays.asList(side,upper,upperSide))cabinet.put(q,new PhysicalTopology.Cell(Kind.CONTROLLER,Collections.emptyList(),0));
            check(cabinet.lanDomain(upperSide).positions.size()==4,"all four cells share LAN");
            check(cabinet.view(upperSide,q->true).devices.size()==2,"one cabinet plus correct antenna");
            check(cabinet.opticalPeers(base,q->true).size()==1&&cabinet.opticalPeers(base,q->true).get(0).device.id.equals(good.id),"only rear WAN direction");
            check(cabinet.opticalPeers(wrongSource,q->true).isEmpty(),"reverse optical discovery rejects wrong side");
            check(cabinet.opticalPeers(source,q->true).size()==1,"reverse optical discovery accepts rear");
            check(cabinet.opticalPeers(base,q->!q.equals(cable)).stream().noneMatch(q->q.verified),"unloaded rear cable not verified");
        }
        for(NetworkEquipment eq:new NetworkEquipment[]{NetworkEquipment.RADIO,NetworkEquipment.SATELLITE,NetworkEquipment.TOWER}){
            check(StationLayout.width(eq)==(eq==NetworkEquipment.TOWER?2:1),"station footprint");
            check(StationLayout.height(eq)==(eq==NetworkEquipment.TOWER?5:2),"station height");
            for(int y=0;y<5;y++)for(int q=0;q<4;q++)for(int side=0;side<6;side++){
                boolean rear=side==3,left=side==4;
                check(StationLayout.port(y,q,rear,left,false)==(y==0&&q==0&&rear),"exclusive power face");
                check(StationLayout.port(y,q,rear,left,true)==(y==0&&q==0&&left),"exclusive fiber face");
            }
        }
        for(int side=2;side<6;side++){
            PhysicalTopology station=new PhysicalTopology();PhysicalTopology.Pos a0=p(0,0,0);
            station.put(a0,new PhysicalTopology.Cell(Kind.ANTENNA,Collections.singletonList(d(200,Type.TOWER,a0,10000,null)),1<<side));
            for(int s=2;s<6;s++){
                int dx=s==4?-1:s==5?1:0,dz=s==2?-1:s==3?1:0;
                PhysicalTopology.Pos cable=p(dx,0,dz),g0=p(dx*2,0,dz*2);
                put(station,cable,Kind.FIBER);put(station,g0,Kind.TERMINAL,d(201+s,Type.TERMINAL,g0,1000,null));
            }
            check(station.opticalPeers(a0,x->true).size()==1,"only one antenna optical face");
        }
        PhysicalTopology t=new PhysicalTopology();PhysicalTopology.Pos ga=p(0,0,0),gb=p(6,0,0),a=p(3,0,2),r=p(0,0,-2),r2=p(6,0,-2);
        PhysicalTopology.Device g1=d(1,Type.TERMINAL,ga,1000,null),g2=d(2,Type.TERMINAL,gb,1000,null),ant=d(3,Type.RADIO,a,500,null);
        put(t,ga,Kind.TERMINAL,g1);put(t,gb,Kind.TERMINAL,g2);put(t,a,Kind.ANTENNA,ant);
        put(t,p(0,0,-1),Kind.DATA);put(t,p(6,0,-1),Kind.DATA);put(t,r,Kind.RACK);put(t,r2,Kind.RACK);
        for(int x=0;x<=6;x++)put(t,p(x,0,1),Kind.FIBER);
        PhysicalTopology.View v=t.view(ga,x->true);check(v.devices.size()==2,"empty rack invisible");check(v.links.size()==1&&v.links.get(0).type==PhysicalTopology.LinkType.FIBER,"automatic fiber");check(!v.devices.containsKey(g2.id),"shared fiber doesn't join LAN");check(t.view(gb,x->true).devices.containsKey(ant.id),"one antenna id shared");check(t.lanDomain(ga)!=t.lanDomain(gb),"separate LANs");
        PhysicalTopology.Device sw=d(4,Type.SWITCH,r,2000,null),srv=d(5,Type.SERVER,r,2500,sw.id);PhysicalTopology.Domain before=t.lanDomain(ga);long revision=t.revision();
        put(t,r,Kind.RACK,sw);v=t.view(ga,x->true);check(v.devices.size()==3&&v.links.size()==1,"switch detected without auto uplink");check(before==t.lanDomain(ga)&&t.revision()==revision,"metadata doesn't invalidate graph");
        put(t,r,Kind.RACK,sw,srv);v=t.view(ga,x->true);check(v.devices.size()==4&&v.links.size()==2,"patch discovered");check(v.links.stream().anyMatch(l->l.type==PhysicalTopology.LinkType.PATCH&&l.from.equals(sw.id)&&l.to.equals(srv.id)),"actual switch parent");
        v=t.view(ga,x->!x.equals(p(2,0,1)));check(v.links.stream().anyMatch(l->l.type==PhysicalTopology.LinkType.FIBER&&!l.verified),"unloaded fiber known but unverified");check(v.devices.get(ant.id).device.capacityMbps==500,"capacity retained");
        v=t.view(ga,x->!x.equals(r));check(!v.complete&&!v.devices.get(srv.id).available&&!v.devices.get(srv.id).loaded,"unloaded rack retained");check(!v.verifiedLanPositions.contains(r),"unverified rack not reachable");check(v.devices.get(srv.id).usedMbps==-1,"no stale utilization");check(v.links.stream().anyMatch(l->l.type==PhysicalTopology.LinkType.PATCH&&!l.verified),"unloaded patch retained");
        v=t.view(ga,x->true);check(v.devices.get(srv.id).available,"reload same UUID");
        for(int x=1;x<6;x++)put(t,p(x,0,0),Kind.DATA);v=t.view(ga,x->true);check(v.devices.size()==5&&v.links.size()==3,"LAN merge deduplicates antenna but keeps both fiber links");check(t.lanDomain(ga)==t.lanDomain(gb),"shared graph object");check(v.devices.get(ant.id).device.capacityMbps==500,"no multiplication of antenna capacity");
        t.put(p(3,0,0),null);check(t.lanDomain(ga)!=t.lanDomain(gb),"LAN split");check(t.view(ga,x->true).devices.containsKey(ant.id),"antenna survives split");
        t.put(p(2,0,1),null);check(!t.view(ga,x->true).devices.containsKey(ant.id),"fiber cut removes link");check(t.view(gb,x->true).devices.containsKey(ant.id),"other LAN unchanged");
        put(t,p(2,0,1),Kind.FIBER);check(t.view(ga,x->true).devices.containsKey(ant.id),"fiber restored same UUID");
        put(t,r,Kind.RACK,sw);check(!t.view(ga,x->true).devices.containsKey(srv.id),"unpatched server invisible");
        put(t,r,Kind.RACK,sw,srv);PhysicalTopology.Pos duplicate=p(0,0,-3);PhysicalTopology.Device copy=d(5,Type.SERVER,duplicate,2500,sw.id);put(t,duplicate,Kind.RACK,copy);v=t.view(ga,x->true);check(v.ambiguousIds.contains(srv.id)&&!v.devices.containsKey(srv.id),"duplicate UUID cannot become two devices");t.put(duplicate,null);
        // Replacing a controller at another position must rediscover the same physical server UUID.
        PhysicalTopology moved=new PhysicalTopology();
        PhysicalTopology.Pos oldController=p(0,0,0),rackPos=p(2,0,0),newController=p(0,0,2);
        PhysicalTopology.Device movedSwitch=d(500,Type.SWITCH,rackPos,2000,null);
        PhysicalTopology.Device movedServer=d(501,Type.SERVER,rackPos,2500,movedSwitch.id);
        put(moved,oldController,Kind.CONTROLLER);put(moved,p(1,0,0),Kind.DATA);put(moved,rackPos,Kind.RACK,movedSwitch,movedServer);
        check(moved.view(oldController,x->true).devices.containsKey(movedServer.id),"original controller discovers server");
        moved.put(oldController,null);
        put(moved,newController,Kind.CONTROLLER);put(moved,p(1,0,2),Kind.DATA);put(moved,p(2,0,2),Kind.DATA);
        put(moved,p(2,0,1),Kind.DATA);
        check(moved.view(newController,x->true).devices.containsKey(movedServer.id),"moved controller rediscovers the same server UUID");
        PhysicalTopology.Pos secondController=p(0,0,3);
        put(moved,secondController,Kind.CONTROLLER);put(moved,p(1,0,3),Kind.DATA);put(moved,p(2,0,3),Kind.DATA);
        check(moved.view(secondController,x->true).devices.containsKey(movedServer.id),"two controllers share one LAN without duplicating servers");
        PhysicalTopology.Pos independentController=p(10,0,0),independentRack=p(12,0,0);
        PhysicalTopology.Device independentSwitch=d(502,Type.SWITCH,independentRack,2000,null);
        PhysicalTopology.Device independentServer=d(503,Type.SERVER,independentRack,2500,independentSwitch.id);
        put(moved,independentController,Kind.CONTROLLER);put(moved,p(11,0,0),Kind.DATA);
        put(moved,independentRack,Kind.RACK,independentSwitch,independentServer);
        PhysicalTopology.View independentView=moved.view(independentController,x->true);
        check(independentView.devices.containsKey(independentServer.id)&&!independentView.devices.containsKey(movedServer.id),
            "independent controller sees only its own LAN servers");

        // Fiber endpoints cannot be used as bridges between fiber runs.
        PhysicalTopology u=new PhysicalTopology();PhysicalTopology.Pos g=p(0,0,0),gNext=p(2,0,0),antenna=p(4,0,0);put(u,g,Kind.TERMINAL,d(10,Type.TERMINAL,g,1000,null));put(u,p(1,0,0),Kind.FIBER);put(u,gNext,Kind.TERMINAL,d(11,Type.TERMINAL,gNext,1000,null));put(u,p(3,0,0),Kind.FIBER);put(u,antenna,Kind.ANTENNA,d(12,Type.TOWER,antenna,10000,null));
        check(u.view(g,x->true).devices.size()==1,"gateway not fiber transit");check(u.view(gNext,x->true).devices.size()==2,"tower supported by schema");
        // Reverse optical discovery must include both terminals, but must not merge their LANs.
        List<PhysicalTopology.Peer> peers=t.opticalPeers(a,x->true);
        check(peers.size()==2&&peers.stream().allMatch(q->q.verified),"reverse peers on separate LANs");
        check(t.opticalPeers(a,x->!x.equals(p(2,0,1))).stream().filter(q->q.verified).count()==1,"reverse peer verification per branch");
        check(t.opticalPeers(a,x->false).stream().noneMatch(q->q.verified||q.loaded),"unloaded optical peers retained only");
        check(u.opticalPeers(antenna,x->true).size()==1,"tower only direct optical peers");
        check(t.opticalPeers(r,x->true).isEmpty(),"rack cannot act as optical endpoint");
        for(NetworkEquipment e:NetworkEquipment.values()){check(NetworkEquipment.byId(e.id)==e&&NetworkEquipment.byId("odc:"+e.id)==e,"catalog id lookup");check(e.watts()>0&&e.mbps()>0,"positive equipment ratings");}
        check(NetworkEquipment.RADIO.mbps()==500&&NetworkEquipment.SATELLITE.mbps()==2000&&NetworkEquipment.TOWER.mbps()==10000,"source ratings");
        check(NetworkEquipment.TERMINAL_1.mbps()==1000&&NetworkEquipment.TERMINAL_2.mbps()==10000&&NetworkEquipment.TERMINAL_3.mbps()==100000,"terminal ratings");
        check(NetworkEquipment.byId("invalid")==null,"unknown model");
        // Restore persisted cells without live chunks: identity and membership retained, no live capacity claim.
        PhysicalTopology restored=new PhysicalTopology();for(Map.Entry<PhysicalTopology.Pos,PhysicalTopology.Cell> e:t.cells().entrySet())restored.put(e.getKey(),e.getValue());
        check(restored.view(ga,x->false).devices.keySet().equals(t.view(ga,x->true).devices.keySet()),"saved index membership");check(restored.view(ga,x->false).devices.values().stream().noneMatch(s->s.available),"no live availability after restore");
        // Random line cut/reconnect compares graph to independent expected connectivity.
        Random rng=new Random(6131);PhysicalTopology line=new PhysicalTopology();int n=512;boolean[] present=new boolean[n];for(int i=0;i<n;i++){present[i]=true;put(line,p(i,5,0),Kind.DATA);}
        for(int k=0;k<2000;k++){int i=rng.nextInt(n);present[i]=!present[i];if(present[i])put(line,p(i,5,0),Kind.DATA);else line.put(p(i,5,0),null);int start=rng.nextInt(n);PhysicalTopology.Domain actual=line.lanDomain(p(start,5,0));if(!present[start]){check(actual==null,"absent cell");continue;}int low=start,high=start;while(low>0&&present[low-1])low--;while(high+1<n&&present[high+1])high++;check(actual!=null&&actual.positions.size()==high-low+1,"exact line component");for(int j=low;j<=high;j++)check(actual.positions.contains(p(j,5,0)),"component member");}
        System.out.println("PhysicalTopologyTest PASS: "+checks+" checks");
    }
}
