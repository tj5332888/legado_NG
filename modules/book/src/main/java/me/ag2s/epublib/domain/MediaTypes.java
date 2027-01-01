package me.ag2s.epublib.domain;

import java.util.LinkedHashMap;
import java.util.Map;

import me.ag2s.epublib.util.StringUtil;


/**
 * Manages mediatypes that are used by epubs
 *
 * @author paul
 */
public class MediaTypes {

    public static final MediaType XHTML = new MediaType("application/xhtml+xml",
            ".xhtml", new String[]{".htm", ".html", ".xhtml"});
    public static final MediaType EPUB = new MediaType("application/epub+zip",
            ".epub");
    public static final MediaType NCX = new MediaType("application/x-dtbncx+xml",
            ".ncx");

    public static final MediaType JAVASCRIPT = new MediaType("text/javascript",
            ".js");
    public static final MediaType CSS = new MediaType("text/css", ".css");

    // images
    public static final MediaType JPG = new MediaType("image/jpeg", ".jpg",
            new String[]{".jpg", ".jpeg"});
    public static final MediaType PNG = new MediaType("image/png", ".png");
    public static final MediaType GIF = new MediaType("image/gif", ".gif");

    public static final MediaType SVG = new MediaType("image/svg+xml", ".svg");

    public static final MediaType WEBP = new MediaType("image/webp", ".webp");

    // fonts
    public static final MediaType TTF = new MediaType(
            "application/x-truetype-font", ".ttf");
    public static final MediaType OPENTYPE = new MediaType(
            "application/vnd.ms-opentype", ".otf");
    public static final MediaType WOFF = new MediaType("application/font-woff",
            ".woff");

    // audio
    public static final MediaType MP3 = new MediaType("audio/mpeg", ".mp3");
    public static final MediaType OGG = new MediaType("audio/ogg", ".ogg");

    // video
    public static final MediaType MP4 = new MediaType("video/mp4", ".mp4");

    public static final MediaType SMIL = new MediaType("application/smil+xml",
            ".smil");
    public static final MediaType XPGT = new MediaType(
            "application/adobe-page-template+xml", ".xpgt");
    public static final MediaType PLS = new MediaType("application/pls+xml",
            ".pls");
    public static final MediaType UNKNOWN = new MediaType("application/octet-stream", "");

    public static final MediaType[] mediaTypes = new MediaType[]{
            XHTML, EPUB, JPG, PNG, GIF, WEBP, CSS, SVG, TTF, NCX, XPGT, OPENTYPE, WOFF,
            SMIL, PLS, JAVASCRIPT, MP3, MP4, OGG, UNKNOWN
    };

    public static final Map<String, MediaType> mediaTypesByName = new LinkedHashMap<>();
    private static final Map<String, MediaType> mediaTypesByLowerName = new LinkedHashMap<>();

    static {
        for (MediaType mediaType : mediaTypes) {
            mediaTypesByName.put(mediaType.getName(), mediaType);
            mediaTypesByLowerName.put(mediaType.getName().toLowerCase(java.util.Locale.ROOT), mediaType);
        }
    }

    public static boolean isBitmapImage(MediaType mediaType) {
        return mediaType == JPG || mediaType == PNG || mediaType == GIF || mediaType == WEBP;
    }

    public static boolean isImage(MediaType mediaType) {
        return mediaType == JPG || mediaType == PNG || mediaType == GIF || mediaType == SVG || mediaType == WEBP;
    }

    /**
     * Gets the MediaType based on the file extension.
     * Null of no matching extension found.
     *
     * @param filename filename
     * @return the MediaType based on the file extension.
     */
    public static MediaType determineMediaType(String filename) {
        if (filename == null) {
            return null;
        }
        // 先剥离 fragment 与 query：如 cover.png?w=200、chapter.xhtml#sec1 应识别为 png/xhtml 而非落到 UNKNOWN
        String clean = filename;
        int hash = clean.indexOf('#');
        if (hash >= 0) clean = clean.substring(0, hash);
        int query = clean.indexOf('?');
        if (query >= 0) clean = clean.substring(0, query);
        for (MediaType mediaType : mediaTypesByName.values()) {
            if (mediaType == UNKNOWN) {
                continue;
            }
            for (String extension : mediaType.getExtensions()) {
                if (!extension.isEmpty() && StringUtil.endsWithIgnoreCase(clean, extension)) {
                    return mediaType;
                }
            }
        }
        // 保留原有未知扩展名回退 UNKNOWN 的契约（调用方 PackageDocumentWriter 会跳过 null mediaType 导致漏打包资源），
        // 仅不再让空扩展名匹配 null/任意输入。
        return UNKNOWN;
    }

    public static MediaType getMediaTypeByName(String mediaTypeName) {
        if (mediaTypeName == null) {
            return null;
        }
        MediaType exact = mediaTypesByName.get(mediaTypeName);
        if (exact != null) {
            return exact;
        }
        // MIME 类型名大小写不敏感（RFC 2045），OPF manifest 可能写 IMAGE/JPEG、TEXT/CSS 等
        return mediaTypesByLowerName.get(mediaTypeName.trim().toLowerCase(java.util.Locale.ROOT));
    }
}
