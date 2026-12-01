package odc;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.Map;
import com.google.gson.JsonElement;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.event.FMLServerStartingEvent;

/** Trusted operator commands. All monetary changes use the existing durable ledger. */
final class EconomyCommands {
    private EconomyCommands(){}
    static void register(FMLServerStartingEvent e){
        e.registerServerCommand(new Grant(false));
        e.registerServerCommand(new Grant(true));
        e.registerServerCommand(new Status());
    }
    private static void line(ICommandSender sender,String text){sender.sendMessage(new TextComponentString(text));}
    private static String decimal(BigDecimal value){return value.stripTrailingZeros().toPlainString();}
    private static String coins(long value){return EconomyStore.formatNC(value);}
    private static String remaining(long until,long now){
        long ticks=Math.max(0,until-now);
        return ticks+" ticks ("+decimal(BigDecimal.valueOf(ticks).movePointLeft(3))+" MC hours)";
    }
    private static final class Grant extends CommandBase {
        private final boolean crypto;
        Grant(boolean crypto){this.crypto=crypto;}
        @Override public String getName(){return crypto?"odc_givekc":"odc_givenc";}
        @Override public String getUsage(ICommandSender sender){return "/"+getName()+" <amount> [player]";}
        @Override public int getRequiredPermissionLevel(){return 2;}
        @Override public List<String> getTabCompletions(MinecraftServer server,ICommandSender sender,String[] args,BlockPos pos){
            return args.length==2?getListOfStringsMatchingLastWord(args,server.getOnlinePlayerNames()):Collections.emptyList();
        }
        @Override public void execute(MinecraftServer server,ICommandSender sender,String[] args)throws CommandException{
            if(args.length<1||args.length>2)throw new WrongUsageException(getUsage(sender));
            EntityPlayerMP player=args.length==2?getPlayer(server,sender,args[1]):getCommandSenderAsPlayer(sender);
            final long value;
            try{value=EconomyStore.amount(args[0]);}
            catch(IllegalArgumentException|ArithmeticException ex){throw new CommandException("Use a positive decimal amount with at most three fractional digits.");}
            if(value<=0)throw new CommandException("Amount must be positive.");
            try{
                EconomyStore store=EconomyAccess.get(player.world);
                EconomyStore.Account account=crypto?CryptoKeyAccess.authenticateTrusted(store,player.getHeldItemMainhand()):EconomyAccess.bank(player);
                if(account==null)throw new CommandException("Recipient must hold an activated Crypto Key from this world in the main hand.");
                EconomyStore.Currency currency=crypto?EconomyStore.Currency.KRIPTOCOIN:EconomyStore.Currency.NCOIN;
                EconomyStore.Receipt receipt=store.postSystem(EconomyStore.Operation.credit(
                    "admin:grant:"+UUID.randomUUID(),EconomyStore.Kind.CORRECTION_CREDIT,currency,value,
                    account.id,"admin:"+sender.getName(),server.getWorld(0).getTotalWorldTime(),null));
                if(!receipt.ok())throw new CommandException("Economy credit rejected: "+receipt.status);
                String unit=crypto?" KC":" NC";
                long balance=store.account(account.id).balance(currency);
                boolean crypto=currency==EconomyStore.Currency.KRIPTOCOIN;
                String message="ODC: credited "+(crypto?EconomyStore.format(value):coins(value))+unit+
                    " to "+player.getName()+"; balance "+(crypto?EconomyStore.format(balance):coins(balance))+unit;
                notifyCommandListener(sender,this,message);
                // The ledger also records actor, receipt and amount. No task Score is minted.
            }catch(IOException|IllegalStateException ex){
                System.err.println("[ODC] Administrative credit failed: "+ex);
                throw new CommandException("Economy unavailable; check the server log and transaction history before retrying.");
            }
        }
    }
    private static final class Status extends CommandBase {
        @Override public String getName(){return "odc_economy";}
        @Override public String getUsage(ICommandSender sender){return "/odc_economy [config]";}
        @Override public int getRequiredPermissionLevel(){return 2;}
        @Override public List<String> getTabCompletions(MinecraftServer server,ICommandSender sender,String[] args,BlockPos pos){
            return args.length==1?getListOfStringsMatchingLastWord(args,"config"):Collections.emptyList();
        }
        @Override public void execute(MinecraftServer server,ICommandSender sender,String[] args)throws CommandException{
            if(args.length>1||args.length==1&&!"config".equals(args[0]))throw new WrongUsageException(getUsage(sender));
            World world=server.getWorld(0);
            try{
                EconomyStore store=EconomyAccess.get(world);
                BalanceCatalog catalog=BalanceCatalog.current();
                BalanceEconomy b=catalog.economy;
                long now=world.getTotalWorldTime(),score=store.totalScore();
                long step=b.inflationScoreStep*EconomyStore.SCORE_SCALE;
                BigDecimal inflation=OdnsRules.inflation(score,b.inflationScoreStep,b.inflationPercent,b.maxInflationPercent);
                line(sender,"ODC economy | profile "+catalog.data.profileId+" | world tick "+now+" | accounts "+store.accountCount());
                line(sender,"Score: "+decimal(BigDecimal.valueOf(score,5))+"; next step in "+decimal(BigDecimal.valueOf(step-score%step,5))+" Score");
                line(sender,"ODNS inflation: "+decimal(inflation.subtract(BigDecimal.ONE).movePointRight(2))+"%; base x"+decimal(b.multiplier)+"; effective x"+decimal(OdnsMarket.worldMultiplier(store))+" (before discounts)");
                line(sender,"Inflation rule: +"+decimal(b.inflationPercent)+"% per "+b.inflationScoreStep+" Score, cap +"+decimal(b.maxInflationPercent)+"%; assembly fee "+coins(b.assemblyFee)+" NC (configured)");
                OdnsRules.Promotions p=OdnsMarket.promotions(world);
                line(sender,"Category discount: "+(p.category.isEmpty()?"none":p.category+" -"+p.categoryPercent+"%, ends in "+remaining(p.categoryUntil,now)));
                line(sender,"Special discount: "+(p.special.isEmpty()?"none":p.special+" -"+p.specialPercent+"%, ends in "+remaining(p.specialUntil,now)));
                line(sender,"Next special: "+(b.promotions.random?remaining(p.nextSpecial,now):"disabled"));
                ExchangeMarket.State market=store.market();
                long clock=ExchangeMarket.clock(world.getWorldTime());
                line(sender,"Exchange: "+(market==null?"not initialized":coins(market.rate)+" NC/KC; trend "+market.trend+"; period "+market.period+"; "+(market.ready(clock,b.exchange)?"ready":"catching up")+"; last clock "+market.last+"; next rate in "+remaining(market.next,clock)+"; trend ends in "+remaining(market.trendEnd,clock)));
                line(sender,"Exchange configured range "+coins(b.exchange.min)+".."+coins(b.exchange.max)+" NC/KC; rate interval "+b.exchange.interval+" ticks; min trade "+EconomyStore.format(ExchangeMarket.MIN_TRADE_KC)+" KC; fee "+b.exchange.feePercent+"%");
                line(sender,"Income: "+decimal(b.ncoinPerScoreMilli.movePointLeft(3))+" NC/Score; mining x"+b.miningFactor+" / "+b.miningInterval/1000+" s; services x"+b.serviceFactor+" / "+b.serviceInterval/1000+" s; Score x"+b.scoreFactor);
                line(sender,"Contracts: "+b.contracts.offersPerPlayer+" offers/player, refresh "+b.contracts.refreshSeconds+" s, expiry "+b.contracts.expiresMin+".."+b.contracts.expiresMax+" min; service notice "+b.serviceNotice/1000+" s; penalty periods "+b.servicePenaltyPeriods);
                if(args.length==1){
                    for(Map.Entry<String,JsonElement> file:catalog.data.snapshot().getAsJsonObject("catalog").entrySet()){
                        String name=file.getKey();
                        if(!name.startsWith("economy/")||name.equals("economy/prices.json")||name.equals("economy/prebuilt_servers.json"))continue;
                        line(sender,name);
                        for(JsonElement row:file.getValue().getAsJsonArray())line(sender,row.toString());
                    }
                }
            }catch(IOException|IllegalStateException ex){
                System.err.println("[ODC] Economy diagnostics failed: "+ex);
                throw new CommandException("Economy diagnostics unavailable; check the server log.");
            }
        }
    }
}
