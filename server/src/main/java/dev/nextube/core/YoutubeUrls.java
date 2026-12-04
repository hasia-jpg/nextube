package dev.nextube.core;

import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Classifies and normalises YouTube links. Pure functions, no network.
 *
 * <p>Only YouTube hosts are accepted, which also keeps arbitrary URLs (internal addresses, other
 * sites) away from yt-dlp. Behaviour matches the Python reference implementation.
 */
public final class YoutubeUrls {

    private static final Set<String> HOSTS = Set.of(
            "youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com",
            "youtu.be", "www.youtu.be");
    private static final Pattern VIDEO_ID = Pattern.compile("^[A-Za-z0-9_-]{11}$");
    private static final Pattern PLAYLIST_ID = Pattern.compile("^[A-Za-z0-9_-]{10,64}$");
    private static final Pattern CHANNEL_ID = Pattern.compile("^UC[A-Za-z0-9_-]{22}$");
    private static final Pattern HANDLE = Pattern.compile("^@[\\p{L}\\p{N}._-]{3,100}$");
    private static final Pattern NAME = Pattern.compile("^[\\p{L}\\p{N}._-]{1,100}$");
    private static final Set<String> VIDEO_PREFIXES = Set.of("shorts", "live", "embed", "v");
    private static final Set<String> CHANNEL_TABS =
            Set.of("videos", "shorts", "streams", "live", "playlists", "featured", "about");
    private static final int MAX_LENGTH = 2048;

    private YoutubeUrls() {
    }

    /** Returns the classified link, or empty when the text is not a supported YouTube link. */
    public static Optional<YoutubeUrl> classify(String raw) {
        String text = raw == null ? "" : raw.trim();
        if (text.isEmpty() || text.length() > MAX_LENGTH) {
            return Optional.empty();
        }
        if (VIDEO_ID.matcher(text).matches()) {
            return Optional.of(video(text));
        }
        if (HANDLE.matcher(text).matches()) {
            return Optional.of(channel(text, "https://www.youtube.com/" + text));
        }
        if (!text.contains("://")) {
            text = "https://" + text;
        }

        URI uri;
        try {
            uri = new URI(text);
        } catch (URISyntaxException e) {
            return Optional.empty();
        }
        String scheme = uri.getScheme();
        if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) {
            return Optional.empty();
        }
        String host = uri.getHost();
        if (host == null || !HOSTS.contains(host.toLowerCase(Locale.ROOT))) {
            return Optional.empty();
        }
        if (uri.getUserInfo() != null || uri.getPort() != -1) {
            return Optional.empty();
        }
        host = host.toLowerCase(Locale.ROOT);

        Map<String, String> query = parseQuery(uri.getRawQuery());
        List<String> parts = segments(uri.getPath());
        String list = query.getOrDefault("list", "");
        // Auto-generated "mix" lists (RD...) are endless; treat the link as a single video.
        boolean usableList = !list.isEmpty() && !list.startsWith("RD")
                && PLAYLIST_ID.matcher(list).matches();

        if (host.endsWith("youtu.be")) {
            if (!parts.isEmpty() && VIDEO_ID.matcher(parts.get(0)).matches()) {
                return Optional.of(usableList ? playlist(list) : video(parts.get(0)));
            }
            return Optional.empty();
        }
        if (parts.isEmpty()) {
            return Optional.empty();
        }

        String head = parts.get(0);
        if (head.equals("watch")) {
            String videoId = query.getOrDefault("v", "");
            if (usableList) {
                return Optional.of(playlist(list));
            }
            return VIDEO_ID.matcher(videoId).matches() ? Optional.of(video(videoId)) : Optional.empty();
        }
        if (head.equals("playlist")) {
            return usableList ? Optional.of(playlist(list)) : Optional.empty();
        }
        if (VIDEO_PREFIXES.contains(head) && parts.size() > 1 && VIDEO_ID.matcher(parts.get(1)).matches()) {
            return Optional.of(video(parts.get(1)));
        }
        if (HANDLE.matcher(head).matches()) {
            return Optional.of(channel(head, "https://www.youtube.com/" + head));
        }
        if (head.equals("channel") && parts.size() > 1 && CHANNEL_ID.matcher(parts.get(1)).matches()) {
            return Optional.of(channel(parts.get(1), "https://www.youtube.com/channel/" + parts.get(1)));
        }
        if ((head.equals("c") || head.equals("user")) && parts.size() > 1
                && NAME.matcher(parts.get(1)).matches()) {
            return Optional.of(channel(parts.get(1), "https://www.youtube.com/" + head + "/" + parts.get(1)));
        }
        return Optional.empty();
    }

    /** Removes a trailing /videos, /shorts, ... tab from a channel URL. */
    public static String stripChannelTab(String url) {
        String trimmed = url;
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        int slash = trimmed.lastIndexOf('/');
        if (slash >= 0 && CHANNEL_TABS.contains(trimmed.substring(slash + 1))) {
            return trimmed.substring(0, slash);
        }
        return trimmed;
    }

    /** The tabs to read for a channel. Videos are always included. */
    public static List<ChannelTab> channelTabUrls(String channelUrl, boolean includeShorts, boolean includeLive) {
        String base = stripChannelTab(channelUrl);
        List<ChannelTab> tabs = new ArrayList<>();
        tabs.add(new ChannelTab("videos", base + "/videos"));
        if (includeShorts) {
            tabs.add(new ChannelTab("shorts", base + "/shorts"));
        }
        if (includeLive) {
            tabs.add(new ChannelTab("streams", base + "/streams"));
        }
        return tabs;
    }

    private static YoutubeUrl video(String id) {
        return new YoutubeUrl(YoutubeUrl.Kind.VIDEO, id, "https://www.youtube.com/watch?v=" + id);
    }

    private static YoutubeUrl playlist(String id) {
        return new YoutubeUrl(YoutubeUrl.Kind.PLAYLIST, id, "https://www.youtube.com/playlist?list=" + id);
    }

    private static YoutubeUrl channel(String id, String url) {
        return new YoutubeUrl(YoutubeUrl.Kind.CHANNEL, id, url);
    }

    private static List<String> segments(String path) {
        List<String> result = new ArrayList<>();
        if (path == null) {
            return result;
        }
        for (String part : path.split("/")) {
            if (!part.isEmpty()) {
                result.add(part);
            }
        }
        return result;
    }

    private static Map<String, String> parseQuery(String raw) {
        Map<String, String> map = new HashMap<>();
        if (raw == null || raw.isEmpty()) {
            return map;
        }
        for (String pair : raw.split("&")) {
            if (pair.isEmpty()) {
                continue;
            }
            int eq = pair.indexOf('=');
            String key = eq < 0 ? pair : pair.substring(0, eq);
            String value = eq < 0 ? "" : pair.substring(eq + 1);
            try {
                map.putIfAbsent(URLDecoder.decode(key, StandardCharsets.UTF_8),
                        URLDecoder.decode(value, StandardCharsets.UTF_8));
            } catch (IllegalArgumentException ignored) {
                // malformed escape sequence: skip this parameter
            }
        }
        return map;
    }
}
