package nova.visuals;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

/** What servers write: prices, delays, names. No window and no world are needed. */
public final class ServerTextTest {
    private static void price(long wanted,String line,boolean strict) {
        long got=Auction.price(line,strict);
        if (got!=wanted) throw new AssertionError(line+": "+got+" instead of "+wanted);
    }
    private static void wait(double wanted,String line) {
        double got=SlotTimer.seconds(line);
        if (Math.abs(got-wanted)>1e-6) throw new AssertionError(line+": "+got+" instead of "+wanted);
    }
    private static void name(String wanted,String line,NameMask.Pair... pairs) {
        String got=NameMask.mask(line,new NameMask.Names(List.of(pairs)));
        if (!got.equals(wanted)) throw new AssertionError(line+": "+got+" instead of "+wanted);
    }
    private static void near(double wanted,double got) {
        if (Math.abs(got-wanted)>1e-6) throw new AssertionError(got+" instead of "+wanted);
    }
    public static void main(String[] args) {
        price(1250000,"Цена: 1,250,000$",true);
        price(1250000,"Цена: $1 250 000",true);
        price(1250000,"▶ Ціна: 1.250.000 монет",true);
        price(1200000,"Price: 1.2M",true);
        price(12000,"Стоимость: 12к",true);
        price(12500000,"Цена 12.5кк",true);
        price(1500,"Price: 1.500k coins",true);
        price(999,"Buy now: 999 coins",true);
        price(5,"Цена: 4.99",true);
        price(3500,"$3,500",false);
        price(3500,"3500 монет",false);
        price(-1,"$3,500",true);
        price(-1,"Цена за шт: 120$",true);
        price(-1,"Seller: Player_12",true);
        price(-1,"Истекает: 12ч 30м",false);
        price(-1,"Цена: договорная",true);
        // As the servers and the plugins for auctions write them.
        price(250000,"$ Цена: $250,000",true);                                  // FunTime
        price(1250000,"Цена: 1 250 000¤",true);                                 // HolyWorld
        price(5000,"╔ Цена: 5000¤ (78 за шт.)",true);                           // FMAuctions
        price(2500,"▪ ᴘʀɪᴄᴇ: 2,500 (39.06 per item)",true);                     // PlayerAuctions
        price(2500,"▪ ᴄᴜʀʀᴇɴᴛ ʙɪᴅ: 2,500",true);
        price(1200,"☆ Price: 1200$",true);                                      // zAuctionHouse
        price(1250000,"Buy it now: 1,250,000 coins",true);                      // SkyBlock
        price(500,"Starting bid: 500 coins",true);
        price(9900,"$ 9.9k",false);                                             // DonutSMP
        price(1500000000L,"$1.5B",false);
        price(1000000000000L,"$ 1t",false);
        price(1200,"▶ $1200",false);
        price(-1,"Worth: $1.2K",false);
        price(1200,"ᴘʀɪᴄᴇ: ꑝ1,200",true);
        price(1000,"Цена: 1000монет",true);
        price(1000,"Цена: \u00a761000",true);
        price(1250000,"Купить за 1 250 000$",true);
        price(1500,"Цена: $1,500.00",true);
        price(1500,"Prix : 1.500,00 €",true);
        price(3500,"3500$, x64",false);
        price(100,"x64 $100",false);
        price(-1,"Ваш баланс: $5,000",false);
        price(-1,"Highest bidder: Player_12",true);
        price(-1,"$ 78 за штуку",false);
        price(-1,"Price: low to high",true);
        near(250000,AuctionFilter.limit("250k"));
        near(1500000,AuctionFilter.limit("1.5m"));
        near(0,AuctionFilter.limit(""));
        near(0,AuctionFilter.limit("abc"));
        near(100,Auction.choose(new double[]{100,101,99,100,250,1},Auction.POPULAR));
        near(99,Auction.choose(new double[]{100,101,99,100,250,1},Auction.LOWEST));
        near(130,Auction.choose(new double[]{100,101,99,100,250,1},Auction.AVERAGE));
        near(0,Auction.choose(new double[0],Auction.POPULAR));
        near(7,Auction.choose(new double[]{7},Auction.POPULAR));
        if (!Auction.text(1250).equals("1 250") || !Auction.text(12480000).equals("12.48M") || !Auction.text(2.5).equals("2.5") || !Auction.text(3e9).equals("3B")) throw new AssertionError("text");

        wait(12,"Подождите 12 сек. перед использованием");
        wait(5,"ᴘʟᴇᴀsᴇ ᴡᴀɪᴛ 5 sᴇᴄᴏɴᴅs");
        wait(95,"Wait 1 min 35 sec");
        wait(95,"Предмет будет доступен через 1:35");
        wait(7.5,"Зачекайте ще 7.5 с");
        wait(65,"Кулдаун: 1м 5с");
        wait(3600,"Cooldown 1h");
        wait(-1,"Player: see you in 12 sec");
        wait(-1,"Осталось 3 игрока");
        wait(-1,"Подождите немного");
        wait(-1,"Рестарт через 5 часов");

        var own=new NameMask.Pair("bangtony","Nova");
        name("Nova: hi, NOVA_bangtony","bangtony: hi, NOVA_bangtony",own);
        name("Nova Nova.","BangTony bangtony.",own);
        name("Tokens: 999, x","Tokens: 1 234 567, x",new NameMask.Pair("Tokens: #","Tokens: 999"));
        name("Anarchy-1","Anarchy-204",new NameMask.Pair("Anarchy-#","Anarchy-1"));
        name("KING Nova","[VIP] bangtony",new NameMask.Pair("[VIP] bangtony","KING",9),own);
        name("[VIP] Somebody","[VIP] Somebody",new NameMask.Pair("[VIP] bangtony","KING",9),own);
        var many=new NameMask.Pair[300];
        for (int i=0;i<many.length;i++) many[i]=new NameMask.Pair("User_"+i,"Player "+i);
        name("Player 7 hit Player 299 and User_300","User_7 hit user_299 and User_300",many);
        // Colors stay, and a text without a name stays the same object.
        var names=new NameMask.Names(List.of(own));
        var plain=Component.literal("nothing here");
        if (NameMask.mask(plain,names)!=plain) throw new AssertionError("A new object");
        var cut=NameMask.mask(Component.literal("bang").withStyle(ChatFormatting.RED).append(Component.literal("tony!").withStyle(ChatFormatting.BLUE)),names);
        if (!cut.getString().equals("Nova!")) throw new AssertionError(cut.getString());
        System.out.println("PASS");
        System.exit(0);
    }
}
