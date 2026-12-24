package com.arman.musicplayer;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.util.LinkedHashMap;
import java.util.Map;

/** Minimal ID3v2.3/2.4 tag rewriter for MP3 files. Keeps cover art and other frames. */
public class Id3Writer {

    /** @param data whole mp3 file; values: frame id (v2.3 names: TIT2, TPE1, TALB, TYER, TCON) -> text (null = keep). */
    public static byte[] rewrite(byte[] data, Map<String, String> values) { return rewrite(data, values, null); }

    /** cover: JPEG bytes to set as the front cover (replaces existing APIC frames), or null to keep. */
    public static byte[] rewrite(byte[] data, Map<String, String> values, byte[] cover) {
        int major = 3;
        int audioStart = 0;
        ByteArrayOutputStream kept = new ByteArrayOutputStream();

        if (data.length > 10 && data[0] == 'I' && data[1] == 'D' && data[2] == '3') {
            int ver = data[3] & 0xFF;
            int flags = data[5] & 0xFF;
            int size = syncsafe(data, 6);
            audioStart = 10 + size + ((flags & 0x10) != 0 ? 10 : 0);
            if (audioStart > data.length) audioStart = data.length;
            boolean simple = (ver == 3 || ver == 4) && (flags & 0x80) == 0; // no unsync
            if (simple) {
                major = ver;
                int pos = 10;
                if ((flags & 0x40) != 0) { // extended header
                    int ext = ver == 4 ? syncsafe(data, pos) : int32(data, pos) + 4;
                    pos += ext;
                }
                int end = 10 + size;
                while (pos + 10 <= end) {
                    if (data[pos] == 0) break; // padding
                    String id = new String(data, pos, 4, Charset.forName("ISO-8859-1"));
                    int fs = ver == 4 ? syncsafe(data, pos + 4) : int32(data, pos + 4);
                    if (fs < 0 || pos + 10 + fs > end) break;
                    boolean replace = values.containsKey(id)
                            || (cover != null && id.equals("APIC"))
                            || (id.equals("TDRC") && values.containsKey("TYER"))
                            || (id.equals("TYER") && values.containsKey("TYER"));
                    if (!replace) kept.write(data, pos, 10 + fs);
                    pos += 10 + fs;
                }
            }
        }

        // strip ID3v1 at the end
        int audioEnd = data.length;
        if (audioEnd - audioStart > 128 && data[audioEnd - 128] == 'T' && data[audioEnd - 127] == 'A' && data[audioEnd - 126] == 'G')
            audioEnd -= 128;

        ByteArrayOutputStream frames = new ByteArrayOutputStream();
        for (Map.Entry<String, String> e : values.entrySet()) {
            if (e.getValue() == null || e.getValue().isEmpty()) continue;
            String id = e.getKey();
            if (id.equals("TYER") && major == 4) id = "TDRC";
            byte[] text;
            byte enc;
            if (major == 4) { enc = 3; text = e.getValue().getBytes(Charset.forName("UTF-8")); }
            else { enc = 1; text = e.getValue().getBytes(Charset.forName("UTF-16")); } // includes BOM
            int fs = 1 + text.length;
            frames.write(id.getBytes(Charset.forName("ISO-8859-1")), 0, 4);
            byte[] sz = major == 4 ? toSyncsafe(fs) : toInt32(fs);
            frames.write(sz, 0, 4);
            frames.write(0); frames.write(0);
            frames.write(enc);
            frames.write(text, 0, text.length);
        }
        if (cover != null) {
            ByteArrayOutputStream ap = new ByteArrayOutputStream();
            ap.write(0); // ISO-8859-1
            byte[] mime = "image/jpeg".getBytes(Charset.forName("ISO-8859-1"));
            ap.write(mime, 0, mime.length); ap.write(0);
            ap.write(3); // front cover
            ap.write(0); // empty description
            ap.write(cover, 0, cover.length);
            byte[] body = ap.toByteArray();
            frames.write("APIC".getBytes(Charset.forName("ISO-8859-1")), 0, 4);
            byte[] sz = major == 4 ? toSyncsafe(body.length) : toInt32(body.length);
            frames.write(sz, 0, 4);
            frames.write(0); frames.write(0);
            frames.write(body, 0, body.length);
        }
        byte[] k = kept.toByteArray();
        frames.write(k, 0, k.length);
        int padding = 1024;
        int tagSize = frames.size() + padding;

        ByteArrayOutputStream out = new ByteArrayOutputStream(tagSize + 10 + (audioEnd - audioStart));
        out.write('I'); out.write('D'); out.write('3');
        out.write(major); out.write(0); out.write(0);
        byte[] ts = toSyncsafe(tagSize);
        out.write(ts, 0, 4);
        byte[] f = frames.toByteArray();
        out.write(f, 0, f.length);
        out.write(new byte[padding], 0, padding);
        out.write(data, audioStart, audioEnd - audioStart);
        return out.toByteArray();
    }

    public static Map<String, String> map(String title, String artist, String album, String year, String genre) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("TIT2", title); m.put("TPE1", artist); m.put("TALB", album);
        if (year != null && !year.isEmpty()) m.put("TYER", year);
        if (genre != null && !genre.isEmpty()) m.put("TCON", genre);
        return m;
    }

    static int syncsafe(byte[] b, int o) {
        return ((b[o] & 0x7F) << 21) | ((b[o + 1] & 0x7F) << 14) | ((b[o + 2] & 0x7F) << 7) | (b[o + 3] & 0x7F);
    }

    static int int32(byte[] b, int o) {
        return ((b[o] & 0xFF) << 24) | ((b[o + 1] & 0xFF) << 16) | ((b[o + 2] & 0xFF) << 8) | (b[o + 3] & 0xFF);
    }

    static byte[] toSyncsafe(int v) {
        return new byte[]{(byte) ((v >> 21) & 0x7F), (byte) ((v >> 14) & 0x7F), (byte) ((v >> 7) & 0x7F), (byte) (v & 0x7F)};
    }

    static byte[] toInt32(int v) {
        return new byte[]{(byte) (v >> 24), (byte) (v >> 16), (byte) (v >> 8), (byte) v};
    }
}
