package com.bloomcode.ide.apk;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Enumeration;
import java.util.Map;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/** Turns the template APK into an (unsigned) app: new package and name, optional icon, website files. */
public final class ApkPatcher {
    private ApkPatcher() {}

    public static void build(File template, File out, Map<String, String> strings, byte[] icon, Map<String, File> assets) throws IOException {
        Counter count = new Counter(new FileOutputStream(out));
        try (ZipFile in = new ZipFile(template); ZipOutputStream zip = new ZipOutputStream(count)) {
            Enumeration<? extends ZipEntry> all = in.entries();
            while (all.hasMoreElements()) {
                ZipEntry e = all.nextElement();
                byte[] data = read(in.getInputStream(e));
                if (e.getName().equals("AndroidManifest.xml")) data = replaceStrings(data, strings);
                // The template has exactly one image resource: its icon.
                else if (icon != null && e.getName().startsWith("res/") && e.getName().endsWith(".png")) data = icon;
                add(zip, count, e.getName(), data, e.getMethod() == ZipEntry.STORED);
            }
            for (Map.Entry<String, File> a : assets.entrySet()) add(zip, count, a.getKey(), read(new FileInputStream(a.getValue())), false);
        }
    }

    private static void add(ZipOutputStream zip, Counter count, String name, byte[] data, boolean stored) throws IOException {
        ZipEntry e = new ZipEntry(name);
        if (stored) {
            e.setMethod(ZipEntry.STORED);
            e.setSize(data.length);
            e.setCompressedSize(data.length);
            CRC32 crc = new CRC32();
            crc.update(data);
            e.setCrc(crc.getValue());
            // Android requires stored resources to start on a 4-byte boundary.
            long start = count.size + 30 + name.getBytes(StandardCharsets.UTF_8).length;
            e.setExtra(new byte[(int) ((4 - start % 4) % 4)]);
        }
        zip.putNextEntry(e);
        zip.write(data);
        zip.closeEntry();
    }

    private static byte[] read(InputStream in) throws IOException {
        try (InputStream i = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            for (int n; (n = i.read(buf)) >= 0; ) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }

    private static final class Counter extends FilterOutputStream {
        long size;
        Counter(OutputStream o) { super(o); }
        @Override public void write(int b) throws IOException { out.write(b); size++; }
        @Override public void write(byte[] b, int off, int len) throws IOException { out.write(b, off, len); size += len; }
    }

    /** Rewrites the string pool of a compiled (binary) XML file, replacing whole strings. */
    public static byte[] replaceStrings(byte[] xml, Map<String, String> map) throws IOException {
        ByteBuffer b = ByteBuffer.wrap(xml).order(ByteOrder.LITTLE_ENDIAN);
        final int pool = 8;
        if (xml.length < 36 || b.getShort(0) != 3 || b.getShort(pool) != 1) throw new IOException("Unexpected manifest format");
        int oldSize = b.getInt(pool + 4), count = b.getInt(pool + 8), styles = b.getInt(pool + 12), flags = b.getInt(pool + 16);
        if (styles != 0) throw new IOException("Unexpected styled strings in manifest");
        boolean utf8 = (flags & 0x100) != 0;
        int data = pool + b.getInt(pool + 20);
        ByteArrayOutputStream strings = new ByteArrayOutputStream();
        int[] offsets = new int[count];
        int replaced = 0;
        for (int i = 0; i < count; i++) {
            int p = data + b.getInt(pool + 28 + 4 * i);
            String s;
            if (utf8) {
                p += (xml[p] & 0x80) != 0 ? 2 : 1;
                int len = xml[p++] & 0xff;
                if ((len & 0x80) != 0) len = ((len & 0x7f) << 8) | (xml[p++] & 0xff);
                s = new String(xml, p, len, StandardCharsets.UTF_8);
            } else {
                int len = b.getShort(p) & 0xffff;
                p += 2;
                if ((len & 0x8000) != 0) { len = ((len & 0x7fff) << 16) | (b.getShort(p) & 0xffff); p += 2; }
                s = new String(xml, p, len * 2, StandardCharsets.UTF_16LE);
            }
            if (map.containsKey(s)) { s = map.get(s); replaced++; }
            offsets[i] = strings.size();
            if (utf8) {
                byte[] bytes = s.getBytes(StandardCharsets.UTF_8);
                length8(strings, s.length());
                length8(strings, bytes.length);
                strings.write(bytes);
                strings.write(0);
            } else {
                strings.write(s.length() & 0xff);
                strings.write((s.length() >> 8) & 0x7f);
                strings.write(s.getBytes(StandardCharsets.UTF_16LE));
                strings.write(0);
                strings.write(0);
            }
        }
        if (replaced < map.size()) throw new IOException("Template manifest is missing expected values");
        while (strings.size() % 4 != 0) strings.write(0);
        int start = 28 + 4 * count, newSize = start + strings.size();
        ByteBuffer o = ByteBuffer.allocate(xml.length - oldSize + newSize).order(ByteOrder.LITTLE_ENDIAN);
        o.put(xml, 0, pool);
        o.putInt(4, o.capacity());
        o.putShort((short) 1).putShort((short) 28).putInt(newSize).putInt(count).putInt(0).putInt(flags & ~1).putInt(start).putInt(0);
        for (int off : offsets) o.putInt(off);
        o.put(strings.toByteArray());
        o.put(xml, pool + oldSize, xml.length - pool - oldSize);
        return o.array();
    }

    private static void length8(ByteArrayOutputStream out, int n) {
        if (n > 0x7f) out.write((n >> 8) | 0x80);
        out.write(n & 0xff);
    }
}
