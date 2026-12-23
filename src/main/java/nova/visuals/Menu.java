package nova.visuals;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.util.function.Consumer;
import javax.imageio.ImageIO;

final class Menu {
    static final int WIDTH = 2150, HEIGHT = 1400;
    static final int HOME = 0, PLAYER = 1, VISUALS = 2, WORLD = 3, SETTINGS = 4, HUD = 5, COMBAT = 6, PLAYERS = 7, FIRST_PERSON = 8, STUDIO = 9;
    private static final String[] NAMES = {"Home", "Player", "Visuals", "World", "Settings", "HUD", "Combat", "Players", "First Person", "Studio"};
    // Reserve the footer above the FPS / GPU readout, independent of the list.
    static final int SETTINGS_Y = HEIGHT - 195, STUDIO_Y = SETTINGS_Y - 80;
    private static final Rectangle[] LINKS = {
        new Rectangle(25,295,480,75), new Rectangle(25,375,480,75),
        new Rectangle(25,455,480,75), new Rectangle(85,535,420,68),
        new Rectangle(25,SETTINGS_Y,480,75), new Rectangle(25,774,480,75),
        new Rectangle(25,854,480,75), new Rectangle(85,607,420,68),
        new Rectangle(85,679,420,68), new Rectangle(25,STUDIO_Y,480,75)
    };
    static final int LINK_COUNT=LINKS.length;
    private static final java.util.List<Integer> PAGE_ORDER=java.util.List.of(HOME,PLAYER,VISUALS,PLAYERS,FIRST_PERSON,HUD,COMBAT,STUDIO,SETTINGS);
    static int adjacentPage(int page,int step) {
        return PAGE_ORDER.get(Math.floorMod(PAGE_ORDER.indexOf(page)+step,PAGE_ORDER.size()));
    }
    record Row(MenuIcon icon,String title,String detail,String description) {
        Row(MenuIcon icon,String title,String description) {
            this(icon,title,description,description);
        }
    }
    private static final Row[] ROWS = {
        new Row(MenuIcon.SPARKLES,WorldEffect.PARTICLES.title,"Ambient particles floating around you",
                "Add drifting sparks, rising lights or snow around you. Use the gear to change their color and speed."),
        new Row(MenuIcon.NEBULA,WorldEffect.SKY.title,"Dark sky with customizable stars and drifting mist",
                "Choose mist, northern lights or a spiral sky. Use the gear to adjust motion and stars without changing daylight."),
        new Row(MenuIcon.FOG,"Fog","Atmospheric haze with shifting light and wind",
                "Soften distant hills with layers of mist. Set the colors, distance and wind, or follow the daylight cycle."),
        new Row(MenuIcon.WEATHER,"Time & Weather","Lock time of day and override rain or thunder",
                "Fix the client sky to day, sunset, night or custom time, and disable rain or snow without affecting the server.")
    };

    static final int WORLD_COUNT=ROWS.length, PARTICLE_ROW=0, NEBULA_ROW=1, FOG_ROW=2, TIME_ROW=3;
    static int worldGear(int row) { return row==TIME_ROW?TIME_GEAR:row==FOG_ROW?FOG_GEAR:row==NEBULA_ROW?SKY_GEAR:row==PARTICLE_ROW?PARTICLE_GEAR:-1; }
    private static final Row SCALE_ROW=new Row(MenuIcon.EXPAND,"Menu scale",
            "Drag the slider to preview a menu size from 70% to 100%. Release to apply it.");
    private static final Row ACCENT_ROW=new Row(MenuIcon.DROPPER,"Accent color",
            "Choose a color for switches, sliders and icons. You can also enter a HEX or RGB value.");
    private static final Row OPACITY_ROW=new Row(MenuIcon.SLIDERS,"Menu opacity",
            "Adjust the opacity of the topographic background. The header, sidebar and cards stay solid.");
    private static final Row BLUR_ROW=new Row(MenuIcon.FOG,"Widget blur",
            "Adjust the background blur for all HUD widgets. Set it to 0% for clear, tinted glass.");
    private static final Row SOUNDS_ROW=new Row(MenuIcon.SPEAKER,"UI sounds",
            "Choose a UI sound pack (Pop + Click, Crisp Pop, Velvet Click, Kenney Crisp, Soft Glass, Original) and volume.");
    private static final Row SHORTCUT_ROW=new Row(MenuIcon.KEY,"Menu shortcut",
            "Choose a key or a combination of keys to open and close Nova Visuals.");
    private static final Row[] HUD_ROWS={
        new Row(MenuIcon.INVENTORY,"Inventory",
                "Show your inventory and hotbar with live stack counts. Drag the panel in chat or use Edit layout to move and resize it."),
        new Row(MenuIcon.ARMOR,"Armor info",
                "See the remaining durability of each equipped piece. Drag in chat to move it, pull it to an edge to dock, or drag a corner to resize."),
        new Row(MenuIcon.POTION,"Potions",
                "Show active effects and their remaining time. Split or join effects in the preview, then drag them in chat."),
        new Row(MenuIcon.MINIMAP,"Minimap",
                "Use + and − to zoom the terrain. Drag the map in chat or use Edit layout to move or resize the widget."),
        new Row(MenuIcon.WATERMARK,"Watermark",
                "Show the logo, ping, FPS, player, coordinates or time on a frosted-glass bar. Drag it in chat or use Edit layout to move and resize."),
        new Row(MenuIcon.SMOOTH,"Smooth UI",
                "Smoothly glide the hotbar slot selection and slide in incoming chat messages."),
        new Row(MenuIcon.BELL,"Notifications",
                "Show animated toast notifications when toggling modules or when armor durability drops low.")
    };
    /** Everything the character wears is in the Studio, see Studio.NAMES. */
    private static final Row[] PLAYER_ROWS={
        new Row(MenuIcon.NAMETAG,"NameTag",
                "Show a frosted-glass nametag with blur, logo and health above your head in F5 and over other players.")
    };
    private static final Row[] FIRST_ROWS={
        new Row(MenuIcon.BLOCK,"Block Outline",
                "Highlight the block under your crosshair in first person. Match the menu accent or pick a custom color."),
        new Row(MenuIcon.ARROWS,"Player Arrows",
                "Follow nearby players around your crosshair. An arrow below the crosshair points behind you."),
        new Row(MenuIcon.CROSSHAIR,"Crosshair",
                "Replace the vanilla crosshair with a dynamic customizable sight that expands on swing or sprint and highlights targets.")
    };
    private static final Row[] COMBAT_ROWS={
        new Row(MenuIcon.TARGET,"Enemy tracker",
                "Aim at a player to see their health and gear. A hit pins the target for 60 seconds after your last hit."),
        new Row(MenuIcon.CONSTELLATIONS,"Constellations",
                "Each hit lights a star around your enemy and lines join them into a figure. A kill sets it off in a burst of light."),
        new Row(MenuIcon.SHATTER,"Shatter",
                "Each hit cracks your enemy like glass, right where it lands. A kill breaks the body into shards that fall and bounce."),
        new Row(MenuIcon.PEARL,"Pearl Helper",
                "Hold an ender pearl to see exactly where it will land. A beam and the minimap then mark the spot.")
    };
    private static final Row[] WIDGET_OPTIONS={
        new Row(MenuIcon.EXPAND,"Widget size",
                "Scale the enemy tracker from 50% to 200%. Drag a corner in chat or scroll over the widget."),
        new Row(MenuIcon.MOVE,"Widget position",
                "Open the layout editor to move the enemy tracker on your screen.")
    };
    private static final Row[] APPEARANCE_ROWS={SCALE_ROW,ACCENT_ROW,BLUR_ROW,OPACITY_ROW,SOUNDS_ROW};

    private final int text, secondary, muted, card, line;
    private final Appearance style;
    private final boolean light;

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
    private static final Font BOLD = poppins("Bold");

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

    static int linkAt(double x, double y) {
        for (int i=0; i<LINKS.length; i++) if (LINKS[i].contains(x,y)) return i;
        return -1;
    }

    static int pageFor(int link) { return link == WORLD ? VISUALS : link; }
    static int pageLink(int page) { return page == VISUALS ? WORLD : page; }
    static boolean subLink(int link) { return link==WORLD || link==PLAYERS || link==FIRST_PERSON; }
    static boolean activeLink(int link,int page) {
        return pageFor(link)==page || (link==VISUALS && subLink(page));
    }

    // The static card, animated controls, search highlight and mouse all share this grid.
    static final int COLUMNS=3, CELL_W=489, CELL_H=220, GRID_X=599, ROW_TOP=245;
    private static final int CARD_INSET_X=9, CARD_INSET_Y=12, CARD_RADIUS=23;
    private static final int CARD_W=CELL_W-2*CARD_INSET_X, CARD_H=CELL_H-2*CARD_INSET_Y;
    static final int STRIP_W=113, ROW_H=108, STRIP_H=ROW_H*HUD_ROWS.length;
    static final int GEARS_W=CELL_W-68, GEAR_H=88, GEARS_H=GEAR_H*HUD_ROWS.length;
    static final int SWITCH_Y=68, ACTION_Y=151, ACTION_H=76;
    static final int WORLD_BOTTOM=ROW_TOP+CELL_H;
    // The longest page decides how tall the painted layer is. A card below it would be cut off.
    static final int MAX_BOTTOM=Math.max(860,ROW_TOP+(HUD_ROWS.length+COLUMNS-1)/COLUMNS*CELL_H);
    static boolean widgetPage(int page) { return page==COMBAT || page==HUD || page==PLAYERS || page==FIRST_PERSON; }
    static boolean partialRow(int page) { return rowCount(page)>COLUMNS && rowCount(page)%COLUMNS!=0; }
    static int panelRight(int page) { return 2075-(COLUMNS-Math.min(COLUMNS,rowCount(page)))*CELL_W; }
    private static Row[] features(int page) {
        return switch(page) {
            case HUD -> HUD_ROWS;
            case PLAYERS -> PLAYER_ROWS;
            case FIRST_PERSON -> FIRST_ROWS;
            case COMBAT -> COMBAT_ROWS;
            case VISUALS -> ROWS;
            default -> APPEARANCE_ROWS;
        };
    }
    static int rowCount(int page) { return features(page).length; }
    /** The icon of a feature by the name on its card. */
    static MenuIcon iconOf(String title) {
        for (int i=0;i<Studio.NAMES.length;i++) if (Studio.NAMES[i].equalsIgnoreCase(title)) return Studio.ICONS[i];
        for (int page:new int[]{HUD,PLAYERS,FIRST_PERSON,COMBAT,VISUALS})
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
        return i<rowCount(page) && x>=cellX(i)+CARD_INSET_X && x<cellX(i)+CARD_INSET_X+CARD_W
                && y>=cellY(i)+CARD_INSET_Y && y<cellY(i)+CARD_INSET_Y+CARD_H?i:-1;
    }

    static Toggle[] toggles() {
        return new Toggle[]{new Toggle(HudSettings.active(WorldEffect.PARTICLES)),new Toggle(HudSettings.active(WorldEffect.SKY)),new Toggle(HudSettings.fog()),new Toggle(TimeWeather.enabled)};
    }

    static void saveWorldSwitch(int row,boolean on) {
        if (row==NEBULA_ROW) WorldEffect.SKY.enabled=on;
        else if (row==PARTICLE_ROW) WorldEffect.PARTICLES.enabled=on;
        else if (row==FOG_ROW) FogPanel.enabled=on;
        else if (row==TIME_ROW) TimeWeather.enabled=on;
        else return;
        HudSettings.save();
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
        return page==SETTINGS && x>=590 && x<2075 && y>=SHORTCUT_Y && y<SHORTCUT_Y+190?SHORTCUT_ROW:null;
    }

    static void paintSwitches(BufferedImage strip,Toggle[] switches,Appearance style) {
        Graphics2D g = PaintTape.open(strip);
        try {
            g.setComposite(AlphaComposite.Clear);
            g.fillRect(0,0,strip.getWidth(),strip.getHeight());
            g.setComposite(AlphaComposite.SrcOver);
            g.scale((double)strip.getWidth()/STRIP_W,(double)strip.getHeight()/STRIP_H);
            for (int i=0;i<switches.length;i++)
                switches[i].draw(g,STRIP_W/2.0,ROW_H*(i+0.5),1.0,style);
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

    // Both layers use identical glyph positions. The moving shape reveals only the
    // pixels under it, including parts of letters on the rows it passes through.
    static final class NavigationArt {
        private final BufferedImage base;
        private final TexturePaint selected;
        private final AffineTransform pixels;

        NavigationArt(BufferedImage target,Appearance style) {
            int w=target.getWidth(), h=target.getHeight();
            pixels=AffineTransform.getScaleInstance((double)w/Navigation.MASK_W,(double)h/Navigation.MASK_H);
            base=labels(w,h,style,false);
            selected=new TexturePaint(labels(w,h,style,true),new Rectangle(0,0,w,h));
        }

        private static BufferedImage labels(int w,int h,Appearance style,boolean active) {
            var image=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
            render(image,Navigation.MASK_W,Navigation.MASK_H,style,m -> {
                if (active) {
                    m.g.setColor(new Color(selection(style.light())));
                    m.g.fillRect(0,0,Navigation.MASK_W,Navigation.MASK_H);
                }
                m.g.translate(Navigation.PAD-LINKS[HOME].x,Navigation.PAD-LINKS[HOME].y);
                for (int i=0;i<LINKS.length;i++) m.linkLabel(i,active);
            });
            return image;
        }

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
    static final int LAYER_X=580, LAYER_W=1504, ROW_OFFSET=MAX_BOTTOM-ROW_TOP+25, LAYER_H=ROW_OFFSET+MAX_BOTTOM+10;
    private static final int LIGHT_CARD_EDGE=0xf2f2f2;
    static void paintLayers(BufferedImage buffer,int page,int hover,Appearance style) {
        render(buffer,LAYER_W,LAYER_H,style,menu -> {
            menu.g.translate(-LAYER_X,0);
            menu.content(page,hover,ROW_OFFSET);
        });
        if (style.light()) {
            // SrcAtop leaves transparent black just outside the outline. Pad RGB
            // after painting so linear filtering can't pull black into the edge.
            int top=140*buffer.getHeight()/LAYER_H;
            int bottom=(MAX_BOTTOM+15)*buffer.getHeight()/LAYER_H;
            PaintTape.pixels(() -> {
                int[] pixels=((DataBufferInt)buffer.getRaster().getDataBuffer()).getData();
                for (int i=top*buffer.getWidth(),end=bottom*buffer.getWidth();i<end;i++) {
                    if (pixels[i]==0) pixels[i]=LIGHT_CARD_EDGE;
                }
            });
        }
    }

    static void render(BufferedImage buffer,int w,int h,Appearance style,Consumer<Menu> draw) {
        render(buffer,w,h,style,null,draw);
    }

    private static void render(BufferedImage buffer,int w,int h,Appearance style,BufferedImage base,Consumer<Menu> draw) {
        Graphics2D g = PaintTape.open(buffer);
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
        } finally {
            g.dispose();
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
        Shape pane = new RoundRectangle2D.Double(530,15,1605,1369,52,52);
        g.setColor(new Color(light?0xffffff:0x060606));
        g.fill(pane);
        g.setClip(pane);
        g.drawImage(light?LightBackground.CONTOURS:CONTOURS,530,115,null);
        g.setClip(null);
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
            else if (page==COMBAT) panel(MenuIcon.SWORDS,"Combat",bottom,panelRight(page),tail);
            else if (page==VISUALS) panel(MenuIcon.GLOBE,"World",bottom,panelRight(page),tail);
            else panel(MenuIcon.BRUSH,"Appearance",bottom,panelRight(page),tail);
            g.translate(0,offset);
            Row[] items=features(page);
            for (int i=0;i<items.length;i++) {
                int x=cellX(i), y=cellY(i);
                box(x+CARD_INSET_X,y+CARD_INSET_Y,CARD_W,CARD_H,CARD_RADIUS,light?0xf0f2f8:0x151515);
                items[i].icon.draw(g,x+54,y+SWITCH_Y,36,light?secondary:0xc9c9c9);
                label(items[i].title,x+88,y+SWITCH_Y,31,SEMIBOLD,text);
                if (offset==0 && page!=SETTINGS) gear(page,i,hover,actionX(i),y+ACTION_Y);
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
                soundsButton(hover==UI_SOUNDS);
            }
        } else if (page!=STUDIO) emptyPage(page);
    }

    private void sidebar(int page, int hover) {
        NovaMark.draw(g,74,62,88,light);
        label("Nova Visuals",138,62,39,BOLD,text);
        box(25,130,480,75,20,light?0xe4e7ef:0x1b1b1b);
        if (light) {
            stroke(1.6f,0xc7ccda);
            g.drawRoundRect(25,130,480,75,40,40);
        }
        searchHint();
        label("General",54,265,26,MEDIUM,light?0x757785:0x717171);
        stroke(1.5f,light?0xbcc3d3:0x212121);
        g.drawLine(69,LINKS[WORLD].y+11,69,LINKS[FIRST_PERSON].y+LINKS[FIRST_PERSON].height-10);
        if (page<0) return;
        for (int i=0;i<LINKS.length;i++) {
            Rectangle r = LINKS[i];
            boolean active = activeLink(i,page);
            if (active || i==hover) {
                box(r.x,r.y,r.width,r.height,20,active?selection(light):light?0xe8ebf3:0x181818);
            }
            linkLabel(i,active);
        }
    }

    static String rowName(int i) { return ROWS[i].title; }
    static String rowDetail(int i) { return ROWS[i].detail; }
    static String hudName(int i) { return HUD_ROWS[i].title; }
    static String combatName(int i) { return i<COMBAT_ROWS.length?COMBAT_ROWS[i].title:WIDGET_OPTIONS[i-COMBAT_ROWS.length].title; }

    private void searchHint() {
        stroke(2.8f,light?0x575968:0xbcbcbc);
        g.drawOval(54,157,20,20);
        g.drawLine(71,174,76,179);
        label("Search",93,168,29,REGULAR,muted);
        box(440,146,43,43,13,light?0xfafafa:0x252525);
        stroke(1.2f,light?0xd2d2dc:0x414141);
        g.drawRoundRect(440,146,43,43,26,26);
        label("/",456,168,25,MEDIUM,muted);
    }

    static void paintInput(BufferedImage image,Appearance style,MenuSearch search,double p,double blink) {
        render(image,456,56,style,m -> {
            var g=m.g;
            g.translate(-37,-140);
            m.box(37,140,456,56,8,m.light?0xe4e7ef:0x1b1b1b);
            if (p<1) {
                g.setComposite(AlphaComposite.SrcOver.derive((float)(1-p)));
                g.translate(0,-9*p);
                m.searchHint();
                g.translate(0,9*p+8*(1-p));
            }
            g.setComposite(AlphaComposite.SrcOver.derive((float)p));
            if (!search.query.isEmpty()) {
                m.stroke(3,m.secondary);
                g.drawLine(453,159,469,175); g.drawLine(453,175,469,159);
            }
            g.clipRect(45,140,391,55);
            Font face=REGULAR.canDisplayUpTo(search.query)<0?REGULAR:new Font("Dialog",Font.PLAIN,29);
            Font font=face.deriveFont(29f);
            var context=g.getFontRenderContext();
            int caret=(int)Math.round(font.getStringBounds(search.query,0,search.caret,context).getWidth());
            int anchor=(int)Math.round(font.getStringBounds(search.query,0,search.anchor,context).getWidth());
            int left=52-Math.max(0,caret-374);
            if (anchor!=caret) {
                g.setComposite(AlphaComposite.SrcOver.derive((float)(.32*p)));
                m.box(left+Math.min(anchor,caret),147,Math.abs(anchor-caret),41,5,style.accent());
                g.setComposite(AlphaComposite.SrcOver.derive((float)p));
            }
            m.label(search.query,left,167,29,face,m.text);
            if (blink>0) {
                g.setComposite(AlphaComposite.SrcOver.derive((float)(p*blink)));
                m.box(left+caret,149,3,36,2,m.light?0x474c68:m.text);
            }
        });
    }

    static final int HIGHLIGHT_X=598, HIGHLIGHT_W=1469;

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
            m.label(amount,137-len/2,44,34,SEMIBOLD,m.light?m.text:0xffffff);
            String pixels=width+" × "+height+" px";
            len=g.getFontMetrics(MEDIUM.deriveFont(25f)).stringWidth(pixels);
            m.label(pixels,315-len/2,44,25,MEDIUM,m.light?m.secondary:0xd4d4d4);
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
            m.label(count==0?"No results":count==1?"1 result":count+" results",41,43,26,MEDIUM,m.muted);
            if (count==0) {
                m.label("Try another name",41,MenuSearch.HEADER+38,27,REGULAR,m.secondary);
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
                m.navIcon(link,60,y,37,active?ink:m.muted);
                m.label(hit.name(),97,y-16,29,MEDIUM,ink);
                m.label(subLink(link)?"Visuals  /  "+NAMES[link]:NAMES[link],97,y+20,22,REGULAR,m.muted);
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

    /** A feature of the Studio: the room in small, with its light, its floor and the icon that stands on it. */
    private void studioResult(MenuSearch.Hit hit,int y,int w,int h,boolean active) {
        int x=MenuSearch.ROW_X,cy=y+h/2,r=MenuSearch.STAGE_RADIUS;
        int tone=StudioPanel.card(0),glow=StudioPanel.card(1);
        // On the light wall the icon is a darker shade of the accent, and white light stands behind it.
        int accent=light?Wings.mix(style.visibleAccent(),0x101a30,active?.30:.38):gearColor(active),halo=light?0xffffff:glow;
        // The wall meets the floor between the two lines of the text.
        float horizon=y+h*.535f;
        Shape room=new RoundRectangle2D.Float(x,y,w,h,2*r,2*r),before=g.getClip();
        int wall=light?Wings.mix(0xeaeef6,tone,active?.26:.17):Wings.mix(0x0a0a0c,tone,active?.27:.17);
        int dusk=light?Wings.mix(0xd6dcea,tone,active?.36:.27):Wings.mix(0x0a0a0c,tone,active?.12:.07);
        // The floor is a mirror: darkest at the wall, then the light comes back.
        int floor=light?Wings.mix(dusk,wall,.35):Wings.mix(dusk,0x050506,.45);
        float rise=(horizon-y)/h;
        // Every layer fills the whole card. A round clip would leave its corners ragged.
        g.setPaint(new LinearGradientPaint(0,y,0,y+h,new float[]{0,rise,rise+.002f,1},
                new Color[]{new Color(dusk),new Color(wall),new Color(floor),new Color(light?wall:dusk)}));
        g.fill(room);
        int cx=62;
        // The light behind the icon.
        float reach=h*1.15f;
        g.setPaint(new RadialGradientPaint(cx,horizon-h*.18f,reach,new float[]{0,1},
                new Color[]{alpha(halo,light?(active?200:170):(active?104:70)),alpha(halo,0)}));
        g.fill(room);
        // The light on the wall.
        g.setPaint(new GradientPaint(x,horizon-h*.16f,alpha(glow,0),x,horizon,alpha(glow,light?(active?120:84):(active?92:58))));
        g.fill(new Rectangle2D.Float(x,horizon-h*.16f,w,h*.16f));
        g.clip(new Rectangle(x,y,w,h-2));
        g.setPaint(new LinearGradientPaint(x,0,x+w,0,new float[]{0,.14f,.62f,1},
                new Color[]{alpha(glow,active?210:150),alpha(glow,active?255:225),alpha(glow,active?190:130),alpha(glow,active?90:46)}));
        g.fill(new Rectangle2D.Float(x,horizon-1,w,2));
        // The ring under the feet.
        g.setStroke(new BasicStroke(1.6f));
        g.setColor(alpha(glow,active?170:112));
        g.draw(new Ellipse2D.Float(cx-29,horizon+h*.02f,58,h*.19f));
        g.setColor(alpha(glow,active?90:56));
        g.draw(new Ellipse2D.Float(cx-41,horizon-h*.03f,82,h*.30f));
        int size=Math.min(42,Math.round(h*.46f));
        float feet=horizon+h*.09f;
        var mirrored=(Graphics2D)g.create();
        mirrored.translate(0,2*feet);
        mirrored.scale(1,-1);
        mirrored.setComposite(AlphaComposite.SrcOver.derive(light?.24f:.20f));
        hit.icon().draw(mirrored,cx,Math.round(feet-size*.5f),size,accent);
        mirrored.dispose();
        hit.icon().draw(g,cx,Math.round(feet-size*.5f),size,accent);
        g.setClip(before);
        if (active) {
            stroke(2.5f,style.visibleAccent());
            g.drawRoundRect(x+1,y+1,w-2,h-2,2*r-2,2*r-2);
        } else {
            g.setStroke(new BasicStroke(1.5f));
            g.setColor(alpha(light?Wings.mix(tone,0x59627a,.6):0xffffff,light?66:24));
            g.drawRoundRect(x+1,y+1,w-2,h-2,2*r-2,2*r-2);
        }
        int quiet=light?0x4c5366:0xb6b6bc;
        label(hit.name(),119,cy-16,29,SEMIBOLD,text);
        if (hit.index()==0) label("Your character",119,cy+20,22,REGULAR,quiet);
        else {
            MenuIcon.STUDIO.draw(g,128,cy+20,22,accent);
            label("Studio",146,cy+20,22,MEDIUM,quiet);
        }
        if (active) {
            stroke(3,text);
            int tip=w-22;
            g.drawLine(tip-9,cy-9,tip,cy);
            g.drawLine(tip,cy,tip-9,cy+9);
        }
    }

    private void linkLabel(int i,boolean active) {
        Rectangle r = LINKS[i];
        boolean sub=subLink(i);
        int y = r.y+r.height/2;
        int selectedInk=light?0x292c45:0xffffff;
        navIcon(i,sub?122:70,y,sub?35:40,active ? selectedInk : muted);
        label(NAMES[i],sub?157:108,y,sub?30:32,MEDIUM,active ? selectedInk : secondary);
    }

    private void header(int page) {
        int link=pageLink(page);
        if (subLink(link)) {
            label("Visuals",590,64,32,MEDIUM,muted);
            label("/",728,64,32,REGULAR,muted);
            label(NAMES[link],765,64,32,SEMIBOLD,text);
        } else label(NAMES[page],590,64,32,SEMIBOLD,text);
    }

    private int step;
    private void panel(MenuIcon icon,String title,int bottom) {
        panel(icon,title,bottom,2075,2075);
    }

    private void panel(MenuIcon icon,String title,int bottom,int right,int tail) {
        int titleX=675;
        int end = titleX+33+g.getFontMetrics(SEMIBOLD.deriveFont(38f)).stringWidth(title);
        // A single contour keeps the reverse corner at the tab seamless at any scale.
        Path2D p = new Path2D.Double();
        p.moveTo(590,195);
        p.quadTo(590,170,615,170);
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
        p.lineTo(615,bottom);
        p.quadTo(590,bottom,590,bottom-25);
        p.closePath();
        drawCard(p);
        icon.draw(g,640,206,41,text);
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

    static final int THEME_X=2068, THEME_Y=65, SLIDER_X=GRID_X+108, SLIDER_Y=ROW_TOP+ACTION_Y, SLIDER_W=174;
    static final int THEME_BUTTON=10, SIZE_CONTROL=11, PALETTE=12, PALETTE_OPEN=13;
    static final int SMALLER=14, LARGER=15;
    static final int SHORTCUT=16, SHORTCUT_TOP=ROW_TOP+2*CELL_H+35, SHORTCUT_Y=SHORTCUT_TOP+90, SHORTCUT_H=296;
    static final int OPACITY=32, OPACITY_LESS=33, OPACITY_MORE=34;
    static final int BLUR=20, BLUR_LESS=21, BLUR_MORE=22;
    static final int TRACKER=17, EDIT_LAYOUT=18, GEAR=19;
    static final int SKY_GEAR=27, PARTICLE_GEAR=28, FOG_GEAR=29, TIME_GEAR=30;
    static final int ARMOR=23, ARMOR_GEAR=24, POTIONS=25, POTION_GEAR=26;
    static final int MINIMAP=35, MINIMAP_GEAR=36, WATERMARK=37, WATERMARK_GEAR=38;
    static final int SMOOTH_UI=39, SMOOTH_UI_GEAR=40, NOTIFICATIONS=41, NOTIFICATIONS_GEAR=42;
    static final int UI_SOUNDS=43;
    private static final int[] SWITCH_IDS={TRACKER,ARMOR,POTIONS,MINIMAP,WATERMARK,SMOOTH_UI,NOTIFICATIONS};
    private static final int[] GEAR_IDS={GEAR,ARMOR_GEAR,POTION_GEAR,MINIMAP_GEAR,WATERMARK_GEAR,SMOOTH_UI_GEAR,NOTIFICATIONS_GEAR};
    static int switchIndex(int control) { return index(SWITCH_IDS,control); }
    static int gearIndex(int control) { return index(GEAR_IDS,control); }
    private static int index(int[] ids,int control) {
        for (int i=0;i<ids.length;i++) if (ids[i]==control) return i;
        return -1;
    }
    static final int SHORTCUT_OFFSET=ROW_TOP-(SHORTCUT_Y-SHORTCUT_TOP);
    private static final int MINUS_X=SLIDER_X-42, PLUS_X=SLIDER_X+SLIDER_W+42;
    static final int CONTROLS_W=GEARS_W, CONTROLS_H=176, GLASS_H=CONTROLS_H/2*3;

    static int controlAt(int page,double x,double y) {
        if (Math.abs(x-THEME_X)<=44 && Math.abs(y-THEME_Y)<=44) return THEME_BUTTON;
        int i=cellAt(page,x,y);
        if (i<0) return -1;
        if (widgetPage(page) && overSwitch(i,x,y)) return SWITCH_IDS[i];
        if (x<actionX(i) || x>=actionX(i)+GEARS_W || Math.abs(y-cellY(i)-ACTION_Y)>ACTION_H/2) return -1;
        if (page==VISUALS) return worldGear(i);
        if (widgetPage(page)) return gearId(page,i);
        if (i==1) return PALETTE;
        if (i==4) return UI_SOUNDS;
        x-=cellX(i)-GRID_X;
        if (Math.abs(x-MINUS_X)<=30) return i==2?BLUR_LESS:i==3?OPACITY_LESS:SMALLER;
        if (Math.abs(x-PLUS_X)<=30) return i==2?BLUR_MORE:i==3?OPACITY_MORE:LARGER;
        return x>MINUS_X && x<PLUS_X?(i==2?BLUR:i==3?OPACITY:SIZE_CONTROL):-1;
    }

    static void paintShortcut(BufferedImage image,Appearance style,java.util.List<Integer> keys,boolean hot,
                              RoundRectangle2D bounds) {
        paintShortcut(image,style,keys,hot,bounds,false);
    }

    static void paintShortcut(BufferedImage image,Appearance style,java.util.List<Integer> keys,boolean hot,
                              RoundRectangle2D bounds,boolean detached) {
        render(image,LAYER_W,SHORTCUT_H,style,m -> {
            m.g.translate(-LAYER_X,-SHORTCUT_OFFSET);
            m.panel(MenuIcon.KEYBOARD,"Shortcuts",435);
            m.feature(SHORTCUT_ROW,340);
            ShortcutArt.binding(m.g,style,keys,hot,bounds,detached);
        });
        padCard(image,style);
    }

    private static void padCard(BufferedImage image,Appearance style) {
        if (style.light()) PaintTape.pixels(() -> {
            int[] pixels=((DataBufferInt)image.getRaster().getDataBuffer()).getData();
            for(int i=0;i<pixels.length;i++) if(pixels[i]==0) pixels[i]=LIGHT_CARD_EDGE;
        });
    }

    static void paintGlassControls(BufferedImage image,Appearance style,int hover,int value,int opacityHover,int opacity,boolean soundsHover) {
        render(image,CONTROLS_W,GLASS_H,style,m -> {
            m.g.translate(-actionX(0),-SLIDER_Y+CONTROLS_H/4);
            m.sliderBackground(hover);
            m.slider(hover,value,0,100);
            m.g.translate(0,CONTROLS_H/2);
            m.sliderBackground(opacityHover);
            m.slider(opacityHover,opacity,0,100);
            m.g.translate(0,CONTROLS_H/2);
            m.soundsButton(soundsHover);
        });
        padCard(image,style);
    }

    private void soundsButton(boolean hot) {
        int x=actionX(0),center=x+GEARS_W/2;
        box(x,SLIDER_Y-ACTION_H/2,GEARS_W,ACTION_H,18,gridControlColor(hot));
        MenuIcon.SPEAKER.draw(g,center-73,SLIDER_Y,35,gearColor(hot));
        centeredControl("Settings",center+20,SLIDER_Y,27,hot?text:secondary);
    }

    static int percentAt(double x,int cell) {
        return Math.clamp((int)Math.round((x-cellX(cell)+GRID_X-SLIDER_X)*100/SLIDER_W),0,100);
    }

    static int sizeAt(double x) {
        return Math.clamp(Appearance.MIN+(int)Math.round((x-SLIDER_X)*(Appearance.MAX-Appearance.MIN)/SLIDER_W),Appearance.MIN,Appearance.MAX);
    }

    private void feature(Row row,int y) {
        row.icon.draw(g,647,y,37,light?secondary:0xc9c9cc);
        label(row.title,683,y,32,SEMIBOLD,text);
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

    static void paintGear(BufferedImage image,int page,int hover,Appearance style) {
        render(image,GEARS_W,GEARS_H,style,m -> {
            int h=GEAR_H;
            for (int i=0;i<rowCount(page);i++) m.gear(page,i,hover,0,i*h+h/2);
        });
    }

    private int gearColor(boolean hot) {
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

    private static int gearId(int page,int i) {
        return page==VISUALS?worldGear(i):GEAR_IDS[i];
    }

    static boolean isGear(int page,int control) {
        if (control<0) return false;
        for (int i=0;i<rowCount(page);i++) if (gearId(page,i)==control) return true;
        return false;
    }

    private void gear(int page,int i,int hover,int x,int y) {
        boolean hot=hover==gearId(page,i);
        box(x,y-ACTION_H/2,GEARS_W,ACTION_H,18,gridControlColor(hot));
        int center=x+GEARS_W/2;
        navIcon(SETTINGS,center-73,y,35,gearColor(hot));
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
        if (dialog.uiSounds()) MenuIcon.SPEAKER.draw(g,50,cy,39,gearColor(false));
        else if (dialog.wings()) MenuIcon.WINGS.draw(g,50,cy,39,gearColor(false));
        else if (dialog.studio()) MenuIcon.STUDIO.draw(g,50,cy,39,gearColor(false));
        else if (dialog.nametag()) MenuIcon.NAMETAG.draw(g,50,cy,39,gearColor(false));
        else if (dialog.notifications()) MenuIcon.BELL.draw(g,50,cy,39,gearColor(false));
        else if (dialog.smoothUi()) MenuIcon.SMOOTH.draw(g,50,cy,39,gearColor(false));
        else if (dialog.crosshair()) MenuIcon.CROSSHAIR.draw(g,50,cy,39,gearColor(false));
        else if (dialog.timeWeather()) MenuIcon.WEATHER.draw(g,50,cy,39,gearColor(false));
        else if (dialog.watermark()) MenuIcon.WATERMARK.draw(g,50,cy,39,gearColor(false));
        else if (dialog.minimap()) MenuIcon.MINIMAP.draw(g,50,cy,39,gearColor(false));
        else if (dialog.arrows()) MenuIcon.ARROWS.draw(g,50,cy,39,gearColor(false));
        else if (dialog.outline()) MenuIcon.BLOCK.draw(g,50,cy,39,gearColor(false));
        else if (dialog.jumpPulse()) MenuIcon.JUMP_PULSE.draw(g,50,cy,39,gearColor(false));
        else if (dialog.constellations()) MenuIcon.CONSTELLATIONS.draw(g,50,cy,39,gearColor(false));
        else if (dialog.shatter()) MenuIcon.SHATTER.draw(g,50,cy,39,gearColor(false));
        else if (dialog.pearl()) MenuIcon.PEARL.draw(g,50,cy,39,gearColor(false));
        else if (dialog.hands()) MenuIcon.HANDS.draw(g,50,cy,39,gearColor(false));
        else navIcon(SETTINGS,50,cy,38,gearColor(false));
        label(dialog.uiSounds()?"UI sounds":dialog.wings()?"Wings":dialog.studio()?"Studio":dialog.nametag()?"NameTag":dialog.notifications()?"Notifications":dialog.smoothUi()?"Smooth UI":dialog.crosshair()?"Crosshair":dialog.timeWeather()?"Time & Weather":dialog.watermark()?"Watermark":dialog.arrows()?"Player Arrows":dialog.outline()?"Block Outline":dialog.hands()?"Hands":dialog.fog()?"Fog":dialog.jumpPulse()?"Jump Pulse":dialog.constellations()?"Constellations":dialog.shatter()?"Shatter":dialog.pearl()?"Pearl Helper":dialog.auras()?"Auras":dialog.trails()?"Trails":dialog.effect()!=null?dialog.effect().title:widget==TrackerDialog.Widget.ENEMY?combatName(0):hudName(widget==TrackerDialog.Widget.MINIMAP?3:dialog.potions()?2:single?1:0),85,cy,33,SEMIBOLD,text);
        // The longest title reaches the middle.
        int grip=dialog.timeWeather()?w/2+58:w/2;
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
            navIcon(VISUALS,eye,cy,40,!dialog.canPreview()?muted:shown?(light?text:gearColor(false)):over?text:secondary);
            if (!dialog.canPreview()) {
                stroke(3f,muted);
                g.drawLine(eye-14,cy-15,eye+14,cy+15);
            }
        }
        boolean hot=hover==TrackerDialog.CLOSE;
        if (hot) box(cx-26,cy-26,52,52,15,light?0xe7e9f2:0x29292b);
        stroke(3.2f,hot?text:secondary);
        g.drawLine(cx-11,cy-11,cx+11,cy+11);
        g.drawLine(cx-11,cy+11,cx+11,cy-11);
        stroke(1.6f,light?0xdde0eb:0x2a2a2e);
        g.drawLine(1,header,w-1,header);
        if (dialog.arrows() || dialog.minimap()) dimensionButtons(dialog);
        if (dialog.uiSounds()) { uiSoundsControls(dialog); return; }
        if (dialog.nametag()) { nameTagControls(dialog); return; }
        if (dialog.notifications()) { notificationsControls(dialog); return; }
        if (dialog.smoothUi()) { smoothUiControls(dialog); return; }
        if (dialog.crosshair()) { crosshairControls(dialog); return; }
        if (dialog.timeWeather()) { timeWeatherControls(dialog); return; }
        if (dialog.watermark()) watermarkControls(dialog);
        if (dialog.arrows()) { arrowControls(dialog); return; }
        if (dialog.outline()) { outlineControls(dialog); return; }
        if (dialog.hands()) { knifeControls(dialog); return; }
        if (dialog.fog()) { fogControls(dialog); return; }
        if (dialog.auras()) { auraControls(hover,dialog.auraPage); return; }
        if (dialog.jumpPulse() || dialog.constellations() || dialog.shatter()) { effectControls(hover,dialog.jumpPulse(),dialog.constellations(),dialog.shatter()); return; }
        if (dialog.pearl()) { pearlControls(dialog); return; }
        if (dialog.wings()) { wingControls(dialog.hover); return; }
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
            WIDGET_OPTIONS[i-1].icon.draw(g,dialog.potions()?36:49,y,dialog.potions()?30:33,secondary);
            label(WIDGET_OPTIONS[i-1].title,dialog.potions()?65:82,y,dialog.potions()?25:29,SEMIBOLD,text);
        }
        widgetSize(dialog,hover,percent);
        if (dialog.potions()) dialog.preview.paint(g,style,hover);
        if (single) return;
        int left=TrackerDialog.EDIT_X;
        hot=hover==EDIT_LAYOUT;
        box(left,ey-35,TrackerDialog.EDIT_W,70,20,light?(hot?0xe1e5f2:0xeceff7):(hot?0x303034:0x242427));
        MenuIcon.HUD.draw(g,left+41,ey,33,style.visibleAccent());
        label("Edit layout",left+73,ey,26,SEMIBOLD,text);
    }

    private void mapControls(TrackerDialog dialog) {
        int y=TrackerDialog.ZOOM_Y;
        MenuIcon.MAP_ZOOM.draw(g,49,y,33,secondary);
        label("Map zoom",82,y,29,SEMIBOLD,text);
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
        MenuIcon.SLIDERS.draw(g,49,y,33,secondary);
        label("Map tilt",82,y,29,SEMIBOLD,text);
        hover=switch(dialog.hover) {
            case TrackerDialog.TILT -> SIZE_CONTROL;
            case TrackerDialog.TILT_LESS -> SMALLER;
            case TrackerDialog.TILT_MORE -> LARGER;
            default -> -1;
        };
        slider(dialog,hover,Minimap.volume?Minimap.tilt:0,y,Minimap.MIN_TILT,Minimap.MAX_TILT,"°");
        g.setComposite(old);
        y=TrackerDialog.ROTATION_Y;
        MenuIcon.MAP_ROTATE.draw(g,49,y,33,secondary);
        label("Smooth rotation",82,y,29,SEMIBOLD,text);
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
            boolean selected=i==(three && custom==PearlHelper.RAINBOW?2:custom<0?0:1);
            boolean hot=dialog.hover==(i==0?TrackerDialog.ACCENT:i==1?TrackerDialog.COLOR:PearlHelper.RGB);
            box(x,cy-32,width,64,19,light?(hot?0xdfe1ee:0xeaeaf1):(hot?0x313135:0x242427));
            if (selected) {
                g.setColor(new Color(0x26000000|style.accent(),true));
                g.fillRoundRect(x,cy-32,width,64,38,38);
                stroke(2,style.visibleAccent());
                g.drawRoundRect(x+1,cy-31,width-2,62,36,36);
            }
            if (i==2) for (int k=0;k<36;k++) {
                g.setColor(Color.getHSBColor(k/36f,.85f,1));
                g.fillArc(x+22,cy-16,32,32,k*10,11);
            } else {
                g.setColor(new Color(i==0 && dialog.crosshair()?0xffffff:i==0 || custom<0?style.accent():custom));
                g.fillOval(x+22,cy-16,32,32);
            }
            stroke(1.6f,light?0xb4b6bf:0x515158);
            g.drawOval(x+22,cy-16,32,32);
            label(i==0?dialog.crosshair()?"White":"Accent":i==1?"Custom":"RGB",x+(three?63:75),cy,27,SEMIBOLD,selected||hot?text:secondary);
            if (i==1) MenuIcon.DROPPER.draw(g,x+width-(three?23:39),cy,three?24:30,secondary);
        }
        stroke(1.6f,light?0xdde0eb:0x2a2a2e);
        g.drawLine(32,cy+49,728,cy+49);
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
            centeredControl(mode.label,x,y+130,23,selected||hot?text:secondary);
        }
        colorControls(dialog,OutlinePanel.COLOR_Y);
        g.drawLine(32,OutlinePanel.FOLLOW_Y-42,728,OutlinePanel.FOLLOW_Y-42);
        label("Smooth Follow",37,OutlinePanel.FOLLOW_Y,27,SEMIBOLD,text);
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
        MenuIcon.CLOCK.draw(g,49,TrackerDialog.SIZE_Y,33,secondary);
        label(dialog.aurora()?"Star speed":"Speed",82,TrackerDialog.SIZE_Y,29,SEMIBOLD,text);
        widgetSize(dialog,hover,fx.speed);
        (sky?MenuIcon.NEBULA:MenuIcon.SPARKLES).draw(g,49,cy,33,secondary);
        label(sky?"Stars":"Particle color",82,cy,29,SEMIBOLD,text);
        if (sky) dialog.stars.draw(g,367,cy,1,style);
        box(505,cy-32,223,64,19,hover==TrackerDialog.COLOR?hot:tile);
        g.setColor(new Color(fx.color));
        g.fillOval(523,cy-17,34,34);
        stroke(1.6f,light?0xb4b6bf:0x515158);
        g.drawOval(523,cy-17,34,34);
        label("Color",573,cy,26,SEMIBOLD,text);
        MenuIcon.DROPPER.draw(g,692,cy,29,secondary);
        MenuIcon.SLIDERS.draw(g,49,my,33,secondary);
        label("Motion",82,my,29,SEMIBOLD,text);
        box(236,my-34,492,68,20,tile);
        for (int i=0;i<fx.modes.length;i++) {
            int x=236+i*164;
            boolean active=i==fx.mode;
            if (active || hover==TrackerDialog.MODE+i) {
                g.setColor(active?new Color(0x40000000|style.visibleAccent(),true):new Color(hot));
                g.fillRoundRect(x+5,my-29,154,58,32,32);
            }
            String name=fx.modes[i];
            int width=g.getFontMetrics(SEMIBOLD.deriveFont(25f)).stringWidth(name);
            label(name,x+82-width/2,my,25,SEMIBOLD,active?text:secondary);
        }
        if (dialog.aurora()) {
            int speedY=TrackerDialog.AURORA_Y;
            stroke(1.6f,light?0xdde0eb:0x2a2a2e);
            g.drawLine(32,397,728,397);
            MenuIcon.CLOCK.draw(g,49,speedY,33,secondary);
            label("Aurora speed",82,speedY,28,SEMIBOLD,text);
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
        centeredControl(name,x,labelY,size,active?text:secondary);
    }

    // Parts of the settings windows. The stage with the live preview comes first, then the options, then the sliders.
    static final int STAGE_Y=112, OPTION_H=84, OPTION_GAP=12;
    private static int optionW(int count) { return (696-(count-1)*OPTION_GAP)/count; }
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

    private int tile() { return light?0xeceef6:0x222226; }
    private int hotTile() { return light?0xdfe3f0:0x303036; }
    private void separator(int y) {
        stroke(1.6f,light?0xdde0eb:0x2a2a2e);
        g.drawLine(32,y,728,y);
    }
    /** The light behind a model. Only an effect that shines by itself colors its background. */
    private static final int PLAIN=0xffffff;
    /** The floor under a live preview. */
    private void stage(int y,int h) {
        box(32,y,696,h,22,floor());
        shine(32,y,696,h,22,1,PLAIN);
    }
    private static boolean pale(int rgb) {
        int r=rgb>>16&255,g=rgb>>8&255,b=rgb&255,top=Math.max(r,Math.max(g,b));
        return (top-Math.min(r,Math.min(g,b)))*10<=top;
    }
    private static final int[] RAINBOW={0xff6f97,0x50edaf,0x9979ff};
    private static final float[] FALL={0,.12f,.25f,.38f,.5f,.62f,.75f,.88f,1};
    /** Light that rises from the lower edge and is gone before it reaches the top. Several colors stand next to each other. */
    private void shine(int x,int y,int w,int h,int radius,float strength,int... colors) {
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
    private void outline(int x,int y,int w,int h,int radius) {
        g.setColor(new Color(0x1e000000|style.accent()&0xffffff,true));
        g.fillRoundRect(x,y,w,h,radius*2,radius*2);
        stroke(2.5f,style.visibleAccent());
        g.drawRoundRect(x+1,y+1,w-2,h-2,radius*2-2,radius*2-2);
    }
    /** A part that can be switched on or off, with its icon above the name. */
    private void option(int i,int count,int cy,MenuIcon icon,String title,boolean on,boolean over) {
        int w=optionW(count),cx=optionX(i,count);
        box(cx-w/2,cy-OPTION_H/2,w,OPTION_H,19,over?hotTile():tile());
        if (on) outline(cx-w/2,cy-OPTION_H/2,w,OPTION_H,19);
        icon.draw(g,cx,cy-14,29,on?gearColor(over):secondary);
        centeredControl(title,cx,cy+23,21,on?text:secondary);
    }
    /** One of several, on a common track. */
    private void segments(int left,int cy,int width,String[] names,MenuIcon[] icons,int size,int active,int over) {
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
                int text=g.getFontMetrics(SEMIBOLD.deriveFont((float)size)).stringWidth(names[i]);
                icons[i].draw(g,(from+to)/2-text/2-1,cy,26,i==active?gearColor(false):secondary);
            }
            centeredControl(names[i],(from+to)/2+shift,cy,size,i==active?this.text:secondary);
        }
    }
    record StudioLook(int hover,int open,boolean setup,int pose,boolean spin,Appearance style) {}
    /** The controls of the studio: poses and the camera, then a tile with a switch for every cosmetic. */
    static void paintStudio(BufferedImage image,Toggle[] switches,StudioLook look) {
        render(image,Studio.DOCK_W,Studio.DOCK_H,look.style,m -> {
            int over=look.hover;
            m.segments(0,34,Studio.SEGMENTS_W,Studio.POSE_ENDS,Studio.POSES,null,22,look.pose,over>=Studio.POSE && over<Studio.SPIN?over-Studio.POSE:-1);
            MenuIcon[] icons={MenuIcon.TURNTABLE,MenuIcon.FLIP,MenuIcon.RESET,MenuIcon.SLIDERS};
            for (int i=0;i<Studio.BUTTONS;i++) {
                int x=Studio.buttonX(i);
                boolean on=i==0 && look.spin || Studio.SPIN+i==Studio.SETUP && look.setup,hot=over==Studio.SPIN+i;
                m.box(x,0,Studio.BUTTON,Studio.BUTTON,20,hot?m.hotTile():m.tile());
                if (on) m.outline(x,0,Studio.BUTTON,Studio.BUTTON,20);
                icons[i].draw(m.g,x+Studio.BUTTON/2,34,30,on?m.gearColor(hot):hot?m.text:m.secondary);
            }
            for (int i=0;i<Studio.TILES;i++) {
                int x=Studio.tileX(i),y=Studio.TILES_Y,cx=x+Studio.TILE_W/2;
                boolean on=switches[i].isOn(),hot=over==Studio.TILE+i;
                m.box(x,y,Studio.TILE_W,Studio.TILE_H,20,hot?m.hotTile():m.tile());
                if (look.open==i) m.outline(x,y,Studio.TILE_W,Studio.TILE_H,20);
                Studio.ICONS[i].draw(m.g,cx,y+31,31,on?m.gearColor(hot):m.secondary);
                m.centeredControl(Studio.NAMES[i],cx,y+68,19,on || look.open==i?m.text:m.secondary);
                switches[i].draw(m.g,cx,y+Studio.TILE_H-28,.66,look.style);
            }
        });
    }
    /** A line with an icon and a button on the right, like the way to the layout editor. */
    private void action(int cy,MenuIcon icon,String title,MenuIcon buttonIcon,String button,boolean over) {
        icon.draw(g,49,cy,33,secondary);
        label(title,82,cy,29,SEMIBOLD,text);
        int left=TrackerDialog.EDIT_X;
        box(left,cy-35,TrackerDialog.EDIT_W,70,20,light?(over?0xe1e5f2:0xeceff7):(over?0x303034:0x242427));
        buttonIcon.draw(g,left+41,cy,33,style.visibleAccent());
        label(button,left+73,cy,26,SEMIBOLD,text);
    }

    private void effectReset(int hover,int hot,int tile) {
        int ink=hover==TrailPanel.RESET?text:secondary;
        box(TrailPanel.RESET_X-60,21,120,50,16,hover==TrailPanel.RESET?hot:tile);
        MenuIcon.RESET.draw(g,TrailPanel.RESET_X-35,46,27,ink);
        centeredControl("Reset",TrailPanel.RESET_X+14,46,22,ink);
    }

    private void uiSoundsControls(TrackerDialog dialog) {
        int hover=dialog.hover;
        effectReset(hover,hotTile(),tile());
        MenuIcon.SPEAKER.draw(g,49,UiSounds.ENABLE_Y,33,UiSounds.enabled?gearColor(false):secondary);
        label("Sound effects",82,UiSounds.ENABLE_Y,29,SEMIBOLD,text);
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
            centeredControl(UiSounds.PACKS[i].label,x+112,y+UiSounds.PACK_H-24,24,active||over?text:secondary);
        }
        parameterSlider("Volume",UiSounds.volume+"%",UiSounds.volume,0,100,
                UiSounds.VOL_Y,hover-UiSounds.TRACK,hotTile(),style.visibleAccent());
        separator(UiSounds.VOL_Y+44);
        label("Listen",36,UiSounds.PREVIEW_Y-OPTION_H/2-26,26,SEMIBOLD,text);
        for (int i=0;i<UiSounds.KINDS.length;i++)
            option(i,UiSounds.KINDS.length,UiSounds.PREVIEW_Y,UiSounds.PREVIEW_ICONS[i],UiSounds.PREVIEW_LABELS[i],
                    false,hover==UiSounds.PREVIEW+i);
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
            sky(TimeWeather.weatherX(i),TimeWeather.WEATHER_Y,TimeWeather.WEATHER_W,TimeWeather.WEATHER_MODES[i],i==0,i==TimeWeather.weatherMode,hover==TimeWeather.WEATHER+i);
        parameterSlider("Custom time",TimeWeather.formatted(TimeWeather.customTime),TimeWeather.customTime,0,24000,
                TimeWeather.SLIDER_Y,hover-TimeWeather.TRACK,hotTile(),style.visibleAccent());
    }
    /** The picture itself is alive, see SkyTile. */
    private void sky(int x,int y,int w,String title,boolean empty,boolean active,boolean over) {
        int h=TimeWeather.TILE_H,art=TimeWeather.ART_H,in=SkyTile.INSET;
        box(x,y,w,h,19,over?hotTile():tile());
        if (active) outline(x,y,w,h,19);
        if (empty) box(x+in,y+in,w-2*in,art,14,floor());
        centeredControl(title,x+w/2,y+art+in+(h-art-in)/2,22,active||over?text:secondary);
    }

    private void crosshairControls(TrackerDialog dialog) {
        int hover=dialog.hover;
        effectReset(hover,hotTile(),tile());
        for (int i=0;i<CrosshairHud.STYLES.length;i++) {
            int x=CrosshairHud.styleX(i)-112,y=CrosshairHud.STYLE_Y,h=CrosshairHud.STYLE_H;
            boolean active=i==CrosshairHud.style,over=hover==CrosshairHud.STYLE+i;
            box(x,y,224,h,19,over?hotTile():tile());
            if (active) outline(x,y,224,h,19);
            box(x+8,y+8,208,CrosshairHud.ART_H,14,floor());
            centeredControl(CrosshairHud.STYLES[i],x+112,y+h-22,24,active||over?text:secondary);
        }
        for (int i=0;i<CrosshairHud.CHIPS.length;i++)
            option(i,CrosshairHud.CHIPS.length,CrosshairHud.TILE_Y,CrosshairHud.ICONS[i],CrosshairHud.CHIPS[i],
                    CrosshairHud.chips[i],hover==CrosshairHud.CHIP+i);
        colorControls(dialog,CrosshairHud.COLOR_Y);
        for (int i=0;i<CrosshairHud.LABELS.length;i++) {
            int v=CrosshairHud.values[i];
            parameterSlider(CrosshairHud.LABELS[i],v+CrosshairHud.UNITS[i],v,
                    CrosshairHud.MIN[i],CrosshairHud.MAX[i],CrosshairHud.rowY(i),
                    hover-CrosshairHud.TRACK-i,hotTile(),style.visibleAccent());
        }
    }

    private void smoothUiControls(TrackerDialog dialog) {
        int hover=dialog.hover;
        effectReset(hover,hotTile(),tile());
        for (int i=0;i<SmoothUi.CHIPS.length;i++) {
            int x=SmoothUi.tileX(i),y=SmoothUi.TILE_Y,w=SmoothUi.TILE_W,h=SmoothUi.TILE_H,cy=y+SmoothUi.ART_H+(h-SmoothUi.ART_H)/2;
            box(x,y,w,h,20,hover==SmoothUi.CHIP+i?hotTile():tile());
            box(x+8,y+8,w-16,SmoothUi.ART_H-4,15,floor());
            (i==0?MenuIcon.HOTBAR:MenuIcon.CHAT).draw(g,x+34,cy+2,31,SmoothUi.on(i)?gearColor(false):secondary);
            label(i==0?"Hotbar":"Chat",x+62,cy+2,26,SEMIBOLD,text);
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
            centeredControl("Switch on modules or low armor",380,STAGE_Y+134,24,floorText(false));
        }
        for (int i=0;i<NotificationsHud.CHIPS.length;i++)
            option(i,NotificationsHud.CHIPS.length,NotificationsHud.TILE_Y,NotificationsHud.ICONS[i],NotificationsHud.CHIPS[i],
                    NotificationsHud.chips[i],hover==NotificationsHud.CHIP+i);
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
            label(Hands.NAMES[i],left+26,top+45,33,SEMIBOLD,floorText(true));
            String finish=switch(i) { case 1 -> "Damascus"; case 2 -> "Spectrum"; default -> "Original"; };
            centeredControl(finish,617,top+45,24,floorText(false));
            centeredControl("Drag to rotate",380,top+KnifeGallery.STAGE-29,22,floorText(hover==KnifeGallery.ROTATE));
            for (int j=0;j<Hands.NAMES.length;j++) {
                int x=KnifeGallery.cardX(j)+KnifeGallery.CARD_W/2,y=KnifeGallery.CARD_Y;
                boolean selected=i==j,over=hover==KnifeGallery.MODEL+j;
                galleryTile(x,y+KnifeGallery.CARD_H/2,224,KnifeGallery.CARD_H,y+144,26,Hands.NAMES[j],selected,over,PLAIN);
            }
            int by=KnifeGallery.BTN_Y;
            box(left,by,280,75,20,hover==KnifeGallery.SPIN?hot:tile);
            box(left+28,by+14,47,47,12,light?0xffffff:0x404047);
            centeredControl("F",left+52,by+37,25,text);
            centeredControl("Spin",left+171,by+37,28,text);
            g.setColor(new Color((hover==KnifeGallery.EQUIP?0x50000000:0x29000000)|accent,true));
            g.fillRoundRect(382,by,352,75,40,40);
            centeredControl(Hands.enabled?"Equipped":"Equip",558,by+37,29,accent);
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
        int hover=dialog.hover, accent=style.visibleAccent();
        int tile=light?0xeceef6:0x222226, hot=light?0xdfe3f0:0x303036;
        boolean reset=hover==TrailPanel.RESET;
        box(465,21,120,50,16,reset?hot:tile);
        MenuIcon.RESET.draw(g,490,46,27,reset?text:secondary);
        centeredControl("Reset",539,46,22,reset?text:secondary);
        for (int section=0;section<2;section++) {
            boolean mode=section==0;
            int y=mode?FogPanel.MODE_Y:FogPanel.TAB_Y;
            String[] labels=mode?FogPanel.MODES:FogPanel.TABS;
            int half=348/labels.length-6;
            box(32,y-34,696,68,20,tile);
            for (int i=0;i<labels.length;i++) {
                int x=mode?TrailPanel.modeX(i):FogPanel.tabX(i);
                boolean active=i==(mode?FogPanel.mode:dialog.fogTab);
                if (active || hover==(mode?FogPanel.MODE:FogPanel.TAB)+i) {
                    g.setColor(active?new Color(0x40000000|accent,true):new Color(hot));
                    g.fillRoundRect(x-half,y-28,half*2,56,30,30);
                }
                centeredControl(labels[i],x,y,25,active?text:secondary);
            }
        }
        for(int i=0;i<FogPanel.STOPS.length;i++) {
            int x=FogPanel.colorX(i), y=FogPanel.COLOR_Y;
            box(x-82,y-48,164,96,17,hover==FogPanel.COLOR+i?hot:tile);
            box(x-68,y-35,136,34,11,FogPanel.colors[i]);
            stroke(1.4f,light?0xbfc4d2:0x515158);
            g.drawRoundRect(x-68,y-35,136,34,22,22);
            centeredControl(FogPanel.STOPS[i],x,y+22,23,text);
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
            label(names[i],x-128,cy,25,MEDIUM,text);
            box(x+45,cy-16,84,32,16,i==0?first:second);
        }
        if (hover==TrailPanel.SWAP) box(349,cy-30,62,60,18,hotTile());
        stroke(3.3f,hover==TrailPanel.SWAP?text:secondary);
        for (int s:new int[]{1,-1}) {
            g.drawLine(380-16*s,cy-7*s,380+16*s,cy-7*s);
            g.drawLine(380+16*s,cy-7*s,380+8*s,cy-15*s);
        }
    }

    private void effectControls(int hover,boolean pulse,boolean stars,boolean glass) {
        String[] styles=stars?Constellations.STYLES:glass?Shatter.STYLES:JumpPulse.STYLES;
        int selected=stars?Constellations.style:glass?Shatter.style:JumpPulse.style;
        int tile=light?0xeceef6:0x222226,hot=light?0xdfe3f0:0x303036,accent=style.visibleAccent();
        effectReset(hover,hot,tile);
        for(int i=0;i<styles.length;i++) {
            int x=TrailPanel.styleX(i),y=AuraPanel.tileY(i);
            galleryTile(x,y,224,248,y+94,25,styles[i],i==selected,hover==TrailPanel.STYLE+i,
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
        label(fight?"Enemies":"Trigger",37,y,25,MEDIUM,text);
        box(288,y-30,440,60,18,tile);
        for(int i=0;i<2;i++) {
            int x=JumpPulse.triggerX(i);
            boolean active=(stars?Constellations.playersOnly:glass?Shatter.playersOnly:JumpPulse.landing)==(i==1);
            if(active || hover==TrailPanel.MODE+i) {
                g.setColor(active?new Color(0x40000000|accent,true):new Color(hot));
                g.fillRoundRect(x-105,y-25,210,50,28,28);
            }
            centeredControl(fight?(i==0?"Everyone":"Players"):i==0?"Jump":"Landing",x,y,25,active?text:secondary);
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
        if (count==1) {
            int y=AuraPanel.HERO_Y,h=AuraPanel.HERO_H;
            galleryTile(380,y+h/2,696,h,y+h-30,25,Auras.STYLES[first],first==Auras.style,hover==TrailPanel.STYLE+first,Auras.light(first,0),Auras.light(first,1));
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

    private void targetIcon(int type,int x,int y,int color) {
        g.setColor(new Color(color));
        stroke(2,color);
        var path=new java.awt.geom.Path2D.Double();
        if(type==0) {
            g.drawOval(x-12,y-12,24,24);
            g.drawOval(x-6,y-6,12,12);
        } else if(type==1) for(int arm=0;arm<3;arm++) {
            path.moveTo(x,y);
            for(int k=1;k<=12;k++) {
                double a=arm*Math.PI*2/3+k*.17;
                path.lineTo(x+k*1.05*Math.cos(a),y+k*1.05*Math.sin(a));
            }
        } else for(int flip=-1;flip<2;flip+=2) {
            for(int k=0;k<3;k++) {
                double a=k*Math.PI*2/3-flip*Math.PI/2;
                if(k==0) path.moveTo(x+13*Math.cos(a),y+13*Math.sin(a));
                else path.lineTo(x+13*Math.cos(a),y+13*Math.sin(a));
            }
            path.closePath();
        }
        if(type>0) g.draw(path);
    }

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
            label(row==0?"Beam to the sky":row==1?"Beam on throw":"Show on minimap",37,y,25,MEDIUM,text);
            box(288,y-30,440,60,18,tile);
            for(int i=0;i<2;i++) {
                int x=JumpPulse.triggerX(i);
                boolean active=PearlHelper.switched(row)==(i==1);
                if(active || hover==id+i) {
                    g.setColor(active?new Color(0x40000000|accent,true):new Color(hot));
                    g.fillRoundRect(x-105,y-25,210,50,28,28);
                }
                centeredControl(i==0?"Off":"On",x,y,25,active?text:secondary);
            }
        }
        int cy=PearlHelper.TARGET_Y;
        label("Target",37,cy,25,MEDIUM,text);
        box(288,cy-30,440,60,18,tile);
        for(int i=0;i<PearlHelper.TARGETS.length;i++) {
            int x=PearlHelper.targetX(i);
            boolean active=i==PearlHelper.target,over=hover==PearlHelper.TARGET+i;
            if(active || over) {
                g.setColor(active?new Color(0x40000000|accent,true):new Color(hot));
                g.fillRoundRect(x-69,cy-25,138,50,28,28);
            }
            targetIcon(i,x-46,cy,active?accent:secondary);
            label(PearlHelper.TARGETS[i],x-26,cy,23,MEDIUM,active?text:secondary);
        }
        for(int i=0;i<PearlHelper.PARAMS.length;i++) {
            var p=PearlHelper.PARAMS[i];
            parameterSlider(p.label,p.display(),p.value,p.min,p.max,PearlHelper.rowY(i),hover-TrailPanel.TRACK-i,hot,accent);
        }
    }

    private static final MenuIcon[] WING_ICONS={MenuIcon.WINGS,MenuIcon.DEMON_WINGS};
    private void wingControls(int hover) {
        int accent=style.visibleAccent();
        effectReset(hover,hotTile(),tile());
        stage(STAGE_Y,Wings.STAGE_H);
        segments(32,Wings.STYLE_Y,696,Wings.STYLES,WING_ICONS,25,Wings.style,hover-TrailPanel.STYLE);
        segments(32,Wings.MODE_Y,696,Wings.modes(),null,25,Wings.mode,hover-TrailPanel.MODE);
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
            else g.setColor(new Color(Wings.swatch(0)));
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
        segments(32,StudioPanel.MODE_Y,696,StudioPanel.MODES,null,25,StudioPanel.mode,hover-TrailPanel.MODE);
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
        int my=TrailPanel.MODE_Y;
        box(32,my-34,696,68,20,tile);
        for (int i=0;i<Trails.MODES.length;i++) {
            int x=TrailPanel.modeX(i);
            boolean active=Trails.mode()==i;
            if (active || hover==TrailPanel.MODE+i) {
                g.setColor(active?new Color(0x40000000|accent,true):new Color(hot));
                g.fillRoundRect(x-110,my-28,220,56,32,32);
            }
            centeredControl(Trails.MODES[i],x,my,25,active?text:secondary);
        }
        int cy=TrailPanel.COLOR_Y;
        if (Trails.rainbow) {
            g.setPaint(TrailPanel.gradient(37,723));
            g.fillRoundRect(37,cy-9,686,18,18,18);
        } else {
            for (int i=0;i<(Trails.solid?1:2);i++) {
                int x=TrailPanel.colorX(i),half=Trails.solid?348:150;
                box(x-half,cy-30,2*half,60,18,hover==TrailPanel.COLOR+i?hot:tile);
                label(Trails.solid?"Color":i==0?"Start":"End",x-half+22,cy,25,MEDIUM,text);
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
            centeredControl(AuroraPanel.TABS[i],x,y,25,tab==i?text:secondary);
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

    private void parameterSlider(String name,String display,int value,int min,int max,int y,int overId,int hot,int accent) {
        label(name,37,y,25,MEDIUM,text);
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
        centeredControl(display,682,y,22,light?text:gearColor(false));
    }

    private void centeredControl(String title,int x,int y,int size,int ink) {
        int w=g.getFontMetrics(SEMIBOLD.deriveFont((float)size)).stringWidth(title);
        label(title,x-w/2,y,size,SEMIBOLD,ink);
    }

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
            label(Aurora.PRESETS[i],x-91,y-14,25,SEMIBOLD,text);
            int[] palette=Aurora.palette(i);
            g.setPaint(new LinearGradientPaint(x-92,0,x+92,0,new float[]{0,.21f,.46f,.72f,1},
                    new Color[]{new Color(palette[3]),new Color(palette[2]),new Color(palette[1]),
                                new Color(palette[0]),new Color(palette[4])}));
            g.fillRoundRect(x-92,y+11,184,17,17,17);
        }

        int resetY=AuroraPanel.RESET_Y, resetX=AuroraPanel.RESET_X;
        MenuIcon.BRUSH.draw(g,52,resetY,30,secondary);
        label("Colors",83,resetY,27,SEMIBOLD,text);
        boolean over=hover==AuroraPanel.RESET;
        box(resetX-68,resetY-25,136,50,15,over?hot:tile);
        int tone=over?text:secondary;
        MenuIcon.RESET.draw(g,resetX-37,resetY,28,tone);
        label("Reset",resetX-17,resetY,22,SEMIBOLD,tone);
        for (int i=0;i<AuroraPanel.STOPS.length;i++) {
            int x=AuroraPanel.colorX(i), y=AuroraPanel.COLOR_Y;
            boolean active=hover==TrackerDialog.STOP+i;
            box(x-65,y-42,130,84,16,active?hot:tile);
            box(x-53,y-31,106,28,9,Aurora.colors[i]);
            stroke(1.6f,light?0xc4c6cf:0x55555b);
            g.drawRoundRect(x-53,y-31,106,28,18,18);
            centeredControl(AuroraPanel.STOPS[i],x,y+18,22,text);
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
        int badgeX=dialog.potions()?470:635,badgeW=dialog.potions()?78:93,fontSize=dialog.potions()?22:26;
        g.fillRoundRect(badgeX,y-25,badgeW,50,28,28);
        String value=percent+suffix;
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

    private void sliderTrack(int start,int end,int y,double fraction,boolean hot,int radius) {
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
        MenuIcon.RESET.draw(g,428,41,34,reset);
        label("Reset",452,41,26,MEDIUM,reset);
        stroke(1.5f,edge);
        g.drawLine(548,26,548,56);
        stroke(3.6f,p.hover==ColorPicker.CLOSE?text:secondary);
        g.drawLine(571,30,593,52);
        g.drawLine(571,52,593,30);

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
        stroke(2.6f,p.hover==ColorPicker.COPY?text:secondary);
        g.drawRoundRect(cx-7,mid-7,20,23,5,5);
        g.drawPolyline(new int[]{cx-13,cx-13,cx+5,cx+5},new int[]{mid+7,mid-14,mid-14,mid-11},4);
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
        drawCard(new RoundRectangle2D.Double(1102,571,460,272,56,56));
        navIcon(page,1332,658,84,style.accent());
        g.setFont(SEMIBOLD.deriveFont(38f));
        int w = g.getFontMetrics().stringWidth(NAMES[page]);
        label(NAMES[page],1332-w/2,761,38,SEMIBOLD,text);
    }

    private void label(String s, int x, int cy, int size, Font face, int rgb) {
        g.setColor(new Color(rgb));
        g.setFont(face.deriveFont((float)size));
        var metrics = g.getFont().getLineMetrics(s,g.getFontRenderContext());
        g.drawString(s,x,cy+(metrics.getAscent()-metrics.getDescent())/2f);
    }

    private void stroke(float weight, int rgb) {
        g.setColor(new Color(rgb));
        g.setStroke(new BasicStroke(weight,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
    }
    private void box(int x,int y,int w,int h,int radius,int rgb) {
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
            case STUDIO -> MenuIcon.STUDIO;
            default -> null;
        };
        if (icon!=null) {
            icon.draw(g,cx,cy,size,rgb);
            return;
        }
        Graphics2D v = (Graphics2D)g.create();
        try {
            v.translate(cx,cy);
            v.scale(size/24.0,size/24.0);
            v.translate(-12,-12);
            v.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
            v.setColor(new Color(rgb));
            v.setStroke(new BasicStroke(1.85f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            Path2D path = new Path2D.Double();
            switch (id) {
                case HOME -> {
                    path.moveTo(3,10.6);
                    path.quadTo(3,9.3,4,8.5);
                    path.lineTo(10.6,3);
                    path.quadTo(12,1.8,13.4,3);
                    path.lineTo(20,8.5);
                    path.quadTo(21,9.3,21,10.6);
                    path.lineTo(21,19);
                    path.quadTo(21,21.5,18.5,21.5);
                    path.lineTo(15,21.5);
                    path.lineTo(15,15);
                    path.quadTo(15,14,14,14);
                    path.lineTo(10,14);
                    path.quadTo(9,14,9,15);
                    path.lineTo(9,21.5);
                    path.lineTo(5.5,21.5);
                    path.quadTo(3,21.5,3,19);
                    path.closePath();
                }
                case VISUALS -> {
                    path.moveTo(1.5,12);
                    path.curveTo(6,2.4,18,2.4,22.5,12);
                    path.curveTo(18,21.6,6,21.6,1.5,12);
                    path.closePath();
                    v.draw(new Ellipse2D.Double(8.6,8.6,6.8,6.8));
                }
                case SETTINGS -> {
                    v.draw(new Ellipse2D.Double(8.6,8.6,6.8,6.8));
                    for (int i=0;i<8;i++) {
                        for (int k=0;k<4;k++) {
                            double a = Math.PI*(i*4+k-0.5)/16;
                            double radius = k<2 ? 10.5 : 8.25;
                            double x=12+radius*Math.cos(a), y=12+radius*Math.sin(a);
                            if (i==0 && k==0) path.moveTo(x,y);
                            else path.lineTo(x,y);
                        }
                    }
                    path.closePath();
                }
                case WORLD -> {
                    v.draw(new Ellipse2D.Double(2,2,20,20));
                    v.draw(new Ellipse2D.Double(7.5,2,9,20));
                    path.moveTo(2,12);
                    path.lineTo(22,12);
                }
            }
            v.draw(path);
        } finally {
            v.dispose();
        }
    }
}





