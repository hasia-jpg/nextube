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

    /** Deno's first line looks like {@code deno 2.1.4 (stable, release, x86_64-pc-windows-msvc)}. */
    public static String deno(String output) {
        return secondWord("deno", output);
    }

    /** Tesseract's first line looks like {@code tesseract 5.3.4} (or {@code tesseract v5.4.0} on Windows). */
    public static String tesseract(String output) {
        String version = secondWord("tesseract", output);
        return version != null && version.startsWith("v") ? version.substring(1) : version;
    }

    private static String secondWord(String first, String output) {
        String line = firstLine(output);
        if (line == null) {
            return null;
        }
        String[] parts = line.split("\\s+");
        return parts.length >= 2 && parts[0].equals(first) ? parts[1] : null;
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
