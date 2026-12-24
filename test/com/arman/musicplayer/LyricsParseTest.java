package com.arman.musicplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;
import java.util.regex.Matcher;

/** v16.6: synced (LRC) lyrics parsing and karaoke word tags. */
public class LyricsParseTest {

    static String dump(List<LyricsScreen.LrcLine> l) {
        StringBuilder sb = new StringBuilder();
        for (LyricsScreen.LrcLine x : l) sb.append(x.ms).append('=').append(x.text).append('\n');
        return sb.toString();
    }

    @Test public void basicLinesAndMetadata() {
        List<LyricsScreen.LrcLine> l = LyricsScreen.parseLrc("[ar:Queen]\n[ti:Song]\n[00:12.34]Hello\n[00:15]World\nplain text line\n");
        assertEquals("12340=Hello\n15000=World\n", dump(l));
    }

    @Test public void fractionForms() {
        assertEquals(1123, LyricsScreen.parseLrc("[00:01.123]a").get(0).ms);   // milliseconds
        assertEquals(1500, LyricsScreen.parseLrc("[00:01:50]b").get(0).ms);     // colon before hundredths
        assertEquals(62500, LyricsScreen.parseLrc("[01:02.5]c").get(0).ms);     // tenths
        assertEquals(1050, LyricsScreen.parseLrc("[00:01.05]d").get(0).ms);     // hundredths
        assertEquals(600_000, LyricsScreen.parseLrc("[10:00]e").get(0).ms);
    }

    @Test public void emptyLineBecomesMusicNote() {
        assertEquals("5000=♪\n", dump(LyricsScreen.parseLrc("[00:05.00]   ")));
    }

    @Test public void whitespaceAndWindowsLineEnds() {
        assertEquals("5000=Hi\n6000=There\n", dump(LyricsScreen.parseLrc("  [00:05.00]  Hi \r\n[00:06.00]There\r\n")));
    }

    @Test public void compressedLinesWithSeveralTimesShowAtEachTime() {
        List<LyricsScreen.LrcLine> l = LyricsScreen.parseLrc("[00:10.00][00:30.00]Chorus\n[00:20.00]Verse");
        assertEquals("10000=Chorus\n20000=Verse\n30000=Chorus\n", dump(l));
    }

    @Test public void outputIsInTimeOrder() {
        List<LyricsScreen.LrcLine> l = LyricsScreen.parseLrc("[00:09.00]b\n[00:03.00]a\n[00:09.00]c");
        assertEquals("3000=a\n9000=b\n9000=c\n", dump(l));   // equal times keep file order
    }

    @Test public void tagOnlyAtLineStart() {
        assertEquals("1000=text [00:02.00] more\n", dump(LyricsScreen.parseLrc("[00:01.00]text [00:02.00] more")));
    }

    @Test public void emptyAndNull() {
        assertTrue(LyricsScreen.parseLrc("").isEmpty());
        assertTrue(LyricsScreen.parseLrc(null).isEmpty());
        assertTrue(LyricsScreen.parseLrc("just words\nno tags").isEmpty());
    }

    @Test public void enhancedWordTagsStayForKaraoke() {
        List<LyricsScreen.LrcLine> l = LyricsScreen.parseLrc("[00:01.00]<00:01.00>Hel <00:01.50>lo");
        assertEquals(1, l.size());
        assertEquals("<00:01.00>Hel <00:01.50>lo", l.get(0).text);
    }

    @Test public void wordTagTimes() {
        Matcher m = KaraokeLyrics.WORD_TAG.matcher("x <01:02.30> y <00:00.5> z <00:03>");
        assertTrue(m.find()); assertEquals(62_300, KaraokeLyrics.tagMs(m));
        assertTrue(m.find()); assertEquals(500, KaraokeLyrics.tagMs(m));
        assertTrue(m.find()); assertEquals(3_000, KaraokeLyrics.tagMs(m));
    }
}
