package nova.visuals;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Search state lives only as long as the menu. All times are render-clock nanoseconds. */
final class MenuSearch {
    static final int WIDTH=Menu.SIDE-20, HEADER=76, TOP=220, HEIGHT=Menu.STUDIO_Y-TOP-16;
    /** The list on the page, and the part of a row that a result fills. */
    static final int LEFT=10, ROW_X=15;
    private static final int ROW_W=Menu.LINK_W;
    /** The second page of the Studio and its effects, then the third page. */
    static final int KILLS=Studio.CAPES+2,KILL=KILLS+1,EMOTES=KILL+6,GRAFFITI=EMOTES+1;
    /** In the Studio 0 is the Studio itself, and a cosmetic has its number there plus one. */
    record Hit(int page,int index,String name,String keywords) {
        Hit { keywords=normalize(keywords); }
        boolean configs() { return page==Menu.HOME && index==Menu.CONFIGS; }
        boolean world() { return page==Menu.VISUALS; }
        /** Shown as a card of its own and opened by growing into the Studio. */
        boolean studio() { return page==Menu.STUDIO; }
        MenuIcon icon() { return index==0?MenuIcon.STUDIO:index==GRAFFITI?MenuIcon.BUCKET:index==EMOTES?MenuIcon.EMOTE:index>=KILL?KillStudio.ICONS[index-KILL]:index==KILLS?MenuIcon.SWORDS:Studio.ICONS[index-1]; }
        /** The page of the Studio with it. */
        int studioPage() { return index>=EMOTES?KillStudio.Pages.EMOTES:index>=KILLS?KillStudio.Pages.KILLS:KillStudio.Pages.COSMETICS; }
        /** Its window there, or null. */
        TrackerDialog.Widget window() { return index==0 || index==KILLS || index==EMOTES?null:index==GRAFFITI?TrackerDialog.Widget.GRAFFITI:index>=KILL?KillStudio.WIDGETS[index-KILL]:Studio.WIDGETS[index-1]; }
        boolean wide() { return page==Menu.SETTINGS && cell()==Menu.LANGUAGE_CELL; }
        int cell() { return page==Menu.SETTINGS?(index==2?-1:index>2?index-1:index):index; }
        int height() { return cell()<0?190:Menu.CELL_H; }
        int top() { return cell()<0?Menu.SHORTCUT_Y:Menu.cellY(cell()); }
    }

    private static final Pattern SEPARATORS=Pattern.compile("[\\s_-]+");
    private static final List<Hit> index=buildIndex();
    private static final String[] names=index.stream().map(hit->normalize(hit.name)).toArray(String[]::new);
    /** More results than this are reached by scrolling. */
    static final int SHOWN=10;
    /** The picture of the list has room for every feature. */
    static final int PICTURE=HEADER+index.size()*((HEIGHT-HEADER)/SHOWN);
    /** The scrollbar ends in line with the search field and grows to the left under the pointer. The rows leave room for it. */
    static final int BAR_END=Menu.SIDE-25, SOFT=24;
    private static final int BAR_W=10, BAR_WIDE=16, BAR_ROOM=24, LIST=TOP+HEADER;
    List<Hit> results=List.of();
    String query="";
    int caret, anchor, revision;
    int selected=-1;
    boolean focused;
    private boolean showing;
    private long last,blink,entered;
    private double focusTime,listTime;
    private int pointerX=-1,pointerY=-1;
    private double scroll,wanted,barTime,grip=-1;
    /** The pointer chose the row, so it chooses again when the rows move under it. */
    private boolean pointing;

    private static List<Hit> buildIndex() {
        var index=new ArrayList<Hit>();
        String[] aliases={"частинки частицы sparks snow rise drift",
                "aurora vortex mist skybox aura galaxy night space stars небо скайбокс аура туманність космос зорі зірки звезды",
                "fog haze horizon mist density wind sunset туман імла дымка густина вітер захід",
                "time weather day sunset night rain thunder clear sky час погода время дождь гроза день ночь закат",
                "fullbright gamma night vision darkness brightness фулбрайт яркость светло темрява ніч гамма",
                "motion blur camera smooth blend моушн блюр размытие розмиття движение плавность",
                "spawner zone spawnable blocked mob range спавнер зона спавн мобы спавну",
                "beacon range radius pyramid preview маяк радиус зона превью пирамида"};
        for(int i=0;i<aliases.length;i++)
            index.add(new Hit(Menu.VISUALS,i,Menu.rowName(i),Menu.rowDetail(i)+" "+aliases[i]+" world visuals"));
        index.add(new Hit(Menu.STUDIO,0,"Studio","studio 3d scene preview player model character cosmetics rotate turn pose wardrobe trails auras wings knives background stars mirror reflection color студія студия фон зірки звёзды дзеркало зеркало сцена персонаж гравець модель косметика прев'ю прев’ю превью крутити гардероб"));
        index.add(new Hit(Menu.STUDIO,KILLS,"Kill Effects","studio kill effects arena duel death finisher constellations shatter execution кіллефекти кілефекти ефекти вбивства смерть арена киллэффекты килл эффекты убийства"));
        index.add(new Hit(Menu.STUDIO,1,"Trails","studio cosmetics ribbon helix sparks wave rainbow gradient слід сліди шлейф трейли хвіст след трейлы"));
        index.add(new Hit(Menu.STUDIO,2,"Auras","studio cosmetics eclipse inferno sanctum tempest sakura aegis nocturne bat bats creature swarm кажан кажани миші fire lightning shield aura аура аури ауры полум’я блискавки сакура щит"));
        index.add(new Hit(Menu.STUDIO,3,"Jump Pulse","studio cosmetics ripple mosaic solar vortex lotus runes jump landing circle wave blocks стрибок стрибки приземлення хвиля пульс коло прыжок приземление волна"));
        index.add(new Hit(Menu.PLAYERS,0,"NameTag","visuals players nametag nick name tag f5 third person blur health ник неймтег имя над головой ф5"));
        index.add(new Hit(Menu.STUDIO,Studio.WINGS+1,"Wings","studio cosmetics angel demon devil dragon bat wings feathers cosmetic back fly flap крила ангел демон диявол дракон пір'я пір’я крыла крылья дьявол перья"));
        index.add(new Hit(Menu.STUDIO,Studio.CAPES+1,"Capes","studio cosmetics cape cloak cloth physics silk nova logo angel flame wave wind flutter плащ лого нова физика фізика тканина развиваться ветер вітер кастомный own picture flag image gif png upload custom свой свій флаг прапор картинка анимация анімація"));
        index.add(new Hit(Menu.FIRST_PERSON,2,"Crosshair","visuals first person sight dot reticle dynamic target прицел приціл перекрестие точка"));
        index.add(new Hit(Menu.FIRST_PERSON,1,"Player Arrows","visuals first person direction indicator pointer smooth follow стрілки напрямок гравці стрелки игроки"));
        index.add(new Hit(Menu.FIRST_PERSON,0,"Block Outline","visuals first person block highlight glow обводка блока контур підсвічування подсветка"));
        index.add(new Hit(Menu.FIRST_PERSON,3,"Zoom","visuals first person zoom fov spyglass optifine smooth scroll зум приближение наближення"));
        index.add(new Hit(Menu.FIRST_PERSON,4,"Freelook","visuals first person freelook free look camera alt фрилук свободная камера вільна камера"));
        index.add(new Hit(Menu.STUDIO,5,"Hands","studio cosmetics first person customization knife knives karambit tanto stiletto spin руки ножі ніж керамбіт карамбит"));
        index.add(new Hit(Menu.HOME,Menu.CONFIGS,"Configs","presets share code saved конфіг конфиги конфиг код поділитися поделиться ajustes konfiguracja"));
        index.add(new Hit(Menu.SETTINGS,0,"Menu scale","window size resize розмір масштаб размер вікно settings"));
        index.add(new Hit(Menu.SETTINGS,1,"Accent color","palette colour акцент колір палітра цвет палитра settings"));
        index.add(new Hit(Menu.SETTINGS,2,"Menu shortcut","hotkey keybind keyboard controls bind shortcuts клавіша бінд кнопка клавиатура settings"));
        index.add(new Hit(Menu.SETTINGS,4,"Menu opacity","background transparency topography glass settings прозорість непрозорість фон топографія прозрачность"));
        index.add(new Hit(Menu.SETTINGS,3,"Widget blur","blur glass hud widgets settings блюр розмиття скло размытие"));
        index.add(new Hit(Menu.SETTINGS,5,"UI sounds","sound audio click pop kenney glass pack volume звуки звук клик пак громкость"));
        index.add(new Hit(Menu.SETTINGS,6,"Title color","logo name version violet purple accent nova visuals лого логотип назва версія колір акцент фіолетовий название цвет фиолетовый settings"));
        index.add(new Hit(Menu.SETTINGS,7,"Widgets","outline border opacity edge обводка прозорість рамка контур прозрачность merge join glue snap align magnet shift guides hud widgets злиття злити з'єднати прикріпити віджети магніт напрямні слияние прикрепить виджеты settings"));
        index.add(new Hit(Menu.SETTINGS,8,"Language","translation locale english ukrainian russian spanish portuguese polish мова переклад українська російська іспанська португальська польська англійська язык перевод русский украинский английский испанский португальский польский idioma lengua traducción español inglés tradução português język tłumaczenie polski settings"));
        index.add(new Hit(Menu.HUD,0,Menu.hudName(0),"hud player items slots hotbar backpack inventory інвентар хотбар предмети рюкзак инвентарь"));
        index.add(new Hit(Menu.COMBAT,0,Menu.combatName(0),"combat pvp бій бой target hud targethud on target distance ping combo events totem health hp дистанция комбо пинг привязка player ворог противник гравець здоров'я ціль хп цель враг трекер"));
        index.add(new Hit(Menu.STUDIO,KILL,KillStudio.NAMES[0],"studio kill effects combat pvp visuals stars lines hit kill fight astral nebula zodiac сузір'я сузір’я зірки зорі удар бій перемога созвездия звезды"));
        index.add(new Hit(Menu.STUDIO,KILL+1,KillStudio.NAMES[1],"studio kill effects combat pvp visuals glass broken cracks shards hit kill fight crystal prism molten скло розбите тріщина тріщини уламки друзки осколки удар вбивство стекло разбитое трещина трещины"));
        index.add(new Hit(Menu.STUDIO,KILL+2,KillStudio.NAMES[2],"studio kill effects combat pvp "+Panels.EXECUTION.words));
        index.add(new Hit(Menu.STUDIO,KILL+3,KillStudio.NAMES[3],"studio kill effects combat pvp "+Panels.SUKUNA.words));
        index.add(new Hit(Menu.STUDIO,KILL+5,KillStudio.NAMES[5],"studio kill effects combat pvp "+Panels.CHIDORI.words));
        index.add(new Hit(Menu.STUDIO,KILL+6,KillStudio.NAMES[6],"studio kill effects combat pvp "+Panels.HOLLOW.words));
        index.add(new Hit(Menu.STUDIO,KILL+4,KillStudio.NAMES[4],"studio kill effects combat pvp "+Panels.RASENGAN.words));
        index.add(new Hit(Menu.STUDIO,GRAFFITI,Panels.GRAFFITI.title,"studio "+Panels.GRAFFITI.words));
        index.add(new Hit(Menu.STUDIO,EMOTES,Panels.EMOTES.title,"studio "+Panels.EMOTES.words));
        index.add(new Hit(Menu.HUD,1,Menu.hudName(1),"hud player armor armour equipment durability helmet boots leggings chestplate броня броні міцність прочность"));
        index.add(new Hit(Menu.HUD,2,Menu.hudName(2),"hud player potions potion effects timers buffs зілля ефекти таймер зелья эффекты"));
        index.add(new Hit(Menu.HUD,3,Menu.hudName(3),"hud map compass terrain navigation мапа мінікарта карта миникарта компас навігація"));
        index.add(new Hit(Menu.HUD,4,Menu.hudName(4),"hud watermark pill fps ping coords time logo status ватермарка пинг фпс лого"));
        index.add(new Hit(Menu.HUD,5,Menu.hudName(5),"hud smooth ui hotbar chat animation glide slide хотбар чат анимация плавный"));
        index.add(new Hit(Menu.HUD,6,Menu.hudName(6),"hud notifications toasts alert armor toggle уведомления тосты сповіщення"));
        index.add(new Hit(Menu.HUD,7,Menu.hudName(7),"hud media player music song track spotify youtube soundcloud browser equalizer cover pause skip seek музика музыка пісня песня трек плеєр плеер спотіфай спотифай ютуб обкладинка обложка"));
        index.add(new Hit(Menu.HUD,8,Menu.hudName(8),"hud enchant enchantments tooltip numeric arabic roman highlight чары зачарования цифры подсветка"));
        index.add(new Hit(Menu.COMBAT,1,Menu.combatName(1),"combat pvp ender pearl enderpearl trajectory path aim line landing beam marker throw teleport перл перли ендер траєкторія крива лінія промінь маркер приціл телепорт кидок жемчуг эндер траектория луч бросок"));
        index.add(new Hit(Menu.COMBAT,2,Menu.combatName(2),"combat pvp target esp targetesp ghosts circle square orbit rings ribbons таргет есп призраки круг квадратик орбита кольца ленты примари кільця стрічки"));
        index.add(new Hit(Menu.COMBAT,3,Menu.combatName(3),"combat pvp fake player fakeplayer dummy bot test манекен фейк плеер игрок бот тест"));
        index.add(new Hit(Menu.COMBAT,4,Menu.combatName(4),"combat pvp mace smash damage helper fall charged булава урон хелпер падение"));
        index.add(new Hit(Menu.COMBAT,Menu.rowCount(Menu.COMBAT),"Widget size","combat enemy tracker scale resize розмір масштаб размер віджет виджет"));
        index.add(new Hit(Menu.COMBAT,Menu.rowCount(Menu.COMBAT)+1,"Widget position","combat enemy tracker edit layout move position перемістити позиція віджет виджет"));
        index.add(new Hit(Menu.FRIENDS,0,"Friends","chat messages requests social status google microsoft add friend invite server notifications nickname online account друзі друзья повідомлення сообщения чат"));
        index.add(new Hit(Menu.SHADERS,0,"Shader Editor","shader shaders shader pack shaderpack optifine iris sodium complementary bsl photon light shadows water шейдер шейдери шейдеры редактор ефект эффект фільтр фильтр графіка графика кольори цвета"));
        index.add(new Hit(Menu.TOTEMS,0,"Totems","totem of undying talisman custom skin texture draw paint pixel editor pop glint mob meme creeper enderman capybara тотем тотеми тотемы талисман талісман бессмертия безсмертя намалювати нарисовать малювати рисовать піксель пиксель редактор меми мемы скін скин текстура"));
        for (int page:new int[]{Menu.HUD,Menu.PLAYERS,Menu.FIRST_PERSON,Menu.COMBAT,Menu.VISUALS,Menu.HELPER,Menu.AUCTION,Menu.POINTS}) {
            var panels=Panels.on(page);
            String words=switch(page) {
                case Menu.HUD -> "hud ";
                case Menu.PLAYERS -> "visuals players ";
                case Menu.FIRST_PERSON -> "visuals first person ";
                case Menu.COMBAT -> "combat pvp ";
                case Menu.POINTS -> "waypoints markers вейпоинты метки точки ";
                case Menu.AUCTION -> "auction ah аукцион аукціон ";
                case Menu.HELPER -> "helper помічник хелпер помощник ";
                default -> "world visuals ";
            };
            for (int i=0;i<panels.length;i++) index.add(new Hit(page,Menu.rowCount(page)-panels.length+i,panels[i].title,words+panels[i].words));
        }
        return List.copyOf(index);
    }

    static boolean field(double x,double y) { return x>=25 && x<Menu.SIDE-25 && y>=130 && y<205; }
    void focus(long now) {
        if (!focused) {
            query="";
            caret=anchor=0;
            focused=true;
            last=now;
        }
        blink=now;
    }
    void blur() {
        focused=false;
        showing=false;
        grip=-1;
    }
    boolean visible() { return focused || focusTime>0 || listTime>0; }
    boolean coversLinks() { return showing || listTime>0; }
    double focusAmount() { return ThemeTransition.radiusFraction(focusTime); }
    double listAmount() { return listTime*listTime*(3-2*listTime); }
    double itemAmount(int i,long now) {
        return ThemeTransition.radiusFraction(Math.clamp(((now-entered)*1e-6-Math.min(i,SHOWN)*27)/245,0.0,1.0));
    }
    double cursor(long now) {
        return Math.clamp(.5+2*Math.cos((now-blink)*1e-9*2*Math.PI),0.0,1.0);
    }
    void advance(long now,int x,int y) {
        double dt=(now-last)*1e-6;
        last=now;
        focusTime=Math.clamp(focusTime+dt/(focused?215:-185),0.0,1.0);
        listTime=Math.clamp(listTime+dt/(showing?150:-145),0.0,1.0);
        if (!focused && focusTime==0) { query=""; caret=anchor=0; }
        if (pointerX!=x || pointerY!=y) {
            pointerX=x; pointerY=y;
            pointing=true;
            // The list that fades out keeps its look.
            if (showing) select(hit(x,y));
        }
        double before=scroll;
        scroll=wanted+(scroll-wanted)*Math.exp(-dt*(grip>=0?.045:.016));
        if (Math.abs(scroll-wanted)<.1) scroll=wanted;
        if (showing && pointing && scroll!=before) select(hit(x,y));
        barTime=Math.clamp(barTime+dt/(grip>=0 || overBar(x,y)?200:-260),0.0,1.0);
    }
    private void select(int index) {
        if (selected==index) return;
        selected=index;
        revision++;
    }
    /** The card of a Studio feature inside its row. */
    static final int STAGE_INSET=4, STAGE_RADIUS=20;
    int stageHeight() { return rowHeight()-2*STAGE_INSET; }
    double scroll() { return scroll; }
    int shownHeight() { return Math.min(SHOWN,results.size())*rowHeight(); }
    /** How far the list can be scrolled, 0 when everything fits. */
    int range() { return Math.max(0,results.size()-SHOWN)*rowHeight(); }
    void wheel(double steps) {
        wanted=Math.clamp(wanted-steps*1.5*rowHeight(),0.0,range());
        pointing=true;
    }
    private int track() { return shownHeight()-2*STAGE_INSET; }
    double barTop() { return LIST+STAGE_INSET; }
    double barHeight() { return track(); }
    double thumbHeight() { return Math.max(60,(double)track()*shownHeight()/(shownHeight()+range())); }
    double thumbTop() { return barTop()+(track()-thumbHeight())*scroll/Math.max(1,range()); }
    /** How much the bar shows that it can be taken, from 0 to 1. */
    double barHeat() { return barTime*barTime*(3-2*barTime); }
    double barWidth() { return BAR_W+(BAR_WIDE-BAR_W)*barHeat(); }
    int rowWidth() { return range()>0?ROW_W-BAR_ROOM:ROW_W; }
    private int rowEnd() { return LEFT+ROW_X+rowWidth(); }
    boolean overBar(double x,double y) {
        return showing && range()>0 && x>=rowEnd()+3 && x<BAR_END+17 && y>=barTop() && y<barTop()+track();
    }
    boolean grabbed() { return grip>=0; }
    void grab(double y) {
        double top=thumbTop(),height=thumbHeight();
        // A press beside the handle brings its middle there.
        grip=y>=top && y<top+height?y-top:height*.5;
        drag(y);
    }
    void drag(double y) {
        wanted=Math.clamp((y-grip-barTop())/(track()-thumbHeight()),0.0,1.0)*range();
    }
    void letGo() { grip=-1; }
    int rowHeight() { return Math.min(100,(HEIGHT-HEADER)/Math.clamp(results.size(),1,SHOWN)); }
    int hit(double x,double y) {
        if (!showing || x<LEFT+ROW_X || x>=rowEnd() || y<LIST || y>=LIST+shownHeight()) return -1;
        int i=(int)((y-LIST+scroll)/rowHeight());
        return i<results.size()?i:-1;
    }
    // Enter can open the first match without pre-highlighting it.
    int current() { return showing && !results.isEmpty()?Math.max(0,selected):-1; }
    int rowTop(int i) { return HEADER+i*rowHeight(); }
    void step(int direction) {
        if (!showing || results.isEmpty()) return;
        if (selected<0) select(direction>0?0:results.size()-1);
        else select(Math.floorMod(selected+direction,results.size()));
        pointing=false;
        // The row stays clear of the soft edges of the list.
        double top=selected*rowHeight();
        wanted=Math.clamp(Math.clamp(wanted,top+rowHeight()+SOFT-shownHeight(),Math.max(top-SOFT,top+rowHeight()+SOFT-shownHeight())),0.0,range());
    }
    void move(int to,boolean extend,long now) {
        caret=to;
        if (!extend) anchor=caret;
        blink=now;
    }
    int adjacent(int dir) {
        return dir<0 ? (caret==0?0:query.offsetByCodePoints(caret,-1))
                     : (caret==query.length()?caret:query.offsetByCodePoints(caret,1));
    }
    String selection() { return query.substring(Math.min(anchor,caret),Math.max(anchor,caret)); }
    void erase(int dir,long now) {
        if (anchor==caret) anchor=adjacent(dir);
        insert("",now);
    }
    void insert(String value,long now) {
        int a=Math.min(anchor,caret), b=Math.max(anchor,caret);
        int available=64-query.codePointCount(0,a)-query.codePointCount(b,query.length());
        StringBuilder clean=new StringBuilder();
        value.codePoints().filter(c->!Character.isISOControl(c)).limit(available).forEach(clean::appendCodePoint);
        query=query.substring(0,a)+clean+query.substring(b);
        move(a+clean.length(),false,now);
        select(-1);
        String key=normalize(query);
        if (key.isEmpty()) { showing=false; return; }
        String alternate=englishKeys(key,false);
        var matches=new ArrayList<Hit>();
        matchNames(matches,key,alternate);
        // A visually typed Cyrillic а can stand for Latin a instead of the physical F key.
        if (matches.isEmpty() && key.length()>=2 && key.indexOf('а')>=0)
            matchNames(matches,englishKeys(key,true),null);
        if (key.length()>=2) for (var hit:index)
            if ((hit.keywords.contains(key) || alternate!=null && hit.keywords.contains(alternate)) && !matches.contains(hit))
                matches.add(hit);
        if (!showing || !matches.equals(results)) {
            entered=now;
            results=matches;
            scroll=wanted=0;
            grip=-1;
            revision++;
        }
        showing=true;
    }
    /** What the names mean in the language of the player. The names themselves are English and are found as well. */
    private static String[] local=names;
    private static int localWords;
    private void matchNames(ArrayList<Hit> matches,String key,String alternate) {
        if (localWords!=Lang.revision()) {
            localWords=Lang.revision();
            local=Lang.now()==Lang.ENGLISH?names:index.stream().map(hit->normalize(Lang.thing(hit.name))).toArray(String[]::new);
        }
        matchNames(local,matches,key,alternate);
        if (local!=names) matchNames(names,matches,key,alternate);
    }
    private static void matchNames(String[] names,ArrayList<Hit> matches,String key,String alternate) {
        for (int i=0;i<names.length;i++)
            if ((names[i].startsWith(key) || alternate!=null && names[i].startsWith(alternate)) && !matches.contains(index.get(i))) matches.add(index.get(i));
        for (int i=0;i<names.length;i++)
            if ((names[i].contains(key) || alternate!=null && names[i].contains(alternate)) && !matches.contains(index.get(i)))
                matches.add(index.get(i));
    }
    // Physical QWERTY positions on Ukrainian and Russian keyboards. Keep the original
    // text for native keywords, the caret and selections, even if layouts are mixed.
    private static String englishKeys(String key,boolean visualA) {
        StringBuilder result=null;
        for (int i=0;i<key.length();i++) {
            char c=key.charAt(i);
            int at="йцукенгшщзхїфівапролджєячсмитьбю".indexOf(switch (c) {
                case 'ы' -> 'і';
                case 'ъ' -> 'ї';
                case 'э' -> 'є';
                default -> c;
            });
            if (at<0) continue;
            if (result==null) result=new StringBuilder(key);
            result.setCharAt(i,visualA && c=='а'?'a':"qwertyuiop[]asdfghjkl;'zxcvbnm,.".charAt(at));
        }
        return result==null?null:result.toString();
    }

    private static String normalize(String s) {
        return SEPARATORS.matcher(s.toLowerCase(Locale.ROOT)).replaceAll("");
    }
}
