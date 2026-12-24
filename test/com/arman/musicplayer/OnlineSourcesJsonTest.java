package com.arman.musicplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.junit.Test;

import java.util.List;

/** v16.6: online catalogue JSON (Audius, Jamendo, Deezer, radio-browser, archive.org) -> tracks, with small fixtures. */
public class OnlineSourcesJsonTest {

    static String q(String s) { return s.replace('\'', '"'); }

    @Test public void audius() {
        List<PlayerService.Track> l = OnlineSources.parseAudiusTracks(q("{'data':["
                + "{'id':'abc','title':'Night Drive','duration':200,'user':{'name':'DJ X'},'artwork':{'480x480':'https://a/480.jpg'},'is_downloadable':true},"
                + "{'id':'no','title':'Gated','duration':100,'is_streamable':false},"
                + "{'id':'d2','title':'Plain','duration':61}]}"));
        assertEquals(2, l.size());
        PlayerService.Track t = l.get(0);
        assertEquals("Night Drive", t.title);
        assertEquals("DJ X • 3:20", t.subtitle);
        assertEquals("https://api.audius.co/v1/tracks/abc/stream?app_name=Armusic", t.uri);
        assertEquals("https://api.audius.co/v1/tracks/abc/download?app_name=Armusic", t.downloadUrl);
        assertEquals("https://a/480.jpg", t.art);
        assertEquals(200_000, t.duration);
        assertEquals("Audius", t.source);
        assertNull(l.get(1).downloadUrl);
        assertEquals("", l.get(1).artist);
    }

    @Test public void jamendoSkipsMissingAudioAndJunk() {
        List<PlayerService.Track> l = OnlineSources.parseJamendoTracks(q("{'results':["
                + "{'name':'Calm Sea','artist_name':'Lena','album_name':'Blue','duration':245,'audio':'https://j/1.mp3','image':'https://j/1.jpg','audiodownload_allowed':true,'audiodownload':'https://j/1.zip'},"
                + "{'name':'No audio','artist_name':'x','duration':200,'audio':''},"
                + "{'name':'Podcast episode 3','artist_name':'x','duration':900,'audio':'https://j/3.mp3'},"
                + "{'name':'Jingle','artist_name':'x','duration':20,'audio':'https://j/4.mp3'}]}"));
        assertEquals(1, l.size());
        PlayerService.Track t = l.get(0);
        assertEquals("Lena • 4:05", t.subtitle);
        assertEquals("Blue", t.album);
        assertEquals("https://j/1.zip", t.downloadUrl);
        assertEquals("Jamendo", t.source);
        assertTrue(OnlineSources.parseJamendoTracks("{}").isEmpty());
    }

    @Test public void deezerPreviews() {
        MainActivity.Ent album = new MainActivity.Ent();
        album.name = "Album Page"; album.art = "https://dz/page.jpg";
        List<PlayerService.Track> l = OnlineSources.parseDeezerTracks(q("{'data':["
                + "{'id':1,'title':'One','duration':180,'preview':'https://p/1.mp3','artist':{'name':'Band'},'album':{'title':'LP','cover_xl':'https://dz/xl.jpg'}},"
                + "{'id':2,'title':'Blocked','duration':180,'readable':false,'preview':'https://p/2.mp3'},"
                + "{'id':3,'title':'NoPreview','duration':180,'preview':''},"
                + "{'id':4,'title':'Four','duration':90,'preview':'https://p/4.mp3'}]}"), album);
        assertEquals(2, l.size());
        assertEquals("deezer:1", l.get(0).uri);
        assertEquals("Band • preview of 3:00", l.get(0).subtitle);
        assertEquals("https://dz/xl.jpg", l.get(0).art);
        assertEquals("LP", l.get(0).album);
        assertEquals("Album Page", l.get(1).album);    // album page fills in when the track has no album
        assertEquals("https://dz/page.jpg", l.get(1).art);
    }

    @Test public void radioStations() {
        String json = q("["
                + "{'name':' Radio One ','url_resolved':'https://r/1','country':'Iran','favicon':'https://r/1.png','tags':'pop'},"
                + "{'name':'Dup','url_resolved':'https://r/1','country':'Iran'},"
                + "{'name':'News FM','url':'https://r/2','country':'','favicon':'data:x','tags':'news,talk'},"
                + "{'name':'Empty','url_resolved':'','country':'x'}]");
        List<PlayerService.Track> all = OnlineSources.parseRadioStations(json, false);
        assertEquals(2, all.size());
        assertEquals("Radio One", all.get(0).title);
        assertEquals("LIVE • Iran", all.get(0).subtitle);
        assertTrue(all.get(0).live);
        assertEquals("https://r/1.png", all.get(0).art);
        assertEquals("https://r/2", all.get(1).uri);    // falls back to url when url_resolved is absent
        assertEquals("LIVE", all.get(1).subtitle);
        assertNull(all.get(1).art);
        List<PlayerService.Track> music = OnlineSources.parseRadioStations(json, true);
        assertEquals(1, music.size());
    }

    @Test public void archiveAlbumFiles() {
        MainActivity.Ent album = new MainActivity.Ent();
        album.id = "my-item"; album.name = "Netlabel EP"; album.art = "https://archive.org/services/img/my-item"; album.sub = "Fallback";
        List<PlayerService.Track> l = OnlineSources.parseArchiveAlbum(q("{'metadata':{'creator':['Artist One','Other']},'files':["
                + "{'name':'01 First Song.mp3','title':'First Song','length':'185.2'},"
                + "{'name':'01 First Song_64kb.mp3'},"
                + "{'name':'cd1/02 B+side.MP3','length':'03:10'},"
                + "{'name':'cover.jpg'},{'name':'03.flac'}]}"), album);
        assertEquals(2, l.size());
        assertEquals("First Song", l.get(0).title);
        assertEquals("Artist One • 3:05", l.get(0).subtitle);
        assertEquals("https://archive.org/download/my-item/01%20First%20Song.mp3", l.get(0).uri);
        assertEquals("02 B+side", l.get(1).title);
        assertEquals("https://archive.org/download/my-item/cd1/02%20B%2Bside.MP3", l.get(1).uri);
        assertEquals("Artist One • 03:10", l.get(1).subtitle);
        assertEquals("Netlabel EP", l.get(1).album);
    }

    @Test public void archiveCreatorFallsBackToAlbumSub() {
        MainActivity.Ent album = new MainActivity.Ent();
        album.id = "x"; album.name = "N"; album.sub = "Label";
        List<PlayerService.Track> l = OnlineSources.parseArchiveAlbum(q("{'files':[{'name':'a.mp3'}]}"), album);
        assertEquals("Label", l.get(0).artist);
        assertEquals("Label", l.get(0).subtitle);
    }

    @Test public void strTakesFirstOfArrays() throws Exception {
        assertEquals("a", OnlineSources.str(new JSONArray("[\"a\",\"b\"]")));
        assertEquals("", OnlineSources.str(new JSONArray("[]")));
        assertEquals("", OnlineSources.str(null));
        assertEquals("5", OnlineSources.str(5));
    }

    @Test public void brokenJsonGivesEmptyLists() {
        assertTrue(OnlineSources.parseAudiusTracks("<html>").isEmpty());
        assertTrue(OnlineSources.parseDeezerTracks("{\"error\":{}}", null).isEmpty());
        assertTrue(OnlineSources.parseRadioStations("", false).isEmpty());
        assertTrue(OnlineSources.parseArchiveAlbum("{}", new MainActivity.Ent()).isEmpty());
    }
}
