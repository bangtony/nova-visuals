package nova.visuals;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The language of the mod. The code speaks English, and every English text is also the key of its translations in languages.txt.
 * A text without a translation stays English. Pictures with words keep the revision of the language they were painted in.
 */
final class Lang {
    static final int ENGLISH=0,UKRAINIAN=1,RUSSIAN=2,SPANISH=3,PORTUGUESE=4,POLISH=5;
    static final String[] CODES={"en","uk","ru","es","pt","pl"};
    /** Every language names itself. */
    static final String[] NAMES={"English","Українська","Русский","Español","Português","Polski"};
    private record Book(int language,int revision,Map<String,String> words) {}
    private static volatile Book book=new Book(ENGLISH,0,Map.of());
    /** Only for the checks: everything that was asked for and has no translation. */
    static final Set<String> missing=Boolean.getBoolean("nova.lang.check")?ConcurrentHashMap.newKeySet():null;

    private Lang() {}

    static int now() { return book.language; }
    /** Changes with every new language. */
    static int revision() { return book.revision; }

    /** The words of a language. Reads a file, so not on the main thread while the game runs. */
    static Map<String,String> read(int language) {
        var words=new HashMap<String,String>(4096);
        if (language==ENGLISH) return words;
        try (var stream=Lang.class.getResourceAsStream("/assets/nova_visuals/languages.txt")) {
            if (stream==null) throw new IOException("languages.txt is missing");
            var in=new BufferedReader(new InputStreamReader(stream,StandardCharsets.UTF_8));
            for (String line;(line=in.readLine())!=null;) {
                if (line.isBlank() || line.startsWith("#")) continue;
                int from=0,end=line.indexOf('|');
                if (end<0) continue;
                String key=line.substring(0,end);
                for (int i=0;i<language && end>=0;i++) {
                    from=end+1;
                    end=line.indexOf('|',from);
                }
                String word=line.substring(from,end<0?line.length():end);
                if (!word.isEmpty()) words.put(key,word);
            }
        } catch (IOException e) {
            System.err.println("[Nova Visuals] Cannot read the languages: "+e);
        }
        return words;
    }
    static void use(int language,Map<String,String> words) {
        var old=book;
        if (old.language!=language) book=new Book(language,old.revision+1,words);
    }
    static int find(String code) {
        for (int i=0;i<CODES.length;i++) if (CODES[i].equals(code)) return i;
        return ENGLISH;
    }

    static String of(String english) { return of(book,english); }
    /** For a word with more than one meaning: the other text is the key of the translation. */
    static String sense(String english,String key) { return book.language==ENGLISH?english:of(book,key); }
    private static String of(Book book,String english) {
        if (book.language==ENGLISH || english==null || english.isEmpty()) return english;
        String word=book.words.get(english);
        if (word!=null) return word;
        if (missing!=null && !book.words.containsKey("="+english)) missing.add(english);
        return english;
    }
    /** The names of the features stay English everywhere. This is the same word where it means the thing: the fog, not the feature Fog. */
    static String thing(String english) {
        var book=Lang.book;
        if (book.language==ENGLISH) return english;
        String word=book.words.get("="+english);
        return word!=null?word:of(book,english);
    }
    static String[] things(String[] english) {
        if (book.language==ENGLISH) return english;
        var all=new String[english.length];
        for (int i=0;i<all.length;i++) all[i]=thing(english[i]);
        return all;
    }
    static String[] of(String[] english) {
        if (book.language==ENGLISH) return english;
        var all=new String[english.length];
        for (int i=0;i<all.length;i++) all[i]=of(english[i]);
        return all;
    }
    /** A sentence with places for names and numbers: {0}, {1}. */
    static String with(String english,Object... parts) { return fill(of(english),parts); }
    private static String fill(String s,Object... parts) {
        for (int i=0;i<parts.length;i++) s=s.replace("{"+i+"}",String.valueOf(parts[i]));
        return s;
    }
    /** With a number at {0}. The translation holds all forms of the word, with ~ between them. */
    static String count(long n,String one,String many,Object... more) {
        var parts=new Object[more.length+1];
        parts[0]=n;
        System.arraycopy(more,0,parts,1,more.length);
        var book=Lang.book;
        if (book.language==ENGLISH) return fill(n==1?one:many,parts);
        var forms=of(book,many).split("~");
        return fill(forms[Math.min(form(book.language,n),forms.length-1)],parts);
    }
    private static int form(int language,long n) {
        if (language==SPANISH || language==PORTUGUESE) return n==1?0:1;
        long ten=n%10,hundred=n%100;
        if (language==POLISH?n==1:ten==1 && hundred!=11) return 0;
        return ten>=2 && ten<=4 && (hundred<12 || hundred>14)?1:2;
    }
    /** For units in texts that change all the time: no new strings beside the number. */
    static boolean cyrillic() { int language=book.language; return language==UKRAINIAN || language==RUSSIAN; }
    /** The unit behind a number: only the Cyrillic languages write it with other letters. */
    static String unit(String value) {
        int language=book.language;
        if (language==ENGLISH || value.isEmpty()) return value;
        if (!Character.isDigit(value.charAt(0)) && value.charAt(0)!='-' && value.charAt(0)!='+') return of(value);
        if (!cyrillic()) return value;
        int end=value.length(),at=end;
        while (at>0 && Character.isLetter(value.charAt(at-1))) at--;
        if (at==end || at==0) return value;
        String word=switch (value.substring(at)) {
            case "s" -> "с";
            case "ms" -> "мс";
            case "m" -> "м";
            case "cm" -> "см";
            case "px" -> "пкс";
            case "min" -> "хв";
            default -> null;
        };
        if (word==null) return value;
        if (word.equals("хв") && language==RUSSIAN) word="мин";
        return value.substring(0,at)+word;
    }
}
