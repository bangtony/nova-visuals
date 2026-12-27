package nova.visuals;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.regex.Pattern;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Which gear on an auction is worth a look: the enchantments that it needs, those that nobody wants, and the highest price. */
final class AuctionFilter extends Panel {
    static final int ARMOR=0,SWORD=1,MACE=2,TOOL=3,POTION=4;
    /** The name in the window, the name in the game, and how servers write their own ones. */
    private record Mark(String name,String key,Pattern words) {
        Mark(String name,String key) { this(name,key,null); }
        static Mark own(String name,String words) { return new Mark(name,null,Pattern.compile("(?iu)(?<!\\p{L})(?:"+words+")")); }
    }
    private static final Mark UNBREAKING=new Mark("Unbreaking","unbreaking"),MENDING=new Mark("Mending","mending"),
            EXPERIENCED=Mark.own("Experienced","опытн|досвідчен|experienced"),VAMPIRISM=Mark.own("Vampirism","вампир|vampir"),
            OXIDATION=Mark.own("Oxidation","окислен|окиснен|oxidation"),POISON=Mark.own("Poison","яд(?!\\p{L})|отрута|poison"),
            DETECTION=Mark.own("Detection","детекц|обнаруж|виявлен|detection");
    private static final Mark[][] MARKS={
            {new Mark("Protection","protection"),UNBREAKING,MENDING,new Mark("Thorns","thorns"),new Mark("Feather Falling","feather_falling"),
                    new Mark("Depth Strider","depth_strider"),new Mark("Projectile Prot.","projectile_protection"),new Mark("Blast Prot.","blast_protection"),
                    new Mark("Fire Prot.","fire_protection"),new Mark("Respiration","respiration"),new Mark("Aqua Affinity","aqua_affinity"),new Mark("Soul Speed","soul_speed")},
            {new Mark("Sharpness","sharpness"),UNBREAKING,new Mark("Fire Aspect","fire_aspect"),new Mark("Knockback","knockback"),new Mark("Looting","looting"),MENDING,
                    new Mark("Smite","smite"),new Mark("Bane of Arthr.","bane_of_arthropods"),new Mark("Sweeping Edge","sweeping_edge"),EXPERIENCED,VAMPIRISM,OXIDATION,POISON,DETECTION},
            {new Mark("Density","density"),new Mark("Breach","breach"),new Mark("Wind Burst","wind_burst"),new Mark("Sharpness","sharpness"),UNBREAKING,MENDING,
                    new Mark("Smite","smite"),new Mark("Bane of Arthr.","bane_of_arthropods"),new Mark("Fire Aspect","fire_aspect"),new Mark("Looting","looting"),
                    new Mark("Knockback","knockback"),new Mark("Sweeping Edge","sweeping_edge"),VAMPIRISM,Mark.own("Corkscrew","штопор|corkscrew"),
                    Mark.own("Stupor","ступор|оглушен|stupor"),Mark.own("Power","мощь|мощн|міць|power"),EXPERIENCED,OXIDATION,POISON,DETECTION},
            {new Mark("Efficiency","efficiency"),new Mark("Fortune","fortune"),new Mark("Silk Touch","silk_touch"),UNBREAKING,MENDING,Mark.own("Bulldozer","бульдоз|bulldoz"),
                    Mark.own("Magnet","магнит|магніт|magnet"),Mark.own("Smelting","авто.?плав|плавильн|smelting"),EXPERIENCED,DETECTION},
            {new Mark("Healing","instant_health"),new Mark("Regeneration","regeneration"),new Mark("Strength","strength"),new Mark("Speed","speed"),
                    new Mark("Fire Resistance","fire_resistance"),new Mark("Resistance","resistance"),new Mark("Invisibility","invisibility"),new Mark("Night Vision","night_vision"),
                    new Mark("Slow Falling","slow_falling"),new Mark("Weakness","weakness"),new Mark("Slowness","slowness"),new Mark("Poison","poison")}};
    /** 1 is needed, 2 is not wanted. */
    private static final String[] INITIAL={"1112","1112","01","11","1"};
    private static final int KINDS=MARKS.length;

    private final Choice kind=add(new Choice("kind",names("Armor","Sword","Mace","Tools","Potions"),
            icons(MenuIcon.ARMOR,MenuIcon.SWORDS,MenuIcon.MACE,MenuIcon.HAMMER,MenuIcon.POTION),ARMOR));
    private final Choice use=add(new Choice("use",names("Show any","Only with these"),icons(MenuIcon.EYE,MenuIcon.FILTER),1));
    private final Marks marks=add(only(()->use.value==1,new Marks("marks")));
    private final Text most=add(only(()->use.value==1,new Text("most","Max price",MenuIcon.PRICE_TAG,"","Any price",12)));

    // The two rows around the marks show the values of one kind. All kinds are kept here.
    private final byte[][] states=new byte[KINDS][];
    private final int[] uses=new int[KINDS];
    private final String[] prices=new String[KINDS];
    private int shown=-1;

    AuctionFilter() {
        super("auction_filter","Auction Filter",MenuIcon.FILTER,
                "Choose which enchantments gear on the auction needs and which you do not want. Auction Helper leaves out the rest.",
                "auction filter enchant gear armor sword mace pickaxe bulldozer potion price аукцион фильтр фільтр броня меч булава кирка бульдозер зелье чари зачарування цена");
        initial();
    }
    private void initial() {
        for (int k=0;k<KINDS;k++) {
            states[k]=new byte[MARKS[k].length];
            for (int i=0;i<INITIAL[k].length();i++) states[k][i]=(byte)(INITIAL[k].charAt(i)-'0');
            uses[k]=1;
            prices[k]="";
        }
        shown=-1;
        turn();
    }
    /** Puts the values of the chosen kind into the rows of the window. */
    private void turn() {
        if (shown==kind.value) return;
        shown=kind.value;
        use.value=uses[shown];
        most.value=prices[shown];
        var labels=new String[MARKS[shown].length];
        for (int i=0;i<labels.length;i++) labels[i]=MARKS[shown][i].name;
        marks.show(labels,states[shown]);
        layout();
    }
    private void keep() {
        if (shown<0) return;
        uses[shown]=use.value;
        prices[shown]=most.value;
    }
    @Override void changed() {
        if (shown==kind.value) keep();
        else turn();
        Panels.AUCTION_HELPER.refresh();
    }
    @Override void switched() { Panels.AUCTION_HELPER.refresh(); }
    @Override void restored() { initial(); }
    @Override void loaded(Properties p) {
        initial();
        for (int k=0;k<KINDS;k++) {
            String read=p.getProperty(id+".marks"+k,"");
            for (int i=0;i<states[k].length && i<read.length();i++) states[k][i]=(byte)Math.clamp(read.charAt(i)-'0',0,2);
            uses[k]=number(p,id+".use"+k,1,0,1);
            String price=p.getProperty(id+".most"+k,"");
            prices[k]=price.length()>most.max?"":price;
        }
        shown=-1;
        turn();
    }
    @Override void saved(Properties p) {
        keep();
        for (int k=0;k<KINDS;k++) {
            var out=new StringBuilder();
            for (byte state:states[k]) out.append((char)('0'+state));
            p.setProperty(id+".marks"+k,out.toString());
            p.setProperty(id+".use"+k,Integer.toString(uses[k]));
            p.setProperty(id+".most"+k,prices[k]);
        }
    }

    // ---- The lots ----
    private static int kind(ItemStack stack) {
        if (stack.is(Items.MACE)) return MACE;
        if (stack.is(ItemTags.SWORDS)) return SWORD;
        if (stack.is(ItemTags.PICKAXES) || stack.is(ItemTags.AXES) || stack.is(ItemTags.SHOVELS) || stack.is(ItemTags.HOES)) return TOOL;
        if (stack.has(DataComponents.POTION_CONTENTS)) return POTION;
        var worn=stack.get(DataComponents.EQUIPPABLE);
        return worn!=null && worn.slot().isArmor() && stack.isDamageableItem()?ARMOR:-1;
    }
    /** Everything that is not gear passes. */
    boolean passes(ItemStack stack,long price) {
        keep();
        int kind=kind(stack);
        if (kind<0 || uses[kind]==0) return true;
        double most=limit(prices[kind]);
        if (most>0 && price>most) return false;
        var on=new ArrayList<String>();
        if (kind==POTION) stack.get(DataComponents.POTION_CONTENTS).getAllEffects().forEach(effect->effect.getEffect().unwrapKey().ifPresent(key->on.add(key.identifier().getPath())));
        for (var type:List.of(DataComponents.ENCHANTMENTS,DataComponents.STORED_ENCHANTMENTS)) {
            var enchants=stack.get(type);
            if (enchants!=null) for (var one:enchants.keySet()) one.unwrapKey().ifPresent(key->on.add(key.identifier().getPath()));
        }
        var words=new StringBuilder();
        var lore=stack.get(DataComponents.LORE);
        if (lore!=null) for (var line:lore.lines()) words.append(line.getString()).append('\n');
        return passes(kind,on,words);
    }
    private boolean passes(int kind,List<String> on,CharSequence words) {
        for (int i=0;i<states[kind].length;i++) {
            if (states[kind][i]==0) continue;
            var mark=MARKS[kind][i];
            boolean has=mark.key!=null && on.contains(mark.key) || mark.words!=null && mark.words.matcher(words).find();
            if (has!=(states[kind][i]==1)) return false;
        }
        return true;
    }
    /** 250000, 250k and 1.5m are all right. 0 without a limit. */
    static double limit(String text) {
        if (text.isBlank()) return 0;
        long price=Auction.price("price "+text,true);
        return Math.max(0,price);
    }

    // ---- The window ----
    private static final class Samples {
        static final Item[][] ITEMS={{Items.NETHERITE_CHESTPLATE,Items.DIAMOND_CHESTPLATE,Items.NETHERITE_HELMET,Items.DIAMOND_BOOTS},
                {Items.NETHERITE_SWORD,Items.DIAMOND_SWORD,Items.NETHERITE_SWORD,Items.IRON_SWORD},{Items.MACE,Items.MACE,Items.MACE,Items.MACE},
                {Items.NETHERITE_PICKAXE,Items.DIAMOND_PICKAXE,Items.NETHERITE_SHOVEL,Items.DIAMOND_AXE},{Items.POTION,Items.SPLASH_POTION,Items.POTION,Items.LINGERING_POTION}};
        /** The marks of each, by their numbers. */
        static final int[][][] HAS={{{0,1,2},{0,1,3},{0,1,2,9},{4,1}},{{0,1,2},{0,1,2,3},{0,1,2,4},{6,1}},{{1,4},{0,5},{1,0,2},{4,5}},
                {{0,1,3},{0,2,3},{0,1,4},{0,3}},{{0,1},{2,3},{0},{11,10}}};
        static final long[] PRICE={182000,96000,240000,18500};
    }
    private static final int CARD=164,HIGH=168;
    private final ItemStack[] gear=new ItemStack[4];
    private final HudItems items=new HudItems(4);
    private final float[] good=new float[4];
    private int sample=-1;
    private long last;
    private final Quads pen=new Quads();
    /** Four lots. Only those that pass stay bright. */
    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        if (!HudText.ready()) return;
        keep();
        long now=System.nanoTime();
        double dt=Math.clamp((now-last)*1e-9,0.,.1);
        last=now;
        int k=kind.value;
        if (sample!=k) {
            sample=k;
            items.clear();
            for (int i=0;i<4;i++) gear[i]=new ItemStack(Samples.ITEMS[k][i]);
        }
        boolean light=style.light();
        int accent=HudTag.accent(style),ink=HudPaint.ink(light),dim=HudPaint.dim(light),stop=HudPaint.warning(light);
        var pose=g.pose();
        double most=limit(prices[k]);
        for (int i=0;i<4;i++) {
            var on=new ArrayList<String>();
            var words=new StringBuilder();
            for (int mark:Samples.HAS[k][i]) {
                on.add(MARKS[k][mark].key);
                words.append(MARKS[k][mark].name).append('\n');
            }
            boolean cheap=most<=0 || Samples.PRICE[i]<=most,fine=uses[k]==0 || cheap && passes(k,on,words);
            good[i]=HudText.toward(good[i],fine,dt,.22,.22);
            float t=HudText.smooth(good[i]);
            double seen=opacity*(.42+.58*t);
            pose.pushMatrix();
            float zoom=.95f+.05f*t;
            pose.translate(44+CARD*.5f+i*(W-CARD)/3f,Menu.STAGE_Y+STAGE_H*.5f).scale(zoom,zoom).translate(-CARD*.5f,-HIGH*.5f);
            g.nextStratum();
            TrackerGlass.sheet(pose,CARD,HIGH,20,opacity*(.6+.4*t),light);
            g.nextStratum();
            pen.clear();
            for (int n=0;n<Samples.HAS[k][i].length;n++) {
                int mark=Samples.HAS[k][i][n];
                String name=Lang.of(MARKS[k][mark].name);
                int state=uses[k]==0?0:states[k][mark];
                HudText.put(pen,name,18,64+n*20,14.5f*Math.min(1,(CARD-30)/HudText.width(name,14.5f)),Quads.fade(state==1?accent:state==2?stop:dim,1));
            }
            HudText.bar(pen,18,CARD-18,HIGH-34,1.6f,Quads.fade(ink,.14));
            HudText.put(pen,Auction.text(Samples.PRICE[i]),18,HIGH-17,17,Quads.fade(cheap?ink:stop,1));
            HudText.draw(g,pen.shape(),0,0,CARD,HIGH,seen);
            HudText.icons(g,new IconLayer.Icon[]{HudText.icon(fine?MenuIcon.CHECK:MenuIcon.CROSS,CARD-28,30,22,fine?accent:stop)},0,0,CARD,HIGH,opacity);
            Slots.item(g,items,i,gear[i],16,14,2,seen);
            pose.popMatrix();
        }
    }
    private static final int W=MiniWorld.W-24;
    @Override void previewClosed() {
        items.clear();
        sample=-1;
    }
    @Override void closed() { previewClosed(); }
}
