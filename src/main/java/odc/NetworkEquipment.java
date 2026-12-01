package odc;
/** Central nominal equipment catalogue. Speeds are decimal Mbps, not allocated WAN. */
public enum NetworkEquipment {
 RADIO("radio_station",PhysicalTopology.Type.RADIO),
 SATELLITE("satellite_station",PhysicalTopology.Type.SATELLITE),
 TOWER("telecom_tower",PhysicalTopology.Type.TOWER),
 TERMINAL_1("network_terminal",PhysicalTopology.Type.TERMINAL),
 TERMINAL_2("network_terminal_t2",PhysicalTopology.Type.TERMINAL),
 TERMINAL_3("network_terminal_t3",PhysicalTopology.Type.TERMINAL);
 public final String id; public final PhysicalTopology.Type type;
 NetworkEquipment(String id,PhysicalTopology.Type type){this.id=id;this.type=type;}
 public int mbps(){return Infrastructure.current().network(this).mbps;}
 public int watts(){return Infrastructure.current().network(this).watts;}
 static int dataosWatts(){return Infrastructure.current().dataosWatts;}
 public boolean terminal(){return type==PhysicalTopology.Type.TERMINAL;}
 public static NetworkEquipment byId(String id){for(NetworkEquipment e:values())if(e.id.equals(id)||("odc:"+e.id).equals(id))return e;return null;}
}
