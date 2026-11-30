package odc;

/** Pure admission policy shared by Forge activation and regression tests. */
final class CryptoInteractionRules {
    enum Action { PASS, INSERT, EXTRACT, EMPTY, OCCUPIED }
    static boolean handles(boolean sneaking,boolean mainHand,boolean alive,boolean spectator,boolean empty,boolean key){
        return sneaking&&mainHand&&alive&&!spectator&&(empty||key);
    }
    static Action action(boolean empty,boolean key,boolean occupied){
        if(key)return occupied?Action.OCCUPIED:Action.INSERT;
        if(empty)return occupied?Action.EXTRACT:Action.EMPTY;
        return Action.PASS;
    }
    static boolean walletAction(int action){return action==0||action==3||action==4;}
}
