package nova.visuals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Reads the prices that a server writes below the items of an auction or a shop. Main thread. */
final class Auction {
    record Lot(Slot slot,ItemStack stack,long price) {
        double unit() { return price/(double)Math.max(1,stack.getCount()); }
    }
    static final int POPULAR=0,AVERAGE=1,LOWEST=2;

    private Auction() {}

    // ---- One line ----
    private static final String SIGN="(?:[$₽€¤⛃⛁Ⓡ₴₸]|монет\\p{L}*|coins?(?!\\p{L}))",
            AMOUNT="(\\d{1,3}(?:[ ,.'\u2019\u00a0\u202f]\\d{3})+(?!\\d)|\\d+(?:[.,]\\d+)?)(?!\\d)(?:\\s*(кк|kk|млрд|млн|тыс|тис|mln|k|к|m|м|b|t)(?!\\p{L}))?";
    private static final Pattern WORD=Pattern.compile("(?iu)цена|ціна|стоимость|вартість|стоит|коштує|купить за|купити за|выкуп|викуп|price|cost|buy now|buy it now|buyout"
                    +"|(?:starting|current|top|highest) bid(?!\\p{L})|(?<!\\p{L})(?:prix|preis|precio|cena)(?!\\p{L})"),
            // Money that is not a price.
            OTHER=Pattern.compile("(?iu)баланс|balance|worth|value|налог|податок|комисси|комісі|заработано|зароблено|(?<!\\p{L})(?:tax|fee|earned)(?!\\p{L})"),
            EACH=Pattern.compile("(?iu)за шт|/\\s*шт|за ед(?!\\p{L})|за 1 (?!\\d)|за один|за единицу|за одиницю|per item|per piece|per unit|(?<!\\p{L})each(?!\\p{L})"),
            ASIDE=Pattern.compile("[(\\[][^()\\[\\]]*[)\\]]"),
            NUMBER=Pattern.compile("(?iu)"+AMOUNT),
            BEHIND=Pattern.compile("(?iu)"+SIGN+"\\s*"+AMOUNT),
            BEFORE=Pattern.compile("(?iu)(?<![\\p{L}\\d])"+AMOUNT+"\\s*"+SIGN);
    private static final String SMALL="ᴀʙᴄᴅᴇꜰғɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡʏᴢ",LARGE="abcdeffghijklmnopqrstuvwyz";
    /** The same words in letters that everybody can compare: no small capitals and no marks of colors. */
    static String plain(String line) {
        StringBuilder out=null;
        for (int i=0;i<line.length();i++) {
            char c=line.charAt(i);
            int at=c<0x80?-1:SMALL.indexOf(c),digit=c<0x80?-1:Character.digit(c,10);
            char other=at>=0?LARGE.charAt(at):digit>=0?(char)('0'+digit):c;
            boolean color=c=='\u00a7' && i+1<line.length();
            if (out==null && (other!=c || color)) out=new StringBuilder(line.length()).append(line,0,i);
            if (color) i++;
            else if (out!=null) out.append(other);
        }
        return out==null?line:out.toString();
    }
    /** The price in a line, or -1. With strict only a line that names it with a word. */
    static long price(String line,boolean strict) {
        String all=plain(line);
        // "Price: 5000 (78 each)" tells both. Only the first one is the price.
        var aside=ASIDE.matcher(all);
        if (EACH.matcher(all).find()) all=aside.replaceAll(part->EACH.matcher(part.group()).find()?" ":java.util.regex.Matcher.quoteReplacement(part.group()));
        return EACH.matcher(all).find()?-1:whole(amount(all,strict));
    }
    /** The price of one piece in a line that names only this one, or -1. */
    private static double each(String line) {
        String all=plain(line);
        var each=EACH.matcher(all);
        if (!each.find()) return -1;
        // The number of "for 1 piece" is no price.
        return Math.max(amount(each.replaceAll(" "),true),amount(each.replaceAll(" "),false));
    }
    private static double amount(String line,boolean strict) {
        if (line.length()>120) return -1;
        java.util.regex.Matcher number;
        if (strict) {
            var word=WORD.matcher(line);
            number=NUMBER.matcher(line);
            if (!word.find() || !number.find(word.end())) return -1;
        } else {
            if (OTHER.matcher(line).find()) return -1;
            var behind=BEHIND.matcher(line);
            number=BEFORE.matcher(line);
            boolean first=behind.find();
            if (!number.find()) {
                if (!first) return -1;
                number=behind;
            } else if (first && behind.start()<number.start()) number=behind;
        }
        String digits=number.group(1),unit=number.group(2);
        double value;
        if (digits.matches("\\d{1,3}(?:[ ,.'\u2019\u00a0\u202f]\\d{3})+") && !(unit!=null && digits.matches("\\d+[.,]\\d{3}"))) value=Double.parseDouble(digits.replaceAll("\\D",""));
        else value=Double.parseDouble(digits.replace(',','.'));
        if (unit!=null) value*=switch (unit.toLowerCase(Locale.ROOT)) {
            case "k","к","тыс","тис" -> 1e3;
            case "млрд","b" -> 1e9;
            case "t" -> 1e12;
            default -> 1e6;
        };
        return value;
    }
    private static long whole(double value) { return value>=1 && value<1e15?Math.round(value):-1; }
    static long price(ItemStack stack) {
        var lore=stack.get(DataComponents.LORE);
        if (lore==null || lore.lines().isEmpty()) return -1;
        for (int round=0;round<2;round++) for (var line:lore.lines()) {
            long price=price(line.getString(),round==0);
            if (price>0) return price;
        }
        for (var line:lore.lines()) {
            long price=whole(each(line.getString())*stack.getCount());
            if (price>0) return price;
        }
        return -1;
    }

    // ---- One window ----
    private static AbstractContainerScreen<?> screen;
    private static ItemStack[] seen={};
    private static List<Lot> lots=List.of();
    private static long changed;
    /** Everything with a price in the opened thing. The same list until an item in it is another one. */
    static List<Lot> lots(AbstractContainerScreen<?> on) {
        var player=Minecraft.getInstance().player;
        if (player==null || on.getMenu()==player.inventoryMenu) return List.of();
        var slots=on.getMenu().slots;
        boolean same=screen==on && seen.length==slots.size();
        for (int i=0;same && i<seen.length;i++) same=seen[i]==slots.get(i).getItem();
        if (same) return lots;
        screen=on;
        changed=System.nanoTime();
        seen=new ItemStack[slots.size()];
        var found=new ArrayList<Lot>();
        for (int i=0;i<seen.length;i++) {
            var slot=slots.get(i);
            var stack=seen[i]=slot.getItem();
            if (stack.isEmpty() || Slots.own(slot)) continue;
            long price=price(stack);
            if (price>0) found.add(new Lot(slot,stack,price));
        }
        return lots=List.copyOf(found);
    }
    /** The seconds in which nothing in the window has changed. */
    static double calm() { return (System.nanoTime()-changed)*1e-9; }
    static void forget() {
        screen=null;
        seen=new ItemStack[0];
        lots=List.of();
    }

    // ---- Many prices ----
    /** One price out of many. Those that are far away from the others do not count. 0 without any. */
    static double choose(double[] prices,int mode) {
        if (prices.length==0) return 0;
        var sorted=prices.clone();
        Arrays.sort(sorted);
        double middle=sorted[sorted.length/2];
        int from=0,to=sorted.length;
        while (from<to-1 && sorted[from]<middle/4) from++;
        while (to>from+1 && sorted[to-1]>middle*4) to--;
        if (mode==LOWEST) return sorted[from];
        if (mode==AVERAGE) {
            double sum=0;
            for (int i=from;i<to;i++) sum+=sorted[i];
            return sum/(to-from);
        }
        // The most lots within three percent of each other. The cheaper group wins.
        int best=0,at=from;
        for (int i=from;i<to;i++) {
            int n=0;
            while (i+n<to && sorted[i+n]<=sorted[i]*1.03) n++;
            if (n>best) {
                best=n;
                at=i;
            }
        }
        return sorted[at+(best-1)/2];
    }

    /** 12 480, 1.25M. */
    static String text(double price) {
        if (price>=1e9) return number(price/1e9)+"B";
        if (price>=1e6) return number(price/1e6)+"M";
        if (price<10 && price!=Math.rint(price)) return number(price);
        String digits=Long.toString(Math.round(price));
        var out=new StringBuilder();
        for (int i=0;i<digits.length();i++) {
            if (i>0 && (digits.length()-i)%3==0) out.append(' ');
            out.append(digits.charAt(i));
        }
        return out.toString();
    }
    private static String number(double value) {
        String text=String.format(Locale.ROOT,value<100?"%.2f":"%.1f",value);
        while (text.endsWith("0")) text=text.substring(0,text.length()-1);
        return text.endsWith(".")?text.substring(0,text.length()-1):text;
    }
    /** The words of a search command. {item} is the name as the player reads it. */
    static String search(String command,ItemStack stack) {
        String name=stack.getHoverName().getString().replaceAll("[^\\p{L}\\p{N} '-]"," ").replaceAll("\\s+"," ").strip();
        return command.replace("{item}",name);
    }
}
