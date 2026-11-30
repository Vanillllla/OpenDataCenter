package odc;

import java.io.IOException;
import java.util.*;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import static odc.EconomyStore.*;
import odc.EconomyStore.Currency;

/** Read-only snapshot and server-issued, one-use withdrawal authorization. */
final class FinanceView {
    private FinanceView(){}
    static int legacyDisplayBalance(EntityPlayer player){
        if(!(player instanceof EntityPlayerMP)||player.world.isRemote)return 0;
        try{return PanelMenu.cap(EconomyAccess.bank((EntityPlayerMP)player).nc);}
        catch(IOException e){throw new IllegalStateException("Bank unavailable",e);}
    }
    static List<NBTTagCompound> snapshot(PanelMenu m,TaskData data,NBTTagCompound out){
        List<NBTTagCompound> rows=new ArrayList<>();
        out.setBoolean("FinanceAvailable",false);out.setLong("Balance0",0);out.setLong("Balance1",0);
        out.setBoolean("CanWithdraw",false);
        out.setString("FinanceResult",m.financeResult);
        out.setInteger("FinanceCoin",m.financeCoin);out.setInteger("FinanceKind",m.financeKind);
        if(!(m.player instanceof EntityPlayerMP)||!m.canOperate(m.player))return rows;
        EntityPlayerMP player=(EntityPlayerMP)m.player;
        try{
            Account bank=EconomyAccess.bank(player);out.setLong("PersonalNC",bank.nc);
            UUID center=data.financialCenter((Tiles.Computer)m.tile);
            if(!Objects.equals(center,m.financeQuotedCenter)){m.financeQuotedCenter=center;m.financeNonce=UUID.randomUUID();}
            if(center==null)return rows;
            EconomyStore store=data.finance().store;
            Account account=store.account(center);
            if(account==null)return rows;
            out.setBoolean("FinanceAvailable",true);
            out.setLong("Balance0",account.nc);out.setLong("Balance1",account.kc);
            out.setLong("Debt",account.debt);
            out.setLong("Income0",account.ncIn);out.setLong("Income1",account.kcIn);
            out.setLong("Expense0",account.ncOut);out.setLong("Expense1",account.kcOut);
            boolean owner=player.getUniqueID().equals(account.owner);
            out.setBoolean("CanWithdraw",owner);
            if(owner)out.setUniqueId("FinanceNonce",m.financeNonce);
            long penalties=0;
            for(int offset=0;offset<HISTORY_LIMIT;offset+=128){
                List<History> page=store.history(center,offset,128);
                for(History h:page){
                    Operation o=h.operation;
                    if(o.kind==Kind.PENALTY&&h.receipt.ok())penalties=EventJournal.saturate(penalties,o.amount);
                    if(m.financeCoin>=0&&o.currency.ordinal()!=m.financeCoin||m.financeKind>=0&&o.kind.ordinal()!=m.financeKind)continue;
                    NBTTagCompound row=new NBTTagCompound();
                    row.setUniqueId("Key",h.receipt.id);
                    row.setInteger("Currency",o.currency.ordinal());
                    row.setLong("Amount",center.equals(o.from)?-o.amount:o.amount);
                    row.setLong("Last",o.time);row.setString("Kind",o.kind.name());
                    row.setString("Status",h.receipt.status.name());
                    row.setString("Message",o.kind.name()+" / "+h.receipt.status.name());
                    row.setString("Actor",o.actor);
                    if(o.from!=null)row.setUniqueId("From",o.from);
                    if(o.to!=null)row.setUniqueId("To",o.to);
                    if(o.task!=null)row.setUniqueId("Task",o.task);
                    rows.add(row);
                }
                if(page.size()<128)break;
            }
            out.setLong("RecentPenalties",penalties);
            return rows;
        }catch(IOException e){throw new IllegalStateException("Finance snapshot unavailable",e);}
    }
    static boolean action(PanelMenu m,TaskData data,UUID nonce,int action,int value,String text){
        if(m.tab!=6||m.type!=0||!m.canOperate(m.player)||!(m.player instanceof EntityPlayerMP))return false;
        if(action==21){if(value< -1||value>=Currency.values().length)return false;m.financeCoin=value;m.scrollRow=0;return true;}
        if(action==22){if(value< -1||value>=Kind.values().length)return false;m.financeKind=value;m.scrollRow=0;return true;}
        if(action!=20||value<0||value>1)return false;
        EntityPlayerMP player=(EntityPlayerMP)m.player;
        if(!m.financeNonce.equals(nonce)){m.financeResult="STALE";return false;}
        // Consume the request token before attempting anything; another request needs a fresh snapshot.
        m.financeNonce=UUID.randomUUID();
        UUID center=data.financialCenter((Tiles.Computer)m.tile);
        if(center==null||!center.equals(m.financeQuotedCenter)){m.financeResult="UNAVAILABLE";return false;}
        try{
            EconomyStore store=data.finance().store;
            Account account=store.account(center);
            if(account==null||!player.getUniqueID().equals(account.owner)){m.financeResult="DENIED";return false;}
            long amount;
            try{amount=value==1?account.nc:EconomyStore.amount(text);}
            catch(IllegalArgumentException|ArithmeticException invalid){m.financeResult="INVALID";return false;}
            if(amount<=0){m.financeResult="INVALID";return false;}
            EconomyAccess.bank(player); // resolve/import the authenticated player's own bank only
            Receipt result=store.withdraw(center,player.getGameProfile().getName(),player.getUniqueID(),nonce,amount,data.ticks);
            m.financeResult=result.status.name();
            if(result.ok())data.record(account.owner,ClusterScheduler.key((Tiles.Computer)m.tile),null,EventJournal.Level.INFO,EventJournal.Category.FINANCE,EventJournal.Target.NONE,"bank_transfer","NCoin transferred to personal account",0,-amount);
            return result.ok();
        }catch(IOException e){throw new IllegalStateException("Withdrawal durability uncertain; recover journal before retry",e);}
    }
}
