package odc;
public final class CryptoInteractionRulesTest {
    private static int checks;
    private static void check(boolean b){checks++;if(!b)throw new AssertionError("Crypto interaction "+checks);}
    public static void main(String[] args){
        for(int mask=0;mask<64;mask++){
            boolean sneak=(mask&1)!=0,main=(mask&2)!=0,alive=(mask&4)!=0,spectator=(mask&8)!=0,empty=(mask&16)!=0,key=(mask&32)!=0;
            check(CryptoInteractionRules.handles(sneak,main,alive,spectator,empty,key)==(sneak&&main&&alive&&!spectator&&(empty||key)));
        }
        check(CryptoInteractionRules.action(false,true,false)==CryptoInteractionRules.Action.INSERT);
        check(CryptoInteractionRules.action(true,false,true)==CryptoInteractionRules.Action.EXTRACT);
        check(CryptoInteractionRules.action(false,true,true)==CryptoInteractionRules.Action.OCCUPIED);
        check(CryptoInteractionRules.action(true,false,false)==CryptoInteractionRules.Action.EMPTY);
        check(CryptoInteractionRules.action(false,false,false)==CryptoInteractionRules.Action.PASS);
        check(CryptoInteractionRules.action(false,false,true)==CryptoInteractionRules.Action.PASS);
        for(int i=-1;i<=8;i++)check(CryptoInteractionRules.walletAction(i)==(i==0||i==3||i==4));
        System.out.println("PASS CryptoInteractionRules: "+checks+" checks");
    }
}
