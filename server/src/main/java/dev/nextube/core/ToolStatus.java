package dev.nextube.core;

/**
 * Availability and versions of the external tools the workers rely on. yt-dlp needs a JavaScript runtime (Deno)
 * to solve YouTube's challenges; without it downloads fail quietly, so it is reported as well.
 * Tesseract is optional: only finding code on screen uses it. {@code maxUploadBytes} is the largest file a person
 * may upload; 0 means no limit.
 */
public record ToolStatus(boolean ytDlpReady, String ytDlpVersion,
                         boolean ffmpegReady, String ffmpegVersion,
                         boolean denoReady, String denoVersion,
                         boolean tesseractReady, String tesseractVersion,
                         long maxUploadBytes) {
}
