package dev.nextube.convert;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The ffmpeg command for one conversion. Pure: it only builds a list of arguments.
 *
 * <p>Both paths are ones the server made (a resolved file inside a job folder, and a name it chose), never
 * text from the browser, and they follow {@code -i} and the end of the options so they can never be read as
 * options. Progress goes to standard output as {@code key=value} lines, which {@link FfmpegProgress} reads.
 */
public final class FfmpegArgs {

    /**
     * An uploaded file can be anything with a media name. A playlist (HLS, concat) could make ffmpeg open other
     * files or addresses of the server, so only plain media formats, read from disk, are accepted.
     */
    static final List<String> SAFE_INPUT = List.of("-protocol_whitelist", "file", "-format_whitelist",
            "mov,mp4,m4a,3gp,3g2,mj2,matroska,webm,avi,flv,mpeg,mpegvideo,mpegts,mp3,ogg,wav,flac,aac,asf");

    private FfmpegArgs() {
    }

    public static List<String> build(String ffmpeg, ConvertOptions options, Path input, Path output) {
        List<String> cmd = new ArrayList<>(List.of(ffmpeg, "-hide_banner", "-nostdin", "-y", "-loglevel", "info",
                "-progress", "pipe:1", "-nostats"));
        cmd.addAll(SAFE_INPUT);
        cmd.addAll(List.of("-i", input.toString(), "-sn", "-dn"));
        String audio = options.audioKbps() + "k";
        switch (options.format()) {
            case MP3 -> cmd.addAll(List.of("-vn", "-c:a", "libmp3lame", "-b:a", audio));
            case M4A -> cmd.addAll(List.of("-vn", "-c:a", "aac", "-b:a", audio, "-movflags", "+faststart"));
            case MP4 -> cmd.addAll(List.of("-map", "0:v:0", "-map", "0:a:0?", "-c:v", "libx264", "-preset", "medium",
                    "-crf", String.valueOf(h264Crf(options.videoQuality())), "-pix_fmt", "yuv420p",
                    "-c:a", "aac", "-b:a", audio, "-movflags", "+faststart"));
            case WEBM -> cmd.addAll(List.of("-map", "0:v:0", "-map", "0:a:0?", "-c:v", "libvpx-vp9", "-b:v", "0",
                    "-crf", String.valueOf(vp9Crf(options.videoQuality())), "-row-mt", "1",
                    "-c:a", "libopus", "-b:a", audio));
        }
        cmd.add(output.toString());
        return cmd;
    }

    /** Lower is better quality and bigger. */
    static int h264Crf(String quality) {
        return switch (quality) {
            case "high" -> 20;
            case "compact" -> 28;
            default -> 23;
        };
    }

    static int vp9Crf(String quality) {
        return switch (quality) {
            case "high" -> 28;
            case "compact" -> 38;
            default -> 33;
        };
    }
}
