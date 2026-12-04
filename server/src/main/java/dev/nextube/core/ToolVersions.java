package dev.nextube.core;

/** Parses version output of the external tools. */
public final class ToolVersions {

    private ToolVersions() {
    }

    /** yt-dlp prints only its version, for example {@code 2026.03.17}. */
    public static String ytDlp(String output) {
        return firstLine(output);
    }

    /** ffmpeg's first line looks like {@code ffmpeg version 7.1 Copyright (c) ...}. */
    public static String ffmpeg(String output) {
        String line = firstLine(output);
        if (line == null) {
            return null;
        }
        String[] parts = line.split("\\s+");
        if (parts.length >= 3 && parts[0].equals("ffmpeg") && parts[1].equals("version")) {
            return parts[2];
        }
        return null;
    }

    private static String firstLine(String output) {
        if (output == null) {
            return null;
        }
        for (String line : output.split("\\R")) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty()) {
                return trimmed;
            }
        }
        return null;
    }
}
