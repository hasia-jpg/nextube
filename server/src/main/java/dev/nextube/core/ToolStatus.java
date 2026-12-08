package dev.nextube.core;

/**
 * Availability and versions of the external tools the workers rely on. yt-dlp needs a JavaScript runtime (Deno)
 * to solve YouTube's challenges; without it downloads fail quietly, so it is reported as well.
 */
public record ToolStatus(boolean ytDlpReady, String ytDlpVersion,
                         boolean ffmpegReady, String ffmpegVersion,
                         boolean denoReady, String denoVersion) {
}
