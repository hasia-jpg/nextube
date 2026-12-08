package dev.nextube.storage;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * The {@code Content-Disposition} header for a file download. Always {@code attachment}, so a browser
 * saves the file and never displays it (a subtitle or page file could otherwise run in the site's origin).
 */
public final class ContentDispositions {

    private ContentDispositions() {
    }

    /**
     * Gives {@code attachment; filename="plain"; filename*=UTF-8''encoded}: old browsers use the plain
     * name (non-ASCII replaced), current ones the exact name. Quotes, backslashes and control characters
     * are removed or replaced so a file name can never add header fields.
     */
    public static String attachment(String fileName) {
        String name = fileName == null || fileName.isBlank() ? "download" : fileName;
        StringBuilder plain = new StringBuilder();
        name.codePoints().forEach(cp -> {
            if (cp < 0x20 || cp == 0x7f || cp == '"' || cp == '\\' || cp == '/' || cp == ';') {
                plain.append('_');
            } else if (cp > 0x7e) {
                plain.append('_');
            } else {
                plain.appendCodePoint(cp);
            }
        });
        String encoded = URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20");
        return "attachment; filename=\"" + plain + "\"; filename*=UTF-8''" + encoded;
    }
}
