package dev.nextube.code;

import dev.nextube.core.JobInterruptedException;
import dev.nextube.core.NextubeException;
import dev.nextube.core.ReasonCode;
import dev.nextube.download.DownloadContext;
import dev.nextube.process.CommandExecutor;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Finds code in the picture of a video (Beta, FR-28): ffmpeg takes a picture every few seconds, Tesseract reads
 * it, and {@link CodeFinder} keeps the code. A piece of code that stays on screen, or grows while it is typed, is
 * kept once, at its longest.
 */
public final class ScreenReader {

    static final int SECONDS_BETWEEN_PICTURES = 5;
    /** A long video gets more time between its pictures instead of more pictures: reading one takes about a second. */
    static final int MAX_PICTURES = 240;
    /** A view is dropped when this much of it was seen already. Not all of it: letters are misread now and then. */
    private static final double ALREADY_SHOWN = 0.8;

    /** @param seconds where in the video the code can be seen */
    record Shot(int seconds, String code) {
    }

    private final String ffmpegPath;
    private final String tesseractPath;
    private final CommandExecutor executor;

    public ScreenReader(String ffmpegPath, String tesseractPath, CommandExecutor executor) {
        this.ffmpegPath = ffmpegPath;
        this.tesseractPath = tesseractPath;
        this.executor = executor;
    }

    /**
     * @param workDir  an empty folder for the pictures; the caller deletes it
     * @param progress receives 0 to 1
     * @return the code in the order it appears; empty when there is none
     * @throws NextubeException {@code tool_missing} when ffmpeg or Tesseract cannot be started
     */
    List<Shot> read(Path video, int durationSeconds, CodeLanguage language, int minCodeLines, Path workDir,
                    DownloadContext ctx, DoubleConsumer progress) {
        int every = Math.max(SECONDS_BETWEEN_PICTURES, durationSeconds / MAX_PICTURES + 1);
        // Only key frames are decoded, which is many times faster; pictures that did not change are dropped. The
        // number in a file name counts steps of "every" seconds. eof_action keeps the last picture of the video.
        int exit = run(List.of(ffmpegPath, "-hide_banner", "-nostdin", "-y", "-loglevel", "error", "-skip_frame", "nokey", "-i",
                video.toString(), "-an", "-vf", "fps=1/" + every + ":eof_action=pass,mpdecimate,format=gray", "-fps_mode", "vfr",
                "-frame_pts", "1", workDir.resolve("%06d.png").toString()), line -> { }, ctx);
        List<Path> pictures;
        try (Stream<Path> files = Files.list(workDir)) {
            pictures = files.filter(f -> f.toString().endsWith(".png")).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException("Could not list the pictures", e);
        }
        if (pictures.isEmpty() && exit != 0) {
            throw new NextubeException(ReasonCode.ERROR, "ffmpeg could not take pictures of the video.");
        }
        List<Shot> shots = new ArrayList<>();
        for (int i = 0; i < pictures.size(); i++) {
            if (ctx.shouldStop()) {
                throw new JobInterruptedException();
            }
            String name = pictures.get(i).getFileName().toString();
            String code = codeIn(pictures.get(i), language, minCodeLines, ctx);
            if (!code.isEmpty()) {
                shots.add(new Shot(Integer.parseInt(name.substring(0, name.indexOf('.'))) * every, code));
            }
            progress.accept((i + 1.0) / pictures.size());
        }
        return merge(shots);
    }

    private String codeIn(Path picture, CodeLanguage language, int minCodeLines, DownloadContext ctx) {
        ScreenText.Page page = ScreenText.fromTsv(ocr(picture, ctx));
        String code = onlyCode(page.text(), language, minCodeLines);
        if (page.codeStart() == 0 || code.isEmpty()) {
            return code;
        }
        Path cropped = picture.resolveSibling("cropped.png");
        run(List.of(ffmpegPath, "-hide_banner", "-nostdin", "-y", "-loglevel", "error", "-i", picture.toString(), "-vf",
                "crop=iw-" + page.codeStart() + ":ih:" + page.codeStart() + ":0", cropped.toString()), line -> { }, ctx);
        String better = onlyCode(ScreenText.fromTsv(ocr(cropped, ctx)).text(), language, minCodeLines);
        return better.isEmpty() ? code : better;
    }

    private List<String> ocr(Path picture, DownloadContext ctx) {
        // 6: one block of text, which keeps every line of code whole
        List<String> output = new ArrayList<>();
        if (run(List.of(tesseractPath, picture.toString(), "stdout", "--psm", "6", "tsv"), output::add, ctx) != 0) {
            throw new NextubeException(ReasonCode.ERROR, "Tesseract could not read a picture of the video.");
        }
        return output;
    }

    /** Every block of code on the screen, without the menus and the program's output around it. */
    static String onlyCode(String text, CodeLanguage language, int minCodeLines) {
        return String.join("\n\n", CodeFinder.blocks(text, language).stream()
                .filter(b -> b.codeLines() >= minCodeLines)
                .filter(b -> language != null || CodeFinder.detect(b.text()).isPresent())
                .map(b -> ScreenText.tidyIndent(b.text())).toList());
    }

    /**
     * Drops views of code whose lines the views that stay already show. The longest are chosen first, and a view is
     * compared with all that was kept, so nothing is lost when a file scrolls by slowly.
     */
    static List<Shot> merge(List<Shot> shots) {
        List<Shot> longestFirst = shots.stream()
                .sorted(Comparator.comparingInt((Shot s) -> lines(s.code()).size()).reversed()).toList();
        List<Shot> kept = new ArrayList<>();
        Set<String> shown = new HashSet<>();
        for (Shot shot : longestFirst) {
            Set<String> lines = lines(shot.code());
            long known = lines.stream().filter(shown::contains).count();
            if (known < ALREADY_SHOWN * lines.size()) {
                kept.add(shot);
                shown.addAll(lines);
            }
        }
        kept.sort(Comparator.comparingInt(Shot::seconds));
        return kept;
    }

    /** The lines without their spaces, so small reading differences do not matter. Brackets alone say nothing. */
    private static Set<String> lines(String code) {
        Set<String> lines = new HashSet<>();
        for (String line : code.split("\n")) {
            String plain = NOT_TEXT.matcher(line).replaceAll("");
            if (plain.length() >= 3) {
                lines.add(plain);
            }
        }
        return lines;
    }

    private static final Pattern NOT_TEXT = Pattern.compile("[^A-Za-z0-9]");

    private int run(List<String> command, Consumer<String> onLine, DownloadContext ctx) {
        try {
            return executor.run(command, onLine, ctx::shouldStop);
        } catch (IOException e) {
            throw new NextubeException(ReasonCode.TOOL_MISSING, e);
        }
    }
}
