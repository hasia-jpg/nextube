package dev.nextube.core;

/** Availability and versions of the external tools the workers rely on. */
public record ToolStatus(boolean ytDlpReady, String ytDlpVersion, boolean ffmpegReady, String ffmpegVersion) {
}
