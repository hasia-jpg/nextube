package dev.nextube.core;

/**
 * A validated YouTube link.
 *
 * @param kind what the link points to
 * @param id   video id, playlist id, or channel identifier (@handle, UC id, name)
 * @param url  normalised URL that is safe to pass to yt-dlp
 */
public record YoutubeUrl(Kind kind, String id, String url) {

    public enum Kind { VIDEO, PLAYLIST, CHANNEL }
}
