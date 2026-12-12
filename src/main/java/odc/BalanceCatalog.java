package odc;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Fully validated snapshot, published through one volatile reference per session. */
final class BalanceCatalog {
    // Effective 0.7.5.11 defaults, for saved data that predates balance hashes.
    static final String LEGACY_CHECKSUM="899f5009c272bc916973fd974fa03f7de48b50aeaf04535d89dfdbb05ab4c5b4";
    final BalanceData data;
    final Part.Catalog parts;
    final Infrastructure infrastructure;
    final RepairCatalog repair;
    final Workload.Catalog workloads;
    final BalanceEconomy economy;
    final List<String> warnings;

    BalanceCatalog(BalanceData data){
        this.data=data;
        parts=new Part.Catalog(data);
        infrastructure=new Infrastructure(data);
        repair=new RepairCatalog(data,parts);
        workloads=new Workload.Catalog(data);
        economy=new BalanceEconomy(data,workloads);
        List<String> messages=new ArrayList<>();
        for(Part board:parts.models())if(board.kind==Part.Kind.BOARD){
            if(parts.models().stream().noneMatch(p->ServerSpec.compatible(ServerSpec.CPU,p,board)))
                messages.add("hardware/motherboards.json#odc:"+board.id+".socket: no compatible processor");
            if(parts.models().stream().noneMatch(p->ServerSpec.compatible(ServerSpec.RAM,p,board)))
                messages.add("hardware/motherboards.json#odc:"+board.id+".memoryType: no compatible memory");
        }
        warnings=Collections.unmodifiableList(messages);
    }

    private static class BuiltIn {static final BalanceCatalog CATALOG=new BalanceCatalog(BalanceData.defaults());}
    private static volatile BalanceCatalog server,remote;
    static BalanceCatalog defaults(){return BuiltIn.CATALOG;}
    static BalanceCatalog current(){
        // A running integrated server supplies both local sides. Remote clients have
        // no local server, and a dedicated server never reads a network catalog.
        BalanceCatalog local=server;
        if(local!=null)return local;
        BalanceCatalog client=remote;
        return client==null?defaults():client;
    }
    static void activateServer(BalanceCatalog catalog){server=catalog;}
    static void activateRemote(BalanceCatalog catalog){remote=catalog;}
    static boolean runningServer(){return server!=null;}
}
