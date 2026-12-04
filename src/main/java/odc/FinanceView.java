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
        out.setBoolean("FinanceAvailable",false);out.setBoolean("FinanceOwner",false);out.setLong("Balance0",0);out.setLong("Balance1",0);
        out.setBoolean("CanWithdraw",false);out.setBoolean("CanDepositNC",false);out.setLong("AvailableNC",0);
        out.setLong("PersonalNC",0);out.removeTag("FinanceNonceMost");out.removeTag("FinanceNonceLeast");
        out.setString("FinanceResult",m.financeResult);
        out.setInteger("FinanceCoin",m.financeCoin);out.setInteger("FinanceKind",m.financeKind);
        if(!(m.player instanceof EntityPlayerMP)||!m.canUseWallet(m.player)){m.invalidateFinance();return rows;}
        EntityPlayerMP player=(EntityPlayerMP)m.player;
        try{
            Account bank=EconomyAccess.bank(player);out.setLong("PersonalNC",bank.nc);
            UUID center=data.financialCenter((Tiles.Computer)m.tile);
            if(center==null){m.invalidateFinance();return rows;}
            EconomyStore store=data.finance().store;
            Account account=store.account(center);
            if(account==null){m.invalidateFinance();return rows;}
            out.setBoolean("FinanceAvailable",true);
            out.setLong("Balance0",account.nc-account.debt);out.setLong("Balance1",account.kc);
            out.setLong("Debt",account.debt);
            out.setLong("Income0",account.ncIn);out.setLong("Income1",account.kcIn);
            out.setLong("Expense0",account.ncOut);out.setLong("Expense1",account.kcOut);
            boolean owner=true; // A validated live terminal is shared until password protection is introduced.
            out.setBoolean("FinanceOwner",owner);
            long available=account.withdrawable(Currency.NCOIN);
            out.setLong("AvailableNC",available);
            out.setBoolean("CanWithdraw",owner&&available>0);
            out.setBoolean("CanDepositNC",owner&&bank.nc>0);
            if(owner&&(available>0||bank.nc>0)){
                if(!Objects.equals(center,m.financeQuotedCenter)){m.financeQuotedCenter=center;m.financeNonce=UUID.randomUUID();}
                out.setUniqueId("FinanceNonce",m.financeNonce);
            }else m.invalidateFinance();
            long penalties=0;
            for(int offset=0;offset<HISTORY_LIMIT;offset+=128){
                List<History> page=store.history(center,offset,128);
                for(History h:page){
                    Operation o=h.operation;
                    if(o.kind==Kind.PENALTY&&h.receipt.ok())penalties=EventJournal.saturate(penalties,o.amount);
                    int filterKind=(o.kind==Kind.SHARED_BANK_DEPOSIT?Kind.BANK_DEPOSIT:o.kind).ordinal();
                    if(m.financeCoin>=0&&o.currency.ordinal()!=m.financeCoin||m.financeKind>=0&&filterKind!=m.financeKind)continue;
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
        }catch(IOException|IllegalStateException e){
            m.invalidateFinance();rows.clear();out.setBoolean("FinanceAvailable",false);out.setBoolean("FinanceOwner",false);
            out.setBoolean("CanWithdraw",false);out.setBoolean("CanDepositNC",false);
            out.removeTag("FinanceNonceMost");out.removeTag("FinanceNonceLeast");out.setLong("AvailableNC",0);
            out.setString("FinanceResult","ERROR");return rows;
        }
    }
    static boolean action(PanelMenu m,TaskData data,UUID nonce,int action,int value,String text){
        if(!m.canUseWallet(m.player)||!(m.player instanceof EntityPlayerMP)){m.invalidateFinance();return false;}
        if(action==21){if(value< -1||value>=Currency.values().length)return false;m.financeCoin=value;m.scrollRow=0;return true;}
        if(action==22){if(value< -1||value>=Kind.SHARED_BANK_DEPOSIT.ordinal())return false;m.financeKind=value;m.scrollRow=0;return true;}
        if(action!=20&&action!=23||action==20&&(value<0||value>1)||action==23&&value!=0)return false;
        EntityPlayerMP player=(EntityPlayerMP)m.player;
        if(m.financeQuotedCenter==null||!m.financeNonce.equals(nonce)){
            // Explicitly reissue authorization after rejection so the client never waits
            // indefinitely on a consumed/stale token. Never retry a money operation here.
            m.invalidateFinance();m.financeResult="STALE";return false;
        }
        // Consume the request token before attempting anything; another request needs a fresh snapshot.
        m.financeNonce=UUID.randomUUID();
        try{
            UUID center=data.financialCenter((Tiles.Computer)m.tile);
            if(center==null||!center.equals(m.financeQuotedCenter)){m.invalidateFinance();m.financeResult="UNAVAILABLE";return false;}
            EconomyStore store=data.finance().store;
            Account account=store.account(center);
            if(account==null||account.type!=Type.DATA_CENTER){m.financeResult="DENIED";return false;}
            if(action==23){
                long amount;
                try{amount=DataOSUiState.WalletControls.amount(text);}
                catch(IllegalArgumentException|ArithmeticException invalid){m.financeResult="INVALID";return false;}
                if(amount<=0){m.financeResult="INVALID";return false;}
                Account bank=EconomyAccess.bank(player);
                if(amount>bank.nc){m.financeResult="INSUFFICIENT";return false;}
                Receipt result=store.depositFromBankShared(center,player.getGameProfile().getName(),player.getUniqueID(),nonce,amount,data.ticks);
                m.financeResult=result.status.name();
                if(result.ok())try{data.record(EventJournal.SHARED_SCOPE,ClusterScheduler.key((Tiles.Computer)m.tile),null,EventJournal.Level.INFO,EventJournal.Category.FINANCE,EventJournal.Target.NONE,"bank_deposit","NCoin transferred from personal account to data center",0,amount);}
                catch(RuntimeException eventFailure){System.err.println("[ODC] Bank deposit committed but notification failed: "+eventFailure.getClass().getSimpleName());}
                return result.ok();
            }
            long amount;
            try{amount=value==1?account.withdrawable(Currency.NCOIN):DataOSUiState.WalletControls.amount(text);}
            catch(IllegalArgumentException|ArithmeticException invalid){m.financeResult="INVALID";return false;}
            if(amount<=0){m.financeResult=value==1?"INSUFFICIENT":"INVALID";return false;}
            if(amount>account.withdrawable(Currency.NCOIN)){m.financeResult="INSUFFICIENT";return false;}
            EconomyAccess.bank(player); // resolve/import the authenticated player's own bank only
            Receipt result=store.withdrawShared(center,player.getGameProfile().getName(),player.getUniqueID(),nonce,amount,data.ticks);
            m.financeResult=result.status.name();
            if(result.ok())try{data.record(EventJournal.SHARED_SCOPE,ClusterScheduler.key((Tiles.Computer)m.tile),null,EventJournal.Level.INFO,EventJournal.Category.FINANCE,EventJournal.Target.NONE,"bank_transfer","NCoin transferred to personal account",0,-amount);}
            catch(RuntimeException eventFailure){System.err.println("[ODC] Withdrawal committed but notification failed: "+eventFailure.getClass().getSimpleName());}
            return result.ok();
        }catch(IOException|IllegalStateException e){m.invalidateFinance();m.financeResult="ERROR";return false;}
    }
}
