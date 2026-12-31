package il.ozerishi.files.engine;

import java.util.Locale;

/** סוג הקובץ לפי הסיומת. */
public enum Kind {
    IMAGE("תמונות", "jpg jpeg png gif bmp webp heic heif tif tiff svg ico dng"),
    VIDEO("סרטונים", "mp4 mkv avi mov 3gp 3g2 webm m4v flv wmv mpg mpeg ts vob"),
    AUDIO("שירים והקלטות", "mp3 m4a wav ogg oga opus flac aac amr wma mid midi awb m4b"),
    DOC("מסמכים", "pdf doc docx docm dot dotx rtf odt txt md csv tsv xls xlsx xlsm ods ppt pptx pptm ppsx pps odp epub mobi azw3 html htm mht xml json log vcf ics srt ini tex"),
    APK("קובצי התקנה", "apk apks xapk apkm"),
    ARCHIVE("קבצים דחוסים", "zip 7z rar tar gz tgz bz2 xz zst cab iso jar"),
    OTHER("אחר", "");

    public final String title;
    private final String exts;

    Kind(String title, String exts) {
        this.title = title;
        this.exts = " " + exts + " ";
    }

    public static Kind of(String name) {
        String e = Paths.ext(name);
        if (e.length() == 0) return OTHER;
        for (Kind k : values()) if (k.exts.contains(" " + e + " ")) return k;
        return OTHER;
    }

    public static String mime(String name) {
        String e = Paths.ext(name).toLowerCase(Locale.ROOT);
        switch (e) {
            case "jpg": case "jpeg": return "image/jpeg";
            case "png": case "gif": case "bmp": case "webp": case "heic": case "heif": return "image/" + e;
            case "tif": case "tiff": return "image/tiff";
            case "svg": return "image/svg+xml";
            case "mp4": case "m4v": return "video/mp4";
            case "mkv": return "video/x-matroska";
            case "avi": return "video/x-msvideo";
            case "mov": return "video/quicktime";
            case "3gp": return "video/3gpp";
            case "webm": return "video/webm";
            case "wmv": return "video/x-ms-wmv";
            case "mpg": case "mpeg": return "video/mpeg";
            case "mp3": return "audio/mpeg";
            case "m4a": case "m4b": return "audio/mp4";
            case "wav": return "audio/x-wav";
            case "ogg": case "oga": case "opus": return "audio/ogg";
            case "flac": return "audio/flac";
            case "aac": return "audio/aac";
            case "amr": return "audio/amr";
            case "wma": return "audio/x-ms-wma";
            case "mid": case "midi": return "audio/midi";
            case "pdf": return "application/pdf";
            case "doc": case "dot": return "application/msword";
            case "docx": return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
            case "xls": return "application/vnd.ms-excel";
            case "xlsx": return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
            case "ppt": case "pps": return "application/vnd.ms-powerpoint";
            case "pptx": return "application/vnd.openxmlformats-officedocument.presentationml.presentation";
            case "odt": return "application/vnd.oasis.opendocument.text";
            case "ods": return "application/vnd.oasis.opendocument.spreadsheet";
            case "odp": return "application/vnd.oasis.opendocument.presentation";
            case "rtf": return "application/rtf";
            case "epub": return "application/epub+zip";
            case "txt": case "log": case "ini": case "md": case "srt": return "text/plain";
            case "csv": return "text/csv";
            case "html": case "htm": return "text/html";
            case "xml": return "text/xml";
            case "json": return "application/json";
            case "vcf": return "text/x-vcard";
            case "ics": return "text/calendar";
            case "apk": return "application/vnd.android.package-archive";
            case "zip": return "application/zip";
            case "7z": return "application/x-7z-compressed";
            case "rar": return "application/x-rar-compressed";
            default: return "application/octet-stream";
        }
    }
}
