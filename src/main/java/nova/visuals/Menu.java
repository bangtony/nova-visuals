package nova.visuals;

import java.awt.*;
import java.awt.font.TextAttribute;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.util.Map;
import java.util.function.Consumer;
import javax.imageio.ImageIO;
import nova.visuals.TrackerDialog.Widget;

final class Menu {
    static final int WIDTH = 2150, HEIGHT = 1400;
    /** The list of the pages is this wide, and a line in it. The page takes the rest: menu_glass.fsh and the PAGE of friends.fsh and lab.fsh know it. */
    static final int SIDE=434, LINK_W=SIDE-50, PAGE_W=WIDTH-15-SIDE, LEFT=SIDE+60;
    static final int HOME = 0, PLAYER = 1, VISUALS = 2, WORLD = 3, SETTINGS = 4, HUD = 5, COMBAT = 6, PLAYERS = 7, FIRST_PERSON = 8, STUDIO = 9, HELPER = 10;
    static final int FRIENDS=11, AUCTION=12, SHADERS=13, POINTS=14;
    /** Pages without a link of their own. They belong to the one of the Studio: its first page with the cards, and the totems. */
    static final int TOTEMS=15, HUB=16, PAGE_COUNT=17;
    private static final String[] NAMES = {"Home", "Player", "Visuals", "World", "Settings", "HUD", "Combat", "Players", "First Person", "Studio", "Helper", "Friends", "Auction", "Shader Editor", "Markers", "Totems", "Studio"};
    // Reserve the footer above the FPS / GPU readout, independent of the list.
    static final int SETTINGS_Y = HEIGHT - 195, STUDIO_Y = SETTINGS_Y - 80, FRIENDS_Y = STUDIO_Y - 80;
    /** Friends, Studio and Settings stay at the bottom. The links above them scroll when they need more room, see Navigation. */
    private static final int LIST_END = 1174 + 75;
    /** So much is too long. The three lie below the whole list on the picture, and higher by this on the screen. */
    static final int OVERFLOW = Math.max(0, LIST_END + 36 - FRIENDS_Y);
    static boolean pinned(int link) { return link==FRIENDS || link==STUDIO || link==SETTINGS; }
    private static final Rectangle[] LINKS = {
        link(295), link(375), link(455), child(535), link(SETTINGS_Y+OVERFLOW), link(774), link(854), child(607), child(679),
        link(STUDIO_Y+OVERFLOW), link(934), link(FRIENDS_Y+OVERFLOW), link(1014), link(1094), link(1174)
    };
    private static Rectangle link(int y) { return new Rectangle(25,y,LINK_W,75); }
    private static Rectangle child(int y) { return new Rectangle(85,y,LINK_W-60,68); }
    static final int LINK_COUNT=LINKS.length;
    private static final java.util.List<Integer> PAGE_ORDER=java.util.List.of(HOME,PLAYER,VISUALS,PLAYERS,FIRST_PERSON,HUD,COMBAT,HELPER,AUCTION,SHADERS,POINTS,FRIENDS,HUB,SETTINGS);
    /** The Studio with its cards and all that is behind them. */
    static boolean studioPage(int page) { return page==STUDIO || page==TOTEMS || page==HUB; }
    static int adjacentPage(int page,int step) {
        if (studioPage(page)) page=HUB;
        return PAGE_ORDER.get(Math.floorMod(PAGE_ORDER.indexOf(page)+step,PAGE_ORDER.size()));
    }
    record Row(Widget widget,MenuIcon icon,String title,String detail,String description) {
        Row(MenuIcon icon,String title,String description) {
            this(null,icon,title,description,description);
        }
        Row(Widget widget,MenuIcon icon,String title,String description) {
            this(widget,icon,title,description,description);
        }
    }
    /** The cards of a page: these ones, then all features from Panels. */
    private static Row[] rows(int page,Row... first) {
        var panels=Panels.on(page);
        var rows=java.util.Arrays.copyOf(first,first.length+panels.length);
        for (int i=0;i<panels.length;i++) rows[first.length+i]=new Row(panels[i].widget,panels[i].icon,panels[i].title,panels[i].description);
        for (Row row:rows) java.util.Objects.requireNonNull(row.widget,row.title);
        return rows;
    }
    private static final Row[] ROWS = rows(VISUALS,
        new Row(Widget.PARTICLES,MenuIcon.SPARKLES,WorldEffect.PARTICLES.title,"Ambient particles floating around you",
                "Add drifting sparks, rising lights or snow around you. Use the gear to change their color and speed."),
        new Row(Widget.SKY,MenuIcon.NEBULA,WorldEffect.SKY.title,"Dark sky with customizable stars and drifting mist",
                "Choose mist, northern lights or a spiral sky. Use the gear to adjust motion and stars without changing daylight."),
        new Row(Widget.FOG,MenuIcon.FOG,"Fog","Atmospheric haze with shifting light and wind",
                "Soften distant hills with layers of mist. Set the colors, distance and wind, or follow the daylight cycle."),
        new Row(Widget.TIME_WEATHER,MenuIcon.WEATHER,"Time & Weather","Lock time of day and override rain or thunder",
                "Fix the client sky to day, sunset, night or custom time, and disable rain or snow without affecting the server."),
        new Row(Widget.FULLBRIGHT,MenuIcon.FULLBRIGHT,"Fullbright","See in caves and at night as if it were day",
                "Raise the brightness beyond the slider of the game or see as with night vision. The darkness effect can be removed too."),
        new Row(Widget.MOTION_BLUR,MenuIcon.MOTION_BLUR,"Motion Blur","Soft streaks while the camera moves",
                "Blur the world while you turn or fly. Choose one of four kinds, how strong it is and from which speed it begins."),
        new Row(Widget.SPAWNER_ZONE,MenuIcon.SPAWNER,"Spawner Zone","Where the mobs of a spawner can appear",
                "Show the room in which a spawner nearby works. Green places are free for mobs, red ones are lit or blocked."),
        new Row(Widget.BEACON_RANGE,MenuIcon.BEACON,"Beacon Range","How far the effects of a beacon reach",
                "Show the exact range of the beacons around you. With a beacon in your hand you see its range before you place it."));

    static final int WORLD_COUNT=ROWS.length, PARTICLE_ROW=0, NEBULA_ROW=1, FOG_ROW=2, TIME_ROW=3, FULLBRIGHT_ROW=4, MOTION_BLUR_ROW=5, SPAWNER_ROW=6, BEACON_ROW=7;
    private static final Row SCALE_ROW=new Row(MenuIcon.EXPAND,"Menu scale",
            "Drag the slider to preview a menu size from 70% to 100%. Release to apply it.");
    private static final Row ACCENT_ROW=new Row(MenuIcon.DROPPER,"Accent color",
            "Choose a color for switches, sliders and icons. You can also enter a HEX or RGB value.");
    private static final Row OPACITY_ROW=new Row(MenuIcon.SLIDERS,"Menu opacity",
            "Adjust the opacity of the topographic background. The header, sidebar and cards stay solid.");
    private static final Row BLUR_ROW=new Row(MenuIcon.FOG,"Widget blur",
            "Adjust the background blur for all HUD widgets. Set it to 0% for clear, tinted glass.");
    /** The last one, as wide as two. LanguageCard draws what is alive on it. */
    private static final Row LANGUAGE_ROW=new Row(MenuIcon.LANGUAGE,"Language","All texts of the mod in your language. The letters fly over when you choose another one.");
    static final int LANGUAGE_CELL=7;
    private static final Row SOUNDS_ROW=new Row(MenuIcon.SPEAKER,"UI sounds",
            "Choose a UI sound pack (Pop + Click, Crisp Pop, Velvet Click, Kenney Crisp, Soft Glass, Original) and volume.");
    private static final Row TITLE_ROW=new Row(MenuIcon.LOGO,"Title color",
            "Show the logo, the name and the version in violet or in the accent color.");
    private static final Row WIDGETS_ROW=new Row(MenuIcon.HUD,"Widgets",
            "Set how clear the outline of the widgets is, and whether attached ones flow into one piece of glass. Hold Shift while you move a widget to attach it.");
    private static final Row SHORTCUT_ROW=new Row(MenuIcon.KEY,"Menu shortcut",
            "Choose a key or a combination of keys to open and close Nova Visuals.");
    private static final Row ACCOUNT_ROW=new Row(MenuIcon.ACCOUNTS,Panels.ACCOUNT_SWITCHER.title,Panels.ACCOUNT_SWITCHER.description);
    private static final Row[] HUD_ROWS=rows(HUD,
        new Row(Widget.INVENTORY,MenuIcon.INVENTORY,"Inventory",
                "Show your inventory and hotbar with live stack counts. Drag the panel in chat or use Edit layout to move and resize it."),
        new Row(Widget.ARMOR,MenuIcon.ARMOR,"Armor info",
                "See the remaining durability of each equipped piece. Drag in chat to move it, pull it to an edge to dock, or drag a corner to resize."),
        new Row(Widget.POTIONS,MenuIcon.POTION,"Potions",
                "Show active effects and their remaining time. Split or join effects in the preview, then drag them in chat."),
        new Row(Widget.MINIMAP,MenuIcon.MINIMAP,"Minimap",
                "Use + and − to zoom the terrain. Drag the map in chat or use Edit layout to move or resize the widget."),
        new Row(Widget.WATERMARK,MenuIcon.WATERMARK,"Watermark",
                "Show the logo, ping, FPS, player, coordinates or time on a frosted-glass bar. Drag it in chat or use Edit layout to move and resize."),
        new Row(Widget.SMOOTH_UI,MenuIcon.SMOOTH,"Smooth UI",
                "Smoothly glide the hotbar slot selection and slide in incoming chat messages."),
        new Row(Widget.NOTIFICATIONS,MenuIcon.BELL,"Notifications",
                "Show animated toast notifications when toggling modules or when armor durability drops low."),
        new Row(Widget.MEDIA,MenuIcon.MUSIC,"Media Player",
                "Show the music that plays in Spotify, YouTube Music or a browser. Open the chat to pause, skip or seek."),
        new Row(Widget.ENCHANT_HELPER,MenuIcon.ENCHANT,"Enchants",
                "Show the levels of enchantments as digits and highlight the ones you are looking for."));
    /** Everything the character wears is in the Studio, see Studio.NAMES. */
    private static final Row[] PLAYER_ROWS=rows(PLAYERS,
        new Row(Widget.NAMETAG,MenuIcon.NAMETAG,"NameTag",
                "Show a frosted-glass nametag with blur, logo and health above your head in F5 and over other players."));
    private static final Row[] FIRST_ROWS=rows(FIRST_PERSON,
        new Row(Widget.OUTLINE,MenuIcon.BLOCK,"Block Outline",
                "Highlight the block under your crosshair in first person. Match the menu accent or pick a custom color."),
        new Row(Widget.ARROWS,MenuIcon.ARROWS,"Player Arrows",
                "Follow nearby players around your crosshair. An arrow below the crosshair points behind you."),
        new Row(Widget.CROSSHAIR,MenuIcon.CROSSHAIR,"Crosshair",
                "Replace the vanilla crosshair with a dynamic one or draw your own. It inverts the colors behind it, expands on swing or sprint and highlights targets."),
        new Row(Widget.ZOOM,MenuIcon.ZOOM,"Zoom",
                "Look closer while you hold the key, C at first. Turn the wheel to zoom further."),
        new Row(Widget.FREELOOK,MenuIcon.FREELOOK,"Freelook",
                "Look around yourself while you keep walking in the same direction. Hold the key, Left Alt at first."));
    /** The effects of a kill are in the Studio, see KillStudio.NAMES. */
    private static final Row[] COMBAT_ROWS=rows(COMBAT,
        new Row(Widget.ENEMY,MenuIcon.TARGET,"Enemy tracker",
                "See the health, the gear and the moves of your enemy. A hit pins the player for 60 seconds, and the card can stand beside them."),
        new Row(Widget.PEARL,MenuIcon.PEARL,"Pearl Helper",
                "Hold an ender pearl to see exactly where it will land. A beam and the minimap then mark the spot."),
        new Row(Widget.TARGET_ESP,MenuIcon.TARGET_ESP,"Target ESP",
                "Mark your target with moving light: ghosts, a circle, a square, an orbit, rings, ribbons or an outline."),
        new Row(Widget.FAKE_PLAYER,MenuIcon.FAKE_PLAYER,"Fake Player",
                "Put a player in front of you that only you can see. Hit it to try the effects of a fight alone."),
        new Row(Widget.MACE_HELPER,MenuIcon.MACE,"Mace Helper",
                "See how hard your mace would hit right now, below the crosshair. The chat can tell you the damage of every smash."));
    private static final Row[] HELPER_ROWS=rows(HELPER),AUCTION_ROWS=rows(AUCTION),POINT_ROWS=rows(POINTS);
    private static final int LONGEST=java.util.stream.IntStream.of(ROWS.length,HUD_ROWS.length,FIRST_ROWS.length,COMBAT_ROWS.length,HELPER_ROWS.length).max().getAsInt();
    private static final Row[] WIDGET_OPTIONS={
        new Row(MenuIcon.EXPAND,"Widget size",
                "Scale the enemy tracker from 50% to 200%. Drag a corner in chat or scroll over the widget."),
        new Row(MenuIcon.MOVE,"Widget position",
                "Open the layout editor to move the enemy tracker on your screen.")
    };
    private static final Row[] APPEARANCE_ROWS={SCALE_ROW,ACCENT_ROW,BLUR_ROW,OPACITY_ROW,SOUNDS_ROW,TITLE_ROW,WIDGETS_ROW,LANGUAGE_ROW};

    final int text, secondary, muted, card, line;
    final Appearance style;
    final boolean light;

    private static final BufferedImage CONTOURS = image("contours.png");
    private static final class LightBackground {
        static final BufferedImage CONTOURS=lightContours();
    }

    private static BufferedImage lightContours() {
        int w = CONTOURS.getWidth(), h = CONTOURS.getHeight();
        var result = new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
        int[] pixels = CONTOURS.getRGB(0,0,w,h,null,0,w);
        for (int i=0;i<pixels.length;i++) {
            int level = (pixels[i]&255)-8;
            pixels[i] = 0xd9dde7 - (level*3/4)*0x010101;
        }
        result.setRGB(0,0,w,h,pixels,0,w);
        return result;
    }
    static final Font REGULAR = poppins("Regular");
    static final Font MEDIUM = poppins("Medium");
    static final Font SEMIBOLD = poppins("SemiBold");
    static final Font BOLD = poppins("Bold");

    private static Font poppins(String weight) {
        String resource = "fonts/Poppins-" + weight + ".ttf";
        try (var stream = Menu.class.getResourceAsStream(resource)) {
            if (stream == null) throw new IOException("Missing " + resource);
            return Font.createFont(Font.TRUETYPE_FONT, stream);
        } catch (FontFormatException | IOException ex) {
            throw new IllegalStateException("Cannot load " + resource, ex);
        }
    }

    private static BufferedImage image(String resource) {
        try (var stream = Menu.class.getResourceAsStream(resource)) {
            if (stream==null) throw new IOException("Missing "+resource);
            var image = ImageIO.read(stream);
            if (image==null) throw new IOException("Invalid "+resource);
            return image;
        } catch (IOException ex) {
            throw new IllegalStateException("Cannot load "+resource, ex);
        }
    }

    /** The place is on the picture, where nothing is scrolled. */
    static int linkAt(double x, double y) {
        for (int i=0; i<LINKS.length; i++) if (LINKS[i].contains(x,y)) return i;
        return -1;
    }

    static int pageFor(int link) { return link == WORLD ? VISUALS : link; }
    static int pageLink(int page) { return page == VISUALS ? WORLD : studioPage(page) ? STUDIO : page; }
    static boolean subLink(int link) { return link==WORLD || link==PLAYERS || link==FIRST_PERSON; }
    static boolean activeLink(int link,int page) {
        return pageFor(link)==page || (link==VISUALS && subLink(page)) || link==STUDIO && studioPage(page);
    }

    // The static card, animated controls, search highlight and mouse all share this grid.
    static final int COLUMNS=3, CELL_W=(PAGE_W-138)/3, CELL_H=220, GRID_X=LEFT+9, ROW_TOP=245;
    private static final int CARD_INSET_X=9, CARD_INSET_Y=12, CARD_RADIUS=23;
    private static final int CARD_W=CELL_W-2*CARD_INSET_X, CARD_H=CELL_H-2*CARD_INSET_Y;
    static final int STRIP_W=113, ROW_H=108, STRIP_H=ROW_H*LONGEST;
    static final int GEARS_W=CELL_W-68, GEAR_H=88, GEARS_H=GEAR_H*LONGEST;
    static final int SWITCH_Y=68, ACTION_Y=151, ACTION_H=76;
    static final int WORLD_BOTTOM=ROW_TOP+CELL_H;
    // The longest page decides how tall the painted layer is. A card below it would be cut off.
    static final int MAX_BOTTOM=Math.max(860,ROW_TOP+(LONGEST+COLUMNS-1)/COLUMNS*CELL_H);
    static boolean widgetPage(int page) { return page==VISUALS || page==COMBAT || page==HUD || page==PLAYERS || page==FIRST_PERSON || page==HELPER || page==AUCTION || page==POINTS; }
    static boolean partialRow(int page) { return page!=SETTINGS && rowCount(page)>COLUMNS && rowCount(page)%COLUMNS!=0; }
    static int panelRight(int page) { return 2075-(COLUMNS-Math.min(COLUMNS,rowCount(page)))*CELL_W; }
    private static Row[] features(int page) {
        return switch(page) {
            case HUD -> HUD_ROWS;
            case PLAYERS -> PLAYER_ROWS;
            case FIRST_PERSON -> FIRST_ROWS;
            case COMBAT -> COMBAT_ROWS;
            case HELPER -> HELPER_ROWS;
            case AUCTION -> AUCTION_ROWS;
            case POINTS -> POINT_ROWS;
            case VISUALS -> ROWS;
            default -> APPEARANCE_ROWS;
        };
    }
    static int rowCount(int page) { return features(page).length; }
    static MenuIcon featureIcon(int page,int row) { return features(page)[row].icon; }
    static Widget featureWidget(int page,int row) { return features(page)[row].widget; }
    static String featureName(int page,int row) { return features(page)[row].title; }
    /** The icon of a feature by the name on its card. */
    static MenuIcon iconOf(String title) {
        for (int i=0;i<Studio.NAMES.length;i++) if (Studio.NAMES[i].equalsIgnoreCase(title)) return Studio.ICONS[i];
        for (int i=0;i<KillStudio.NAMES.length;i++) if (KillStudio.NAMES[i].equalsIgnoreCase(title)) return KillStudio.ICONS[i];
        if (Panels.EMOTES.title.equalsIgnoreCase(title)) return Panels.EMOTES.icon;
        for (int page:new int[]{HUD,PLAYERS,FIRST_PERSON,COMBAT,VISUALS,HELPER,AUCTION,POINTS})
            for (var row:features(page)) if (row.title.equalsIgnoreCase(title)) return row.icon;
        return MenuIcon.SPARKLES;
    }
    static int cellX(int i) { return GRID_X+i%COLUMNS*CELL_W; }
    static int cellY(int i) { return ROW_TOP+i/COLUMNS*CELL_H; }
    static int switchX(int i) { return cellX(i)+CELL_W-73; }
    static int actionX(int i) { return cellX(i)+34; }
    static int cardBottom(int page) { return cellY(rowCount(page)-1)+CELL_H; }
    /** Where the last complete row ends. A partial row below it leaves the wallpaper free on the right. */
    static int fullBottom(int page) { return partialRow(page)?ROW_TOP+rowCount(page)/COLUMNS*CELL_H:cardBottom(page); }

    static int cellAt(int page,double x,double y) {
        if (!PageMotion.list(page) || x<GRID_X || x>=GRID_X+COLUMNS*CELL_W || y<ROW_TOP || y>=cardBottom(page)) return -1;
        int i=(int)(y-ROW_TOP)/CELL_H*COLUMNS+(int)(x-GRID_X)/CELL_W;
        // What stands on this card explains itself.
        if (page==SETTINGS && i>=LANGUAGE_CELL && y>=cellY(i)+90) return -1;
        return i<rowCount(page) && x>=cellX(i)+CARD_INSET_X && x<cellX(i)+CARD_INSET_X+CARD_W
                && y>=cellY(i)+CARD_INSET_Y && y<cellY(i)+CARD_INSET_Y+CARD_H?i:-1;
    }

    /** The switches of a page: these ones, then those of the features from Panels. */
    static Toggle[] toggles(int page,Toggle... first) {
        var panels=Panels.on(page);
        var all=java.util.Arrays.copyOf(first,first.length+panels.length);
        for (int i=0;i<panels.length;i++) all[first.length+i]=new Toggle(panels[i].enabled);
        return all;
    }
    static Toggle[] toggles() {
        return toggles(VISUALS,new Toggle(HudSettings.active(WorldEffect.PARTICLES)),new Toggle(HudSettings.active(WorldEffect.SKY)),new Toggle(HudSettings.fog()),new Toggle(TimeWeather.enabled),new Toggle(Fullbright.enabled),new Toggle(MotionBlur.enabled),new Toggle(SpawnerZone.enabled),new Toggle(BeaconRange.enabled));
    }

    static void worldSwitch(int row,boolean on) {
        if (row==NEBULA_ROW) WorldEffect.SKY.enabled=on;
        else if (row==PARTICLE_ROW) WorldEffect.PARTICLES.enabled=on;
        else if (row==FOG_ROW) FogPanel.enabled=on;
        else if (row==TIME_ROW) TimeWeather.enabled=on;
        else if (row==FULLBRIGHT_ROW) Fullbright.enabled=on;
        else if (row==MOTION_BLUR_ROW) MotionBlur.enabled=on;
        else if (row==SPAWNER_ROW) SpawnerZone.enabled=on;
        else if (row==BEACON_ROW) BeaconRange.enabled=on;
    }

    static int worldRow(double x,double y) {
        int i=cellAt(VISUALS,x,y);
        return i>=0 && overSwitch(i,x,y)?i:-1;
    }

    private static boolean overSwitch(int i,double x,double y) {
        return Math.abs(x-switchX(i))<=52 && Math.abs(y-cellY(i)-SWITCH_Y)<=36;
    }

    static Row featureAt(int page,double x,double y) {
        int i=cellAt(page,x,y);
        if (i>=0) return features(page)[i];
        return page!=SETTINGS || x<LEFT || x>=2075 || y<SHORTCUT_Y || y>=SHORTCUT_Y+320?null:y<ACCOUNT_Y-65?SHORTCUT_ROW:ACCOUNT_ROW;
    }

    static void paintSwitches(BufferedImage strip,Toggle[] switches,Appearance style) {
        paintSwitches(strip,switches,style,VISUALS,ServerPolicy.DEFAULT);
    }

    static void paintSwitches(BufferedImage strip,Toggle[] switches,Appearance style,int page,ServerPolicy policy) {
        Graphics2D g = PaintTape.open(strip);
        try {
            g.setComposite(AlphaComposite.Clear);
            g.fillRect(0,0,strip.getWidth(),strip.getHeight());
            g.setComposite(AlphaComposite.SrcOver);
            g.scale((double)strip.getWidth()/STRIP_W,(double)strip.getHeight()/STRIP_H);
            for (int i=0;i<switches.length;i++) {
                double y=ROW_H*(i+0.5);
                if (policy.blocks(featureWidget(page,i)))
                    MenuIcon.LOCK.draw(g,STRIP_W/2.0,y,34,style.light()?0x626979:0xAEB5C4);
                else switches[i].draw(g,STRIP_W/2.0,y,1.0,style);
            }
        } finally {
            g.dispose();
        }
    }

    static void paint(BufferedImage buffer, int page, int hover, Appearance style) {
        paintBase(buffer,page,hover,style);
        paintIcon(buffer,style.light()?1:0);
    }

    static void paintIcon(BufferedImage buffer,double progress) {
        Graphics2D g = buffer.createGraphics();
        g.scale((double)buffer.getWidth()/WIDTH,(double)buffer.getHeight()/HEIGHT);
        ThemeIcon.draw(g,THEME_X,THEME_Y,progress);
        g.dispose();
    }

    static void paintBase(BufferedImage buffer, int page, int hover, Appearance style) {
        render(buffer,WIDTH,HEIGHT,style,menu -> {
            menu.shell(page,hover);
            menu.content(page,hover,0);
        });
    }

    static void paintShell(BufferedImage buffer,Appearance style) {
        render(buffer,WIDTH,HEIGHT,style,menu -> menu.shell(-1,-1));
    }

    static void paintStats(BufferedImage buffer,Appearance style) {
        render(buffer,FrameStats.WIDTH,FrameStats.HEIGHT,style,m -> {
            var context=m.g.getFontRenderContext();
            Font digits=SEMIBOLD.deriveFont(31f), label=MEDIUM.deriveFont(26f), unit=MEDIUM.deriveFont(24f);
            double numberCenter=digits.createGlyphVector(context,"0").getVisualBounds().getCenterY();
            for (int i=0;i<FrameStats.GLYPHS.length;i++) {
                Font font=i==12?unit:i>12?label:digits;
                var glyph=font.createGlyphVector(context,FrameStats.GLYPHS[i]);
                var bounds=glyph.getVisualBounds();
                // Keep the decimal point on the numbers' baseline, center other text by its ink.
                double center=i<=10?numberCenter:bounds.getCenterY();
                m.g.setColor(new Color(i>=12?m.secondary:m.text));
                m.g.drawGlyphVector(glyph,(float)(FrameStats.WIDTH*.5-bounds.getCenterX()),
                        (float)(FrameStats.ROW*(i+.5)-center));
            }
        });
    }

    static Rectangle linkBounds(int link) { return new Rectangle(LINKS[link]); }

    private static int selection(boolean light) { return light?0xd4d8ed:0x202020; }
    private static int selectedInk(boolean light) { return light?0x292c45:0xffffff; }
    /** Where the moving selection gives the icons another color. */
    static IconLayer.Selection selection(Appearance style,double sub,RectangularShape child,RectangularShape outline) {
        return new IconLayer.Selection(sub,(float)child.getMinY(),(float)child.getMaxY(),(float)outline.getMinY(),(float)outline.getMaxY(),
                selectedInk(style.light()));
    }

    // Both layers use identical glyph positions. The moving shape reveals only the
    // pixels under it, including parts of letters on the rows it passes through.
    static final class NavigationArt {
        private final BufferedImage base;
        private final TexturePaint selected;
        /** The texts of the links as they look on the page of the settings. */
        private final java.util.ArrayList<Letters.Line> lines=new java.util.ArrayList<>();
        private final boolean mute;
        private final AffineTransform pixels;
        /** The icons of the links. They are not on the picture. */
        IconLayer.Icon[] icons;

        NavigationArt(BufferedImage target,Appearance style) {
            mute=IconLayer.silent();
            int w=target.getWidth(), h=target.getHeight();
            pixels=AffineTransform.getScaleInstance((double)w/Navigation.MASK_W,(double)h/Navigation.MASK_H);
            base=labels(w,h,style,false);
            selected=new TexturePaint(labels(w,h,style,true),new Rectangle(0,0,w,h));
        }

        private BufferedImage labels(int w,int h,Appearance style,boolean active) {
            var image=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
            var places=new IconLayer.Places(image).listen(mute);
            places.run(()->render(image,Navigation.MASK_W,Navigation.MASK_H,style,m -> {
                if (active) {
                    m.g.setColor(new Color(selection(style.light())));
                    m.g.fillRect(0,0,Navigation.MASK_W,Navigation.MASK_H);
                }
                m.g.translate(Navigation.PAD-LINKS[HOME].x,-Navigation.TOP);
                if (!active) {
                    m.heading();
                    m.branch();
                }
                for (int i=0;i<LINKS.length;i++) m.linkLabel(i,active);
            }));
            if (!active) icons=places.icons();
            var chosen=LINKS[SETTINGS];
            double unit=(double)h/Navigation.MASK_H;
            for (var line:places.lines()) {
                double y=line.y()/unit+Navigation.TOP;
                if (active==(y>=chosen.y && y<chosen.y+chosen.height)) lines.add(line);
            }
            return image;
        }

        Letters.Line[] lines() { return lines.toArray(Letters.Line[]::new); }
        void paint(BufferedImage target,Navigation motion) {
            paint(target,motion.sub,motion.subOutline(),motion.outline());
        }

        void paint(BufferedImage target,double sub,Shape child,Shape outline) {
            var g=target.createGraphics();
            try {
                g.setComposite(AlphaComposite.Src);
                g.drawImage(base,0,0,null);
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                g.setPaint(selected);
                if (sub>0) {
                    g.setComposite(AlphaComposite.SrcOver.derive((float)sub));
                    g.fill(pixels.createTransformedShape(child));
                }
                g.setComposite(AlphaComposite.SrcOver);
                g.fill(pixels.createTransformedShape(outline));
            } finally {
                g.dispose();
            }
        }
    }

    static void paintHover(BufferedImage buffer,int link) {
        Rectangle r=LINKS[link];
        render(buffer,r.width,r.height,Appearance.DEFAULT,
                menu -> menu.box(0,0,r.width,r.height,20,0xffffff));
    }

    static void paintThemeButton(BufferedImage buffer,double progress) {
        render(buffer,80,80,Appearance.DEFAULT,menu -> ThemeIcon.draw(menu.g,40,40,progress));
    }

    // The upper part contains the title and panel, the lower part just the rows.
    static final int LAYER_X=LEFT-10, LAYER_W=PAGE_W-101, ROW_OFFSET=MAX_BOTTOM-ROW_TOP+25, LAYER_H=ROW_OFFSET+MAX_BOTTOM+10;
    private static final int LIGHT_CARD_EDGE=0xf2f2f2;
    static void paintLayers(BufferedImage buffer,int page,int hover,Appearance style) {
        render(buffer,LAYER_W,LAYER_H,style,menu -> {
            menu.g.translate(-LAYER_X,0);
            menu.content(page,hover,ROW_OFFSET);
        });
    }
    /** The title of Home, the words at their places on the cards, and below them the digits. home.fsh draws the rest. */
    static void paintHome(BufferedImage buffer,HomePage.Words words,Appearance style) {
        render(buffer,LAYER_W,LAYER_H,style,menu -> {
            menu.g.translate(-LAYER_X,0);
            menu.header(HOME);
            menu.home(words);
            menu.g.translate(LAYER_X,0);
            menu.homeDigits();
        });
    }
    private void home(HomePage.Words words) {
        var p=HomePage.CARDS[HomePage.HERO];
        // This card is a photo of space in both themes, so its words are always light.
        final int white=0xf6f3fa,gray=0xb7b0bd;
        label(words.greeting(),p.x()+40,p.y()+66,28,MEDIUM,gray);
        // A long name gets smaller instead of reaching the black hole.
        Font face=SEMIBOLD.canDisplayUpTo(words.name())<0?SEMIBOLD:new Font("Dialog",Font.BOLD,62);
        double wide=face.deriveFont(62f).getStringBounds(words.name(),g.getFontRenderContext()).getWidth();
        plain(words.name(),p.x()+38,p.y()+128,(int)Math.min(62,62*455/Math.max(1,wide)),face,white);
        label("features on",p.x()+40,p.y()+385,22,MEDIUM,gray,160);
        label("this session",p.x()+212,p.y()+385,22,MEDIUM,gray,HomePage.VERSION_X-232);
        plain(words.version(),p.x()+HomePage.VERSION_X,p.y()+340,43,SEMIBOLD,white);
        label("version",p.x()+HomePage.VERSION_X,p.y()+385,22,MEDIUM,gray);

        heading(HomePage.PLAYER,"Studio");
        heading(HomePage.QUICK,"Quick switches");
        heading(HomePage.PARTS,"Features");
        p=HomePage.CARDS[HomePage.SPEED];
        ending("GPU ms",p.x()+p.w()-28,p.y()+79,20,secondary);
        ending("average",p.x()+p.w()-124,p.y()+79,20,secondary);
        for (int i=0;i<HomePage.FAVORITES.length;i++) {
            var t=HomePage.tile(i);
            label(featureName(HomePage.FAVORITES[i][0],HomePage.FAVORITES[i][1]),t.x()+24,t.y()+118,25,MEDIUM,text,t.w()-40);
        }
        for (int i=0;i<HomePage.PAGES.length;i++) {
            var r=HomePage.row(i);
            label(NAMES[pageLink(HomePage.PAGES[i])],r.x()+60,r.y()+r.h()/2,27,MEDIUM,text,r.w()-150);
        }
    }
    private void heading(int card,String title) {
        var p=HomePage.CARDS[card];
        label(title,p.x()+73,p.y()+45,31,SEMIBOLD,text,p.w()-110);
    }
    private void ending(String s,int right,int cy,int size,int rgb) {
        label(s,right-(int)Math.round(MEDIUM.deriveFont((float)size).getStringBounds(Lang.of(s),g.getFontRenderContext()).getWidth()),cy,size,MEDIUM,rgb);
    }
    private void homeDigits() {
        var widths=new float[HomePage.GLYPHS.length()];
        for (int i=0;i<widths.length;i++)
            widths[i]=(float)SEMIBOLD.deriveFont(100f).getStringBounds(HomePage.GLYPHS,i,i+1,g.getFontRenderContext()).getWidth()/100;
        HomePage.widths=widths;
        HomePage.dayWidth=(float)MEDIUM.deriveFont(25f).getStringBounds(Lang.of("Day"),g.getFontRenderContext()).getWidth();
        for (var set:HomePage.ALL_DIGITS) for (int i=0;i<HomePage.GLYPHS.length();i++) {
            // On whole numbers a digit would stand a little beside the middle of its cell.
            var glyph=SEMIBOLD.deriveFont((float)set.size()).createGlyphVector(g.getFontRenderContext(),HomePage.GLYPHS.substring(i,i+1));
            var metrics=SEMIBOLD.deriveFont((float)set.size()).getLineMetrics("0",g.getFontRenderContext());
            g.setColor(new Color(set.white()?0xffffff:set.quiet()?secondary:text));
            g.drawGlyphVector(glyph,(float)(set.x()+(i+.5)*set.cell()-glyph.getLogicalBounds().getWidth()*.5),
                    set.y()+set.h()*.5f+(metrics.getAscent()-metrics.getDescent())*.5f);
        }
        for (int i=0;i<HomePage.WORDS.length;i++) {
            int x=HomePage.wordX(i),cy=HomePage.WORD_Y+HomePage.WORD_H/2,ink=HomePage.whiteWord(i)?0xffffff:secondary;
            String word=i==HomePage.CLEAR?Lang.sense("Clear","Clear sky"):HomePage.WORDS[i];
            if (HomePage.rightWord(i)) ending(word,x+HomePage.WORD_W,cy,27,ink);
            else label(word,x,cy,25,MEDIUM,ink,HomePage.WORD_W);
        }
    }

    static void render(BufferedImage buffer,int w,int h,Appearance style,Consumer<Menu> draw) {
        render(buffer,w,h,style,null,draw);
    }

    private static void render(BufferedImage buffer,int w,int h,Appearance style,BufferedImage base,Consumer<Menu> draw) {
        Graphics2D g = PaintTape.open(buffer);
        var places=IconLayer.begin(buffer,w,h);
        try {
            if (base==null) {
                g.setComposite(AlphaComposite.Clear);
                g.fillRect(0,0,buffer.getWidth(),buffer.getHeight());
            } else {
                g.setComposite(AlphaComposite.Src);
                g.drawImage(base,0,0,null);
            }
            g.setComposite(AlphaComposite.SrcOver);
            g.scale((double)buffer.getWidth()/w,(double)buffer.getHeight()/h);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            draw.accept(new Menu(g,style));
            if (style.light()) PaintTape.pixels(()->bleed(buffer));
        } finally {
            IconLayer.end(places);
            g.dispose();
        }
    }
    /**
     * An empty pixel is black. A picture that does not lie exactly on the pixels of the screen mixes it into the edge of a
     * card, and a light card gets a dark line there. So the empty pixels around a shape take its color and stay invisible.
     */
    private static void bleed(BufferedImage image) {
        int[] at=((DataBufferInt)image.getRaster().getDataBuffer()).getData();
        int w=image.getWidth(),end=at.length-w-1;
        for (int i=w+1;i<end;i++) {
            if (at[i]>>>24!=0) continue;
            int sides=at[i-1]|at[i+1]|at[i-w]|at[i+w],corners=at[i-w-1]|at[i-w+1]|at[i+w-1]|at[i+w+1];
            if ((sides|corners)>>>24==0) continue;
            int from=i;
            for (int k=0;k<8 && from==i;k++) {
                int j=i+switch(k) { case 0 -> -1; case 1 -> 1; case 2 -> -w; case 3 -> w; case 4 -> -w-1; case 5 -> 1-w; case 6 -> w-1; default -> w+1; };
                if (at[j]>>>24!=0) from=j;
            }
            at[i]=at[from]&0xffffff;
        }
    }

    final Graphics2D g;
    private Menu(Graphics2D g,Appearance style) {
        this.g = g;
        this.style = style;
        light = style.light();
        text = light ? 0x202129 : 0xeeeeee;
        secondary = light ? 0x555764 : 0xa5a5a5;
        muted = light ? 0x696b77 : 0x919191;
        card = light ? 0xffffff : 0x0b0b0b;
        line = light ? 0xc4cad8 : 0x1a1a1a;
    }

    private void shell(int page,int hover) {
        box(0,0,WIDTH,HEIGHT,36,light?0xfafafd:0x0e0e0e);
        // menu_glass.fsh draws the outlines of the window, of the pane and the line below its header.
        sidebar(page,hover);
        Shape pane = new RoundRectangle2D.Double(SIDE,15,PAGE_W,1369,52,52);
        g.setColor(new Color(light?0xffffff:0x060606));
        g.fill(pane);
        g.setClip(pane);
        // Friends, the Shader Editor, the totems and the cards of the Studio have their own scene behind everything.
        if (page!=FRIENDS && page!=SHADERS && page!=TOTEMS && page!=HUB) {
            var lines=light?LightBackground.CONTOURS:CONTOURS;
            g.drawImage(lines,SIDE,115,PAGE_W,PAGE_W*lines.getHeight()/lines.getWidth(),null);
        }
        g.setClip(null);
        zone(CONFIG_X-44,THEME_Y-44,88,88);
        MenuIcon.CONFIGS.draw(g,CONFIG_X,THEME_Y,56,light?0x008d91:0x45e4ce);
    }

    private void content(int page,int hover,int offset) {
        header(page);
        if (PageMotion.list(page)) {
            // Leave a stretchable section below the last full row.
            int bottom=offset==0?cardBottom(page):MAX_BOTTOM;
            int tail=partialRow(page)?panelRight(page)-(COLUMNS-rowCount(page)%COLUMNS)*CELL_W:panelRight(page);
            step=fullBottom(page);
            if (page==HUD) panel(MenuIcon.HUD,"HUD",bottom,panelRight(page),tail);
            else if (page==FIRST_PERSON) panel(MenuIcon.TARGET,"First Person",bottom,panelRight(page),tail);
            else if (page==PLAYERS) panel(MenuIcon.PLAYERS,"Players",bottom,panelRight(page),tail);
            else if (page==HELPER) panel(MenuIcon.HELPER,"Helper",bottom,panelRight(page),tail);
            else if (page==POINTS) panel(MenuIcon.WAYPOINT,"Markers",bottom,panelRight(page),tail);
            else if (page==AUCTION) panel(MenuIcon.AUCTION,"Auction",bottom,panelRight(page),tail);
            else if (page==COMBAT) panel(MenuIcon.SWORDS,"Combat",bottom,panelRight(page),tail);
            else if (page==VISUALS) panel(MenuIcon.GLOBE,"World",bottom,panelRight(page),tail);
            else panel(MenuIcon.BRUSH,"Appearance",bottom,panelRight(page),tail);
            g.translate(0,offset);
            Row[] items=features(page);
            for (int i=0;i<items.length;i++) {
                int x=cellX(i), y=cellY(i);
                int wide=CARD_W+(items[i]==LANGUAGE_ROW?CELL_W:0);
                box(x+CARD_INSET_X,y+CARD_INSET_Y,wide,CARD_H,CARD_RADIUS,light?0xf0f2f8:0x151515);
                zone(x+CARD_INSET_X,y+CARD_INSET_Y,wide,CARD_H);
                items[i].icon.draw(g,x+54,y+SWITCH_Y,36,light?secondary:0xc9c9c9);
                label(items[i].title,x+88,y+SWITCH_Y,31,SEMIBOLD,text,page==SETTINGS?CELL_W-128:CELL_W-213);
                if (offset==0 && page!=SETTINGS) gear(page,i,hover,actionX(i),y+ACTION_Y,ServerPolicy.DEFAULT);
            }
            if (offset==0 && page==SETTINGS) {
                sliderBackground(hover);
                slider(hover,style.size(),Appearance.MIN,Appearance.MAX);
                accentButton(hover);
                swatch();
                g.translate(2*CELL_W,0);
                sliderBackground(-1);
                slider(-1,HudSettings.blur(),0,100);
                g.translate(-2*CELL_W,CELL_H);
                sliderBackground(-1);
                slider(-1,HudSettings.menuOpacity(),0,100);
                g.translate(CELL_W,0);
                settingsButton(MenuIcon.SPEAKER,hover==UI_SOUNDS);
                g.translate(CELL_W,0);
                titleButtons(hover,HudSettings.titleAccent());
                g.translate(-2*CELL_W,CELL_H);
                settingsButton(MenuIcon.HUD,hover==WIDGETS);
            }
        } else if (page!=STUDIO && page!=FRIENDS && page!=SHADERS && page!=TOTEMS && page!=HUB) emptyPage(page);
    }

    static final String NAME="Nova Visuals";
    /** In white: the logo, the name, and the digits on the line of the name, right after it. Returns the end of the name. */
    static int paintTitle(BufferedImage image,String version) {
        var end=new int[1];
        render(image,TitleMark.W,TitleMark.H,Appearance.DEFAULT,m -> {
            var g=m.g;
            g.translate(-TitleMark.X,-TitleMark.Y);
            NovaMark.fill(g,74,62,88,Color.WHITE);
            m.plain(NAME,138,62,39,BOLD,0xffffff);
            var context=g.getFontRenderContext();
            Font name=BOLD.deriveFont(39f),digits=SEMIBOLD.deriveFont(Map.of(TextAttribute.SIZE,25f,TextAttribute.TRACKING,.035f));
            float right=138+(float)name.getStringBounds(NAME,context).getWidth(),left=right+11,room=TitleMark.X+TitleMark.W-38-left;
            float width=(float)digits.getStringBounds(version,context).getWidth();
            if (width>room) digits=digits.deriveFont(25f*room/width);
            var metrics=name.getLineMetrics(NAME,context);
            g.setFont(digits);
            g.setColor(Color.WHITE);
            g.drawString(version,left,62+(metrics.getAscent()-metrics.getDescent())/2);
            end[0]=Math.round(right+3);
        });
        return end[0];
    }

    private void sidebar(int page, int hover) {
        // TitleMark draws the logo, the name and the version.
        box(25,130,LINK_W,75,20,light?0xe4e7ef:0x1b1b1b);
        if (light) {
            stroke(1.6f,0xc7ccda);
            g.drawRoundRect(25,130,LINK_W,75,40,40);
        }
        searchHint();
        if (page<0) return;
        heading();
        branch();
        for (int i=0;i<LINKS.length;i++) {
            Rectangle r = LINKS[i];
            boolean active = activeLink(i,page);
            if (active || i==hover) {
                box(r.x,r.y,r.width,r.height,20,active?selection(light):light?0xe8ebf3:0x181818);
            }
            linkLabel(i,active);
        }
    }

    /** It is the first line of the list and scrolls away with it. */
    private void heading() { label("General",54,265,26,MEDIUM,light?0x757785:0x717171); }
    /** The line beside the pages inside Visuals. It scrolls with them. */
    private void branch() {
        stroke(1.5f,light?0xbcc3d3:0x212121);
        g.drawLine(69,LINKS[WORLD].y+11,69,LINKS[FIRST_PERSON].y+LINKS[FIRST_PERSON].height-10);
    }

    static String rowName(int i) { return ROWS[i].title; }
    static String rowDetail(int i) { return ROWS[i].detail; }
    static String hudName(int i) { return HUD_ROWS[i].title; }
    static String combatName(int i) { return i<COMBAT_ROWS.length?COMBAT_ROWS[i].title:WIDGET_OPTIONS[i-COMBAT_ROWS.length].title; }

    /** The field of the search, and at its end the key that opens it, later the cross. */
    static final int FIELD_W=LINK_W-24, SLASH_X=LINK_W-40;
    private void searchHint() {
        zone(25,130,LINK_W,75);
        MenuIcon.SEARCH.draw(g,65.,168.,36.324,light?0x575968:0xbcbcbc);
        label("Search",93,168,29,REGULAR,muted);
        box(SLASH_X,146,43,43,13,light?0xfafafa:0x252525);
        stroke(1.2f,light?0xd2d2dc:0x414141);
        g.drawRoundRect(SLASH_X,146,43,43,26,26);
        label("/",SLASH_X+16,168,25,MEDIUM,muted);
    }

    static void paintInput(BufferedImage image,Appearance style,MenuSearch search,double p,double blink) {
        render(image,FIELD_W,56,style,m -> {
            var g=m.g;
            g.translate(-37,-140);
            m.box(37,140,FIELD_W,56,8,m.light?0xe4e7ef:0x1b1b1b);
            if (p<1) {
                g.setComposite(AlphaComposite.SrcOver.derive((float)(1-p)));
                g.translate(0,-9*p);
                m.searchHint();
                g.translate(0,9*p+8*(1-p));
            }
            g.setComposite(AlphaComposite.SrcOver.derive((float)p));
            if (!search.query.isEmpty()) {
                m.zone(SLASH_X,146,43,43);
                MenuIcon.CROSS.draw(g,SLASH_X+21,167,33,m.secondary);
            }
            g.clipRect(45,140,SLASH_X-49,55);
            Font face=REGULAR.canDisplayUpTo(search.query)<0?REGULAR:new Font("Dialog",Font.PLAIN,29);
            Font font=face.deriveFont(29f);
            var context=g.getFontRenderContext();
            int caret=(int)Math.round(font.getStringBounds(search.query,0,search.caret,context).getWidth());
            int anchor=(int)Math.round(font.getStringBounds(search.query,0,search.anchor,context).getWidth());
            int left=52-Math.max(0,caret-(SLASH_X-66));
            if (anchor!=caret) {
                g.setComposite(AlphaComposite.SrcOver.derive((float)(.32*p)));
                m.box(left+Math.min(anchor,caret),147,Math.abs(anchor-caret),41,5,style.accent());
                g.setComposite(AlphaComposite.SrcOver.derive((float)p));
            }
            m.plain(search.query,left,167,29,face,m.text);
            if (blink>0) {
                g.setComposite(AlphaComposite.SrcOver.derive((float)(p*blink)));
                m.box(left+caret,149,3,36,2,m.light?0x474c68:m.text);
            }
        });
    }

    static final int HIGHLIGHT_X=LEFT+8, HIGHLIGHT_W=PAGE_W-136;

    static final int FRAME_TILE=320, FRAME_CORNER=144;
    static final int BADGE_W=434, BADGE_H=88;
    static final int GLINT_W=430, GLINT_H=22;

    static void paintScaleFrame(BufferedImage image) {
        render(image,FRAME_TILE,FRAME_TILE,Appearance.DEFAULT,m -> {
            var g=m.g;
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
            // Fade the inner edge to a light wash, keeping the outside radius exact.
            g.setColor(new Color(255,255,255,180));
            g.fillRoundRect(0,0,FRAME_TILE,FRAME_TILE,72,72);
            g.setComposite(AlphaComposite.Src);
            for (int i=3;i<=64;i++) {
                int side=FRAME_TILE-2*i, arc=Math.max(8,72-2*i);
                int alpha=9+(int)Math.round(49*Math.exp(-(i-3)/15.0));
                g.setColor(new Color(255,255,255,alpha));
                g.fillRoundRect(i,i,side,side,arc,arc);
            }
            g.setComposite(AlphaComposite.SrcOver);
            // Short luminous corner brackets sit on the same radius as the shell.
            var corner=new Path2D.Float();
            corner.moveTo(103,3);
            corner.lineTo(36,3);
            corner.curveTo(18,3,3,18,3,36);
            corner.lineTo(3,103);
            for (int i=0;i<4;i++) {
                g.setPaint(new RadialGradientPaint(30,30,112,
                        new float[]{0,1},new Color[]{new Color(255,255,255,73),new Color(255,255,255,0)}));
                g.fillRoundRect(0,0,FRAME_TILE,FRAME_TILE,72,72);
                g.setStroke(new BasicStroke(6,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
                g.setColor(Color.WHITE);
                g.draw(corner);
                g.rotate(Math.PI/2,FRAME_TILE/2,FRAME_TILE/2);
            }
        });
    }

    static void paintScaleGlint(BufferedImage image) {
        render(image,GLINT_W,GLINT_H,Appearance.DEFAULT,m -> {
            var g=m.g;
            g.translate(GLINT_W/2,GLINT_H/2);
            g.scale(GLINT_W/2.0,GLINT_H/2.0);
            g.setPaint(new RadialGradientPaint(0,0,1,new float[]{0,.48f,1},
                    new Color[]{new Color(0x99ffffff,true),new Color(0x32ffffff,true),new Color(0xffffff,true)}));
            g.fillRect(-1,-1,2,2);
            g.scale(1,.14);
            g.fillRect(-1,-1,2,2);
        });
    }

    static void paintBadgeBackground(BufferedImage image,Appearance style,int accent) {
        render(image,BADGE_W,BADGE_H,style,m -> {
            var g=m.g;
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
            var pill=new RoundRectangle2D.Float(1,1,BADGE_W-2,BADGE_H-2,54,54);
            g.setColor(new Color(m.light?0xfdfdff:DARK_CONTROL));
            g.fill(pill);
            g.setPaint(new GradientPaint(0,0,new Color(0x28_000000|accent,true),
                    m.light?BADGE_W:198,0,new Color(accent,true)));
            g.fill(pill);
            g.setStroke(new BasicStroke(2));
            g.setColor(new Color(0x80_000000|accent,true));
            g.draw(pill);
            g.setColor(new Color(0x26_000000|accent,true));
            g.fillRoundRect(15,14,60,60,32,32);
            m.stroke(3.6f,accent);
            g.drawLine(32,57,58,31);
            g.drawPolyline(new int[]{32,32,45},new int[]{44,57,57},3);
            g.drawPolyline(new int[]{45,58,58},new int[]{31,31,44},3);
            m.stroke(2,m.light?0xd0d1de:DARK_DIVIDER);
            g.drawLine(198,24,198,64);
        });
    }

    static void paintScaleBadge(BufferedImage image,BufferedImage base,Appearance style,int percent,int width,int height) {
        render(image,BADGE_W,BADGE_H,style,base,m -> {
            var g=m.g;
            String amount=percent+"%";
            int len=g.getFontMetrics(SEMIBOLD.deriveFont(34f)).stringWidth(amount);
            m.plain(amount,137-len/2,44,34,SEMIBOLD,m.light?m.text:0xffffff);
            String pixels=width+" × "+height+" px";
            len=g.getFontMetrics(MEDIUM.deriveFont(25f)).stringWidth(pixels);
            m.plain(pixels,315-len/2,44,25,MEDIUM,m.light?m.secondary:0xd4d4d4);
        });
    }

    // A white mask tinted by the current accent when the GPU draws each pulse.
    static void paintResultHighlight(BufferedImage image,int width,int height) {
        render(image,width,height,Appearance.DEFAULT,m -> {
            m.g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
            // Keep the entire stroke inside the rounded card, including its corners.
            float stroke=2.6f;
            float arc=2*CARD_RADIUS-stroke;
            var shape=width==CELL_W && height==CELL_H
                    ?new RoundRectangle2D.Float(CARD_INSET_X+stroke/2,CARD_INSET_Y+stroke/2,
                            CARD_W-stroke,CARD_H-stroke,arc,arc)
                    :new RoundRectangle2D.Float(4,10,width-8,height-20,36,36);
            m.g.setPaint(new GradientPaint(0,0,new Color(0x49ffffff,true),
                    width,0,new Color(0x20ffffff,true)));
            m.g.fill(shape);
            m.g.setStroke(new BasicStroke(stroke));
            m.g.setColor(new Color(0xcaffffff,true));
            m.g.draw(shape);
        });
    }

    static void paintResults(BufferedImage image,Appearance style,MenuSearch search) {
        render(image,MenuSearch.WIDTH,MenuSearch.PICTURE,style,m -> {
            // Smoothing also reads the empty pixels around a row. In the color of the list they leave no dark fringe.
            m.g.setColor(alpha(m.light?0xfafafd:0x0e0e0e,2));
            m.g.fillRect(0,0,MenuSearch.WIDTH,MenuSearch.PICTURE);
            int count=search.results.size();
            m.label(count==0?"No results":Lang.count(count,"1 result","{0} results"),41,43,26,MEDIUM,m.muted);
            if (count==0) {
                m.label("Try another name",41,MenuSearch.HEADER+38,27,REGULAR,m.secondary,LINK_W-70);
            }
            for (int i=0;i<count;i++) {
                var hit=search.results.get(i);
                int h=search.rowHeight(), y=MenuSearch.HEADER+i*h+h/2;
                boolean active=i==search.selected;
                if (hit.studio()) {
                    m.studioResult(hit,search.rowTop(i)+MenuSearch.STAGE_INSET,search.rowWidth(),search.stageHeight(),active);
                    continue;
                }
                if (active) m.box(MenuSearch.ROW_X,y-h/2+3,search.rowWidth(),h-6,20,selection(m.light));
                int ink=active?(m.light?0x292c45:0xffffff):m.secondary;
                int link=pageLink(hit.page());
                m.zone(MenuSearch.ROW_X,y-h/2+3,search.rowWidth(),h-6);
                if (hit.configs()) MenuIcon.CONFIGS.draw(m.g,60,y,37,active?ink:m.muted);
                else m.navIcon(link,60,y,37,active?ink:m.muted);
                m.label(hit.name(),97,y-16,29,MEDIUM,ink,search.rowWidth()-90-(active?36:0));
                m.label(hit.configs()?"Nova Visuals":subLink(link)?Lang.of(NAMES[VISUALS])+"  /  "+Lang.of(NAMES[link]):NAMES[link],97,y+20,22,REGULAR,m.muted,search.rowWidth()-90-(active?36:0));
                if (active) {
                    m.stroke(3,ink);
                    int tip=search.rowWidth()-22;
                    m.g.drawLine(tip-9,y-9,tip,y);
                    m.g.drawLine(tip,y,tip-9,y+9);
                }
            }
        });
    }

    /** A white dot. The scrollbar of the search is put together from its halves and its middle. */
    static final int DOT=16, DOT_EDGE=2;
    static void paintDot(BufferedImage image) {
        render(image,DOT,DOT,Appearance.DEFAULT,m -> {
            m.whiten(DOT);
            // The empty edge lets the bar move and grow by less than a pixel.
            m.g.setColor(Color.WHITE);
            m.g.fill(new Ellipse2D.Float(DOT_EDGE,DOT_EDGE,DOT-2*DOT_EDGE,DOT-2*DOT_EDGE));
        });
    }
    /** Smoothing also reads the empty pixels around a white mask. Black ones would leave a dark fringe. */
    private void whiten(int size) {
        g.setColor(alpha(0xffffff,1));
        g.fillRect(0,0,size,size);
    }
    static final int STUDIO_STAR=32;
    static void paintStudioStar(BufferedImage image) {
        render(image,STUDIO_STAR,STUDIO_STAR,Appearance.DEFAULT,m -> {
            float c=STUDIO_STAR*.5f;
            m.whiten(STUDIO_STAR);
            m.g.setPaint(new RadialGradientPaint(c,c,c*.62f,new float[]{0,1},new Color[]{new Color(0x66ffffff,true),new Color(0x00ffffff,true)}));
            m.g.fill(new Ellipse2D.Float(0,0,2*c,2*c));
            var ray=new Path2D.Float();
            for (int i=0;i<8;i++) {
                double a=i*Math.PI/4,r=i%2==0?c*.92:c*.17;
                if (i==0) ray.moveTo(c+r*Math.cos(a),c+r*Math.sin(a));
                else ray.lineTo(c+r*Math.cos(a),c+r*Math.sin(a));
            }
            ray.closePath();
            m.g.setColor(Color.WHITE);
            m.g.fill(ray);
        });
    }

    private static Color alpha(int rgb,int alpha) { return new Color(alpha<<24|rgb&0xffffff,true); }

    /** A feature of the Studio: its icon and name in line with the other results, and a drawing of it, see StudioCard. */
    private void studioResult(MenuSearch.Hit hit,int y,int w,int h,boolean active) {
        int x=MenuSearch.ROW_X,cy=y+h/2,tile=Math.min(48,h-16);
        StudioCard.paint(g,hit.index(),x,y,w,h,MenuSearch.STAGE_RADIUS,StudioPanel.card(0),StudioPanel.card(1),light,active);
        int accent=gearColor(active);
        g.setColor(alpha(style.visibleAccent(),light?(active?62:44):(active?66:46)));
        g.fillRoundRect(60-tile/2,cy-tile/2,tile,tile,26,26);
        zone(x,y,w,h);
        hit.icon().draw(g,60,cy,30,accent);
        label(hit.name(),97,cy-16,29,active?SEMIBOLD:MEDIUM,text,w-90-(active?36:0));
        label(hit.index()==0?"Your character":"Studio",97,cy+20,22,REGULAR,light?0x4c5366:0xb6b6bc,w-90-(active?36:0));
        if (active) {
            stroke(3,light?0x292c45:0xffffff);
            int tip=w-22;
            g.drawLine(tip-9,cy-9,tip,cy);
            g.drawLine(tip,cy,tip-9,cy+9);
        }
    }

    private void linkLabel(int i,boolean active) {
        Rectangle r = LINKS[i];
        boolean sub=subLink(i);
        int y = r.y+r.height/2;
        int selectedInk=selectedInk(light);
        zone(r.x,r.y,r.width,r.height);
        navIcon(i,sub?122:70,y,sub?35:40,active ? selectedInk : muted);
        label(NAMES[i],sub?157:108,y,sub?30:32,MEDIUM,active ? selectedInk : secondary,r.x+r.width-14-(sub?157:108));
    }

    // The title of a page. A tab inside Visuals has the way back in front of it, a button with a picture of its own:
    // the name, the name under the cursor and the icon, each in its own row.
    private static final int TITLE_X=LEFT,TITLE_Y=64,TITLE_ICON=35,TITLE_NAME=TITLE_ICON+10;
    private static int backLength(int link) { return TITLE_NAME+(int)Math.ceil(MEDIUM.deriveFont(32f)
            .getStringBounds(NAMES[link],new java.awt.font.FontRenderContext(null,true,true)).getWidth()); }
    private static final int TO_VISUALS=backLength(VISUALS),TO_STUDIO=backLength(STUDIO),BACK_LENGTH=Math.max(TO_VISUALS,TO_STUDIO);
    private static int backLength(boolean studio) { return studio?TO_STUDIO:TO_VISUALS; }
    static final double BACK_GROWTH=1.09;
    static final int BACK_Y=TITLE_Y,BACK_ROW=72;
    static final int BACK_W=(int)(BACK_LENGTH*BACK_GROWTH)/2*2+16,BACK_H=3*BACK_ROW;
    static int backX(int page) { return TITLE_X+backLength(studioPage(page))/2; }
    /** From a tab to Visuals, and from what is behind the cards of the Studio to them. */
    static boolean hasBack(int page) { return subLink(pageLink(page)) || page==STUDIO || page==TOTEMS; }
    static boolean overBack(int page,double x,double y) {
        return hasBack(page) && Math.abs(x-backX(page))<=backLength(studioPage(page))*.5+9 && Math.abs(y-BACK_Y)<=30;
    }

    private void header(int page) {
        // The switch beside it says where one is.
        if (page==STUDIO || page==TOTEMS) return;
        int link=pageLink(page),x=TITLE_X;
        if (hasBack(page)) {
            label("/",x+TO_VISUALS+21,TITLE_Y,32,REGULAR,muted);
            x+=TO_VISUALS+57;
        }
        zone(x,TITLE_Y-30,TITLE_NAME+g.getFontMetrics(SEMIBOLD.deriveFont(32f)).stringWidth(Lang.of(NAMES[link])),60);
        navIcon(link,x+TITLE_ICON/2,TITLE_Y,TITLE_ICON,text);
        label(NAMES[link],x+TITLE_NAME,TITLE_Y,32,SEMIBOLD,text);
    }
    static void paintBack(BufferedImage image,Appearance style,boolean studio) {
        render(image,BACK_W,BACK_H,style,m -> {
            var g=m.g;
            int length=backLength(studio),left=(BACK_W-length)/2,cy=BACK_ROW/2;
            String name=NAMES[studio?STUDIO:VISUALS];
            m.label(name,left+TITLE_NAME,cy,32,MEDIUM,m.muted,length-TITLE_NAME);
            m.zone(0,2*BACK_ROW,BACK_W,BACK_ROW);
            if (studio) MenuIcon.BACK.draw(g,left+TITLE_ICON/2,2*BACK_ROW+cy,TITLE_ICON,m.muted);
            else m.navIcon(VISUALS,left+TITLE_ICON/2,2*BACK_ROW+cy,TITLE_ICON,m.muted);
            // At its full size already, so that it stays sharp there.
            g.translate(BACK_W*.5,BACK_ROW+cy);
            g.scale(BACK_GROWTH,BACK_GROWTH);
            m.label(name,TITLE_NAME-length/2,0,32,MEDIUM,m.text,length-TITLE_NAME);
        });
    }

    private int step;
    private void panel(MenuIcon icon,String title,int bottom) {
        panel(icon,title,bottom,2075,2075);
    }

    private void panel(MenuIcon icon,String title,int bottom,int right,int tail) {
        int titleX=LEFT+85;
        int end = titleX+33+g.getFontMetrics(SEMIBOLD.deriveFont(38f)).stringWidth(Lang.of(title));
        // A single contour keeps the reverse corner at the tab seamless at any scale.
        Path2D p = new Path2D.Double();
        p.moveTo(LEFT,195);
        p.quadTo(LEFT,170,LEFT+25,170);
        p.lineTo(end-25,170);
        p.quadTo(end,170,end,195);
        p.lineTo(end,225);
        p.quadTo(end,245,end+20,245);
        p.lineTo(right-25,245);
        p.quadTo(right,245,right,270);
        if (tail<right) {
            int stepY=step;
            p.lineTo(right,stepY-25);
            p.quadTo(right,stepY,right-25,stepY);
            p.lineTo(tail+22,stepY);
            p.quadTo(tail,stepY,tail,stepY+22);
        }
        p.lineTo(tail,bottom-25);
        p.quadTo(tail,bottom,tail-25,bottom);
        p.lineTo(LEFT+25,bottom);
        p.quadTo(LEFT,bottom,LEFT,bottom-25);
        p.closePath();
        drawCard(p);
        zone(LEFT,170,end-LEFT,75);
        icon.draw(g,LEFT+50,206,41,text);
        label(title,titleX,206,38,SEMIBOLD,text);
    }

    private void drawCard(Shape shape) {
        Graphics2D edge=(Graphics2D)g.create();
        try {
            edge.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
            edge.setColor(new Color(card));
            edge.fill(shape);
            // Bake the 5% tint into the edge. Filtering low-alpha white against
            // opaque dark pixels otherwise produces bright speckles on curves.
            edge.setComposite(AlphaComposite.SrcAtop);
            edge.setStroke(new BasicStroke(2.4f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            edge.setColor(new Color(light?LIGHT_CARD_EDGE:0x171717));
            edge.draw(shape);
        } finally {
            edge.dispose();
        }
    }

    static final int THEME_X=2068, THEME_Y=65, SLIDER_X=GRID_X+108, SLIDER_Y=ROW_TOP+ACTION_Y, SLIDER_W=CELL_W-315;
    static final int CONFIGS=50, CONFIG_X=THEME_X-92;
    static final int THEME_BUTTON=10, SIZE_CONTROL=11, PALETTE=12, PALETTE_OPEN=13;
    static final int SMALLER=14, LARGER=15;
    static final int SHORTCUT=16, SHORTCUT_TOP=ROW_TOP+3*CELL_H+35, SHORTCUT_Y=SHORTCUT_TOP+90, SHORTCUT_H=426;
    /** Below the key of the menu: who is playing. The middle of the row and its button. */
    static final int ACCOUNT=49, ACCOUNT_Y=SHORTCUT_Y+225, ACCOUNT_X=1580, ACCOUNT_W=440;
    static final int OPACITY=32, OPACITY_LESS=33, OPACITY_MORE=34;
    static final int BLUR=20, BLUR_LESS=21, BLUR_MORE=22;
    static final int EDIT_LAYOUT=18, UI_SOUNDS=43, TITLE_VIOLET=44, TITLE_ACCENT=45, WIDGETS=48;

    // Card actions use a separate range. Every row gets a switch and a gear, including appended panels.
    private static final int CARD_BASE=0x10000;
    private static int switchId(int row) { return CARD_BASE+2*row; }
    private static int gearId(int row) { return switchId(row)+1; }
    static int switchIndex(int id) { return id>=CARD_BASE && (id&1)==0?(id-CARD_BASE)/2:-1; }
    static int gearIndex(int id) { return id>=CARD_BASE && (id&1)==1?(id-CARD_BASE)/2:-1; }
    static final int GEAR=gearId(0), ARMOR_GEAR=gearId(1), POTION_GEAR=gearId(2), WATERMARK=switchId(4);
    static int worldGear(int row) { return gearId(row); }

    static final int SHORTCUT_OFFSET=ROW_TOP-(SHORTCUT_Y-SHORTCUT_TOP);
    private static final int MINUS_X=SLIDER_X-42, PLUS_X=SLIDER_X+SLIDER_W+42;
    static final int CONTROLS_W=GEARS_W, CONTROLS_H=176, GLASS_H=CONTROLS_H/2*5;

    static int controlAt(int page,double x,double y) {
        if (Math.abs(x-THEME_X)<=44 && Math.abs(y-THEME_Y)<=44) return THEME_BUTTON;
        if (Math.abs(x-CONFIG_X)<=44 && Math.abs(y-THEME_Y)<=44) return CONFIGS;
        if (page==SETTINGS && x>=ACCOUNT_X && x<ACCOUNT_X+ACCOUNT_W && Math.abs(y-ACCOUNT_Y)<=50) return ACCOUNT;
        int i=cellAt(page,x,y);
        if (i<0) return -1;
        if (widgetPage(page) && overSwitch(i,x,y)) return switchId(i);
        if (x<actionX(i) || x>=actionX(i)+GEARS_W || Math.abs(y-cellY(i)-ACTION_Y)>ACTION_H/2) return -1;
        if (widgetPage(page)) return gearId(i);
        if (page!=SETTINGS) return -1;
        Row option=APPEARANCE_ROWS[i];
        if (option==ACCENT_ROW) return PALETTE;
        if (option==SOUNDS_ROW) return UI_SOUNDS;
        if (option==TITLE_ROW) return x<actionX(i)+GEARS_W/2?TITLE_VIOLET:TITLE_ACCENT;
        if (option==WIDGETS_ROW) return WIDGETS;
        if (option!=SCALE_ROW && option!=BLUR_ROW && option!=OPACITY_ROW) return -1;
        x-=cellX(i)-GRID_X;
        if (Math.abs(x-MINUS_X)<=30) return option==BLUR_ROW?BLUR_LESS:option==OPACITY_ROW?OPACITY_LESS:SMALLER;
        if (Math.abs(x-PLUS_X)<=30) return option==BLUR_ROW?BLUR_MORE:option==OPACITY_ROW?OPACITY_MORE:LARGER;
        return x>MINUS_X && x<PLUS_X?(option==BLUR_ROW?BLUR:option==OPACITY_ROW?OPACITY:SIZE_CONTROL):-1;
    }

    static void paintShortcut(BufferedImage image,Appearance style,java.util.List<Integer> keys,boolean hot,
                              RoundRectangle2D bounds,boolean detached,String account,boolean accountHot) {
        render(image,LAYER_W,SHORTCUT_H,style,m -> {
            m.g.translate(-LAYER_X,-SHORTCUT_OFFSET);
            int y=ACCOUNT_Y-SHORTCUT_TOP+SHORTCUT_OFFSET;
            m.panel(MenuIcon.KEYBOARD,"Menu & account",565);
            m.feature(SHORTCUT_ROW,340);
            m.g.setColor(new Color(m.line));
            m.g.fillRect(LEFT+35,y-66,2075-2*35-LEFT,2);
            m.feature(ACCOUNT_ROW,y);
            ShortcutArt.account(m.g,style,account,accountHot,y);
            ShortcutArt.binding(m.g,style,keys,hot,bounds,detached);
        });
    }

    static void paintGlassControls(BufferedImage image,Appearance style,int hover,int value,int opacityHover,int opacity,boolean soundsHover,
                                   int titleHover,boolean titleAccent,boolean widgetsHover) {
        render(image,CONTROLS_W,GLASS_H,style,m -> {
            m.g.translate(-actionX(0),-SLIDER_Y+CONTROLS_H/4);
            m.sliderBackground(hover);
            m.slider(hover,value,0,100);
            m.g.translate(0,CONTROLS_H/2);
            m.sliderBackground(opacityHover);
            m.slider(opacityHover,opacity,0,100);
            m.g.translate(0,CONTROLS_H/2);
            m.settingsButton(MenuIcon.SPEAKER,soundsHover);
            m.g.translate(0,CONTROLS_H/2);
            m.titleButtons(titleHover,titleAccent);
            m.g.translate(0,CONTROLS_H/2);
            m.settingsButton(MenuIcon.HUD,widgetsHover);
        });
    }

    private void settingsButton(MenuIcon icon,boolean hot) {
        int x=actionX(0),center=x+GEARS_W/2;
        box(x,SLIDER_Y-ACTION_H/2,GEARS_W,ACTION_H,18,gridControlColor(hot));
        zone(x,SLIDER_Y-ACTION_H/2,GEARS_W,ACTION_H);
        icon.draw(g,center-73-spread("Settings",27),SLIDER_Y,35,gearColor(hot));
        centeredControl("Settings",center+20,SLIDER_Y,27,hot?text:secondary);
    }

    private void titleButtons(int hover,boolean accent) {
        int left=actionX(0),half=GEARS_W/2;
        box(left,SLIDER_Y-ACTION_H/2,GEARS_W,ACTION_H,18,gridControlColor(false));
        for (int i=0;i<2;i++) {
            boolean on=accent==(i==1),hot=hover==TITLE_VIOLET+i;
            if (on || hot) {
                g.setColor(on?new Color(0x40000000|style.visibleAccent(),true):new Color(gridControlColor(true)));
                g.fillRoundRect(left+i*half+6,SLIDER_Y-ACTION_H/2+6,half-12,ACTION_H-12,26,26);
            }
            centeredControl(i==0?"Violet":"Accent",left+i*half+half/2,SLIDER_Y,26,on || hot?text:secondary,half-18);
        }
    }

    static int percentAt(double x,int cell) {
        return Math.clamp((int)Math.round((x-cellX(cell)+GRID_X-SLIDER_X)*100/SLIDER_W),0,100);
    }

    static int sizeAt(double x) {
        return Math.clamp(Appearance.MIN+(int)Math.round((x-SLIDER_X)*(Appearance.MAX-Appearance.MIN)/SLIDER_W),Appearance.MIN,Appearance.MAX);
    }

    private void feature(Row row,int y) {
        zone(LEFT+20,y-50,420,100);
        row.icon.draw(g,LEFT+57,y,37,light?secondary:0xc9c9cc);
        label(row.title,LEFT+93,y,32,SEMIBOLD,text,345);
    }

    static void paintControlBackground(BufferedImage image,int hover,Appearance style) {
        render(image,CONTROLS_W,CONTROLS_H,style,m -> {
            m.g.translate(-actionX(0),-SLIDER_Y+CONTROLS_H/4);
            m.sliderBackground(hover);
            m.g.translate(-CELL_W,CONTROLS_H/2);
            m.accentButton(hover);
        });
    }

    static void paintControls(BufferedImage image,BufferedImage base,int hover,Appearance style,double scale,boolean sliderOnly) {
        render(image,CONTROLS_W,CONTROLS_H,style,base,m -> {
            m.g.translate(-actionX(0),-SLIDER_Y+CONTROLS_H/4);
            m.slider(hover,scale,Appearance.MIN,Appearance.MAX);
            if (!sliderOnly) {
                m.g.translate(-CELL_W,CONTROLS_H/2);
                m.swatch();
            }
        });
    }

    static void paintGear(BufferedImage image,int page,int hover,Appearance style,ServerPolicy policy) {
        render(image,GEARS_W,GEARS_H,style,m -> {
            int h=GEAR_H;
            for (int i=0;i<rowCount(page);i++) m.gear(page,i,hover,0,i*h+h/2,policy);
        });
    }

    int gearColor(boolean hot) {
        int c=style.visibleAccent();
        int lift=light?(hot?15:8):(hot?46:25);
        int rgb=0;
        for (int shift=0;shift<=16;shift+=8) {
            int v=c>>shift&255;
            rgb|=(v+(255-v)*lift/100)<<shift;
        }
        return rgb;
    }

    private int gridControlColor(boolean hot) {
        return light?(hot?0xdce1ef:0xe4e8f1):(hot?0x303030:0x222222);
    }

    static Widget gearTarget(int page,int control) {
        int i=gearIndex(control);
        return i>=0 && widgetPage(page) && i<rowCount(page)?features(page)[i].widget:null;
    }

    static boolean isGear(int page,int control) {
        return gearTarget(page,control)!=null;
    }

    private void gear(int page,int i,int hover,int x,int y,ServerPolicy policy) {
        boolean hot=hover==gearId(i);
        box(x,y-ACTION_H/2,GEARS_W,ACTION_H,18,gridControlColor(hot));
        int center=x+GEARS_W/2;
        zone(x,y-ACTION_H/2,GEARS_W,ACTION_H);
        var access=policy.access(featureWidget(page,i));
        if (access!=ServerPolicy.Access.ALLOWED) {
            String title=access==ServerPolicy.Access.BLOCKED?"Server lock":"Limited settings";
            MenuIcon.LOCK.draw(g,center-73-spread(title,27),y,32,secondary);
            centeredControl(title,center+25,y,27,hot?text:secondary,GEARS_W-100);
            return;
        }
        navIcon(SETTINGS,center-73-spread("Settings",27),y,35,gearColor(hot));
        centeredControl("Settings",center+25,y,27,hot?text:secondary);
    }

    static void paintTrackerDialog(BufferedImage image,TrackerDialog dialog,Appearance style) {
        render(image,dialog.textureWidth(),dialog.textureHeight(),style,m->m.trackerDialog(dialog));
    }

    static Color dialogBorder(boolean light) {
        return new Color(light?0x0f000000:0x0fffffff,true);
    }

    private void trackerDialog(TrackerDialog dialog) {
        int fold=dialog.fold();
        if (fold==0) { trackerContent(dialog); return; }
        // The part above the stage, and below it the rest, moved up.
        int w=dialog.width()+6,top=dialog.foldTop();
        var clip=g.getClip();
        g.clipRect(0,0,w,top);
        trackerContent(dialog);
        g.setClip(clip);
        g.clipRect(0,top,w,dialog.height()+6-top);
        g.translate(0,-fold);
        trackerContent(dialog);
        g.translate(0,fold);
        g.setClip(clip);
    }
    private void trackerContent(TrackerDialog dialog) {
        var widget=dialog.widget();
        int hover=dialog.hover,percent=dialog.scale();
        boolean single=widget==TrackerDialog.Widget.ARMOR || dialog.potions();
        int w=dialog.width(),h=dialog.whole(),sy=dialog.sizeY(),ey=dialog.editY();
        // WindowFrame rounds the corners and draws the outline. Paint past the end, so the last pixels stay solid.
        g.setColor(new Color(light?0xfafafd:0x141416));
        g.fillRect(0,0,w+6,h+6);
        int header=TrackerDialog.HEADER,cy=header/2,cx=dialog.closeX();
        zone(16,0,w/2-100,header);
        if (dialog.panel()!=null) dialog.panel().icon.draw(g,50,cy,39,gearColor(false));
        else if (dialog.uiSounds()) MenuIcon.SPEAKER.draw(g,50,cy,39,gearColor(false));
        else if (dialog.widgets()) MenuIcon.HUD.draw(g,50,cy,39,gearColor(false));
        else if (dialog.wings()) MenuIcon.WINGS.draw(g,50,cy,39,gearColor(false));
        else if (dialog.capes()) MenuIcon.CAPE.draw(g,50,cy,39,gearColor(false));
        else if (dialog.studio()) MenuIcon.STUDIO.draw(g,50,cy,39,gearColor(false));
        else if (dialog.nametag()) MenuIcon.NAMETAG.draw(g,50,cy,39,gearColor(false));
        else if (dialog.notifications()) MenuIcon.BELL.draw(g,50,cy,39,gearColor(false));
        else if (dialog.smoothUi()) MenuIcon.SMOOTH.draw(g,50,cy,39,gearColor(false));
        else if (dialog.crosshair()) MenuIcon.CROSSHAIR.draw(g,50,cy,39,gearColor(false));
        else if (dialog.timeWeather()) MenuIcon.WEATHER.draw(g,50,cy,39,gearColor(false));
        else if (dialog.watermark()) MenuIcon.WATERMARK.draw(g,50,cy,39,gearColor(false));
        else if (dialog.media()) MenuIcon.MUSIC.draw(g,50,cy,39,gearColor(false));
        else if (dialog.minimap()) MenuIcon.MINIMAP.draw(g,50,cy,39,gearColor(false));
        else if (dialog.arrows()) MenuIcon.ARROWS.draw(g,50,cy,39,gearColor(false));
        else if (dialog.outline()) MenuIcon.BLOCK.draw(g,50,cy,39,gearColor(false));
        else if (dialog.jumpPulse()) MenuIcon.JUMP_PULSE.draw(g,50,cy,39,gearColor(false));
        else if (dialog.constellations()) MenuIcon.CONSTELLATIONS.draw(g,50,cy,39,gearColor(false));
        else if (dialog.shatter()) MenuIcon.SHATTER.draw(g,50,cy,39,gearColor(false));
        else if (dialog.pearl()) MenuIcon.PEARL.draw(g,50,cy,39,gearColor(false));
        else if (dialog.hands()) MenuIcon.HANDS.draw(g,50,cy,39,gearColor(false));
        else if (dialog.fullbright()) MenuIcon.FULLBRIGHT.draw(g,50,cy,39,gearColor(false));
        else if (dialog.motionBlur()) MenuIcon.MOTION_BLUR.draw(g,50,cy,39,gearColor(false));
        else if (dialog.targetEsp()) MenuIcon.TARGET_ESP.draw(g,50,cy,39,gearColor(false));
        else if (dialog.zoomWidget()) MenuIcon.ZOOM.draw(g,50,cy,39,gearColor(false));
        else if (dialog.freelook()) MenuIcon.FREELOOK.draw(g,50,cy,39,gearColor(false));
        else if (dialog.fakePlayer()) MenuIcon.FAKE_PLAYER.draw(g,50,cy,39,gearColor(false));
        else if (dialog.spawnerZone()) MenuIcon.SPAWNER.draw(g,50,cy,39,gearColor(false));
        else if (dialog.beaconRange()) MenuIcon.BEACON.draw(g,50,cy,39,gearColor(false));
        else if (dialog.maceHelper()) MenuIcon.MACE.draw(g,50,cy,39,gearColor(false));
        else if (dialog.enchantHelper()) MenuIcon.ENCHANT.draw(g,50,cy,39,gearColor(false));
        else navIcon(SETTINGS,50,cy,38,gearColor(false));
        String title=dialog.panel()!=null?dialog.panel().title:dialog.spawnerZone()?"Spawner Zone":dialog.beaconRange()?"Beacon Range":dialog.maceHelper()?"Mace Helper":dialog.enchantHelper()?"Enchants":dialog.fakePlayer()?"Fake Player":dialog.fullbright()?"Fullbright":dialog.motionBlur()?"Motion Blur":dialog.targetEsp()?"Target ESP":dialog.zoomWidget()?"Zoom":dialog.freelook()?"Freelook":dialog.widgets()?"Widgets":dialog.uiSounds()?"UI sounds":dialog.wings()?"Wings":dialog.capes()?"Capes":dialog.studio()?"Studio":dialog.nametag()?"NameTag":dialog.notifications()?"Notifications":dialog.smoothUi()?"Smooth UI":dialog.crosshair()?"Crosshair":dialog.timeWeather()?"Time & Weather":dialog.watermark()?"Watermark":dialog.media()?"Media Player":dialog.arrows()?"Player Arrows":dialog.outline()?"Block Outline":dialog.hands()?"Hands":dialog.fog()?"Fog":dialog.jumpPulse()?"Jump Pulse":dialog.constellations()?"Constellations":dialog.shatter()?"Shatter":dialog.pearl()?"Pearl Helper":dialog.auras()?"Auras":dialog.trails()?"Trails":dialog.effect()!=null?dialog.effect().title:widget==TrackerDialog.Widget.ENEMY?combatName(0):hudName(widget==TrackerDialog.Widget.MINIMAP?3:dialog.potions()?2:single?1:0);
        int room=dialog.fog()?290:dialog.columnX()>0?420:366;
        label(title,85,cy,33,SEMIBOLD,text,room);
        // The longest title reaches the middle.
        int grip=dialog.timeWeather()?w/2+58:w/2;
        grip=Math.max(grip,85+wide(title,33,SEMIBOLD,room)+52);
        for(int i=-2;i<=2;i++) {
            box(grip+11*i-3,cy-8,6,6,3,light?0xb5bacb:0x555558);
            box(grip+11*i-3,cy+3,6,6,3,light?0xb5bacb:0x555558);
        }
        if (dialog.aurora() || dialog.fog()) {
            int eye=TrackerDialog.EYE_X;
            boolean shown=dialog.previewing(), over=hover==TrackerDialog.PREVIEW && dialog.canPreview();
            if (shown || over) {
                g.setColor(shown?new Color(0x40000000|style.visibleAccent(),true):new Color(light?0xe7e9f2:0x29292b));
                g.fillRoundRect(eye-30,cy-26,60,52,28,28);
            }
            zone(eye-30,cy-26,60,52);
            navIcon(VISUALS,eye,cy,40,!dialog.canPreview()?muted:shown?(light?text:gearColor(false)):over?text:secondary);
            if (!dialog.canPreview()) {
                stroke(3f,muted);
                g.drawLine(eye-14,cy-15,eye+14,cy+15);
            }
        }
        boolean hot=hover==TrackerDialog.CLOSE;
        if (hot) box(cx-26,cy-26,52,52,15,light?0xe7e9f2:0x29292b);
        zone(cx-26,cy-26,52,52);
        MenuIcon.CROSS.draw(g,cx,cy,41.5,hot?text:secondary);
        stroke(1.6f,light?0xdde0eb:0x2a2a2e);
        g.drawLine(1,header,w-1,header);
        if(dialog.swings()) {
            new SwingArt(this,hover).paint();
            return;
        }
        if (dialog.arrows() || dialog.minimap()) dimensionButtons(dialog);
        if (dialog.panel()!=null) { panelControls(dialog,dialog.panel()); return; }
        if (dialog.uiSounds()) { uiSoundsControls(dialog); return; }
        if (dialog.widgets()) { widgetsControls(dialog); return; }
        if (dialog.fullbright()) { fullbrightControls(dialog); return; }
        if (dialog.motionBlur()) { motionBlurControls(dialog); return; }
        if (dialog.targetEsp()) { targetEspControls(dialog); return; }
        if (dialog.zoomWidget()) { zoomControls(dialog); return; }
        if (dialog.freelook()) { freelookControls(dialog); return; }
        if (dialog.fakePlayer()) { fakePlayerControls(dialog); return; }
        if (dialog.spawnerZone()) { spawnerZoneControls(dialog); return; }
        if (dialog.beaconRange()) { beaconRangeControls(dialog); return; }
        if (dialog.maceHelper()) { maceHelperControls(dialog); return; }
        if (dialog.enchantHelper()) { enchantHelperControls(dialog); return; }
        if (dialog.nametag()) { nameTagControls(dialog); return; }
        if (dialog.notifications()) { notificationsControls(dialog); return; }
        if (dialog.smoothUi()) { smoothUiControls(dialog); return; }
        if (dialog.crosshair()) { crosshairControls(dialog); return; }
        if (dialog.timeWeather()) { timeWeatherControls(dialog); return; }
        if (dialog.watermark()) watermarkControls(dialog);
        if (dialog.media()) mediaControls(dialog);
        if (dialog.arrows()) { arrowControls(dialog); return; }
        if (dialog.outline()) { outlineControls(dialog); return; }
        if (dialog.hands()) { knifeControls(dialog); return; }
        if (dialog.fog()) { fogControls(dialog); return; }
        if (dialog.auras()) { auraControls(hover,dialog.auraPage); return; }
        if (dialog.jumpPulse() || dialog.constellations() || dialog.shatter()) { effectControls(hover,dialog.jumpPulse(),dialog.constellations(),dialog.shatter()); return; }
        if (dialog.pearl()) { pearlControls(dialog); return; }
        if (dialog.wings()) { wingControls(dialog.hover); return; }
        if (dialog.capes()) { capeControls(dialog.hover); return; }
        if (dialog.studio()) { studioControls(dialog.hover); return; }
        if (dialog.trails()) { trailControls(hover); return; }
        if (dialog.effect()!=null) { worldControls(dialog); return; }
        if (dialog.minimap()) {
            int column=dialog.columnX();
            if (column>0) {
                stroke(1.6f,light?0xdde0eb:0x2a2a2e);
                g.drawLine(column,header+25,column,h-25);
            }
            g.translate(column,0);
            w-=column;
            mapControls(dialog);
        }
        if (!single) g.drawLine(32,(sy+ey)/2,w-32,(sy+ey)/2);
        for (int i=1;i<=(single?1:2);i++) {
            int y=i==1?sy:ey;
            rowZone(y);
            WIDGET_OPTIONS[i-1].icon.draw(g,dialog.potions()?36:49,y,dialog.potions()?30:33,secondary);
            label(WIDGET_OPTIONS[i-1].title,dialog.potions()?65:82,y,dialog.potions()?25:29,SEMIBOLD,text,i==2?TrackerDialog.EDIT_X-96:dialog.potions()?165:185);
        }
        widgetSize(dialog,hover,percent);
        if (dialog.potions()) dialog.preview.paint(g,style,hover);
        if (single) return;
        int left=TrackerDialog.EDIT_X;
        hot=hover==EDIT_LAYOUT;
        box(left,ey-35,TrackerDialog.EDIT_W,70,20,light?(hot?0xe1e5f2:0xeceff7):(hot?0x303034:0x242427));
        zone(left,ey-35,TrackerDialog.EDIT_W,70);
        MenuIcon.HUD.draw(g,left+41,ey,33,style.visibleAccent());
        label("Edit layout",left+73,ey,26,SEMIBOLD,text,TrackerDialog.EDIT_W-86);
    }

    /** The next icon moves faster and takes the accent color while the cursor is in this rectangle. */
    void zone(double x,double y,double w,double h) { IconLayer.zone(g,x,y,w,h); }
    /** For an icon with the name of a row beside it. */
    private void rowZone(int cy) { zone(20,cy-32,300,64); }

    private void mapControls(TrackerDialog dialog) {
        int y=TrackerDialog.ZOOM_Y;
        rowZone(y);
        MenuIcon.MAP_ZOOM.draw(g,49,y,33,secondary);
        label("Map zoom",82,y,29,SEMIBOLD,text,185);
        int hover=switch(dialog.hover) {
            case TrackerDialog.MAP_ZOOM -> SIZE_CONTROL;
            case TrackerDialog.ZOOM_LESS -> SMALLER;
            case TrackerDialog.ZOOM_MORE -> LARGER;
            default -> -1;
        };
        slider(dialog,hover,Minimap.zoom,y,Minimap.MIN_ZOOM,Minimap.MAX_ZOOM,"%");
        y=TrackerDialog.TILT_Y;
        var old=g.getComposite();
        if (!Minimap.volume) g.setComposite(AlphaComposite.SrcOver.derive(.45f));
        rowZone(y);
        MenuIcon.SLIDERS.draw(g,49,y,33,secondary);
        label("Map tilt",82,y,29,SEMIBOLD,text,185);
        hover=switch(dialog.hover) {
            case TrackerDialog.TILT -> SIZE_CONTROL;
            case TrackerDialog.TILT_LESS -> SMALLER;
            case TrackerDialog.TILT_MORE -> LARGER;
            default -> -1;
        };
        slider(dialog,hover,Minimap.volume?Minimap.tilt:0,y,Minimap.MIN_TILT,Minimap.MAX_TILT,"°");
        g.setComposite(old);
        y=TrackerDialog.ROTATION_Y;
        rowZone(y);
        MenuIcon.MAP_ROTATE.draw(g,49,y,33,secondary);
        label("Smooth rotation",82,y,29,SEMIBOLD,text,500);
        dialog.rotation.draw(g,687,y,1,style);
        stroke(1.6f,light?0xdde0eb:0x2a2a2e);
        for (int divider=TrackerDialog.ZOOM_Y+57;divider<dialog.sizeY();divider+=114)
            g.drawLine(32,divider,TrackerDialog.W-32,divider);
    }

    private void dimensionButtons(TrackerDialog dialog) {
        int left=TrackerDialog.MODE_X+dialog.columnX(), segment=TrackerDialog.MODE_W, mid=TrackerDialog.HEADER/2;
        box(left,mid-27,segment*2,54,16,light?0xe8eaf2:0x242427);
        for (int i=0;i<2;i++) {
            boolean active=(dialog.minimap()?Minimap.volume:ArrowPanel.volume)==(i==1);
            boolean hot=dialog.hover==(i==0?TrackerDialog.FLAT:TrackerDialog.VOLUME);
            int x=left+i*segment;
            if (active || hot) {
                g.setColor(new Color((active?0x42000000:0x16000000)|style.accent(),true));
                g.fillRoundRect(x+4,mid-23,segment-8,46,26,26);
            }
            centeredControl(i==0?"2D":"3D",x+segment/2,mid,25,active||hot?text:secondary);
        }
    }

    private void arrowControls(TrackerDialog dialog) {
        int w=ArrowPanel.TILE_W,h=ArrowPanel.TILE_H,y=ArrowPanel.TOP;
        for (int i=0;i<ArrowPanel.SHAPES.length;i++) {
            int x=ArrowPanel.center(i);
            var shape=ArrowPanel.SHAPES[i];
            galleryTile(x,y+h/2,w,h,y+h-30,26,shape.label,shape==ArrowPanel.shape,dialog.hover==ArrowPanel.STYLE+i,
                    PLAIN);
        }
        colorControls(dialog,ArrowPanel.COLOR_Y);
        for (int i=0;i<ArrowPanel.PARAMS.length;i++) {
            var p=ArrowPanel.PARAMS[i];
            if (p==ArrowPanel.Param.GLOW_RADIUS) {
                int separator=ArrowPanel.rowY(i)-41;
                stroke(1.6f,light?0xdde0eb:0x2a2a2e);
                g.drawLine(32,separator,728,separator);
            }
            parameterSlider(p.label,p.display(),p.value,p.min,p.max,ArrowPanel.rowY(i),
                    dialog.hover-ArrowPanel.TRACK-i,light?0xdfe1ee:0x313135,style.visibleAccent());
        }
    }

    private void colorControls(TrackerDialog dialog,int cy) {
        boolean three=dialog.pearl();
        int half=dialog.width()/2,width=three?PearlHelper.COLOR_W:half-40,custom=dialog.customColor();
        for (int i=0;i<(three?3:2);i++) {
            int x=three?PearlHelper.colorX(i):i==0?32:half+8;
            colorButton(x,cy,width,i==0?dialog.crosshair()?"White":"Accent":i==1?"Custom":"RGB",
                    i==(three && custom==PearlHelper.RAINBOW?2:custom<0?0:1),
                    dialog.hover==(i==0?TrackerDialog.ACCENT:i==1?TrackerDialog.COLOR:PearlHelper.RGB),
                    i==2?WHEEL:i==0 && dialog.crosshair()?0xffffff:(i==0 || custom<0?style.accent():custom)&0xffffff);
        }
        stroke(1.6f,light?0xdde0eb:0x2a2a2e);
        g.drawLine(32,cy+49,728,cy+49);
    }
    /** A sample of all colors. */
    static final int WHEEL=-1;
    private static final int CHOICE_GAP=12;
    private static int choiceW(int count) { return (696-(count-1)*CHOICE_GAP)/count; }
    static int choiceAt(double x,int count) {
        int w=choiceW(count),i=(int)((x-32)/(w+CHOICE_GAP));
        return x<32 || i>=count || x-32-i*(w+CHOICE_GAP)>w?-1:i;
    }
    /** The ways to color something. Two colors of a sample run into each other. */
    private void colorChoices(int cy,String[] names,int active,int over,int[]... samples) {
        int w=choiceW(names.length);
        for (int i=0;i<names.length;i++) colorButton(32+i*(w+CHOICE_GAP),cy,w,names[i],i==active,i==over,samples[i]);
    }
    private void colorButton(int x,int cy,int width,String name,boolean selected,boolean hot,int... sample) {
        // Four of them in a row are narrow.
        boolean narrow=width<200,brush=name.equals("Custom");
        int d=narrow?24:32,left=x+(narrow?12:22);
        box(x,cy-32,width,64,19,light?(hot?0xdfe1ee:0xeaeaf1):(hot?0x313135:0x242427));
        if (selected) {
            g.setColor(new Color(0x26000000|style.accent(),true));
            g.fillRoundRect(x,cy-32,width,64,38,38);
            stroke(2,style.visibleAccent());
            g.drawRoundRect(x+1,cy-31,width-2,62,36,36);
        }
        if (sample[0]==WHEEL) for (int k=0;k<36;k++) {
            g.setColor(Color.getHSBColor(k/36f,.85f,1));
            g.fillArc(left,cy-d/2,d,d,k*10,11);
        } else {
            g.setPaint(sample.length==1?new Color(sample[0]):new GradientPaint(left+d*.2f,cy-d*.2f,new Color(sample[0]),left+d*.8f,cy+d*.2f,new Color(sample[1])));
            g.fillOval(left,cy-d/2,d,d);
        }
        stroke(1.6f,light?0xb4b6bf:0x515158);
        g.drawOval(left,cy-d/2,d,d);
        label(name,left+d+(narrow?7:width<230?9:21),cy,narrow?21:27,SEMIBOLD,selected||hot?text:secondary,x+width-(brush?narrow?32:width<230?40:62:8)-left-d-(narrow?7:width<230?9:21));
        if (!brush) return;
        zone(x,cy-32,width,64);
        MenuIcon.DROPPER.draw(g,x+width-(narrow?17:width<230?23:39),cy,narrow?19:width<230?24:30,secondary);
    }

    private void outlineControls(TrackerDialog dialog) {
        int rgb=BlockOutline.custom<0?style.accent():BlockOutline.custom;
        int w=OutlinePanel.TILE_W,h=OutlinePanel.TILE_H;
        for (int i=0;i<OutlinePanel.MODES.length;i++) {
            int x=OutlinePanel.center(i), y=OutlinePanel.top(i);
            var mode=OutlinePanel.MODES[i];
            boolean selected=mode==OutlinePanel.mode, hot=dialog.hover==OutlinePanel.STYLE+i;
            box(x-w/2,y,w,h,19,light?(hot?0xdfe1ee:0xeaeaf1):(hot?0x303033:0x202023));
            if (selected) {
                g.setColor(new Color(0x1e000000|style.accent(),true));
                g.fillRoundRect(x-w/2,y,w,h,38,38);
                stroke(2.5f,style.visibleAccent());
                g.drawRoundRect(x-w/2+1,y+1,w-2,h-2,36,36);
            }
            box(x-44,y+16,88,88,0,floor());
            float line=OutlinePanel.Param.WIDTH.value*.024f;
            stroke(line*3,rgb);
            g.setColor(new Color(0x33000000|rgb,true));
            g.drawRect(x-44,y+16,88,88);
            stroke(line,rgb);
            g.drawRect(x-44,y+16,88,88);
            centeredControl(mode.label,x,y+130,23,selected||hot?text:secondary,w-10);
        }
        colorControls(dialog,OutlinePanel.COLOR_Y);
        g.drawLine(32,OutlinePanel.FOLLOW_Y-42,728,OutlinePanel.FOLLOW_Y-42);
        label("Smooth Follow",37,OutlinePanel.FOLLOW_Y,27,SEMIBOLD,text,560);
        dialog.smoothFollow.draw(g,687,OutlinePanel.FOLLOW_Y,1,style);
        for (int i=0;i<OutlinePanel.PARAMS.length;i++) {
            var p=OutlinePanel.PARAMS[i];
            parameterSlider(p.label,p.value+"%",p.value,p.min,p.max,OutlinePanel.rowY(i),
                    dialog.hover-OutlinePanel.TRACK-i,light?0xdfe1ee:0x313135,style.visibleAccent());
        }
    }

    private void worldControls(TrackerDialog dialog) {
        WorldEffect fx=dialog.effect();
        boolean sky=fx==WorldEffect.SKY;
        int hover=dialog.hover, cy=TrackerDialog.COLOR_Y, my=TrackerDialog.MODE_Y;
        int tile=light?0xeaeaf1:0x242427,hot=light?0xdfe1ee:0x313135;
        g.drawLine(32,198,728,198);
        g.drawLine(32,294,728,294);
        rowZone(TrackerDialog.SIZE_Y);
        MenuIcon.CLOCK.draw(g,49,TrackerDialog.SIZE_Y,33,secondary);
        label(dialog.aurora()?"Star speed":"Speed",82,TrackerDialog.SIZE_Y,29,SEMIBOLD,text,185);
        widgetSize(dialog,hover,fx.speed);
        rowZone(cy);
        (sky?MenuIcon.NEBULA:MenuIcon.SPARKLES).draw(g,49,cy,33,secondary);
        label(sky?"Stars":"Particle color",82,cy,29,SEMIBOLD,text,sky?240:400);
        if (sky) dialog.stars.draw(g,367,cy,1,style);
        box(505,cy-32,223,64,19,hover==TrackerDialog.COLOR?hot:tile);
        g.setColor(new Color(fx.color));
        g.fillOval(523,cy-17,34,34);
        stroke(1.6f,light?0xb4b6bf:0x515158);
        g.drawOval(523,cy-17,34,34);
        label("Color",573,cy,26,SEMIBOLD,text,98);
        zone(505,cy-32,223,64);
        MenuIcon.DROPPER.draw(g,692,cy,29,secondary);
        zone(20,my-32,205,64);
        MenuIcon.SLIDERS.draw(g,49,my,33,secondary);
        label("Motion",82,my,29,SEMIBOLD,text,146);
        box(236,my-34,492,68,20,tile);
        for (int i=0;i<fx.modes.length;i++) {
            int x=236+i*164;
            boolean active=i==fx.mode;
            if (active || hover==TrackerDialog.MODE+i) {
                g.setColor(active?new Color(0x40000000|style.visibleAccent(),true):new Color(hot));
                g.fillRoundRect(x+5,my-29,154,58,32,32);
            }
            String name=fx.modes[i];
            
            centeredControl(name,x+82,my,25,active?text:secondary,150);
        }
        if (dialog.aurora()) {
            int speedY=TrackerDialog.AURORA_Y;
            stroke(1.6f,light?0xdde0eb:0x2a2a2e);
            g.drawLine(32,397,728,397);
            rowZone(speedY);
            MenuIcon.CLOCK.draw(g,49,speedY,33,secondary);
            label("Aurora speed",82,speedY,28,SEMIBOLD,text,185);
            int speedHover=switch (hover) {
                case TrackerDialog.SLOWER -> SMALLER;
                case TrackerDialog.FASTER -> LARGER;
                case TrackerDialog.AURORA_SPEED -> SIZE_CONTROL;
                default -> -1;
            };
            slider(dialog,speedHover,Aurora.speed,speedY);
            auroraControls(dialog,tile,hot);
        }
    }

    /** The colors light the tile from below. */
    private void effectTile(int x,int y,int w,int h,boolean active,boolean over,int accent,int... colors) {
        int bg=light?(over?0xd2d8e6:0xe2e6ef):(over?0x262626:floor());
        box(x-w/2,y-h/2,w,h,18,bg);
        shine(x-w/2,y-h/2,w,h,18,active || over?1.25f:1,colors);
        if (active) {
            stroke(3f,accent);
            g.drawRoundRect(x-w/2+1,y-h/2+1,w-2,h-2,34,34);
        }
    }

    /** The one background of every live preview. In the light theme it is deep enough for light, which cannot be seen on white. */
    private int floor() { return light?0x7a859c:0x1b1b1b; }
    /** Text and icons that stand on that background. */
    private int floorText(boolean strong) { return !light?strong?text:secondary:strong?0xffffff:0xe6e9f1; }
    /** How far the screen of a light tile stays away from its edges. */
    static final int SCREEN=7;
    /** Where that screen ends, counted from the middle of the label. */
    static final int SCREEN_END=17;
    /** A tile with a live effect. In the light theme the tile frames the background of the effect. */
    private void galleryTile(int x,int y,int w,int h,int labelY,int size,String name,boolean active,boolean over,int... colors) {
        if (light) {
            effectTile(x,y,w,h,active,over,style.visibleAccent());
            int left=x-w/2+SCREEN,top=y-h/2+SCREEN,height=labelY-SCREEN_END-top;
            box(left,top,w-2*SCREEN,height,13,floor());
            shine(left,top,w-2*SCREEN,height,13,active || over?1.25f:1,colors);
            labelY=(labelY-SCREEN_END+y+h/2)/2;
        } else effectTile(x,y,w,h,active,over,style.visibleAccent(),colors);
        centeredControl(name,x,labelY,size,active?text:secondary,w-14);
    }

    // Parts of the settings windows. The stage with the live preview comes first, then the options, then the sliders.
    static final int STAGE_Y=112, OPTION_H=84, OPTION_GAP=12;
    static int optionW(int count) { return (696-(count-1)*OPTION_GAP)/count; }
    /** The middle of an option in a row of this many. */
    static int optionX(int i,int count) { return 32+optionW(count)/2+i*(optionW(count)+OPTION_GAP); }
    static int optionAt(double x,double y,int cy,int count) {
        if (Math.abs(y-cy)>OPTION_H/2.) return -1;
        for (int i=0;i<count;i++) if (Math.abs(x-optionX(i,count))<=optionW(count)/2.) return i;
        return -1;
    }
    static int segmentAt(double x,int left,int width,int count) {
        return x<left || x>=left+width?-1:(int)((x-left)*count/width);
    }

    int tile() { return light?0xeceef6:0x222226; }
    int hotTile() { return light?0xdfe3f0:0x303036; }
    void separator(int y) {
        stroke(1.6f,light?0xdde0eb:0x2a2a2e);
        g.drawLine(32,y,728,y);
    }
    /** The light behind a model. Only an effect that shines by itself colors its background. */
    private static final int PLAIN=0xffffff;
    /** The floor under a live preview. */
    void stage(int y,int h) { stage(32,y,696,h); }
    void stage(int x,int y,int w,int h) {
        box(x,y,w,h,22,floor());
        shine(x,y,w,h,22,1,PLAIN);
    }
    /** The row of a list that is the chosen one. */
    void chosen(int x,int y,int w,int h,int radius) {
        g.setColor(new Color(0x40000000|style.visibleAccent()&0xffffff,true));
        g.fillRoundRect(x,y,w,h,radius*2,radius*2);
    }
    private static boolean pale(int rgb) {
        int r=rgb>>16&255,g=rgb>>8&255,b=rgb&255,top=Math.max(r,Math.max(g,b));
        return (top-Math.min(r,Math.min(g,b)))*10<=top;
    }
    /** All colors at once, see rainbow(). */
    static final int[] RAINBOW={WHEEL};
    private static final float[] FALL={0,.12f,.25f,.38f,.5f,.62f,.75f,.88f,1};
    /** Light that rises from the lower edge and is gone before it reaches the top. Several colors stand next to each other. */
    private void shine(int x,int y,int w,int h,int radius,float strength,int... colors) {
        if (colors.length>0 && colors[0]==WHEEL) {
            var old=g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setPaint(new TexturePaint(rainbow(strength),new Rectangle(x,y,w,h)));
            g.fillRoundRect(x,y,w,h,2*radius,2*radius);
            if (old!=null) g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,old);
            return;
        }
        // White would only look like dust next to a real color.
        if (colors.length==2) {
            if (colors[0]==colors[1] || pale(colors[1])) colors=new int[]{colors[0]};
            else if (pale(colors[0])) colors=new int[]{colors[1]};
        }
        // White is much brighter than a color, so it needs far less.
        float alpha=colors.length==1 && pale(colors[0])?.09f:.28f;
        for (int i=0;i<colors.length;i++) {
            float[] hsb=Color.RGBtoHSB(colors[i]>>16&255,colors[i]>>8&255,colors[i]&255,null);
            // The light is a little richer than the color itself.
            int rgb=Color.HSBtoRGB(hsb[0],(float)Math.sqrt(hsb[1]),Math.max(hsb[2],.8f))&0xffffff;
            var fade=new Color[FALL.length];
            for (int j=0;j<fade.length;j++) {
                float rest=1-FALL[j]*FALL[j];
                fade[j]=new Color(Math.round(255*alpha*strength*rest*rest*rest)<<24|rgb,true);
            }
            double middle=colors.length==1?.5:.16+.68*i/(colors.length-1),half=colors.length==1?.74:.62;
            g.setPaint(new RadialGradientPaint(new Point2D.Float(),1,new Point2D.Float(),FALL,fade,
                    MultipleGradientPaint.CycleMethod.NO_CYCLE,MultipleGradientPaint.ColorSpaceType.SRGB,
                    new AffineTransform(w*half,0,0,h*.86,x+w*middle,y+h)));
            g.fillRoundRect(x,y,w,h,2*radius,2*radius);
        }
    }
    /** The whole spectrum as one light without steps. It rises from the lower edge and leans a little to the side. */
    private BufferedImage rainbow(float strength) {
        int w=112,h=56;
        var image=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
        for (int y=0;y<h;y++) for (int x=0;x<w;x++) {
            // The edges of a tile repeat, so they have to be empty at the top and full at the bottom.
            double across=(x+.5)/w,up=1-(y+.5)/h,wave=.05*Math.sin(across*7.5+1)+.03*Math.sin(across*17);
            double rest=Math.clamp(1-Math.pow(Math.max(0,up/(.98+2*wave)),1.5),0.,1.);
            double hue=.965+.86*across+.10*up;
            int rgb=Color.HSBtoRGB((float)(hue%1),light?.62f:.78f,1)&0xffffff;
            image.setRGB(x,y,(int)Math.round(255*Math.min(1,(light?.62:.50)*strength*rest*rest))<<24|rgb);
        }
        return image;
    }
    void outline(int x,int y,int w,int h,int radius) {
        g.setColor(new Color(0x1e000000|style.accent()&0xffffff,true));
        g.fillRoundRect(x,y,w,h,radius*2,radius*2);
        stroke(2.5f,style.visibleAccent());
        g.drawRoundRect(x+1,y+1,w-2,h-2,radius*2-2,radius*2-2);
    }
    /** A part that can be switched on or off, with its icon above the name. */
    void option(int i,int count,int cy,MenuIcon icon,String title,boolean on,boolean over) {
        int w=optionW(count),cx=optionX(i,count);
        box(cx-w/2,cy-OPTION_H/2,w,OPTION_H,19,over?hotTile():tile());
        if (on) outline(cx-w/2,cy-OPTION_H/2,w,OPTION_H,19);
        zone(cx-w/2,cy-OPTION_H/2,w,OPTION_H);
        icon.draw(g,cx,cy-14,29,on?gearColor(over):secondary);
        centeredControl(title,cx,cy+23,21,on?text:secondary,w-12);
    }
    /** The same tile, but it opens something. */
    private void optionButton(int i,int count,int cy,MenuIcon icon,String title,boolean over) {
        int w=optionW(count),cx=optionX(i,count);
        box(cx-w/2,cy-OPTION_H/2,w,OPTION_H,19,over?hotTile():tile());
        zone(cx-w/2,cy-OPTION_H/2,w,OPTION_H);
        icon.draw(g,cx,cy-14,29,gearColor(over));
        centeredControl(title,cx,cy+23,21,text,w-12);
    }
    /** One of several, on a common track. */
    void segments(int left,int cy,int width,String[] names,MenuIcon[] icons,int size,int active,int over) {
        segments(left,cy,width,null,names,icons,size,active,over);
    }
    /** The segments are equal, or they end at these places. */
    private void segments(int left,int cy,int width,int[] ends,String[] names,MenuIcon[] icons,int size,int active,int over) {
        box(left,cy-34,width,68,20,tile());
        for (int i=0;i<names.length;i++) {
            int from=left+(ends==null?width*i/names.length:i==0?0:ends[i-1]),to=left+(ends==null?width*(i+1)/names.length:ends[i]);
            if (i==active || i==over) {
                g.setColor(i==active?new Color(0x40000000|style.visibleAccent()&0xffffff,true):new Color(hotTile()));
                g.fillRoundRect(from+5,cy-29,to-from-10,58,32,32);
            }
            int shift=icons==null?0:18;
            if (icons!=null) {
                int text=wide(names[i],size,SEMIBOLD,to-from-60);
                zone(from+5,cy-29,to-from-10,58);
                icons[i].draw(g,(from+to)/2-text/2-1,cy,26,i==active?gearColor(false):secondary);
            }
            centeredControl(names[i],(from+to)/2+shift,cy,size,i==active?this.text:secondary,to-from-(icons==null?18:60));
        }
    }
    record StudioLook(int hover,int open,boolean setup,int pose,boolean spin,Appearance style) {}
    /** The controls of the studio: poses and the camera, then a tile with a switch for every cosmetic. */
    static void paintStudio(BufferedImage image,Toggle[] switches,StudioLook look) {
        render(image,Studio.ART_W,Studio.ART_H,look.style,m -> {
            m.g.translate(Studio.PAD,Studio.PAD);
            m.g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
            int over=look.hover;
            m.segments(0,34,Studio.SEGMENTS_W,Studio.POSE_ENDS,Studio.POSES,null,22,look.pose,over>=Studio.POSE && over<Studio.SPIN?over-Studio.POSE:-1);
            MenuIcon[] icons={MenuIcon.TURNTABLE,MenuIcon.FLIP,MenuIcon.RESET,MenuIcon.SLIDERS};
            for (int i=0;i<Studio.BUTTONS;i++) {
                int x=Studio.buttonX(i);
                boolean on=i==0 && look.spin || Studio.SPIN+i==Studio.SETUP && look.setup,hot=over==Studio.SPIN+i;
                m.box(x,0,Studio.BUTTON,Studio.BUTTON,20,hot?m.hotTile():m.tile());
                if (on) m.outline(x,0,Studio.BUTTON,Studio.BUTTON,20);
                m.zone(x,0,Studio.BUTTON,Studio.BUTTON);
                icons[i].draw(m.g,x+Studio.BUTTON/2,34,30,on?m.gearColor(hot):hot?m.text:m.secondary);
            }
            for (int i=0;i<Studio.TILES;i++) {
                int x=Studio.tileX(i),y=Studio.TILES_Y,cx=x+Studio.TILE_W/2;
                boolean on=switches[i].isOn(),hot=over==Studio.TILE+i;
                m.box(x,y,Studio.TILE_W,Studio.TILE_H,20,hot?m.hotTile():m.tile());
                if (look.open==i) m.outline(x,y,Studio.TILE_W,Studio.TILE_H,20);
                m.zone(x,y,Studio.TILE_W,Studio.TILE_H);
                Studio.ICONS[i].draw(m.g,cx,y+31,31,on?m.gearColor(hot):m.secondary);
                m.centeredControl(Studio.NAMES[i],cx,y+68,19,on || look.open==i?m.text:m.secondary,Studio.TILE_W-10);
                switches[i].draw(m.g,cx,y+Studio.TILE_H-28,.66,look.style);
            }
        });
    }
    record KillLook(int hover,int open,int effect,int choice,int place,boolean slow,boolean spin,Appearance style) {}
    /** The controls of the kill effects: the main choice of the chosen one and the camera, then a card for each of them. */
    static void paintKills(BufferedImage image,Toggle[] switches,KillLook look) {
        render(image,KillStudio.ART_W,KillStudio.ART_H,look.style,m -> {
            m.g.translate(KillStudio.PAD,KillStudio.PAD);
            m.g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
            int over=look.hover;
            var every=KillStudio.choices();
            var names=new String[KillStudio.slots()];
            int now=-1,aimedAt=-1;
            for (int i=0;i<names.length;i++) {
                int one=KillStudio.inSlot(i);
                names[i]=every[one];
                if (one==look.choice) now=i;
                if (over==KillStudio.CHOICE+one) aimedAt=i;
            }
            m.segments(0,KillStudio.BUTTON/2,KillStudio.CHOICE_W,names,KillStudio.choiceIcons(),22,now,aimedAt);
            // The dots say that there are more, and which one this is.
            if (every.length>names.length) for (int i=0;i<every.length;i++) {
                boolean on=i==look.choice;
                m.g.setColor(new Color(on?look.style.visibleAccent():m.secondary&0xffffff|0x60000000,true));
                m.g.fill(new java.awt.geom.Ellipse2D.Double(KillStudio.CHOICE_W/2.+(i-(every.length-1)/2.)*11-(on?2.6:2),KillStudio.BUTTON-10-(on?2.6:2),on?5.2:4,on?5.2:4));
            }
            // Every click shows the next place.
            int left_=KillStudio.CHOICE_W+KillStudio.GAP,tall=KillStudio.BUTTON;
            boolean aim=over==KillStudio.PLACE;
            m.box(left_,0,KillStudio.PLACE_W,tall,tall/2,aim?m.hotTile():m.tile());
            m.zone(left_,0,KillStudio.PLACE_W,tall);
            KillStudio.PLACE_ICONS[look.place].draw(m.g,left_+36,tall/2,30,m.gearColor(aim));
            m.label(KillStudio.PLACES[look.place],left_+62,tall/2,22,SEMIBOLD,m.text,KillStudio.PLACE_W-62-20);
            MenuIcon[] icons={MenuIcon.HOURGLASS,MenuIcon.SWORDS,MenuIcon.TURNTABLE,MenuIcon.RESET};
            for (int i=0;i<KillStudio.BUTTONS;i++) {
                int x=KillStudio.buttonX(i),side=KillStudio.BUTTON;
                boolean on=i==0 && look.slow || i==2 && look.spin,hot=over==KillStudio.SLOW+i;
                m.box(x,0,side,side,side/2,hot?m.hotTile():m.tile());
                if (on) m.outline(x,0,side,side,side/2);
                m.zone(x,0,side,side);
                icons[i].draw(m.g,x+side/2,side/2,30,on?m.gearColor(hot):hot?m.text:m.secondary);
            }
            for (int i=0;i<KillStudio.CARDS;i++) {
                int x=KillStudio.cardX(i),y=KillStudio.CARDS_Y,w=KillStudio.CARD_W,h=KillStudio.CARD_H;
                boolean on=switches[i].isOn(),chosen=look.effect==i,hot=over==KillStudio.CARD+i || over==KillStudio.SWITCH+i || over==KillStudio.SETUP+i;
                m.box(x,y,w,h,24,hot?m.hotTile():m.tile());
                if (chosen) m.outline(x,y,w,h,24);
                m.zone(x,y,w,h);
                KillStudio.ICONS[i].draw(m.g,x+36,y+KillStudio.NAME_Y,32,chosen || on?m.gearColor(hot):m.secondary);
                m.label(KillStudio.NAMES[i],x+62,y+KillStudio.NAME_Y,20,SEMIBOLD,m.text,w-62-14);
                m.note(KillStudio.HINTS[i],x+20,y+KillStudio.HINT_Y,16,MEDIUM,m.secondary,w-38);
                int gear=KillStudio.GEAR,left=x+KillStudio.GEAR_X-gear/2,top=y+KillStudio.GEAR_Y-gear/2;
                boolean aimed=over==KillStudio.SETUP+i,opened=look.open==i;
                if (aimed || opened) m.box(left,top,gear,gear,15,m.light?0xcfd5e6:0x414149);
                m.zone(left,top,gear,gear);
                MenuIcon.GEAR.draw(m.g,x+KillStudio.GEAR_X,y+KillStudio.GEAR_Y,27,opened?m.gearColor(aimed):aimed?m.text:m.secondary);
                switches[i].draw(m.g,x+KillStudio.SWITCH_X,y+KillStudio.SWITCH_Y,.66,look.style);
            }
        });
    }
    /** The controls of EmoteStudio, each part on a picture of its own. */
    static void paintEmotes(BufferedImage image,int part,Toggle[] power,EmoteStudio.Look look) {
        int knob=EmoteStudio.KNOB_SIZE,ghost=EmoteStudio.GHOST_SIZE;
        render(image,part==EmoteStudio.KNOB?knob:part==EmoteStudio.GHOST?ghost:EmoteStudio.artW(part),
                part==EmoteStudio.KNOB?knob:part==EmoteStudio.GHOST?ghost:EmoteStudio.artH(part),look.style(),m -> {
            m.g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
            if (part==EmoteStudio.KNOB) {
                m.g.setColor(new Color(look.style().visibleAccent()));
                m.g.fill(new java.awt.geom.Ellipse2D.Double(1,1,knob-2,knob-2));
                m.g.setColor(Color.WHITE);
                m.g.fill(new java.awt.geom.Ellipse2D.Double(knob*.27,knob*.27,knob*.46,knob*.46));
                return;
            }
            if (part==EmoteStudio.GHOST) {
                m.box(2,2,ghost-4,ghost-4,(ghost-4)/2,m.hotTile());
                m.outline(2,2,ghost-4,ghost-4,(ghost-4)/2);
                if (look.cargo()!=EmoteWheel.NONE) EmoteWheel.icon(look.cargo()).draw(m.g,ghost/2.,ghost/2.,44,m.gearColor(true));
                return;
            }
            m.g.translate(EmoteStudio.PAD,EmoteStudio.PAD);
            if (part==EmoteStudio.LIST) m.emoteCards(power,look);
            else if (part==EmoteStudio.WHEEL) m.emoteWheel(look);
            else m.emoteTime(look);
        });
    }
    private void emoteCards(Toggle[] powers,EmoteStudio.Look look) {
        Toggle power=powers[0];
        int w=EmoteStudio.LIST_W,head=EmoteStudio.HEAD;
        box(0,0,w,head,24,tile());
        zone(0,0,w,head);
        MenuIcon.EMOTE.draw(g,39,head/2,36,power.isOn()?gearColor(false):secondary);
        label(Panels.EMOTES.title,70,head/2,27,SEMIBOLD,text,w-180);
        power.draw(g,w-56,head/2.,.78,style);
        int sprayY=EmoteStudio.LIST_H-head;
        box(0,sprayY,w,head,24,look.hover()==EmoteStudio.SPRAY?hotTile():tile());
        zone(0,sprayY,w,head);
        SprayArt.paint(g,0,40,sprayY+head/2.,54);
        label("Graffiti",80,sprayY+head/2,26,SEMIBOLD,text,w-150);
        powers[1].draw(g,w-56,sprayY+head/2.,.78,style);
        for (int i=0;i<EmoteStudio.EMOTES.length;i++) {
            int emote=EmoteStudio.EMOTES[i],y=EmoteStudio.cardY(i),h=EmoteStudio.CARD_H;
            boolean on=look.shown()==emote,hot=look.hover()==EmoteStudio.CARD+i;
            box(0,y,w,h,24,hot?hotTile():tile());
            if (on) outline(0,y,w,h,24);
            zone(0,y,w,h);
            int side=68;
            g.setColor(on?new Color(0x40000000|style.visibleAccent()&0xffffff,true):new Color(light?0xdde1ee:0x2d2d33));
            g.fillRoundRect(20,y+(h-side)/2,side,side,40,40);
            EmoteWheel.icon(emote).draw(g,20+side/2.,y+h/2.,40,on?gearColor(hot):hot?text:secondary);
            int places=0,first=-1;
            for (int k=0;k<look.slots().size();k++) if (look.slots().get(k)==emote) {
                if (first<0) first=k;
                places++;
            }
            label(EmoteWheel.title(emote),106,y+h/2-17,25,SEMIBOLD,text,w-106-20);
            label(EmoteStudio.firstPerson(emote)?"First person":"Third person",106,y+h/2+19,19,MEDIUM,secondary,places>0?w-106-96:w-106-20);
            // On which places of the wheel it lies.
            if (places>0) {
                String number=places>1?"×"+places:Integer.toString(first+1);
                int wide=62,left=w-wide-16,cy=y+h/2+19;
                g.setColor(new Color(0x30000000|style.visibleAccent()&0xffffff,true));
                g.fillRoundRect(left,cy-15,wide,30,30,30);
                stroke(2.2f,gearColor(false));
                g.draw(new java.awt.geom.Ellipse2D.Double(left+11,cy-7,14,14));
                plain(number,left+33,cy,19,SEMIBOLD,text);
            }
        }
    }
    private void emoteWheel(EmoteStudio.Look look) {
        double c=EmoteStudio.DISC*.5,step=2*Math.PI/look.count(),offset=EmoteWheel.angleOffset(look.count());
        int accent=style.visibleAccent();
        for (int i=0;i<look.count();i++) {
            int emote=look.slots().get(i);
            boolean hot=look.hover()==EmoteStudio.SLOT+i || look.target()==i,on=emote!=EmoteWheel.NONE && emote==look.shown(),taken=look.origin()==i;
            double mid=offset+i*step,push=hot?EmoteStudio.POP:0,x=c+Math.cos(mid)*push,y=c+Math.sin(mid)*push;
            var shape=EmoteWheel.sector(x,y,mid-step*.5,mid+step*.5,EmoteStudio.INNER,EmoteStudio.OUTER,9);
            // Round corners come from a line of the same color.
            g.setColor(new Color(hot?hotTile():tile()));
            g.fill(shape);
            if (look.target()==i || on) {
                g.setColor(new Color((look.target()==i?0x52000000:0x26000000)|accent&0xffffff,true));
                g.fill(shape);
                g.setStroke(new BasicStroke(3f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
                g.setColor(new Color(accent));
                g.draw(shape);
            }
            double far=(EmoteStudio.INNER+EmoteStudio.OUTER)*.5+2,sx=x+Math.cos(mid)*far,sy=y+Math.sin(mid)*far,size=look.count()>=8?38:46;
            var turned=shape.getBounds2D();
            zone(turned.getX(),turned.getY(),turned.getWidth(),turned.getHeight());
            if (emote!=EmoteWheel.NONE && !taken) EmoteWheel.icon(emote).draw(g,sx,sy,size,on?gearColor(hot):hot?text:secondary);
            else {
                double arm=hot?13:10;
                stroke(3.2f,hot?text:muted);
                g.draw(new java.awt.geom.Line2D.Double(sx-arm,sy,sx+arm,sy));
                g.draw(new java.awt.geom.Line2D.Double(sx,sy-arm,sx,sy+arm));
            }
            double low=EmoteStudio.OUTER-19;
            String number=Integer.toString(i+1);
            g.setFont(SEMIBOLD.deriveFont(17f));
            double wide=g.getFontMetrics().stringWidth(number);
            double corner=mid-step*.5+Math.min(step*.30,.28);
            plain(number,x+Math.cos(corner)*low-wide*.5,y+Math.sin(corner)*low,17,SEMIBOLD,hot || on?text:muted);
        }
        // In the middle: what lies below the cursor, or how the wheel is opened.
        int middle=(int)c,inner=EmoteStudio.INNER-10,at=look.target()>=0?look.target():look.hover()>=EmoteStudio.SLOT && look.hover()<EmoteStudio.COUNT?look.hover()-EmoteStudio.SLOT:-1;
        box(middle-inner,middle-inner,2*inner,2*inner,inner,tile());
        int room=2*inner-36;
        if (at>=0) {
            int emote=look.target()>=0?look.cargo():look.slots().get(at);
            words(emote==EmoteWheel.NONE?"Empty slot":EmoteWheel.title(emote),middle,middle-14,24,SEMIBOLD,text,room,true);
            String place=Lang.with("Slot {0} of {1}",at+1,look.count());
            words(place,middle,middle+20,18,MEDIUM,secondary,room,true);
        } else {
            String key=Lang.of(look.key());
            g.setFont(SEMIBOLD.deriveFont(26f));
            int wide=Math.max(58,Math.min(room,g.getFontMetrics().stringWidth(key)+34));
            box(middle-wide/2,middle-55,wide,54,16,light?0xd7dcea:0x36363d);
            g.setColor(new Color(0x30000000|accent&0xffffff,true));
            g.fillRoundRect(middle-wide/2,middle-55,wide,54,32,32);
            centeredControl(look.key(),middle,middle-28,26,text,wide-20);
            words("Drag an emote onto the wheel",middle,middle+34,24,MEDIUM,secondary,room,true);
        }
        int y=EmoteStudio.DISC+EmoteStudio.GAP,row=EmoteStudio.ROW;
        var names=new String[EmoteWheel.SLOT_COUNTS.length];
        int now=0;
        for (int i=0;i<names.length;i++) {
            names[i]=Integer.toString(EmoteWheel.SLOT_COUNTS[i]);
            if (EmoteWheel.SLOT_COUNTS[i]==look.count()) now=i;
        }
        segments(0,y+row/2,EmoteStudio.COUNTS_W,names,null,24,now,look.hover()>=EmoteStudio.COUNT && look.hover()<EmoteStudio.CLEAR?look.hover()-EmoteStudio.COUNT:-1);
        round(EmoteStudio.COUNTS_W+EmoteStudio.GAP,y,row,MenuIcon.RESET,30,false,look.hover()==EmoteStudio.CLEAR,true);
        round(EmoteStudio.WHEEL_W-row,y,row,MenuIcon.GEAR,30,look.setup(),look.hover()==EmoteStudio.SETUP,true);
    }
    private void round(int x,int y,int side,MenuIcon icon,int size,boolean on,boolean hot,boolean works) {
        box(x,y,side,side,side/2,hot && works?hotTile():tile());
        if (on) outline(x,y,side,side,side/2);
        zone(x,y,side,side);
        icon.draw(g,x+side/2.,y+side/2.,size,!works?muted:on?gearColor(hot):hot?text:secondary);
    }
    private void emoteTime(EmoteStudio.Look look) {
        int w=EmoteStudio.BAR_W,h=EmoteStudio.BAR_H,cy=h/2,over=look.hover();
        box(0,0,w,h,h/2,tile());
        // Play, or stop at this moment.
        g.setColor(new Color(over==EmoteStudio.PLAY?gearColor(true):style.visibleAccent()));
        g.fill(new java.awt.geom.Ellipse2D.Double(10,10,h-20,h-20));
        g.setColor(Color.WHITE);
        if (look.playing()) for (int i=0;i<2;i++) g.fill(new java.awt.geom.RoundRectangle2D.Double(cy-9.5+i*12,cy-11,7,22,4,4));
        else {
            var sign=new java.awt.geom.Path2D.Double();
            sign.moveTo(cy-5,cy-9);
            sign.lineTo(cy+10,cy);
            sign.lineTo(cy-5,cy+9);
            sign.closePath();
            g.setStroke(new BasicStroke(4f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            g.fill(sign);
            g.draw(sign);
        }
        box(EmoteStudio.TRACK_X,cy-3,EmoteStudio.TRACK_W,6,3,light?0xc9cfdf:0x45454b);
        String all=String.format(java.util.Locale.ROOT,"%.1f",Emotes.Stage.length(look.shown()))+(Lang.cyrillic()?" с":" s");
        centeredControl(all,EmoteStudio.TIME_X+6,cy,20,secondary,64);
        int side=EmoteStudio.SMALL,y=(h-side)/2;
        small(EmoteStudio.LOOP_X,y,side,MenuIcon.TURNTABLE,look.loop(),over==EmoteStudio.LOOP,true);
        small(EmoteStudio.VIEW_X,y,side,MenuIcon.EYE,false,over==EmoteStudio.VIEW,true);
        int gx=EmoteStudio.GAME_X,gw=EmoteStudio.GAME_W;
        boolean works=look.playable(),hot=works && over==EmoteStudio.GAME;
        box(gx,y,gw,side,side/2,hot?(light?0xd3d9ea:0x3b3b43):hotTile());
        zone(gx,y,gw,side);
        MenuIcon.EMOTE.draw(g,gx+31,cy,28,works?gearColor(hot):muted);
        label("Play in game",gx+53,cy,20,SEMIBOLD,works?text:muted,gw-53-18);
    }
    /** A round button on a bar. Its ground only shows below the cursor. */
    void small(int x,int y,int side,MenuIcon icon,boolean on,boolean hot,boolean works) {
        if (on) {
            g.setColor(new Color(0x40000000|style.visibleAccent()&0xffffff,true));
            g.fillOval(x,y,side,side);
        } else if (hot && works) box(x,y,side,side,side/2,hotTile());
        zone(x,y,side,side);
        icon.draw(g,x+side/2.,y+side/2.,28,!works?muted:on?gearColor(hot):hot?text:secondary);
    }
    record PagesLook(int page,int over,Appearance style) {}
    /** The pages of the Studio. */
    static void paintPages(BufferedImage image,PagesLook look) {
        render(image,KillStudio.Pages.ART_W,KillStudio.Pages.ART_H,look.style,m -> {
            m.g.translate(KillStudio.Pages.PAD,KillStudio.Pages.PAD);
            m.g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
            m.segments(0,KillStudio.Pages.H/2,KillStudio.Pages.W,KillStudio.Pages.NAMES,KillStudio.Pages.ICONS,23,look.page,look.over);
        });
    }
    /** A line with an icon and a button on the right, like the way to the layout editor. */
    private void action(int cy,MenuIcon icon,String title,MenuIcon buttonIcon,String button,boolean over) {
        rowZone(cy);
        icon.draw(g,49,cy,33,secondary);
        label(title,82,cy,29,SEMIBOLD,text,TrackerDialog.EDIT_X-96);
        int left=TrackerDialog.EDIT_X;
        box(left,cy-35,TrackerDialog.EDIT_W,70,20,light?(over?0xe1e5f2:0xeceff7):(over?0x303034:0x242427));
        zone(left,cy-35,TrackerDialog.EDIT_W,70);
        buttonIcon.draw(g,left+41,cy,33,style.visibleAccent());
        fitted(button,left+73,cy,26,TrackerDialog.EDIT_W-86,text);
    }

    private void effectReset(int hover,int hot,int tile) {
        int ink=hover==TrailPanel.RESET?text:secondary;
        box(TrailPanel.RESET_X-60,21,120,50,16,hover==TrailPanel.RESET?hot:tile);
        zone(TrailPanel.RESET_X-60,21,120,50);
        MenuIcon.RESET.draw(g,TrailPanel.RESET_X-40,46,25,ink);
        centeredControl("Reset",TrailPanel.RESET_X+17,46,22,ink,70);
    }

    /** A window that is put together from parts, see Panel. */
    private void panelControls(TrackerDialog dialog,Panel panel) {
        int hover=dialog.hover;
        if (panel.resets()) effectReset(hover,hotTile(),tile());
        if (panel.list!=null) {
            panel.beside(this);
            panel.list.paint(this,hover-Panel.STAGE_FIRST);
        } else stage(STAGE_Y,panel.stageHeight());
        for (var part:panel.parts) {
            if (!panel.shown(part)) continue;
            boolean active=part.active();
            int over=active?hover-part.first:-1,cy=part.cy;
            if (part.separator>=0) separator(part.separator);
            var solid=g.getComposite();
            if (!active) g.setComposite(AlphaComposite.SrcOver.derive(.32f));
            switch(part) {
                case Panel.Options o -> {
                    var names=Lang.things(o.names);
                    for (int j=0;j<names.length;j++) {
                        boolean locked=o.locked(j);
                        option(j,names.length,cy,locked?MenuIcon.LOCK:o.icons[j],names[j],o.on(j),!locked && over==j);
                    }
                }
                case Panel.Commands c -> commands(c,over);
                case Panel.Marks m -> marks(m,over);
                case Panel.Choice c -> {
                    if (c.split()<c.names.length) {
                        int s=c.split();
                        segments(32,cy-40,696,Lang.things(java.util.Arrays.copyOfRange(c.names,0,s)),java.util.Arrays.copyOfRange(c.icons,0,s),c.size(),c.value<s?c.value:-1,over<s?over:-1);
                        segments(32,cy+40,696,Lang.things(java.util.Arrays.copyOfRange(c.names,s,c.names.length)),java.util.Arrays.copyOfRange(c.icons,s,c.icons.length),c.size(),c.value>=s?c.value-s:-1,over>=s?over-s:-1);
                    } else segments(32,cy,696,Lang.things(c.names),c.icons,c.size(),c.value,over);
                }
                case Panel.Slider s -> parameterSlider(Lang.thing(s.label),s.display(),s.value,s.min,s.max,cy,
                        over==Panel.Slider.LESS?AuroraPanel.LESS-AuroraPanel.TRACK:over==Panel.Slider.MORE?AuroraPanel.MORE-AuroraPanel.TRACK:over==Panel.Slider.TRACK?0:-1,
                        hotTile(),style.visibleAccent());
                case Panel.Tint t -> accentOrCustom(cy,t.custom,hover);
                case Panel.Key k -> action(cy,MenuIcon.KEY,k.label,MenuIcon.KEYBOARD,k.name(false),over==0);
                case Panel.Text t -> textRow(t,over);
                case Panel.Action a -> action(cy,a.icon,a.label,a.buttonIcon,a.button.get(),over==0);
                default -> {}
            }
            if (!active) g.setComposite(solid);
        }
    }
    /** The tiles of an option, but each one does something now. */
    private void commands(Panel.Commands part,int over) {
        var faces=part.faces;
        for (int i=0;i<faces.size();i++) {
            var face=faces.get(i);
            int w=part.width(),left=part.left(i),cx=left+w/2,top=part.cy-OPTION_H/2;
            boolean hot=over==i && face.works();
            box(left,top,w,OPTION_H,19,hot?hotTile():tile());
            if (face.main() && face.works()) outline(left,top,w,OPTION_H,19);
            zone(left,top,w,OPTION_H);
            int tone=face.warning()?HudPaint.warning(light):face.main()?gearColor(hot):hot?text:secondary;
            face.icon().draw(g,cx,part.cy-14,29,tone);
            centeredControl(face.label(),cx,part.cy+23,21,face.warning()?tone:face.works()?text:secondary,w-24);
        }
    }
    /** The names of the filter: needed with a check, not wanted with a cross. */
    private void marks(Panel.Marks part,int over) {
        int w=optionW(4),h=part.high();
        var names=part.names;
        var states=part.states;
        for (int i=0;i<names.length && i<states.length;i++) {
            int cx=part.x(i),cy=part.y(i),left=cx-w/2;
            boolean needed=states[i]==Panel.Marks.NEEDED,unwanted=states[i]==Panel.Marks.UNWANTED;
            box(left,cy-h/2,w,h,16,over==i?hotTile():tile());
            if (needed) outline(left,cy-h/2,w,h,16);
            int stop=HudPaint.warning(light);
            if (unwanted) {
                g.setColor(new Color(0x16000000|stop,true));
                g.fillRoundRect(left,cy-h/2,w,h,32,32);
            }
            zone(left,cy-h/2,w,h);
            if (needed) MenuIcon.CHECK.draw(g,left+21,cy,19,gearColor(over==i));
            else if (unwanted) MenuIcon.CROSS.draw(g,left+21,cy,18,stop);
            else {
                g.setColor(new Color(light?0xb9bccb:0x5b5b63));
                g.fillOval(left+17,cy-4,8,8);
            }
            fitted(names[i],left+37,cy,19,w-47,needed?text:unwanted?stop:secondary);
        }
    }
    /** A field for a line of text, with its name or with a key beside it. */
    private void textRow(Panel.Text row,int over) {
        int cy=row.cy,left=row.left(),width=row.right()-left;
        boolean active=Panel.focused==row;
        if (row.label!=null) {
            rowZone(cy);
            row.icon.draw(g,49,cy,33,secondary);
            label(row.label,82,cy,27,SEMIBOLD,text,left-96);
        }
        box(left,cy-32,width,64,18,active || over==Panel.Text.FIELD?hotTile():tile());
        if (active) outline(left,cy-32,width,64,18);
        int inset=row.inset();
        if (row.button!=null) {
            zone(left,cy-32,width,64);
            row.icon.draw(g,left+34,cy,28,active?gearColor(false):secondary);
        }
        String value=row.value;
        var clip=g.getClip();
        g.clipRect(left+inset-8,cy-32,width-inset-6,64);
        if (value.isEmpty() && (!active || row.button!=null)) label(row.hint.isEmpty()?"Nothing":row.hint,left+inset,cy,24,MEDIUM,muted,width-inset-18);
        if (active || !value.isEmpty()) {
            Font font=MEDIUM.canDisplayUpTo(value)<0?MEDIUM:new Font("Dialog",Font.PLAIN,24);
            var measure=font.deriveFont(24f);
            int caret=active?(int)Math.round(measure.getStringBounds(value,0,Math.clamp(Panel.caret,0,value.length()),g.getFontRenderContext()).getWidth()):0;
            int from=left+inset-Math.max(0,caret-(width-inset-26));
            if (active && Panel.all && !value.isEmpty()) {
                g.setColor(new Color(0x52000000|style.accent()&0xffffff,true));
                g.fillRoundRect(from-3,cy-19,(int)Math.round(measure.getStringBounds(value,g.getFontRenderContext()).getWidth())+6,38,10,10);
            }
            if (!value.isEmpty()) plain(value,from,cy,24,font,active || over==Panel.Text.FIELD?text:light?0x4a4c5c:0xd0d0d4);
            if (active) box(from+caret,cy-17,3,34,1,light?0x474c68:text);
        }
        g.setClip(clip);
        int key=728-Panel.Text.KEY_W;
        boolean hot=over==Panel.Text.KEY;
        if (row.button!=null) {
            var face=row.button.get();
            box(key,cy-32,Panel.Text.KEY_W,64,18,hot && face.works()?hotTile():tile());
            zone(key,cy-32,Panel.Text.KEY_W,64);
            face.icon().draw(g,key+33,cy,28,face.works() || face.main()?gearColor(hot):secondary);
            fitted(face.label(),key+57,cy,22,Panel.Text.KEY_W-70,face.works()?text:secondary);
            return;
        }
        if (row.hot==null) return;
        box(key,cy-32,Panel.Text.KEY_W,64,18,hot?hotTile():tile());
        if (Panel.listening==row.hot) outline(key,cy-32,Panel.Text.KEY_W,64,18);
        zone(key,cy-32,Panel.Text.KEY_W,64);
        MenuIcon.KEYBOARD.draw(g,key+33,cy,28,row.hot.code==0?secondary:style.visibleAccent());
        fitted(row.hot.name(true),key+57,cy,22,Panel.Text.KEY_W-70,row.hot.code==0 && !hot?secondary:text);
    }
    /** A name that gets smaller when it would not fit. */
    private void fitted(String title,int x,int cy,int size,int room,int ink) {
        
        label(title,x,cy,size,SEMIBOLD,ink,room);
    }

    private void uiSoundsControls(TrackerDialog dialog) {
        int hover=dialog.hover;
        effectReset(hover,hotTile(),tile());
        rowZone(UiSounds.ENABLE_Y);
        MenuIcon.SPEAKER.draw(g,49,UiSounds.ENABLE_Y,33,UiSounds.enabled?gearColor(false):secondary);
        label("Sound effects",82,UiSounds.ENABLE_Y,29,SEMIBOLD,text,560);
        dialog.sounds.draw(g,680,UiSounds.ENABLE_Y,1,style);
        separator(UiSounds.ENABLE_Y+42);
        for (int i=0;i<UiSounds.PACKS.length;i++) {
            int x=UiSounds.packX(i)-112,y=UiSounds.packY(i)-UiSounds.PACK_H/2;
            boolean active=i==UiSounds.packIndex,over=hover==UiSounds.PACK+i;
            box(x,y,224,UiSounds.PACK_H,19,over?hotTile():tile());
            if (active) outline(x,y,224,UiSounds.PACK_H,19);
            // The real shape of the sound of a switch.
            g.setColor(new Color(active?gearColor(over):secondary));
            for (int k=0;k<UiSounds.BARS;k++) {
                double h=5+43*UiSounds.peak(i,k);
                g.fill(new java.awt.geom.RoundRectangle2D.Double(x+112+(k-UiSounds.BARS/2.)*7+1.5,y+41-h/2,4,h,4,4));
            }
            centeredControl(UiSounds.PACKS[i].label,x+112,y+UiSounds.PACK_H-24,24,active||over?text:secondary,212);
        }
        parameterSlider("Volume",UiSounds.volume+"%",UiSounds.volume,0,100,
                UiSounds.VOL_Y,hover-UiSounds.TRACK,hotTile(),style.visibleAccent());
        separator(UiSounds.VOL_Y+44);
        label("Listen",36,UiSounds.PREVIEW_Y-OPTION_H/2-26,26,SEMIBOLD,text);
        for (int i=0;i<UiSounds.KINDS.length;i++)
            option(i,UiSounds.KINDS.length,UiSounds.PREVIEW_Y,UiSounds.PREVIEW_ICONS[i],UiSounds.PREVIEW_LABELS[i],
                    false,hover==UiSounds.PREVIEW+i);
    }

    private void fullbrightControls(TrackerDialog dialog) {
        int hover=dialog.hover;
        effectReset(hover,hotTile(),tile());
        stage(STAGE_Y,Fullbright.STAGE_H);
        segments(32,Fullbright.MODE_Y,696,Fullbright.MODES,Fullbright.MODE_ICONS,24,Fullbright.mode,hover-Fullbright.MODE);
        separator(Fullbright.MODE_Y+54);
        rowZone(Fullbright.OPT_Y);
        MenuIcon.FOG.draw(g,49,Fullbright.OPT_Y,33,Fullbright.noDarkness && !ServerPolicy.limited(Widget.FULLBRIGHT)?gearColor(hover==Fullbright.OPT):secondary);
        label("Remove darkness effect",82,Fullbright.OPT_Y,27,SEMIBOLD,text,560);
        if (ServerPolicy.limited(Widget.FULLBRIGHT)) MenuIcon.LOCK.draw(g,680,Fullbright.OPT_Y,32,secondary);
        else dialog.fullbrightDarkness.draw(g,680,Fullbright.OPT_Y,1,style);
        parameterSlider("Strength",Fullbright.strength+"%",Fullbright.strength,25,150,
                Fullbright.STRENGTH_Y,hover-Fullbright.TRACK,hotTile(),style.visibleAccent());
    }

    private void motionBlurControls(TrackerDialog dialog) {
        int hover=dialog.hover;
        effectReset(hover,hotTile(),tile());
        stage(STAGE_Y,MotionBlur.STAGE_H);
        segments(32,MotionBlur.MODE_Y,696,MotionBlur.MODES,MotionBlur.MODE_ICONS,22,MotionBlur.mode,hover-MotionBlur.MODE);
        options(MotionBlur.OPT_Y,MotionBlur.OPT_ICONS,MotionBlur.OPTIONS,MotionBlur.options,hover-MotionBlur.OPT);
        separator(MotionBlur.rowY(0)-44);
        for (int i=0;i<MotionBlur.LABELS.length;i++) {
            int v=MotionBlur.values[i];
            parameterSlider(MotionBlur.LABELS[i],v+MotionBlur.UNITS[i],v,MotionBlur.MIN[i],MotionBlur.MAX[i],
                    MotionBlur.rowY(i),hover-MotionBlur.TRACK-i,hotTile(),style.visibleAccent());
        }
    }

    private void zoomControls(TrackerDialog dialog) {
        int hover=dialog.hover;
        effectReset(hover,hotTile(),tile());
        stage(STAGE_Y,Zoom.STAGE_H);
        options(Zoom.OPT_Y,Zoom.OPT_ICONS,Zoom.OPTIONS,Zoom.options,hover-Zoom.OPT);
        for (int i=0;i<Zoom.LABELS.length;i++) {
            int v=Zoom.values[i];
            parameterSlider(Zoom.LABELS[i],v+Zoom.UNITS[i],v,Zoom.MIN[i],Zoom.MAX[i],
                    Zoom.rowY(i),hover-Zoom.TRACK-i,hotTile(),style.visibleAccent());
        }
        separator(Zoom.KEY_Y-58);
        action(Zoom.KEY_Y,MenuIcon.KEY,"Keybind",MenuIcon.KEYBOARD,Zoom.keyLabel(),hover==Zoom.KEY);
    }

    private void fakePlayerControls(TrackerDialog dialog) {
        int hover=dialog.hover;
        effectReset(hover,hotTile(),tile());
        stage(STAGE_Y,FakePlayer.STAGE_H);
        segments(32,FakePlayer.ARMOR_Y,696,FakePlayer.ARMOR,FakePlayer.ARMOR_ICONS,22,FakePlayer.armorMode,hover-FakePlayer.ARMOR_ID);
        options(FakePlayer.OPT_Y,FakePlayer.OPT_ICONS,FakePlayer.OPTIONS,FakePlayer.options,hover-FakePlayer.OPT);
        parameterSlider("Distance",FakePlayer.distance+" m",FakePlayer.distance,1,8,
                FakePlayer.DIST_Y,hover-FakePlayer.TRACK,hotTile(),style.visibleAccent());
        separator(FakePlayer.DIST_Y+36);
        action(FakePlayer.MOVE_Y,MenuIcon.PIN,"Position",MenuIcon.MOVE,"Move here",hover==FakePlayer.MOVE);
    }

    private void freelookControls(TrackerDialog dialog) {
        int hover=dialog.hover;
        effectReset(hover,hotTile(),tile());
        stage(STAGE_Y,Freelook.STAGE_H);
        options(Freelook.OPT_Y,Freelook.OPT_ICONS,Freelook.OPTIONS,Freelook.options,hover-Freelook.OPT);
        separator(Freelook.KEY_Y-58);
        action(Freelook.KEY_Y,MenuIcon.KEY,"Keybind",MenuIcon.KEYBOARD,Freelook.keyLabel(),hover==Freelook.KEY);
    }

    /** A row of parts that can be switched on and off. */
    private void options(int cy,MenuIcon[] icons,String[] names,boolean[] on,int over) {
        for (int i=0;i<names.length;i++) option(i,names.length,cy,icons[i],names[i],on[i],over==i);
    }

    private void targetEspControls(TrackerDialog dialog) {
        int hover=dialog.hover,accent=style.visibleAccent(),page=dialog.targetEspPage;
        int first=TargetEsp.first(page),count=TargetEsp.count(page);
        effectReset(hover,hotTile(),tile());
        segments(32,TargetEsp.PAGE_Y,696,TargetEsp.PAGES,TargetEsp.PAGE_ICONS,24,page,hover-TargetEsp.PAGE);
        int[] glow=TargetEsp.custom==-2?RAINBOW:new int[]{(TargetEsp.custom>=0?TargetEsp.custom:accent)&0xffffff};
        if (count==1) {
            int y=TargetEsp.HERO_Y,h=TargetEsp.HERO_H;
            galleryTile(380,y+h/2,696,h,y+h-30,25,TargetEsp.MODES[first],first==TargetEsp.mode,hover==TargetEsp.MODE+first,glow);
        } else for (int i=0;i<count;i++) {
            int x=TargetEsp.modeX(i),y=TargetEsp.modeY(i);
            galleryTile(x,y,224,248,y+94,25,TargetEsp.MODES[first+i],first+i==TargetEsp.mode,hover==TargetEsp.MODE+first+i,glow);
        }
        segments(32,TargetEsp.TARGET_Y,696,TargetEsp.TARGETS,TargetEsp.TARGET_ICONS,24,TargetEsp.targetMode,hover-TargetEsp.TARGET);
        int activeColor=TargetEsp.custom==-1?0:TargetEsp.custom==-2?2:1;
        int overColor=hover==TrackerDialog.ACCENT?0:hover==TrackerDialog.COLOR?1:hover==TrackerDialog.STOP?2:-1;
        int customSample=TargetEsp.custom>=0?TargetEsp.custom:accent;
        colorChoices(TargetEsp.COLOR_Y,new String[]{"Accent","Custom","Rainbow"},activeColor,overColor,
                new int[]{accent&0xffffff},new int[]{customSample&0xffffff},new int[]{WHEEL});
        separator(820+TargetEsp.SHIFT);
        for (int i=0;i<TargetEsp.LABELS.length;i++) {
            int v=TargetEsp.values[i];
            parameterSlider(TargetEsp.LABELS[i],v+TargetEsp.UNITS[i],v,TargetEsp.MIN[i],TargetEsp.MAX[i],
                    TargetEsp.rowY(i),hover-TargetEsp.TRACK-i,hotTile(),accent);
        }
        separator(TargetEsp.HIT_Y-39);
        rowZone(TargetEsp.HIT_Y);
        MenuIcon.SWORDS.draw(g,49,TargetEsp.HIT_Y,33,TargetEsp.hitAnimation?gearColor(hover==TargetEsp.HIT):secondary);
        label("Hit animation",82,TargetEsp.HIT_Y,27,SEMIBOLD,text,560);
        dialog.targetHit.draw(g,680,TargetEsp.HIT_Y,1,style);
    }

    private void spawnerZoneControls(TrackerDialog dialog) {
        int hover=dialog.hover;
        effectReset(hover,hotTile(),tile());
        stage(STAGE_Y,SpawnerZone.STAGE_H);
        options(SpawnerZone.OPT_Y,SpawnerZone.OPT_ICONS,SpawnerZone.OPTIONS,SpawnerZone.options,hover-SpawnerZone.OPT);
        for (int i=0;i<SpawnerZone.LABELS.length;i++) {
            int v=SpawnerZone.values[i];
            parameterSlider(SpawnerZone.LABELS[i],v+SpawnerZone.UNITS[i],v,SpawnerZone.MIN[i],SpawnerZone.MAX[i],
                    SpawnerZone.rowY(i),hover-SpawnerZone.TRACK-i,hotTile(),style.visibleAccent());
        }
    }

    private void beaconRangeControls(TrackerDialog dialog) {
        int hover=dialog.hover;
        effectReset(hover,hotTile(),tile());
        stage(STAGE_Y,BeaconRange.STAGE_H);
        options(BeaconRange.OPT_Y,BeaconRange.OPT_ICONS,BeaconRange.OPTIONS,BeaconRange.options,hover-BeaconRange.OPT);
        accentOrCustom(BeaconRange.COLOR_Y,BeaconRange.custom,hover);
        parameterSlider("Opacity",BeaconRange.opacity+"%",BeaconRange.opacity,10,80,
                BeaconRange.OPACITY_Y,hover-BeaconRange.TRACK,hotTile(),style.visibleAccent());
    }

    private void maceHelperControls(TrackerDialog dialog) {
        int hover=dialog.hover;
        effectReset(hover,hotTile(),tile());
        stage(STAGE_Y,MaceHelper.STAGE_H);
        options(MaceHelper.OPT_Y,MaceHelper.OPT_ICONS,MaceHelper.OPTIONS,MaceHelper.options,hover-MaceHelper.OPT);
        parameterSlider("Size",MaceHelper.size+"%",MaceHelper.size,60,180,
                MaceHelper.SIZE_Y,hover-MaceHelper.TRACK,hotTile(),style.visibleAccent());
    }

    private void enchantHelperControls(TrackerDialog dialog) {
        int hover=dialog.hover;
        effectReset(hover,hotTile(),tile());
        stage(STAGE_Y,EnchantHelper.STAGE_H);
        options(EnchantHelper.OPT_Y,EnchantHelper.OPT_ICONS,EnchantHelper.OPTIONS,EnchantHelper.options,hover-EnchantHelper.OPT);
        separator(EnchantHelper.OPT_Y+66);
        label("Highlighted",36,EnchantHelper.TITLE_Y,26,SEMIBOLD,text);
        for (int i=0;i<EnchantHelper.ENCHANTS.length;i++)
            option(i%EnchantHelper.ROW,EnchantHelper.ROW,EnchantHelper.CHIP_Y+i/EnchantHelper.ROW*EnchantHelper.CHIP_STEP,
                    EnchantHelper.ICONS[i],EnchantHelper.ENCHANTS[i],EnchantHelper.selected[i],hover==EnchantHelper.CHIP+i);
        accentOrCustom(EnchantHelper.COLOR_Y,EnchantHelper.custom,hover);
    }

    /** The color of the menu or an own one. */
    private void accentOrCustom(int cy,int custom,int hover) {
        int accent=style.visibleAccent()&0xffffff;
        colorChoices(cy,new String[]{"Accent","Custom"},custom<0?0:1,hover==TrackerDialog.ACCENT?0:hover==TrackerDialog.COLOR?1:-1,
                new int[]{accent},new int[]{custom>=0?custom:accent});
    }

    private void widgetsControls(TrackerDialog dialog) {
        int hover=dialog.hover;
        effectReset(hover,hotTile(),tile());
        stage(STAGE_Y,WidgetsPanel.STAGE_H);
        parameterSlider("Outline opacity",HudSettings.outline()+"%",HudSettings.outline(),0,100,
                WidgetsPanel.SLIDER_Y,hover-WidgetsPanel.TRACK,hotTile(),style.visibleAccent());
        separator(WidgetsPanel.SLIDER_Y+44);
        label("When attached",37,WidgetsPanel.JOIN_Y,25,MEDIUM,text,WidgetsPanel.JOIN_X-50);
        segments(WidgetsPanel.JOIN_X,WidgetsPanel.JOIN_Y,728-WidgetsPanel.JOIN_X,WidgetsPanel.JOINS,WidgetsPanel.JOIN_ICONS,24,
                HudSettings.merge()?0:1,hover-WidgetsPanel.JOIN);
    }

    private void nameTagControls(TrackerDialog dialog) {
        int hover=dialog.hover;
        effectReset(hover,hotTile(),tile());
        stage(STAGE_Y,NameTagHud.STAGE_H);
        for (int i=0;i<NameTagHud.CHIPS.length;i++)
            option(i,NameTagHud.CHIPS.length,NameTagHud.TILE_Y,NameTagHud.ICONS[i],NameTagHud.CHIPS[i],
                    NameTagHud.chips[i],hover==NameTagHud.CHIP+i);
        for (int i=0;i<NameTagHud.LABELS.length;i++) {
            int v=NameTagHud.values[i];
            parameterSlider(NameTagHud.LABELS[i],v+NameTagHud.UNITS[i],v,
                    NameTagHud.MIN[i],NameTagHud.MAX[i],NameTagHud.rowY(i),
                    hover-NameTagHud.TRACK-i,hotTile(),style.visibleAccent());
        }
    }

    private void timeWeatherControls(TrackerDialog dialog) {
        int hover=dialog.hover;
        effectReset(hover,hotTile(),tile());
        label("Time",36,TimeWeather.TIME_Y-24,26,SEMIBOLD,text);
        separator(TimeWeather.SLIDER_Y+42);
        label("Weather",36,TimeWeather.WEATHER_Y-24,26,SEMIBOLD,text);
        for (int i=0;i<TimeWeather.TIME_MODES.length;i++)
            sky(TimeWeather.timeX(i),TimeWeather.TIME_Y,TimeWeather.TIME_W,TimeWeather.TIME_MODES[i],i==0,i==TimeWeather.timeMode,hover==TimeWeather.TIME+i);
        for (int i=0;i<TimeWeather.WEATHER_MODES.length;i++)
            sky(TimeWeather.weatherX(i),TimeWeather.WEATHER_Y,TimeWeather.WEATHER_W,i==1?Lang.sense("Clear","Clear sky"):TimeWeather.WEATHER_MODES[i],i==0,i==TimeWeather.weatherMode,hover==TimeWeather.WEATHER+i);
        parameterSlider("Custom time",TimeWeather.formatted(TimeWeather.customTime),TimeWeather.customTime,0,24000,
                TimeWeather.SLIDER_Y,hover-TimeWeather.TRACK,hotTile(),style.visibleAccent());
    }
    /** The picture itself is alive, see SkyTile. */
    private void sky(int x,int y,int w,String title,boolean empty,boolean active,boolean over) {
        int h=TimeWeather.TILE_H,art=TimeWeather.ART_H,in=SkyTile.INSET;
        box(x,y,w,h,19,over?hotTile():tile());
        if (active) outline(x,y,w,h,19);
        if (empty) box(x+in,y+in,w-2*in,art,14,floor());
        centeredControl(title,x+w/2,y+art+in+(h-art-in)/2,22,active||over?text:secondary,w-10);
    }

    private void crosshairControls(TrackerDialog dialog) {
        int hover=dialog.hover;
        effectReset(hover,hotTile(),tile());
        for (int i=0;i<CrosshairHud.STYLES.length;i++) {
            int w=optionW(CrosshairHud.STYLES.length),x=CrosshairHud.styleX(i)-w/2,y=CrosshairHud.STYLE_Y,h=CrosshairHud.STYLE_H;
            boolean active=i==CrosshairHud.style,over=hover==CrosshairHud.STYLE+i;
            box(x,y,w,h,19,over?hotTile():tile());
            if (active) outline(x,y,w,h,19);
            // Night on one side and day on the other: the crosshair inverts both.
            box(x+8,y+8,w-16,CrosshairHud.ART_H,14,0x1b1b20);
            var day=new Area(new RoundRectangle2D.Double(x+8,y+8,w-16,CrosshairHud.ART_H,28,28));
            day.intersect(new Area(new Polygon(new int[]{x+w,x+w,x},new int[]{y,y+16+CrosshairHud.ART_H,y+16+CrosshairHud.ART_H},3)));
            g.setColor(new Color(0xd3d6e2));
            g.fill(day);
            centeredControl(CrosshairHud.STYLES[i],x+w/2,y+h-22,24,active||over?text:secondary,w-12);
        }
        for (int i=0;i<CrosshairHud.CHIPS.length;i++) {
            boolean over=hover==CrosshairHud.CHIP+i;
            if (i==0 && CrosshairHud.drawn()) optionButton(i,CrosshairHud.CHIPS.length,CrosshairHud.TILE_Y,MenuIcon.BRUSH,"Draw",over);
            else option(i,CrosshairHud.CHIPS.length,CrosshairHud.TILE_Y,CrosshairHud.ICONS[i],CrosshairHud.CHIPS[i],CrosshairHud.chips[i],over);
        }
        if (!CrosshairHud.drawn()) colorControls(dialog,CrosshairHud.COLOR_Y);
        for (int i:CrosshairHud.rows()) {
            int v=CrosshairHud.values[i];
            parameterSlider(CrosshairHud.LABELS[i],v+CrosshairHud.UNITS[i],v,
                    CrosshairHud.MIN[i],CrosshairHud.MAX[i],CrosshairHud.rowY(i),
                    hover-CrosshairHud.TRACK-i,hotTile(),style.visibleAccent());
        }
    }

    static void paintPad(BufferedImage image,CrosshairPad pad,Appearance style) {
        render(image,CrosshairPad.W,CrosshairPad.H,style,m->m.pad(pad));
    }
    /** The window for drawing a crosshair. Its pixels are live, see CrosshairPad. */
    private void pad(CrosshairPad p) {
        int w=CrosshairPad.W,h=CrosshairPad.H,header=CrosshairPad.HEADER,cy=header/2,cx=w-49,hover=p.hover;
        g.setColor(new Color(light?0xfafafd:0x141416));
        g.fillRect(0,0,w+6,h+6);
        zone(16,0,w/2-60,header);
        MenuIcon.BRUSH.draw(g,46,cy,36,gearColor(false));
        label("Draw",80,cy,33,SEMIBOLD,text);
        for (int i=-2;i<=2;i++) for (int j=0;j<2;j++) box(w/2-20+11*i-3,cy-8+11*j,6,6,3,light?0xb5bacb:0x555558);
        boolean hot=hover==CrosshairPad.CLEAR;
        box(CrosshairPad.CLEAR_X-58,cy-25,116,50,16,hot?hotTile():tile());
        zone(CrosshairPad.CLEAR_X-58,cy-25,116,50);
        MenuIcon.RESET.draw(g,CrosshairPad.CLEAR_X-34,cy,27,hot?text:secondary);
        centeredControl("Clear",CrosshairPad.CLEAR_X+14,cy,22,hot?text:secondary,76);
        hot=hover==CrosshairPad.CLOSE;
        if (hot) box(cx-26,cy-26,52,52,15,light?0xe7e9f2:0x29292b);
        zone(cx-26,cy-26,52,52);
        MenuIcon.CROSS.draw(g,cx,cy,41.5,hot?text:secondary);
        stroke(1.6f,light?0xdde0eb:0x2a2a2e);
        g.drawLine(1,header,w-1,header);

        for (int i=0;i<CrosshairPad.ICONS.length;i++) {
            int x=CrosshairPad.TOOL_X,y=CrosshairPad.toolY(i),size=CrosshairPad.TOOL;
            boolean active=i==CrosshairPad.MIRROR?p.mirror:i==p.tool,over=hover==CrosshairPad.TOOLS+i;
            boolean able=i==CrosshairPad.UNDO?p.canUndo():i!=CrosshairPad.REDO || p.canRedo();
            box(x,y,size,size,17,over && able?hotTile():tile());
            if (active) outline(x,y,size,size,17);
            if (able) zone(x,y,size,size);
            CrosshairPad.ICONS[i].draw(g,x+size/2,y+size/2,31,!able?muted:active?gearColor(over):over?text:secondary);
        }
        // The paper is dark in both themes, so that white can be seen on it.
        int left=CrosshairPad.GRID_X,top=CrosshairPad.GRID_Y,n=CrosshairPad.N,cell=CrosshairPad.CELL,grid=CrosshairPad.GRID;
        box(left-6,top-6,grid+12,grid+12,14,0x1a1a1f);
        for (int y=0;y<n;y++) for (int x=0;x<n;x++) {
            boolean axis=x==n/2 || y==n/2;
            g.setColor(new Color((x+y)%2==0?axis?0x36363f:0x26262c:axis?0x2f2f37:0x202025));
            g.fillRect(left+x*cell,top+y*cell,cell,cell);
        }

        int edge=light?0xb4bdd0:0x37373e,sx=CrosshairPad.SV_X,sy=CrosshairPad.SV_Y,sw=CrosshairPad.SV_W,sh=CrosshairPad.SV_H,hy=CrosshairPad.HUE_Y;
        Shape area=new RoundRectangle2D.Double(sx,sy,sw,sh,34,34);
        g.setPaint(new GradientPaint(sx,0,Color.WHITE,sx+sw,0,Color.getHSBColor((float)p.hue,1,1)));
        g.fill(area);
        g.setPaint(new GradientPaint(0,sy,new Color(0,true),0,sy+sh,Color.BLACK));
        g.fill(area);
        stroke(1.5f,edge);
        g.draw(area);
        float[] stops={0,1f/6,2f/6,.5f,4f/6,5f/6,1};
        Color[] spectrum=new Color[7];
        for (int i=0;i<7;i++) spectrum[i]=Color.getHSBColor(stops[i],1,1);
        g.setPaint(new LinearGradientPaint(sx,hy,sx+sw,hy,stops,spectrum));
        g.fillRoundRect(sx,hy-14,sw,28,28,28);
        marker(sx+sw*p.sat,sy+sh*(1-p.value),new Color(p.rgb()));
        marker(sx+sw*p.hue,hy,Color.getHSBColor((float)p.hue,1,1));

        int bx=CrosshairPad.SIDE_X,bw=CrosshairPad.SIDE_W,bh=CrosshairPad.SAMPLE_H;
        box(bx,sy,bw,bh,16,tile());
        box(bx+8,sy+8,bh-16,bh-16,11,p.rgb());
        stroke(1.5f,edge);
        g.drawRoundRect(bx+8,sy+8,bh-16,bh-16,22,22);
        plain("#%06X".formatted(p.rgb()),bx+bh+6,sy+bh/2,24,MEDIUM,text);
        for (int i=0;i<CrosshairPad.SWATCHES_COUNT;i++) {
            int x=CrosshairPad.swatchX(i),y=CrosshairPad.swatchY(i),size=CrosshairPad.SWATCH,rgb=CrosshairPad.swatch(i);
            boolean active=rgb==p.rgb(),over=hover==CrosshairPad.SWATCHES+i;
            box(x,y,size,size,14,rgb);
            int out=active || over?3:0;
            stroke(out>0?3f:1.5f,active?text:over?secondary:edge);
            g.drawRoundRect(x-out,y-out,size+2*out,size+2*out,28+2*out,28+2*out);
        }
    }

    private void smoothUiControls(TrackerDialog dialog) {
        int hover=dialog.hover;
        effectReset(hover,hotTile(),tile());
        for (int i=0;i<SmoothUi.CHIPS.length;i++) {
            int x=SmoothUi.tileX(i),y=SmoothUi.TILE_Y,w=SmoothUi.TILE_W,h=SmoothUi.TILE_H,cy=y+SmoothUi.ART_H+(h-SmoothUi.ART_H)/2;
            box(x,y,w,h,20,hover==SmoothUi.CHIP+i?hotTile():tile());
            box(x+8,y+8,w-16,SmoothUi.ART_H-4,15,floor());
            zone(x,y,w,h);
            (i==0?MenuIcon.HOTBAR:MenuIcon.CHAT).draw(g,x+34,cy+2,31,SmoothUi.on(i)?gearColor(false):secondary);
            label(Lang.thing(i==0?"Hotbar":"Chat"),x+62,cy+2,26,SEMIBOLD,text,w-160);
            dialog.smooth[i].draw(g,x+w-54,cy+2,.9,style);
        }
        for (int i=0;i<SmoothUi.LABELS.length;i++) {
            int v=SmoothUi.values[i];
            parameterSlider(SmoothUi.LABELS[i],v+SmoothUi.UNITS[i],v,
                    SmoothUi.MIN[i],SmoothUi.MAX[i],SmoothUi.rowY(i),
                    hover-SmoothUi.TRACK-i,hotTile(),style.visibleAccent());
        }
    }

    private void notificationsControls(TrackerDialog dialog) {
        int hover=dialog.hover;
        effectReset(hover,hotTile(),tile());
        stage(STAGE_Y,NotificationsHud.STAGE_H);
        if (!NotificationsHud.chips[0] && !NotificationsHud.chips[1]) {
            MenuIcon.BELL.draw(g,380,STAGE_Y+82,46,floorText(false));
            centeredControl("Switch on modules or low armor",380,STAGE_Y+134,24,floorText(false),640);
        }
        for (int i=0;i<NotificationsHud.CHIPS.length;i++) {
            boolean over=hover==NotificationsHud.CHIP+i;
            if (i==NotificationsHud.POSITION) optionButton(i,NotificationsHud.CHIPS.length,NotificationsHud.TILE_Y,NotificationsHud.ICONS[i],NotificationsHud.CHIPS[i],over);
            else option(i,NotificationsHud.CHIPS.length,NotificationsHud.TILE_Y,NotificationsHud.ICONS[i],NotificationsHud.CHIPS[i],NotificationsHud.chips[i],over);
        }
        for (int i=0;i<NotificationsHud.LABELS.length;i++) {
            int v=NotificationsHud.values[i];
            parameterSlider(NotificationsHud.LABELS[i],v+NotificationsHud.UNITS[i],v,
                    NotificationsHud.MIN[i],NotificationsHud.MAX[i],NotificationsHud.rowY(i),
                    hover-NotificationsHud.TRACK-i,hotTile(),style.visibleAccent());
        }
        separator(NotificationsHud.TEST_Y-53);
        action(NotificationsHud.TEST_Y,MenuIcon.HUD,"Try it on the screen",MenuIcon.BELL,"Send test",hover==NotificationsHud.TEST);
    }

    /** Only its own part. The size and the way to the layout editor are the same as for every widget. */
    private void watermarkControls(TrackerDialog dialog) {
        int hover=dialog.hover;
        effectReset(hover,hotTile(),tile());
        stage(STAGE_Y,WatermarkHud.STAGE_H);
        for (int i=0;i<WatermarkHud.CHIPS.length;i++)
            option(i%4,4,WatermarkHud.tileY(i),WatermarkHud.ICONS[i],WatermarkHud.CHIPS[i],
                    WatermarkHud.chips[i],hover==WatermarkHud.CHIP+i);
        separator(WatermarkHud.SIZE_Y-51);
    }

    private void mediaControls(TrackerDialog dialog) {
        int hover=dialog.hover;
        effectReset(hover,hotTile(),tile());
        stage(STAGE_Y,MediaHud.STAGE_H);
        for (int i=0;i<MediaHud.CHIPS.length;i++) {
            boolean lower=i>=MediaHud.NOTCH;
            option(lower?i-MediaHud.NOTCH:i,lower?MediaHud.CHIPS.length-MediaHud.NOTCH:MediaHud.NOTCH,lower?MediaHud.NOTCH_Y:MediaHud.TILE_Y,
                    MediaHud.ICONS[i],MediaHud.CHIPS[i],MediaHud.chips[i],hover==MediaHud.CHIP+i);
        }
        separator(MediaHud.DELAY_Y-51);
        rowZone(MediaHud.DELAY_Y);
        MenuIcon.CLOCK.draw(g,49,MediaHud.DELAY_Y,33,secondary);
        label("Lyrics delay",82,MediaHud.DELAY_Y,29,SEMIBOLD,text,185);
        int control=hover==MediaHud.EARLIER?SMALLER:hover==MediaHud.LATER?LARGER:hover==MediaHud.DELAY?SIZE_CONTROL:-1;
        String value=String.format(java.util.Locale.ROOT,"%.2f s",MediaHud.delay/20.);
        sliderValue(dialog,control,MediaHud.delay,MediaHud.DELAY_Y,-MediaHud.LIMIT,MediaHud.LIMIT,value,21);
        separator(MediaHud.SIZE_Y-51);
    }

    private void knifeControls(TrackerDialog dialog) {
        int hover=dialog.hover,accent=style.visibleAccent(),tab=dialog.handsTab;
        int tile=light?0xeceef6:0x222226,hot=light?0xdfe3f0:0x303036;
        effectReset(hover,hot,tile);
        segments(32,HandsPanel.TAB_Y,696,HandsPanel.TABS,HandsPanel.TAB_ICONS,24,tab,hover-HandsPanel.TAB);
        if (tab==0) {
            int i=Hands.style;
            int left=KnifeGallery.LEFT,top=KnifeGallery.TOP;
            box(left,top,KnifeGallery.WIDTH,KnifeGallery.STAGE,23,floor());
            shine(left,top,KnifeGallery.WIDTH,KnifeGallery.STAGE,23,1,PLAIN);
            label(Hands.NAMES[i],left+26,top+45,33,SEMIBOLD,floorText(true),340);
            String finish=switch(i) { case 1 -> "Damascus"; case 2 -> "Spectrum"; default -> "Original"; };
            centeredControl(finish,617,top+45,24,floorText(false),200);
            centeredControl("Drag to rotate",380,top+KnifeGallery.STAGE-29,22,floorText(hover==KnifeGallery.ROTATE),500);
            for (int j=0;j<Hands.NAMES.length;j++) {
                int x=KnifeGallery.cardX(j)+KnifeGallery.CARD_W/2,y=KnifeGallery.CARD_Y;
                boolean selected=i==j,over=hover==KnifeGallery.MODEL+j;
                galleryTile(x,y+KnifeGallery.CARD_H/2,224,KnifeGallery.CARD_H,y+144,26,Hands.NAMES[j],selected,over,PLAIN);
            }
            int by=KnifeGallery.BTN_Y;
            box(left,by,280,75,20,hover==KnifeGallery.SPIN?hot:tile);
            box(left+28,by+14,47,47,12,light?0xffffff:0x404047);
            centeredControl("F",left+52,by+37,25,text);
            centeredControl("Spin",left+171,by+37,28,text,180);
            g.setColor(new Color((hover==KnifeGallery.EQUIP?0x50000000:0x29000000)|accent,true));
            g.fillRoundRect(382,by,352,75,40,40);
            centeredControl(Hands.enabled?"Equipped":"Equip",558,by+37,29,accent,340);
            return;
        }
        stage(HandsPanel.STAGE_Y,HandsPanel.STAGE_H);
        if (tab==2) segments(32,HandsPanel.SUB_Y,696,HandsPanel.SWING_STYLES,null,23,HandsPanel.swingStyle,hover-HandsPanel.SWING_STYLE);
        else {
            int left=HandsPanel.affectLeft(tab);
            if (tab==1) segments(32,HandsPanel.SUB_Y,HandsPanel.HAND_W,HandsPanel.HANDS,null,20,HandsPanel.handTab,hover-HandsPanel.HAND);
            segments(left,HandsPanel.SUB_Y,728-left,HandsPanel.AFFECTS,null,tab==1?22:24,HandsPanel.affect,hover-HandsPanel.AFFECT);
        }
        int rows=HandsPanel.rowCount(tab);
        for (int i=0;i<rows;i++) {
            var p=HandsPanel.param(tab,i);
            parameterSlider(p.label,p.value+p.unit,p.value,p.min,p.max,HandsPanel.rowY(i),
                    hover-HandsPanel.TRACK-i,hot,accent);
        }
    }

    private void fogControls(TrackerDialog dialog) {
        int hover=dialog.hover, accent=style.visibleAccent(), tile=tile(), hot=hotTile();
        boolean reset=hover==TrailPanel.RESET;
        box(465,21,120,50,16,reset?hot:tile);
        zone(465,21,120,50);
        MenuIcon.RESET.draw(g,490,46,27,reset?text:secondary);
        centeredControl("Reset",539,46,22,reset?text:secondary,76);
        stage(STAGE_Y,MiniWorld.H);
        segments(32,FogPanel.MODE_Y,696,FogPanel.MODES,FogPanel.MODE_ICONS,24,FogPanel.mode,hover-FogPanel.MODE);
        segments(32,FogPanel.TAB_Y,696,FogPanel.TABS,FogPanel.TAB_ICONS,24,dialog.fogTab,hover-FogPanel.TAB);
        for(int i=0;i<FogPanel.STOPS.length;i++) {
            int x=FogPanel.colorX(i), y=FogPanel.COLOR_Y;
            var solid=g.getComposite();
            if (!FogPanel.colorOn(i)) g.setComposite(AlphaComposite.SrcOver.derive(.32f));
            box(x-82,y-48,164,96,17,hover==FogPanel.COLOR+i?hot:tile);
            box(x-68,y-35,136,34,11,FogPanel.colors[i]);
            stroke(1.4f,light?0xbfc4d2:0x515158);
            g.drawRoundRect(x-68,y-35,136,34,22,22);
            centeredControl(FogPanel.STOPS[i],x,y+22,23,text,156);
            g.setComposite(solid);
        }
        for(int i=0;i<6;i++) {
            var p=FogPanel.PARAMS[dialog.fogTab*6+i];
            parameterSlider(p.label,p.value+p.unit,p.value,p.min,p.max,FogPanel.rowY(i),
                    hover-FogPanel.TRACK-i,hot,accent);
        }
    }

    /** Two colors and a button that swaps them. */
    private void colorStops(int cy,int hover,String[] names,int first,int second) {
        for(int i=0;i<2;i++) {
            int x=182+396*i;
            box(x-150,cy-30,300,60,18,hover==TrailPanel.COLOR+i?hotTile():tile());
            label(names[i],x-128,cy,25,MEDIUM,text,165);
            box(x+45,cy-16,84,32,16,i==0?first:second);
        }
        if (hover==TrailPanel.SWAP) box(349,cy-30,62,60,18,hotTile());
        zone(349,cy-30,62,60);
        MenuIcon.SWAP.draw(g,380,cy,42.8,hover==TrailPanel.SWAP?text:secondary);
    }

    private void effectControls(int hover,boolean pulse,boolean stars,boolean glass) {
        String[] styles=stars?Constellations.STYLES:glass?Shatter.STYLES:JumpPulse.STYLES;
        int selected=stars?Constellations.style:glass?Shatter.style:JumpPulse.style;
        int tile=light?0xeceef6:0x222226,hot=light?0xdfe3f0:0x303036,accent=style.visibleAccent();
        effectReset(hover,hot,tile);
        for(int i=0;i<styles.length;i++) {
            int x=TrailPanel.styleX(i),y=AuraPanel.tileY(i);
            if(glass) { x=Shatter.tileX(i); y=Shatter.tileY(i); }
            galleryTile(x,y,glass?Shatter.tileW(i):224,248,y+94,glass?22:25,styles[i],i==selected,hover==TrailPanel.STYLE+i,
                    stars?Constellations.swatch(i,0):glass?Shatter.swatch(i,0):JumpPulse.swatch(i,0),
                    stars?Constellations.swatch(i,1):glass?Shatter.swatch(i,1):JumpPulse.swatch(i,1));
        }
        int cy=stars?Constellations.COLORS:glass?Shatter.COLORS:AuraPanel.COLORS;
        colorStops(cy,hover,new String[]{"Core","Edge"},
                stars?Constellations.color(0):glass?Shatter.color(0):JumpPulse.color(0),
                stars?Constellations.color(1):glass?Shatter.color(1):JumpPulse.color(1));
        separator(cy+48);
        boolean fight=stars || glass;
        int y=stars?Constellations.TARGET_Y:glass?Shatter.TARGET_Y:JumpPulse.TRIGGER_Y;
        label(fight?"Enemies":"Trigger",37,y,25,MEDIUM,text,240);
        box(288,y-30,440,60,18,tile);
        for(int i=0;i<2;i++) {
            int x=JumpPulse.triggerX(i);
            boolean active=(stars?Constellations.playersOnly:glass?Shatter.playersOnly:JumpPulse.landing)==(i==1);
            if(active || hover==TrailPanel.MODE+i) {
                g.setColor(active?new Color(0x40000000|accent,true):new Color(hot));
                g.fillRoundRect(x-105,y-25,210,50,28,28);
            }
            centeredControl(fight?(i==0?"Everyone":"Players"):i==0?"Jump":"Landing",x,y,25,active?text:secondary,200);
        }
        if (stars) for(int i=0;i<Constellations.PARAMS.length;i++) {
            var p=Constellations.PARAMS[i];
            parameterSlider(p.label,p.value+p.unit,p.value,p.min,p.max,Constellations.rowY(i),
                    hover-TrailPanel.TRACK-i,hot,accent);
        } else if (glass) for(int i=0;i<Shatter.PARAMS.length;i++) {
            var p=Shatter.PARAMS[i];
            parameterSlider(p.label,p.value+p.unit,p.value,p.min,p.max,Shatter.rowY(i),
                    hover-TrailPanel.TRACK-i,hot,accent);
        } else for(int i=0;i<JumpPulse.PARAMS.length;i++) {
            var p=JumpPulse.PARAMS[i];
            parameterSlider(p.label,p.value+p.unit,p.value,p.min,p.max,JumpPulse.rowY(i),
                    hover-TrailPanel.TRACK-i,hot,accent);
        }
    }

    private void auraControls(int hover,int page) {
        int accent=style.visibleAccent(),first=AuraPanel.first(page),count=AuraPanel.count(page);
        effectReset(hover,hotTile(),tile());
        segments(32,AuraPanel.PAGE_Y,696,AuraPanel.PAGES,AuraPanel.PAGE_ICONS,24,page,hover-TrailPanel.MODE);
        if (count<=2) {
            int y=AuraPanel.HERO_Y,h=AuraPanel.HERO_H;
            for(int i=0;i<count;i++) {
                int id=first+i;
                galleryTile(AuraPanel.largeX(count,i),y+h/2,AuraPanel.largeWidth(count),h,y+h-30,25,
                        Auras.STYLES[id],id==Auras.style,hover==TrailPanel.STYLE+id,Auras.light(id,0),Auras.light(id,1));
            }
        } else for (int i=0;i<count;i++) {
            int x=TrailPanel.styleX(i),y=AuraPanel.tileY(i)+AuraPanel.SHIFT;
            galleryTile(x,y,224,248,y+94,25,Auras.STYLES[first+i],first+i==Auras.style,hover==TrailPanel.STYLE+first+i,Auras.light(first+i,0),Auras.light(first+i,1));
        }
        colorStops(AuraPanel.AURA_COLORS,hover,new String[]{"Core","Edge"},Auras.color(0),Auras.color(1));
        separator(AuraPanel.AURA_COLORS+48);
        for (int i=0;i<Auras.PARAMS.length;i++) {
            var p=Auras.PARAMS[i];
            parameterSlider(p.label,p.value+"%",p.value,p.min,p.max,AuraPanel.rowY(i),hover-TrailPanel.TRACK-i,hotTile(),accent);
        }
    }

    private static final MenuIcon[] TARGET_ICONS={MenuIcon.RINGS,MenuIcon.SPIRAL,MenuIcon.HEXAGRAM};
    private void pearlControls(TrackerDialog dialog) {
        int hover=dialog.hover,tile=light?0xeceef6:0x222226,hot=light?0xdfe3f0:0x303036,accent=style.visibleAccent();
        effectReset(hover,hot,tile);
        int[] glow=PearlHelper.custom==PearlHelper.RAINBOW?RAINBOW:new int[]{PearlHelper.color()};
        for(int i=0;i<PearlHelper.STYLES.length;i++) {
            int x=TrailPanel.styleX(i),y=AuraPanel.tileY(i);
            galleryTile(x,y,224,248,y+94,25,PearlHelper.STYLES[i],i==PearlHelper.style,hover==TrailPanel.STYLE+i,glow);
        }
        colorControls(dialog,PearlHelper.COLORS);
        for(int row=0;row<3;row++) {
            int y=PearlHelper.switchY(row),id=PearlHelper.switchId(row);
            label(row==0?"Beam to the sky":row==1?"Beam on throw":"Show on minimap",37,y,25,MEDIUM,text,240);
            box(288,y-30,440,60,18,tile);
            for(int i=0;i<2;i++) {
                int x=JumpPulse.triggerX(i);
                if (row==1 && i==1 && ServerPolicy.limited(Widget.PEARL)) {
                    MenuIcon.LOCK.draw(g,x,y,30,secondary);
                    continue;
                }
                boolean active=PearlHelper.switched(row)==(i==1);
                if(active || hover==id+i) {
                    g.setColor(active?new Color(0x40000000|accent,true):new Color(hot));
                    g.fillRoundRect(x-105,y-25,210,50,28,28);
                }
                centeredControl(i==0?"Off":"On",x,y,25,active?text:secondary,200);
            }
        }
        int cy=PearlHelper.TARGET_Y;
        label("Target",37,cy,25,MEDIUM,text,240);
        box(288,cy-30,440,60,18,tile);
        for(int i=0;i<PearlHelper.TARGETS.length;i++) {
            int x=PearlHelper.targetX(i);
            boolean active=i==PearlHelper.target,over=hover==PearlHelper.TARGET+i;
            if(active || over) {
                g.setColor(active?new Color(0x40000000|accent,true):new Color(hot));
                g.fillRoundRect(x-69,cy-25,138,50,28,28);
            }
            zone(x-69,cy-25,138,50);
            TARGET_ICONS[i].draw(g,x-46,cy,26,active?accent:secondary);
            label(PearlHelper.TARGETS[i],x-26,cy,23,MEDIUM,active?text:secondary,88);
        }
        for(int i=0;i<PearlHelper.PARAMS.length;i++) {
            var p=PearlHelper.PARAMS[i];
            parameterSlider(p.label,p.display(),p.value,p.min,p.max,PearlHelper.rowY(i),hover-TrailPanel.TRACK-i,hot,accent);
        }
    }

    private void capeControls(int hover) {
        int accent=style.visibleAccent();
        effectReset(hover,hotTile(),tile());
        for (int i=0;i<Capes.OWN;i++)
            galleryTile(Capes.tileX(i),Capes.tileY(i),Capes.TILE_W,Capes.TILE_H,Capes.tileY(i)+Capes.LABEL,25,Capes.STYLES[i],i==Capes.style,hover==TrailPanel.STYLE+i,Capes.glow(i));
        ownCape(hover==TrailPanel.STYLE+Capes.OWN);
        var ready=Capes.PALETTES[Capes.palette];
        int cy=Capes.COLORS;
        if (Capes.own()) {
            segments(32,Capes.MODE_Y,696,Capes.FITS,Capes.FIT_ICONS,23,Capes.fit,hover-TrailPanel.MODE);
            int w=choiceW(Capes.ACTIONS.length);
            for (int i=0;i<Capes.ACTIONS.length;i++) {
                int x=32+i*(w+CHOICE_GAP);
                boolean over=hover==Capes.ACTION_ID+i;
                box(x,cy-32,w,64,19,over?hotTile():tile());
                zone(x,cy-32,w,64);
                int words=wide(Capes.ACTIONS[i],23,SEMIBOLD,w-62);
                Capes.ACTION_ICONS[i].draw(g,x+w/2-words/2-3,cy,26,over?text:secondary);
                centeredControl(Capes.ACTIONS[i],x+w/2+18,cy,23,over?text:secondary,w-62);
            }
        } else colorChoices(Capes.MODE_Y,Capes.MODES,Capes.mode,hover-TrailPanel.MODE,
                new int[]{ready[1],ready[2]},new int[]{style.accent()&0xffffff},
                new int[]{Capes.color(0),Capes.color(1)},new int[]{WHEEL});
        // A picture brings its own colors.
        if (!Capes.own() && Capes.mode==Capes.CUSTOM) colorStops(cy,hover,Capes.STOPS,Capes.color(0),Capes.color(1));
        segments(32,Capes.physicsY(),696,Capes.MOTION,Capes.MOTION_ICONS,23,Capes.physics?0:1,hover-Capes.PHYSICS_ID);
        for (int i=0;i<Capes.PARAMS.length;i++) {
            var p=Capes.PARAMS[i];
            parameterSlider(p.label,p.value+"%",p.value,p.min,p.max,Capes.rowY(i),hover-TrailPanel.TRACK-i,hotTile(),accent);
        }
        label("Capes of others",37,Capes.aroundY(),25,MEDIUM,text,Capes.AROUND_X-50);
        segments(Capes.AROUND_X,Capes.aroundY(),728-Capes.AROUND_X,Capes.AROUND,Capes.AROUND_ICONS,22,Capes.everyone?0:1,hover-Capes.AROUND_ID);
    }
    /** The tile for a picture of the player: the model at the left, and at the right what to do or who sees it. */
    private void ownCape(boolean over) {
        int x=Capes.tileX(Capes.OWN)-Capes.TILE_W/2,cy=Capes.tileY(Capes.OWN),labelY=cy+Capes.LABEL,right=x+Capes.TILE_W+(Capes.OWN_W-Capes.TILE_W)/2-6;
        boolean has=Capes.art!=0;
        galleryTile(x+Capes.OWN_W/2,cy,Capes.OWN_W,Capes.TILE_H,labelY,25,"",Capes.own(),over,Capes.glow(Capes.OWN));
        if (light) labelY=(labelY-SCREEN_END+cy+Capes.TILE_H/2)/2;
        centeredControl(Capes.STYLES[Capes.OWN],x+Capes.TILE_W/2,labelY,25,Capes.own()?text:secondary,Capes.TILE_W-10);
        var news=Friends.capeNews();
        zone(x,cy-Capes.TILE_H/2,Capes.OWN_W,Capes.TILE_H);
        (CapeArt.busy() || has && news==Friends.CapeNews.SAVING?MenuIcon.HOURGLASS:has?news.icon:MenuIcon.UPLOAD).draw(g,right,cy-52,46,over || has?gearColor(false):floorText(false));
        centeredControl(CapeArt.busy()?"One moment":has?news.title:"Your picture",right,cy,22,floorText(true),Capes.OWN_W-Capes.TILE_W-14);
        centeredControl(CapeArt.busy()?"Preparing it":has?news.hint:"PNG, JPG or GIF",right,cy+27,17,floorText(false),Capes.OWN_W-Capes.TILE_W-14);
        if (!has && !CapeArt.busy()) centeredControl("Or drop it here",right,cy+50,17,floorText(false),Capes.OWN_W-Capes.TILE_W-14);
    }

    private void wingControls(int hover) {
        int accent=style.visibleAccent();
        effectReset(hover,hotTile(),tile());
        for (int i=0;i<Wings.STYLES.length;i++)
            galleryTile(Wings.tileX(i),Wings.TILE_Y,Wings.TILE_W,Wings.TILE_H,Wings.LABEL_Y,25,Wings.STYLES[i],i==Wings.style,hover==TrailPanel.STYLE+i,Wings.glow(i));
        var ready=Wings.PALETTES[Wings.palette];
        colorChoices(Wings.MODE_Y,Wings.modes(),Wings.mode,hover-TrailPanel.MODE,
                Wings.style==Wings.DEMONIC?new int[]{ready[1],ready[2]}:new int[]{0xffffff},new int[]{style.accent()&0xffffff},
                new int[]{Wings.color(0),Wings.color(1)},new int[]{WHEEL});
        int cy=Wings.COLORS;
        if (Wings.mode==Wings.CUSTOM) colorStops(cy,hover,Wings.stops(),Wings.color(0),Wings.color(1));
        else if (Wings.style==Wings.DEMONIC && Wings.mode==Wings.WHITE) {
            for (int i=0;i<Wings.PALETTES.length;i++) {
                var colors=Wings.PALETTES[i];
                paletteChip(i,cy,i==Wings.palette,hover==Wings.PALETTE+i,new float[]{0,.5f,1},
                        Wings.chip(colors[0]),Wings.chip(colors[1]),Wings.chip(colors[2]));
            }
        } else {
            if (Wings.mode==Wings.RGB) g.setPaint(TrailPanel.spectrum(37,723));
            else g.setColor(new Color(Wings.feather(0)));
            g.fillRoundRect(37,cy-9,686,18,18,18);
            if (Wings.mode==Wings.WHITE && light) {
                stroke(1.6f,0xbfc4d2);
                g.drawRoundRect(37,cy-9,686,18,18,18);
            }
        }
        separator(cy+48);
        for (int i=0;i<Wings.PARAMS.length;i++) {
            var p=Wings.PARAMS[i];
            parameterSlider(p.label,p.value+"%",p.value,p.min,p.max,Wings.rowY(i),hover-TrailPanel.TRACK-i,hotTile(),accent);
        }
    }

    /** One of the ready color sets in a row. */
    private void paletteChip(int i,int cy,boolean active,boolean hot,float[] at,Color... colors) {
        int x=Wings.chipX(i),y=cy-Wings.CHIP_H/2;
        box(x,y,Wings.CHIP_W,Wings.CHIP_H,17,hot?hotTile():tile());
        if (active) outline(x,y,Wings.CHIP_W,Wings.CHIP_H,17);
        g.setPaint(new LinearGradientPaint(x+11,0,x+Wings.CHIP_W-11,0,at,colors));
        g.fillRoundRect(x+11,cy-15,Wings.CHIP_W-22,30,16,16);
    }
    /** The scene itself shows what these settings do, so there is no preview in the window. */
    private void studioControls(int hover) {
        int accent=style.visibleAccent(),cy=StudioPanel.COLORS;
        effectReset(hover,hotTile(),tile());
        colorChoices(StudioPanel.MODE_Y,StudioPanel.MODES,StudioPanel.mode,hover-TrailPanel.MODE,new int[]{accent&0xffffff},
                StudioPanel.PALETTES[StudioPanel.palette],new int[]{StudioPanel.color(0),StudioPanel.color(1)},new int[]{WHEEL});
        if (StudioPanel.mode==StudioPanel.CUSTOM) colorStops(cy,hover,StudioPanel.STOPS,StudioPanel.color(0),StudioPanel.color(1));
        else if (StudioPanel.mode==StudioPanel.PALETTE) {
            for (int i=0;i<StudioPanel.PALETTES.length;i++) {
                var colors=StudioPanel.PALETTES[i];
                paletteChip(i,cy,i==StudioPanel.palette,hover==TrailPanel.STYLE+i,new float[]{0,1},new Color(colors[0]),new Color(colors[1]));
            }
        } else {
            if (StudioPanel.mode==StudioPanel.RGB) g.setPaint(TrailPanel.spectrum(37,723));
            else g.setColor(new Color(accent));
            g.fillRoundRect(37,cy-9,686,18,18,18);
        }
        separator(cy+48);
        for (int i=0;i<StudioPanel.PARAMS.length;i++) {
            var p=StudioPanel.PARAMS[i];
            parameterSlider(p.label,p.value+"%",p.value,p.min,p.max,StudioPanel.rowY(i),hover-TrailPanel.TRACK-i,hotTile(),accent);
        }
    }

    private void trailControls(int hover) {
        int tile=light?0xeceef6:0x222226, hot=light?0xdfe3f0:0x303036, accent=style.visibleAccent();
        effectReset(hover,hot,tile);
        int[] glow=Trails.rainbow?RAINBOW:Trails.solid?new int[]{Trails.startColor}:new int[]{Trails.end(),Trails.startColor};
        for (int i=0;i<Trails.STYLES.length;i++) {
            int x=TrailPanel.styleX(i),y=TrailPanel.styleY(i);
            boolean active=Trails.style==i;
            galleryTile(x,y,TrailPanel.TILE_W,TrailPanel.TILE_H,y+29,23,Trails.STYLES[i],active,hover==TrailPanel.STYLE+i,glow);
        }
        colorChoices(TrailPanel.MODE_Y,Trails.MODES,Trails.mode(),hover-TrailPanel.MODE,
                new int[]{Trails.startColor},new int[]{Trails.end(),Trails.startColor},new int[]{WHEEL});
        int cy=TrailPanel.COLOR_Y;
        if (Trails.rainbow) {
            g.setPaint(TrailPanel.gradient(37,723));
            g.fillRoundRect(37,cy-9,686,18,18,18);
        } else {
            for (int i=0;i<(Trails.solid?1:2);i++) {
                int x=TrailPanel.colorX(i),half=Trails.solid?348:150;
                box(x-half,cy-30,2*half,60,18,hover==TrailPanel.COLOR+i?hot:tile);
                label(Trails.solid?"Color":i==0?"Start":"End",x-half+22,cy,25,MEDIUM,text,2*half-137);
                box(x+half-105,cy-16,84,32,16,Trails.color(i));
                stroke(1.6f,light?0xbfc4d2:0x515158);
                g.drawRoundRect(x+half-105,cy-16,84,32,32,32);
            }
            if (!Trails.solid) {
                if (hover==TrailPanel.SWAP) box(349,cy-30,62,60,18,hot);
                stroke(3.3f,hover==TrailPanel.SWAP?text:secondary);
                for (int s:new int[]{1,-1}) {
                    g.drawLine(380-16*s,cy-7*s,380+16*s,cy-7*s);
                    g.drawLine(380+16*s,cy-7*s,380+8*s,cy-15*s);
                }
            }
        }
        stroke(1.6f,light?0xdde0eb:0x2a2a2e);
        g.drawLine(32,cy+49,728,cy+49);
        for (int i=0;i<Trails.PARAMS.length;i++) {
            var p=Trails.PARAMS[i];
            parameterSlider(p.label,p.display(),p.get(),p.min,p.max,TrailPanel.rowY(i),
                    hover-TrailPanel.TRACK-i,hot,accent);
        }
    }

    private void auroraControls(TrackerDialog dialog,int tile,int hot) {
        int hover=dialog.hover,tab=dialog.auroraTab,accent=style.visibleAccent();
        box(32,AuroraPanel.TAB_Y-34,696,68,20,tile);
        for (int i=0;i<AuroraPanel.TABS.length;i++) {
            int x=AuroraPanel.tabX(i), y=AuroraPanel.TAB_Y;
            if (tab==i || hover==AuroraPanel.TAB+i) {
                g.setColor(tab==i?new Color(0x40000000|accent,true):new Color(hot));
                g.fillRoundRect(x-82,y-29,164,58,32,32);
            }
            centeredControl(AuroraPanel.TABS[i],x,y,25,tab==i?text:secondary,160);
        }
        if (tab==0) {
            auroraStyle(hover,tile,hot,accent);
            return;
        }
        for (int i=0;i<AuroraPanel.ROWS;i++) {
            var param=AuroraPanel.param(tab,i);
            parameterSlider(param.label,param.get()+param.unit,param.get(),param.min,param.max,AuroraPanel.rowY(i),
                    hover-AuroraPanel.TRACK-i,hot,accent);
        }
    }

    void parameterSlider(String name,String display,int value,int min,int max,int y,int overId,int hot,int accent) {
        label(name,37,y,25,MEDIUM,text,198);
        for (int side=-1;side<=1;side+=2) {
            int x=side<0?AuroraPanel.MINUS:AuroraPanel.PLUS;
            boolean enabled=side<0?value>min:value<max;
            boolean over=overId==(side<0?AuroraPanel.LESS:AuroraPanel.MORE)-AuroraPanel.TRACK;
            if (enabled && over) box(x-20,y-20,40,40,13,hot);
            stroke(3.1f,enabled?(over?accent:text):muted);
            g.drawLine(x-9,y,x+9,y);
            if (side>0) g.drawLine(x,y-9,x,y+9);
        }
        double amount=(value-min)/(double)(max-min);
        sliderTrack(AuroraPanel.START,AuroraPanel.END,y,amount,overId==0,12);
        g.setColor(new Color(0x26000000|accent,true));
        g.fillRoundRect(637,y-21,91,42,25,25);
        centeredControl(Lang.unit(display),682,y,22,light?text:gearColor(false),86);
    }

    private void centeredControl(String title,int x,int y,int size,int ink) { centeredControl(title,x,y,size,ink,0); }
    void centeredControl(String title,int x,int y,int size,int ink,int room) { words(title,x,y,size,SEMIBOLD,ink,room,true); }

    private void auroraStyle(int hover,int tile,int hot,int accent) {
        for (int i=0;i<Aurora.PRESETS.length;i++) {
            int x=AuroraPanel.presetX(i), y=AuroraPanel.presetY(i);
            boolean current=Aurora.preset==i, over=hover==AuroraPanel.PRESET+i;
            box(x-110,y-44,220,88,18,over?hot:tile);
            if (current) {
                g.setColor(new Color(0x24000000|accent,true));
                g.fillRoundRect(x-110,y-44,220,88,36,36);
                stroke(2.6f,accent);
                g.drawRoundRect(x-109,y-43,218,86,34,34);
                stroke(3.5f,light?text:gearColor(false));
                g.drawPolyline(new int[]{x+70,x+77,x+91},new int[]{y-14,y-7,y-22},3);
            }
            label(Aurora.PRESETS[i],x-91,y-14,25,SEMIBOLD,text,150);
            int[] palette=Aurora.palette(i);
            g.setPaint(new LinearGradientPaint(x-92,0,x+92,0,new float[]{0,.21f,.46f,.72f,1},
                    new Color[]{new Color(palette[3]),new Color(palette[2]),new Color(palette[1]),
                                new Color(palette[0]),new Color(palette[4])}));
            g.fillRoundRect(x-92,y+11,184,17,17,17);
        }

        int resetY=AuroraPanel.RESET_Y, resetX=AuroraPanel.RESET_X;
        zone(20,resetY-26,200,52);
        MenuIcon.BRUSH.draw(g,52,resetY,30,secondary);
        label("Colors",83,resetY,27,SEMIBOLD,text,160);
        boolean over=hover==AuroraPanel.RESET;
        box(resetX-68,resetY-25,136,50,15,over?hot:tile);
        int tone=over?text:secondary;
        zone(resetX-68,resetY-25,136,50);
        MenuIcon.RESET.draw(g,resetX-37,resetY,28,tone);
        label("Reset",resetX-17,resetY,22,SEMIBOLD,tone,78);
        for (int i=0;i<AuroraPanel.STOPS.length;i++) {
            int x=AuroraPanel.colorX(i), y=AuroraPanel.COLOR_Y;
            boolean active=hover==TrackerDialog.STOP+i;
            box(x-65,y-42,130,84,16,active?hot:tile);
            box(x-53,y-31,106,28,9,Aurora.colors[i]);
            stroke(1.6f,light?0xc4c6cf:0x55555b);
            g.drawRoundRect(x-53,y-31,106,28,18,18);
            centeredControl(AuroraPanel.STOPS[i],x,y+18,22,text,124);
        }
        g.setPaint(new LinearGradientPaint(37,0,445,0,new float[]{0,.5f,1},
                new Color[]{new Color(Aurora.colors[0]),new Color(Aurora.colors[1]),new Color(Aurora.colors[2])}));
        g.fillRoundRect(37,957,408,8,8,8);
        g.setPaint(new GradientPaint(454,0,new Color(Aurora.colors[3]),723,0,new Color(Aurora.colors[4])));
        g.fillRoundRect(454,957,269,8,8,8);
    }

    private void widgetSize(TrackerDialog dialog,int hover,int percent) {
        slider(dialog,hover,percent,dialog.sizeY());
    }

    private void slider(TrackerDialog dialog,int hover,int percent,int y) {
        slider(dialog,hover,percent,y,dialog.effect()==null?HudSettings.MIN:0,
                dialog.effect()==null?HudSettings.MAX:WorldEffect.MAX_SPEED,"%");
    }

    private void slider(TrackerDialog dialog,int hover,int percent,int y,int min,int max,String suffix) {
        sliderValue(dialog,hover,percent,y,min,max,percent+suffix,dialog.potions()?22:26);
    }

    private void sliderValue(TrackerDialog dialog,int hover,int percent,int y,int min,int max,String value,int fontSize) {
        int start=dialog.start(),end=dialog.end();
        int ink=style.visibleAccent();
        for(int side=-1;side<=1;side+=2) {
            int x=side<0?dialog.minus():dialog.plus();
            boolean hot=hover==(side<0?SMALLER:LARGER);
            boolean enabled=side<0?percent>min:percent<max;
            if (hot && enabled) box(x-22,y-22,44,44,15,light?0xe5e8f2:0x303034);
            stroke(3.5f,enabled?(hot?ink:text):secondary);
            g.drawLine(x-10,y,x+10,y);
            if (side>0) g.drawLine(x,y-10,x,y+10);
        }
        double fraction=(percent-min)/(double)(max-min);
        sliderTrack(start,end,y,fraction,hover==SIZE_CONTROL,14);
        g.setColor(new Color(0x26_000000|ink,true));
        int badgeX=dialog.potions()?470:635,badgeW=dialog.potions()?78:93;
        g.fillRoundRect(badgeX,y-25,badgeW,50,28,28);
        int tw=g.getFontMetrics(SEMIBOLD.deriveFont((float)fontSize)).stringWidth(value);
        label(value,badgeX+(badgeW+1)/2-tw/2,y,fontSize,SEMIBOLD,light?text:gearColor(false));
    }

    private static final int DARK_CONTROL=0x202020, DARK_DIVIDER=0x414141;

    private void scaleStep(int cx,boolean plus,boolean hot,boolean enabled) {
        if (hot && enabled) box(cx-27,SLIDER_Y-27,54,54,16,light?0xdde2ee:0x343434);
        stroke(4,enabled?(hot?style.visibleAccent():text):(light?0xbac0ce:0x606060));
        g.drawLine(cx-11,SLIDER_Y,cx+11,SLIDER_Y);
        if (plus) g.drawLine(cx,SLIDER_Y-11,cx,SLIDER_Y+11);
    }

    private void sliderBackground(int hover) {
        boolean hot=hover==SIZE_CONTROL;
        box(actionX(0),SLIDER_Y-38,CONTROLS_W,76,18,gridControlColor(hot));
    }

    void sliderTrack(int start,int end,int y,double fraction,boolean hot,int radius) {
        int ink=style.visibleAccent();
        double thumb=start+(end-start)*Math.clamp(fraction,0,1);
        stroke(8,light?0xced3e0:0x454547);
        g.drawLine(start,y,end,y);
        stroke(8,ink);
        g.draw(new Line2D.Double(start,y,thumb,y));
        if (hot) {
            g.setColor(new Color(0x30_000000|ink,true));
            int halo=radius+9;
            g.fill(new Ellipse2D.Double(thumb-halo,y-halo,halo*2,halo*2));
        }
        g.setColor(new Color(ink));
        g.fill(new Ellipse2D.Double(thumb-radius,y-radius,radius*2,radius*2));
        double core=radius*.54;
        g.setColor(Color.WHITE);
        g.fill(new Ellipse2D.Double(thumb-core,y-core,core*2,core*2));
    }

    private void accentButton(int hover) {
        boolean hot=hover==PALETTE_OPEN || hover==PALETTE;
        int left=actionX(1);
        box(left,SLIDER_Y-38,CONTROLS_W,76,18,gridControlColor(hot));
        paletteIcon(left+42,SLIDER_Y);
    }

    private void slider(int hover,double scale,int min,int max) {
        int percentValue=(int)Math.round(scale);
        scaleStep(MINUS_X,false,hover==SMALLER,percentValue>min);
        scaleStep(PLUS_X,true,hover==LARGER,percentValue<max);
        sliderTrack(SLIDER_X,SLIDER_X+SLIDER_W,SLIDER_Y,(scale-min)/(max-min),hover==SIZE_CONTROL,16);
        g.setColor(new Color(0x24_000000|style.visibleAccent(),true));
        int cx=actionX(0)+CONTROLS_W-51;
        g.fillRoundRect(cx-44,SLIDER_Y-25,88,50,26,26);
        String percent=percentValue+"%";
        int width=g.getFontMetrics(SEMIBOLD.deriveFont(25f)).stringWidth(percent);
        label(percent,cx-width/2,SLIDER_Y,25,SEMIBOLD,light?text:gearColor(false));
    }

    private void swatch() {
        g.setColor(new Color(style.accent()));
        g.fillRoundRect(actionX(1)+83,SLIDER_Y-20,CONTROLS_W-103,40,22,22);
    }

    private static final class PaletteIcon {
        static final Shape SHAPE=paletteShape();
        static final Paint PAINT=new LinearGradientPaint(-25,19,22,-19,new float[]{0,.21f,.44f,.68f,.86f,1},
                new Color[]{new Color(0xaa73ff),new Color(0x5588ff),new Color(0x25d8eb),
                new Color(0x56e69f),new Color(0xffcf54),new Color(0xff587d)});
    }

    private static Shape paletteShape() {
        Path2D path=new Path2D.Double();
        path.moveTo(-1,30);
        path.curveTo(-20,30,-32,17,-32,0);
        path.curveTo(-32,-19,-18,-31,1,-31);
        path.curveTo(20,-31,33,-18,33,-3);
        path.curveTo(33,8,26,13,17,13);
        path.lineTo(11,13);
        path.curveTo(-1,13,14,30,-1,30);
        path.closePath();
        Area shape=new Area(path);
        for (int[] dot:new int[][]{{-19,5},{-13,-12},{3,-19},{19,-8}})
            shape.subtract(new Area(new Ellipse2D.Double(dot[0]-5,dot[1]-5,10,10)));
        return shape;
    }

    private void paletteIcon(int cx,int cy) {
        Graphics2D v=(Graphics2D)g.create();
        v.translate(cx,cy);
        v.setPaint(PaletteIcon.PAINT);
        v.fill(PaletteIcon.SHAPE);
        v.dispose();
    }

    static void paintPicker(BufferedImage image,ColorPicker picker,Appearance style) {
        render(image,ColorPicker.W,ColorPicker.H,style,m -> {
            m.pickerBackground(picker);
            m.pickerFields(picker);
        });
    }

    static void paintPickerBackground(BufferedImage image,ColorPicker picker,Appearance style) {
        render(image,ColorPicker.W,ColorPicker.H,style,m -> m.pickerBackground(picker));
    }

    static void paintPickerFields(BufferedImage image,BufferedImage base,ColorPicker picker,Appearance style) {
        render(image,ColorPicker.W,ColorPicker.H,style,base,m -> m.pickerFields(picker));
    }

    private void pickerBackground(ColorPicker p) {
        int w=ColorPicker.W,h=ColorPicker.H, pad=ColorPicker.PAD, span=ColorPicker.SPAN;
        int svY=ColorPicker.SV_Y,svH=ColorPicker.SV_H,hy=ColorPicker.HUE_Y;
        int edge=light?0xb4bdd0:0x37373e;
        g.setColor(new Color(light?0xffffff:0x101013));
        g.fillRect(0,0,w,h);
        label("Color picker",pad,41,30,SEMIBOLD,text);
        for(int i=-2;i<=2;i++) for(int j=-1;j<=1;j+=2)
            box(w/2+11*i-3,38+6*j,6,6,3,p.hover==ColorPicker.MOVE?secondary:light?0xb5bacb:0x555558);
        int reset=p.hover==ColorPicker.RESET?text:secondary;
        label("Reset",452,41,26,MEDIUM,reset,92);
        stroke(1.5f,edge);
        g.drawLine(548,26,548,56);

        Shape area=new RoundRectangle2D.Double(pad,svY,span,svH,38,38);
        g.setPaint(new GradientPaint(pad,0,Color.WHITE,pad+span,0,Color.getHSBColor((float)p.hue,1,1)));
        g.fill(area);
        g.setPaint(new GradientPaint(0,svY,new Color(0,true),0,svY+svH,Color.BLACK));
        g.fill(area);
        stroke(1.5f,edge);
        g.draw(area);
        float[] stops={0,1f/6,2f/6,.5f,4f/6,5f/6,1};
        Color[] spectrum=new Color[7];
        for (int i=0;i<7;i++) spectrum[i]=Color.getHSBColor(stops[i],1,1);
        g.setPaint(new LinearGradientPaint(pad,hy,pad+span,hy,stops,spectrum));
        g.fillRoundRect(pad,hy-15,span,30,30,30);
    }

    private static final String[] CHANNELS={"#","R","G","B"};
    private void pickerFields(ColorPicker p) {
        int pad=ColorPicker.PAD,span=ColorPicker.SPAN,svY=ColorPicker.SV_Y,svH=ColorPicker.SV_H,hy=ColorPicker.HUE_Y;
        int edge=light?0xb4bdd0:0x37373e;
        marker(pad+span*p.sat,svY+svH*(1-p.value),new Color(p.rgb));
        marker(pad+span*p.hue,hy,Color.getHSBColor((float)p.hue,1,1));

        // The icons of the header stand here, on the picture that is shown. The background is only a part of it.
        zone(410,16,132,50);
        MenuIcon.RESET.draw(g,428,41,34,p.hover==ColorPicker.RESET?text:secondary);
        zone(556,15,52,52);
        MenuIcon.CROSS.draw(g,582,41,43,p.hover==ColorPicker.CLOSE?text:secondary);

        int height=ColorPicker.INPUT_H;
        for (int i=0;i<4;i++) {
            int x=ColorPicker.INPUT_X[i], width=ColorPicker.INPUT_W[i];
            int y=i==0?ColorPicker.HEX_Y:ColorPicker.RGB_Y,mid=y+height/2;
            boolean focus=p.field==i;
            box(x,y,width,height,16,light?0xf3f5fa:0x1c1c21);
            stroke(focus?3:1.6f,focus?(light?0x616d88:0xcccddd):p.hover==i?secondary:edge);
            g.drawRoundRect(x,y,width,height,32,32);
            int ink=switch(i) {
                case 1 -> light?0xb7354b:0xff858d;
                case 2 -> light?0x168464:0x69d9a6;
                case 3 -> light?0x2962c0:0x81b9ff;
                default -> muted;
            };
            label(CHANNELS[i],x+16,mid,25,SEMIBOLD,ink);
            String value=p.display(i);
            int tx=x+(i==0?43:72);
            if (focus && p.replace) box(tx-6,y+9,i==0?142:78,height-18,8,light?0xd8def3:0x3b3c51);
            label(value,tx,mid,27,MEDIUM,text);
            if (focus && !p.replace) {
                int caret=tx+2+g.getFontMetrics(MEDIUM.deriveFont(27f)).stringWidth(value);
                stroke(2,text);
                g.drawLine(caret,mid-15,caret,mid+15);
            }
        }
        int y=ColorPicker.HEX_Y,mid=y+height/2,cx=ColorPicker.COPY_X;
        zone(cx-26,y,52,height);
        MenuIcon.COPY.draw(g,cx,mid+1,33.73,p.hover==ColorPicker.COPY?text:secondary);
        int sample=ColorPicker.SAMPLE_X,sw=ColorPicker.SAMPLE_W;
        box(sample,y,sw,height,16,p.original);
        Shape clip=g.getClip();
        g.clipRect(sample+sw/2,y,sw/2,height);
        box(sample,y,sw,height,16,p.rgb);
        g.setClip(clip);
        stroke(2,p.hover==ColorPicker.ORIGINAL?text:edge);
        g.drawRoundRect(sample,y,sw,height,32,32);
    }

    private void marker(double x,double y,Color color) {
        Shape ring=new Ellipse2D.Double(x-16,y-16,32,32);
        g.setColor(color);
        g.fill(ring);
        stroke(8,0x303038);
        g.draw(ring);
        stroke(5,0xffffff);
        g.draw(ring);
    }

    private void emptyPage(int page) {
        int middle=SIDE+PAGE_W/2;
        drawCard(new RoundRectangle2D.Double(middle-230,571,460,272,56,56));
        navIcon(page,middle,658,84,style.accent());
        g.setFont(SEMIBOLD.deriveFont(38f));
        int w = g.getFontMetrics().stringWidth(Lang.of(NAMES[page]));
        label(NAMES[page],middle-w/2,761,38,SEMIBOLD,text);
    }

    /** A text of the mod, in the language of the player. */
    void label(String s,int x,int cy,int size,Font face,int rgb) { label(s,x,cy,size,face,rgb,0); }
    /** With so much room it gets smaller or takes two lines when it is longer in this language. 0 is any length. */
    void label(String s,int x,int cy,int size,Font face,int rgb,int room) { words(s,x,cy,size,face,rgb,room,false); }
    /** Two even lines of this size when it does not fit into one, so that notes side by side look the same. */
    void note(String s,int x,int cy,int size,Font face,int rgb,int room) {
        String shown=Lang.of(s);
        int cut=measure(shown,size,face)>room?middle(shown,size,face):-1;
        if (cut<0) {
            label(s,x,cy,size,face,rgb,room);
            return;
        }
        String first=shown.substring(0,cut),second=shown.substring(cut+1);
        int small=(int)Math.floor(size*Math.min(1,(double)room/Math.max(measure(first,size,face),measure(second,size,face))));
        plain(first,x,cy-small*.60,small,face,rgb);
        plain(second,x,cy+small*.60,small,face,rgb);
    }
    /** Names, numbers and what the player has written stay as they are. */
    void plain(String s,double x,double cy,int size,Font face,int rgb) {
        g.setColor(new Color(rgb));
        g.setFont(face.deriveFont((float)size));
        var metrics = g.getFont().getLineMetrics(s,g.getFontRenderContext());
        float base=(float)(cy+(metrics.getAscent()-metrics.getDescent())/2f);
        if (!IconLayer.text(g,s,(float)x,base)) g.drawString(s,(float)x,base);
    }
    /** One line down to this part of its size, then two. */
    private static final double ONE_LINE=.82;
    private void words(String s,int x,int cy,int size,Font face,int rgb,int room,boolean centered) {
        String shown=Lang.of(s);
        int wide=measure(shown,size,face);
        if (room>0 && wide>room) {
            double fits=(double)room/wide;
            int cut=fits<ONE_LINE?middle(shown,size,face):-1;
            if (cut>0) {
                String first=shown.substring(0,cut),second=shown.substring(cut+1);
                double k=Math.min(.8,(double)room/Math.max(measure(first,size,face),measure(second,size,face)));
                if (k>fits) {
                    int small=(int)Math.floor(size*k);
                    double step=small*.56;
                    plain(first,centered?x-measure(first,small,face)/2:x,cy-step,small,face,rgb);
                    plain(second,centered?x-measure(second,small,face)/2:x,cy+step,small,face,rgb);
                    return;
                }
            }
            size=(int)Math.floor(size*fits);
            wide=measure(shown,size,face);
        }
        plain(shown,centered?x-wide/2:x,cy,size,face,rgb);
    }
    private int measure(String shown,int size,Font face) { return g.getFontMetrics(face.deriveFont((float)size)).stringWidth(shown); }
    /** The space that leaves the most even halves. Below 0 without one. */
    private int middle(String shown,int size,Font face) {
        int best=-1,least=Integer.MAX_VALUE;
        for (int i=shown.indexOf(' ');i>=0;i=shown.indexOf(' ',i+1)) {
            int longer=Math.max(measure(shown.substring(0,i),size,face),measure(shown.substring(i+1),size,face));
            if (longer<least) {
                least=longer;
                best=i;
            }
        }
        return best;
    }
    /** How long a text of the mod becomes with this much room. */
    private int wide(String s,int size,Font face,int room) { return Math.min(room,measure(Lang.of(s),size,face)); }
    /** How far an icon has to move away from the middle for a word that is longer than in English. */
    private int spread(String s,int size) { return Math.max(0,measure(Lang.of(s),size,SEMIBOLD)-126)/2; }

    void stroke(float weight, int rgb) {
        g.setColor(new Color(rgb));
        g.setStroke(new BasicStroke(weight,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
    }
    void box(int x,int y,int w,int h,int radius,int rgb) {
        g.setColor(new Color(rgb));
        g.fillRoundRect(x,y,w,h,radius*2,radius*2);
    }

    private void navIcon(int id, int cx, int cy, int size, int rgb) {
        MenuIcon icon=switch(id) {
            case HUD -> MenuIcon.HUD;
            case PLAYER -> MenuIcon.PERSON;
            case PLAYERS -> MenuIcon.PLAYERS;
            case FIRST_PERSON -> MenuIcon.TARGET;
            case COMBAT -> MenuIcon.SWORDS;
            case HELPER -> MenuIcon.HELPER;
            case AUCTION -> MenuIcon.AUCTION;
            case POINTS -> MenuIcon.WAYPOINT;
            case FRIENDS -> MenuIcon.CHAT;
            case SHADERS -> MenuIcon.SHADER;
            case TOTEMS -> MenuIcon.TOTEM;
            case STUDIO -> MenuIcon.STUDIO;
            case HOME -> MenuIcon.HOME;
            case VISUALS -> MenuIcon.EYE;
            case SETTINGS -> MenuIcon.GEAR;
            case WORLD -> MenuIcon.WORLD;
            default -> null;
        };
        if (icon!=null) icon.draw(g,cx,cy,size,rgb);
    }
}
