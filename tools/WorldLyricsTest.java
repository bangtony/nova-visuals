package nova.visuals;

/** Splitting, world orientation math, timing, placement safety, and fade curves for WorldLyrics. Run with -ea. */
public final class WorldLyricsTest {
    public static void main(String[] args) {
        // Short plain lines stay whole; empty break lines are skipped.
        var shortSong = TimedLyrics.parse("[00:01]City lights\n[00:03]\n[00:04]Ночь не спит");
        var shortChunks = WorldLyrics.split(shortSong);
        assert shortChunks.length == 2;
        assert shortChunks[0].text().equals("City lights") && shortChunks[0].start() == 1.0;
        assert shortChunks[1].text().equals("Ночь не спит") && shortChunks[1].start() == 4.0;
        assert shortChunks[0].holdEnd() > shortChunks[0].start();

        // Medium plain line splits into 2 balanced pieces with staggered start.
        var medSong = TimedLyrics.parse("[00:10]We follow the neon lights home\n[00:14]Next");
        var medChunks = WorldLyrics.split(medSong);
        assert medChunks.length == 3 : "Expected 3 chunks, got " + medChunks.length;
        assert medChunks[0].start() == 10.0;
        assert medChunks[1].start() > 10.3 && medChunks[1].start() < 12.0;
        assert medChunks[2].text().equals("Next") && medChunks[2].start() == 14.0;
        assert (medChunks[0].text() + " " + medChunks[1].text()).equals("We follow the neon lights home");

        // Long plain line splits into 3 ordered pieces.
        var longLine = "Когда погаснут все огни над городом, мы выйдем в ночь";
        var longSong = TimedLyrics.parse("[00:02]" + longLine + "\n[00:08]End");
        var longChunks = WorldLyrics.split(longSong);
        assert longChunks.length == 4 : "Expected 4 chunks, got " + longChunks.length;
        for (int i = 1; i < longChunks.length; i++)
            assert longChunks[i].start() >= longChunks[i - 1].start();

        // Enhanced word-timed LRC keeps lead text before first mark and splits on pause/word count.
        var marked = TimedLyrics.parse("[00:05]Hey <00:05.3>one <00:05.6>two <00:06.5>three <00:06.8>four<00:07.2>");
        var markedChunks = WorldLyrics.split(marked);
        assert markedChunks.length >= 2 : "Expected >=2 marked chunks, got " + markedChunks.length;
        assert markedChunks[0].text().startsWith("Hey");
        assert markedChunks[0].start() == 5.0;
        for (int i = 1; i < markedChunks.length; i++)
            assert markedChunks[i].start() >= markedChunks[i - 1].start();

        // Binary lookup matches chunk timestamps accurately.
        assert WorldLyrics.findChunk(medChunks, 9.9) == -1;
        assert WorldLyrics.findChunk(medChunks, 10.0) == 0;
        assert WorldLyrics.findChunk(medChunks, medChunks[1].start()) == 1;
        assert WorldLyrics.findChunk(medChunks, 14.5) == 2;

        // Every anchor preset stays clear of the center crosshair and alternates sides at varied depths.
        assert WorldLyrics.SIDES.length >= 4;
        for (int i = 0; i < WorldLyrics.SIDES.length; i++) {
            float[] s = WorldLyrics.SIDES[i];
            assert Math.abs(s[0]) >= 0.14f || Math.abs(s[1]) >= 0.18f;
            assert s[2] >= 4.8f && s[2] <= 8.4f;
        }
        assert WorldLyrics.SIDES[0][0] * WorldLyrics.SIDES[1][0] < 0;

        // World basis must be orthonormal, roll-free (ry == 0), and face spawn eye.
        float[] basis = new float[9];
        WorldLyrics.orientToward(basis, 0, 0, 6, 1, 0, 0, 0, 1, 0);
        assert Math.abs(basis[0] - 1f) < 1e-4f && Math.abs(basis[1]) < 1e-4f && Math.abs(basis[2]) < 1e-4f;
        assert Math.abs(basis[3]) < 1e-4f && Math.abs(basis[4] - 1f) < 1e-4f && Math.abs(basis[5]) < 1e-4f;
        assert Math.abs(basis[6]) < 1e-4f && Math.abs(basis[7]) < 1e-4f && Math.abs(basis[8] - 1f) < 1e-4f;

        // Diagonal & elevated view: roll-free right, orthogonal up/right/normal.
        WorldLyrics.orientToward(basis, -3, -2, 4, 1, 0, 0, 0, 1, 0);
        assert Math.abs(basis[1]) < 1e-5f;
        float dotRU = basis[0]*basis[3] + basis[1]*basis[4] + basis[2]*basis[5];
        float dotRN = basis[0]*basis[6] + basis[1]*basis[7] + basis[2]*basis[8];
        float dotUN = basis[3]*basis[6] + basis[4]*basis[7] + basis[5]*basis[8];
        assert Math.abs(dotRU) < 1e-4f && Math.abs(dotRN) < 1e-4f && Math.abs(dotUN) < 1e-4f;
        assert basis[4] > 0f;

        // Easing curves stay monotonic in [0, 1].
        float prevS = 0, prevE = 0;
        for (int i = 0; i <= 100; i++) {
            float t = i / 100f;
            float s = WorldLyrics.smooth(t);
            float e = WorldLyrics.easeOutCubic(t);
            assert s >= prevS && s <= 1f;
            assert e >= prevE && e <= 1f;
            prevS = s;
            prevE = e;
        }
        assert prevS == 1f && prevE == 1f;

        // NDC overlap penalty catches intersecting or crowded phrases and passes well-separated ones.
        assert WorldLyrics.rectOverlap(-0.33f, 0.17f, 0.18f, 0.05f, -0.30f, 0.15f, 0.18f, 0.05f) > 0f;
        assert WorldLyrics.rectOverlap(-0.33f, 0.17f, 0.18f, 0.05f, 0.35f, -0.10f, 0.18f, 0.05f) == 0f;
        assert WorldLyrics.rectOverlap(0f, 0f, 0.1f, 0.04f, 0.22f, 0f, 0.1f, 0.04f) > 0f; // inside 0.06 margin

        // Speech weights scale with syllables (Latin + Cyrillic) and trailing punctuation pauses.
        assert WorldLyrics.speechWeight("city lights") > WorldLyrics.speechWeight("hi");
        assert WorldLyrics.speechWeight("Огни ночного города") > WorldLyrics.speechWeight("Огни");
        assert WorldLyrics.speechWeight("Wait,") > WorldLyrics.speechWeight("Wait");
        assert WorldLyrics.speechWeight("Stop.") > WorldLyrics.speechWeight("Stop,");

        // Proportional split gives a longer/punctuated first part more time than a short one.
        var propShort = TimedLyrics.parse("[00:00]Go, and then we run across the street\n[00:05]End");
        var propLong = TimedLyrics.parse("[00:00]We run across the bright street, go\n[00:05]End");
        var ps = WorldLyrics.split(propShort);
        var pl = WorldLyrics.split(propLong);
        assert ps.length == 3 && pl.length == 3;
        assert ps[1].start() < pl[1].start() : "Expected shorter lead to advance sooner: " + ps[1].start() + " vs " + pl[1].start();

        // LRCLIB disk cache writes once, never overwrites user files, and blocks traversal.
        try {
            var tmp = java.nio.file.Files.createTempDirectory("nova-lyrics-cache-test");
            try {
                String sampleLrc = "[00:01.00]Cached line\n";
                TimedLyrics.cache(tmp, "Artist - Song", sampleLrc);
                var cached = tmp.resolve("Artist - Song.lrc");
                assert java.nio.file.Files.isRegularFile(cached);
                assert java.nio.file.Files.readString(cached).equals(sampleLrc);
                TimedLyrics.cache(tmp, "Artist - Song", "[00:01.00]Overwrite attempt\n");
                assert java.nio.file.Files.readString(cached).equals(sampleLrc);
                TimedLyrics.cache(tmp, "../escape", sampleLrc);
                assert !java.nio.file.Files.exists(tmp.getParent().resolve("escape.lrc"));
            } finally {
                try (var walk = java.nio.file.Files.walk(tmp)) {
                    walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                        try { java.nio.file.Files.deleteIfExists(p); } catch (java.io.IOException ignored) {}
                    });
                }
            }
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }

        System.out.println("PASS WorldLyricsTest");
    }
}
