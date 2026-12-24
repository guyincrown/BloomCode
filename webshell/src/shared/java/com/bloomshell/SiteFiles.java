package com.bloomshell;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/** Maps web addresses to project files. Shared by the in-app preview and the generated APKs. */
public final class SiteFiles {
    private SiteFiles() {}

    /**
     * The file (relative to the project) for a decoded URL path, or null.
     * [base] is the folder of the start page, so "/css/a.css" also works when the site lives in a sub-folder.
     */
    public static String resolve(String urlPath, String base, Predicate<String> isFile) {
        List<String> parts = new ArrayList<>();
        for (String p : urlPath.split("/")) {
            if (p.isEmpty() || p.equals(".")) continue;
            if (p.equals("..")) { if (!parts.isEmpty()) parts.remove(parts.size() - 1); }
            else parts.add(p);
        }
        String path = String.join("/", parts);
        List<String> roots = new ArrayList<>();
        roots.add("");
        if (!base.isEmpty()) roots.add(base + "/");
        roots.add("public/");
        for (String root : roots) {
            String at = root + path;
            if (!path.isEmpty() && isFile.test(at)) return at;
            String index = (path.isEmpty() ? root : at + "/") + "index.html";
            if (isFile.test(index)) return index;
            if (!path.isEmpty() && isFile.test(at + ".html")) return at + ".html";
        }
        return null;
    }

    /** The page to start with: index.html in the usual places, else the shallowest .html file. Null if there is none. */
    public static String findEntry(File project) {
        for (String p : new String[] {"index.html", "dist/index.html", "build/index.html", "public/index.html", "src/index.html", "docs/index.html"}) {
            if (new File(project, p).isFile()) return p;
        }
        List<String> level = new ArrayList<>();
        level.add("");
        for (int depth = 0; depth < 6 && !level.isEmpty(); depth++) {
            List<String> next = new ArrayList<>();
            String any = null;
            for (String dir : level) {
                File[] list = new File(project, dir).listFiles();
                if (list == null) continue;
                java.util.Arrays.sort(list);
                for (File f : list) {
                    String rel = dir + f.getName();
                    if (f.isDirectory()) {
                        if (!f.getName().equals("node_modules") && !f.getName().startsWith(".")) next.add(rel + "/");
                    } else if (f.getName().equalsIgnoreCase("index.html")) return rel;
                    else if (any == null && f.getName().toLowerCase(Locale.ROOT).endsWith(".html")) any = rel;
                }
            }
            if (any != null) return any;
            level = next;
        }
        return null;
    }

    public static String mime(String name) {
        String ext = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        switch (ext) {
            case "html": case "htm": return "text/html";
            case "css": return "text/css";
            case "js": case "mjs": case "cjs": return "text/javascript";
            case "json": case "map": return "application/json";
            case "svg": return "image/svg+xml";
            case "png": return "image/png";
            case "jpg": case "jpeg": return "image/jpeg";
            case "gif": return "image/gif";
            case "webp": return "image/webp";
            case "ico": return "image/x-icon";
            case "woff": return "font/woff";
            case "woff2": return "font/woff2";
            case "ttf": return "font/ttf";
            case "mp3": return "audio/mpeg";
            case "wav": return "audio/wav";
            case "mp4": return "video/mp4";
            case "webm": return "video/webm";
            case "wasm": return "application/wasm";
            case "txt": case "md": return "text/plain";
            case "xml": return "text/xml";
            case "otf": return "font/otf";
            case "avif": return "image/avif";
            case "ogg": return "audio/ogg";
            case "m4a": return "audio/mp4";
            case "csv": return "text/csv";
            case "webmanifest": return "application/manifest+json";
            default: return "application/octet-stream";
        }
    }
}
