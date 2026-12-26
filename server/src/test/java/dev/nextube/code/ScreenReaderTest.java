package dev.nextube.code;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.nextube.core.JobInterruptedException;
import dev.nextube.core.NextubeException;
import dev.nextube.download.DownloadContext;
import dev.nextube.process.CommandExecutor;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The .tsv files are real Tesseract 5.5 output: two made-up editor windows and one frame of a real recording. */
class ScreenReaderTest {

    @TempDir
    Path dir;

    private static List<String> tsv(String name) throws IOException {
        return Files.readAllLines(Path.of("src/test/resources/screen/" + name + ".tsv"));
    }

    private static String code(String name) throws IOException {
        return ScreenReader.onlyCode(ScreenText.fromTsv(tsv(name)).text(), null, 2);
    }

    /** ffmpeg "takes" the given pictures, Tesseract answers with the text that belongs to each. */
    private static final class FakeTools implements CommandExecutor {
        final List<List<String>> commands = new ArrayList<>();
        List<String> pictures = List.of();
        String answer = "game";
        int ffmpegExit;
        int tesseractExit;

        @Override
        public int run(List<String> command, Consumer<String> onLine, BooleanSupplier shouldStop) throws IOException {
            commands.add(command);
            if (command.get(0).equals("tesseract")) {
                tsv(command.get(1).endsWith("cropped.png") ? "game" : answer).forEach(onLine);
                return tesseractExit;
            }
            for (String picture : pictures) {
                Files.createFile(Path.of(command.get(command.size() - 1)).resolveSibling(picture));
            }
            pictures = List.of();
            return ffmpegExit;
        }
    }

    private static final class Ctx implements DownloadContext {
        boolean stop;

        @Override
        public void log(String message) {
        }

        @Override
        public void progress(double percent, String speed, String eta) {
        }

        @Override
        public boolean shouldStop() {
            return stop;
        }
    }

    private List<ScreenReader.Shot> read(FakeTools tools, int seconds, Ctx ctx) {
        return new ScreenReader("ffmpeg", "tesseract", tools).read(Path.of("v.mp4"), seconds, null, 2, dir, ctx, p -> { });
    }

    @Test
    void rebuildsIndentationAndBlankLinesAndDropsLineNumbers() throws IOException {
        assertEquals("""
                import random

                def play(tries):
                    secret = random.randint(1, 100)
                    for i in range(tries):
                        guess = int(input("Your guess: "))
                        if guess == secret:
                            print(f"Correct in {i + 1} tries!")
                            return True
                        elif guess < secret:
                            print("Too low")
                        else:
                            print("Too high")
                    return False

                if __name__ == "__main__":
                    play(tries=7)""", code("game"));
    }

    @Test
    void leavesOutTheSidebarAndMenusOfAnEditor() throws IOException {
        String code = code("account");
        assertTrue(code.startsWith("public class Account {\n    private final String owner;\n"), code);
        assertTrue(code.contains("        if (amount <= 0) {\n            throw new Illegal"), code);
        assertFalse(code.contains("README") || code.contains("Selection") || code.contains("Spaces"), code);
        assertTrue(ScreenText.fromTsv(tsv("account")).codeStart() > 300, "the sidebar is 300 pixels wide");
        assertEquals(0, ScreenText.fromTsv(tsv("notebook")).codeStart(), "a notebook has no line numbers");
    }

    @Test
    void ordinaryTextAndNonsenseGiveNothing() {
        assertEquals("", ScreenText.fromTsv(List.of()).text());
        assertEquals("", ScreenText.fromTsv(List.of("level\tpage_num", "5\t1", "Warning: bad resolution")).text());
        assertEquals("", ScreenReader.onlyCode("Welcome to my channel\nToday we look at the news\nPlease subscribe", null, 2));
    }

    @Test
    void keepsCodeThatGrowsOnceAndDoesNotLoseLinesWhenTheScreenScrolls() {
        List<ScreenReader.Shot> typed = List.of(new ScreenReader.Shot(5, "int a = 1;\nint b = 2;"),
                new ScreenReader.Shot(10, "int a = 1;\nint b = 2;\nint c = 3;"),
                new ScreenReader.Shot(60, "print('other')\nprint('thing')"),
                new ScreenReader.Shot(90, "int a = 1;\nint b = 2;"));
        assertEquals(List.of(typed.get(1), typed.get(2)), ScreenReader.merge(typed));

        List<ScreenReader.Shot> scrolling = IntStream.range(0, 20).mapToObj(s -> new ScreenReader.Shot(s * 5,
                IntStream.range(s * 3, s * 3 + 30).mapToObj(n -> "value" + n + " = " + n).collect(Collectors.joining("\n"))))
                .toList();
        String all = ScreenReader.merge(scrolling).stream().map(ScreenReader.Shot::code).collect(Collectors.joining("\n"));
        long found = IntStream.range(0, 87).filter(n -> (all + "\n").contains("value" + n + " = " + n + "\n")).count();
        assertTrue(found >= 80, "only " + found + " of 87 lines were kept");
        assertTrue(ScreenReader.merge(scrolling).size() < 10);
    }

    @Test
    void readsThePicturesAndSaysWhereInTheVideo() {
        FakeTools tools = new FakeTools();
        tools.pictures = List.of("000003.png", "000010.png");
        List<ScreenReader.Shot> shots = read(tools, 300, new Ctx());
        assertEquals(1, shots.size());
        assertEquals(15, shots.get(0).seconds());
        assertTrue(shots.get(0).code().startsWith("import random"));
        assertTrue(tools.commands.get(0).get(tools.commands.get(0).indexOf("-vf") + 1).startsWith("fps=1/5:eof_action=pass,"),
                "without eof_action the last picture, often the finished code, is lost");
    }

    @Test
    void aLongVideoGetsMoreTimeBetweenPictures() {
        FakeTools tools = new FakeTools();
        tools.pictures = List.of("000001.png");
        assertEquals(31, read(tools, 7200, new Ctx()).get(0).seconds());
    }

    @Test
    void readsAgainWithoutTheSidebar() {
        FakeTools tools = new FakeTools();
        tools.pictures = List.of("000001.png");
        tools.answer = "account";
        assertTrue(read(tools, 60, new Ctx()).get(0).code().startsWith("import random"), "the cropped picture's text");
        assertTrue(tools.commands.stream().anyMatch(c -> c.stream().anyMatch(a -> a.startsWith("crop=iw-"))));
    }

    @Test
    void failuresAreNotReportedAsNoCode() {
        FakeTools tools = new FakeTools();
        tools.ffmpegExit = 1;
        assertThrows(NextubeException.class, () -> read(tools, 60, new Ctx()));
        FakeTools noLanguage = new FakeTools();
        noLanguage.pictures = List.of("000001.png");
        noLanguage.tesseractExit = 1;
        assertThrows(NextubeException.class, () -> read(noLanguage, 60, new Ctx()));
    }

    @Test
    void stopsBetweenPictures() {
        FakeTools tools = new FakeTools();
        tools.pictures = List.of("000007.png");
        Ctx ctx = new Ctx();
        ctx.stop = true;
        assertThrows(JobInterruptedException.class, () -> read(tools, 60, ctx));
    }
}
