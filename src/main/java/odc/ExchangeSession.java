package odc;

import java.util.UUID;
import java.util.Objects;

/** In-memory, single-use offer; owned by exactly one LaptopMenu. */
final class ExchangeSession {
    static final class Quote {
        final UUID token,session,player,bank,wallet,revision;
        final boolean buy;
        final long kc,nc,rate,period,gross,fee;
        final int feePercent;
        Quote(UUID session,UUID player,UUID bank,UUID wallet,UUID revision,boolean buy,long kc,long rate,long period){
            this(session,player,bank,wallet,revision,buy,kc,rate,period,0);
        }
        Quote(UUID session,UUID player,UUID bank,UUID wallet,UUID revision,boolean buy,long kc,long rate,long period,int feePercent){
            this.token=UUID.randomUUID();this.session=session;this.player=player;this.bank=bank;this.wallet=wallet;this.revision=revision;this.buy=buy;this.kc=kc;this.rate=rate;this.period=period;
            this.feePercent=feePercent;gross=ExchangeMarket.tradeCost(kc,rate);
            fee=ExchangeMarket.fee(gross,feePercent);nc=ExchangeMarket.net(buy,gross,feePercent);
        }
    }
    private UUID openedRevision;
    private Quote quote;
    void open(UUID revision){close();openedRevision=Objects.requireNonNull(revision);}
    void close(){openedRevision=null;quote=null;}
    boolean isOpenFor(UUID revision){return openedRevision!=null&&openedRevision.equals(revision);}
    void invalidate(){quote=null;}
    Quote issue(UUID session,UUID player,UUID bank,UUID wallet,UUID revision,boolean buy,long kc,long rate,long period){
        return issue(session,player,bank,wallet,revision,buy,kc,rate,period,0);
    }
    Quote issue(UUID session,UUID player,UUID bank,UUID wallet,UUID revision,boolean buy,long kc,long rate,long period,int feePercent){
        invalidate();if(!isOpenFor(revision))throw new IllegalStateException("Exchange is closed");
        quote=new Quote(session,player,bank,wallet,revision,buy,kc,rate,period,feePercent);return quote;
    }
    Quote consume(UUID token,UUID session,UUID player,UUID bank,UUID wallet,UUID revision,long rate,long period){
        Quote q=quote;if(!isOpenFor(revision)||q==null||!q.token.equals(token))return null;
        quote=null;
        if(!q.session.equals(session)||!q.player.equals(player)||!q.bank.equals(bank)||!q.wallet.equals(wallet)||!Objects.equals(q.revision,revision)||q.rate!=rate||q.period!=period)return null;
        return q;
    }
}
