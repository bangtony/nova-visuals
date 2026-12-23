package nova.visuals;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Tells music from everything else that makes a sound: a player of music always counts, a browser only with a song. It
 * looks at what the player itself reports, and nothing is sent anywhere.
 */
final class MusicFilter {
    private MusicFilter() {}

    private static final Pattern PLAYER=Pattern.compile("spotify|applemusic|itunes|tidal|deezer|youtube.?music|ytmusic|ytmdesktop|yandex.?music|"
            +"яндекс.?музыка|soundcloud|amazonmusic|qobuz|musicbee|foobar2000|aimp|winamp|mediamonkey|dopamine|nuclear|cider|plexamp|feishin|"
            // YouTube Music as an app of the browser has this number.
            +"music\\.youtube|cinhimbnkkaeohfgghhklpknlkffjgod");
    private static final Pattern BROWSER=Pattern.compile("chrome|chromium|msedge|microsoftedge|firefox|brave|opera|vivaldi|yandex|arc|zen|"
            +"thorium|librewolf|waterfox|floorp|tor browser|duckduckgo|helium|^[0-9a-f]{16}$");

    /** Shorter is a sound or an advertisement, longer is a mix or a show. */
    private static final int SHORTEST=40,LONGEST=15*60;
    private static final Pattern OFFICIAL=Pattern.compile("official (music |lyrics? |hd |4k |live |animated )*(video|audio|visuali[sz]er|mv|clip|track)|"
            +"[(\\[](official|visuali[sz]er|music video|audio|lyrics? video|mv|m/v)[)\\]]|\\bofficial\\b.*\\bm/?v\\b|\\bm/?v\\b.*\\bofficial\\b|"
            +"official (video|audio)|премьера (трека|клипа|песни)|прем.?єра (треку|кліпу|пісні)|офи[цс]иальн\\w* (клип|видео|аудио)|"
            +"офіційн\\w* (кліп|відео|аудіо)|\\bncs release\\b",Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern OTHER=Pattern.compile("\\b(podcast|interview|reaction|reacts|gameplay|walkthrough|tutorial|trailer|teaser|episode|"
            +"review|vlog|livestream|documentary|lesson|course|unboxing|explained|news|highlights|audiobook|karaoke|full album|"
            +"подкаст|интервью|реакция|обзор|трейлер|выпуск|серия|урок|новости|інтерв.?ю|реакція|огляд|випуск|серія|новини)\\b|#shorts",
            Pattern.UNICODE_CHARACTER_CLASS);
    /** Words of a channel that are not a part of the name of the artist. */
    private static final Set<String> EXTRA=Set.of("official","music","channel","tv","vevo","topic","band","the","hq","офіційний","официальный","канал");

    static boolean music(MediaSystem.Session s,boolean anyVideo) {
        if (s.title().isEmpty() || !s.playing() && !s.paused()) return false;
        String app=s.app().toLowerCase(Locale.ROOT);
        if (PLAYER.matcher(app).find()) return true;
        if (!BROWSER.matcher(app).find())
            return s.type()==MediaSystem.MUSIC && !s.artist().isEmpty() && (s.length()==0 || s.length()>=SHORTEST);
        return anyVideo || song(s.title(),s.artist(),s.album(),s.length());
    }

    /** What a page in a browser plays. The artist of a video is the name of its channel. */
    static boolean song(String title,String artist,String album,double seconds) {
        if (artist.isEmpty()) return false;
        // Only the players of music in a browser know an album: YouTube Music, Spotify, Apple Music, Deezer.
        if (!album.isEmpty()) return true;
        String name=title.toLowerCase(Locale.ROOT),channel=artist.toLowerCase(Locale.ROOT);
        // The channels that YouTube and the labels make for an artist.
        if (channel.endsWith(" - topic") || channel.endsWith("vevo")) return true;
        if (seconds<SHORTEST || seconds>LONGEST) return false;
        if (OFFICIAL.matcher(name).find()) return true;
        return !OTHER.matcher(name).find() && names(name,plain(channel));
    }

    /** An artist calls a video "Artist - Song", and the channel has the same name. */
    private static boolean names(String title,String channel) {
        if (channel.length()<2) return false;
        String[] sides=title.split("\\s+[-–—|:]\\s+|\\s*[–—]\\s*|:\\s+",2);
        if (sides.length<2) return false;
        for (String side:sides) for (String one:side.split("\\s*(,|&|\\+|/|\\bx\\b|\\bfeat\\.?|\\bft\\.?|\\band\\b|\\bwith\\b|\\bта\\b|\\bи\\b|[()\\[\\]])\\s*"))
            if (plain(one).equals(channel)) return true;
        return false;
    }
    /** Only letters and digits, without accents and without the words around a name. */
    private static String plain(String name) {
        var result=new StringBuilder();
        for (String word:Normalizer.normalize(name,Normalizer.Form.NFD).replaceAll("\\p{M}+","").split("[^\\p{L}\\p{N}]+"))
            if (!EXTRA.contains(word)) result.append(word);
        return result.isEmpty()?name.replaceAll("[^\\p{L}\\p{N}]+",""):result.toString();
    }
}
