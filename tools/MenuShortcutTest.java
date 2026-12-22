package nova.visuals;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import static org.lwjgl.sdl.SDLScancode.*;

/** Run with -ea against the built JAR and the game's lwjgl-sdl library. */
public final class MenuShortcutTest {
    private static void checkLayout() {
        var dialog=new ShortcutDialog();
        dialog.show(MenuShortcut.DEFAULT.keys());
        dialog.advance(1,0,0);
        dialog.advance(1+ThemeTransition.DURATION_NS,0,0);
        var keys=new HashSet<Integer>();
        for (int bank=0;bank<2;bank++) {
            assert dialog.extra==(bank==1);
            assert dialog.keys().length==(bank==0?87:105);
            var layer=new HashSet<Integer>();
            for (var cap:dialog.keys()) {
                assert layer.add(cap.code());
                assert MenuShortcut.supported(cap.code());
                assert !ShortcutDialog.name(cap.code()).equals("?");
                assert cap.x()>ShortcutDialog.DECK_X && cap.y()>ShortcutDialog.DECK_Y;
                assert cap.x()+cap.w()<ShortcutDialog.DECK_X+ShortcutDialog.DECK_W;
                assert cap.y()+cap.h()<ShortcutDialog.DECK_Y+ShortcutDialog.DECK_H;
                for(var other:dialog.keys()) {
                    if (other==cap) continue;
                    assert cap.x()+cap.w()<=other.x() || other.x()+other.w()<=cap.x()
                            || cap.y()+cap.h()<=other.y() || other.y()+other.h()<=cap.y() : cap+" overlaps "+other;
                }
                keys.add(cap.code());
                double x=dialog.left()+cap.x()+cap.w()/2.0;
                double y=dialog.top()+cap.y()+cap.h()/2.0;
                dialog.click(x,y);
                assert dialog.selected.equals(java.util.Set.of(cap.code()));
                dialog.click(x,y);
                assert dialog.selected.isEmpty();
            }
            for(var action:ShortcutDialog.ACTIONS) if (action.code()==ShortcutDialog.EXTRA)
                dialog.click(dialog.left()+action.x()+action.w()/2.0,dialog.top()+action.y()+action.h()/2.0);
        }
        assert !dialog.extra;
        for(int code=0;code<512;code++) {
            boolean hidden=code>=SDL_SCANCODE_F13 && code<=SDL_SCANCODE_F24
                    || code==SDL_SCANCODE_NONUSHASH || code==SDL_SCANCODE_NONUSBACKSLASH;
            assert (MenuShortcut.supported(code) && !hidden)==keys.contains(code);
        }
        var motion=new PageMotion();
        var bounds=new java.awt.geom.RoundRectangle2D.Double();
        var image=new java.awt.image.BufferedImage(950,187,java.awt.image.BufferedImage.TYPE_INT_ARGB);
        double last=2020;
        for(var binding:List.of(List.of(SDL_SCANCODE_K),List.of(SDL_SCANCODE_RSHIFT),
                List.of(SDL_SCANCODE_LCTRL,SDL_SCANCODE_RSHIFT,SDL_SCANCODE_K))) {
            Menu.paintShortcut(image,Appearance.DEFAULT,binding,false,bounds);
            motion.retarget(Menu.VISUALS,Menu.SETTINGS);
            assert !motion.overShortcut(bounds,1950,845);
            motion.settled(Menu.SETTINGS);
            double left=bounds.getX();
            assert left<last;
            last=left;
            assert !motion.overShortcut(bounds,1300,939);
            assert !motion.overShortcut(bounds,left-1,845);
            assert !motion.overShortcut(bounds,left+1,796);
            assert !motion.overShortcut(bounds,1950,896);
            assert motion.overShortcut(bounds,left+2,845);
            assert motion.overShortcut(bounds,1980,845);
        }
        System.out.println("Compact and expanded keyboard geometry and key hitboxes passed");
    }

    private static void checkDialog() {
        var dialog=new ShortcutDialog();
        dialog.show(MenuShortcut.DEFAULT.keys());
        dialog.physical(SDL_SCANCODE_RSHIFT,true);
        dialog.physical(SDL_SCANCODE_KP_1,true);
        assert dialog.extra;
        assert List.copyOf(dialog.selected).equals(List.of(SDL_SCANCODE_RSHIFT,SDL_SCANCODE_KP_1));
        dialog.physical(SDL_SCANCODE_ESCAPE,true);
        assert !dialog.open;
        var search=new MenuSearch();
        search.focus(1);
        search.insert("keybind",2);
        assert search.current().top()==Menu.SHORTCUT_Y;
    }

    public static void main(String[] args) throws Exception {
        checkLayout();
        if (List.of(args).contains("--layout-only")) return;
        checkDialog();
        var selected=new ArrayList<>(List.of(SDL_SCANCODE_LCTRL,SDL_SCANCODE_RSHIFT,SDL_SCANCODE_K));
        var chord=new MenuShortcut(selected);
        selected.clear();
        assert chord.keys().size()==3;
        for (int last:chord.keys()) {
            assert chord.matches(last,key->key!=last && chord.keys().contains(key));
            for (int missing:chord.keys()) {
                if (missing!=last) assert !chord.matches(last,key->key!=missing);
            }
        }
        assert !chord.matches(SDL_SCANCODE_F1,key->true);
        assert MenuShortcut.DEFAULT.matches(SDL_SCANCODE_RSHIFT,key->false);
        assert !MenuShortcut.DEFAULT.matches(SDL_SCANCODE_LSHIFT,key->true);
        for (int key:new int[]{SDL_SCANCODE_ESCAPE,SDL_SCANCODE_KP_ENTER,SDL_SCANCODE_NONUSBACKSLASH,
                SDL_SCANCODE_KP_EQUALS,SDL_SCANCODE_APPLICATION,SDL_SCANCODE_F24,SDL_SCANCODE_RGUI})
            assert MenuShortcut.supported(key);
        Path dir=Files.createTempDirectory(Path.of("build"),"shortcut-test-");
        Path file=dir.resolve("shortcut.properties");
        try {
            assert MenuShortcut.load(file).equals(MenuShortcut.DEFAULT);
            chord.save(file);
            assert MenuShortcut.load(file).equals(chord);
            MenuShortcut.DEFAULT.save(file);
            assert MenuShortcut.load(file).equals(MenuShortcut.DEFAULT);
            for (String invalid:List.of("","keys=14,14","keys=0","keys=102","keys=999","keys=14,")) {
                Files.writeString(file,invalid);
                assert MenuShortcut.load(file).equals(MenuShortcut.DEFAULT);
            }
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(dir);
        }
        System.out.println("Menu shortcut matching, persistence and fallback passed");
    }
}
