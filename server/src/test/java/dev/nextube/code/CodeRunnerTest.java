package dev.nextube.code;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.nextube.core.DownloadFailedException;
import dev.nextube.core.DownloadLimits;
import dev.nextube.core.JobInterruptedException;
import dev.nextube.core.ReasonCode;
import dev.nextube.download.DownloadContext;
import dev.nextube.process.CommandExecutor;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

class CodeRunnerTest {

    private static final String A = "AAAAAAAAAAA";
    private static final String B = "BBBBBBBBBBB";
    private static final String C = "CCCCCCCCCCC";

    private static final String JAVA_DESCRIPTION = "Here is the code:\npublic class Account {\n    private double balance;\n"
            + "    public double get() {\n        return balance;\n    }\n}\nSource: https://github.com/foo/bank-demo";

    private record Reply(int exit, List<String> lines) {
        static Reply fail(String line) {
            return new Reply(1, List.of(line));
        }
    }

    private static final class FakeYtDlp implements CommandExecutor {
        final List<List<String>> commands = new ArrayList<>();
        final Map<String, Deque<Reply>> replies = new HashMap<>();
        final Map<String, Map<?, ?>> parsed = new HashMap<>();

        List<String> screen = List.of();
        int videoExit;
        boolean videoTooLarge;

        private static void create(Path file) {
            try {
                Files.createFile(file);
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }

        void video(String id, String title, String description, List<Map<String, Object>> comments) {
            Map<String, Object> data = new HashMap<>();
            data.put("id", id);
            data.put("duration", 600);
            data.put("title", title);
            data.put("description", description);
            if (comments != null) {
                data.put("comments", comments);
            }
            String line = "{\"fake\":\"" + id + "\"}";
            parsed.put(line, data);
            replies.put(id, new ArrayDeque<>(List.of(new Reply(0, List.of(line)))));
        }

        void script(String id, Reply... scripted) {
            replies.put(id, new ArrayDeque<>(List.of(scripted)));
        }

        long callsFor(String id) {
            return commands.stream().filter(c -> c.get(c.size() - 1).endsWith("v=" + id)).count();
        }

        @Override
        public int run(List<String> command, Consumer<String> onLine, BooleanSupplier shouldStop) {
            commands.add(List.copyOf(command));
            if (command.get(0).equals("ffmpeg") && command.get(command.size() - 1).contains("%")) {
                create(Path.of(command.get(command.size() - 1)).resolveSibling("000043.png"));
                return 0;
            }
            if (command.get(0).equals("ffmpeg")) {
                return 0;
            }
            if (command.get(0).equals("tesseract")) {
                screen.forEach(onLine);
                return 0;
            }
            if (command.contains("-o") && videoExit == 0 && !videoTooLarge) {
                create(Path.of(command.get(command.indexOf("-o") + 1)));
            }
            if (command.contains("-o")) {
                onLine.accept("ERROR: [youtube] the download failed");
                return videoExit;
            }
            if (shouldStop.getAsBoolean()) {
                throw new JobInterruptedException();
            }
            String url = command.get(command.size() - 1);
            Deque<Reply> queue = replies.get(url.substring(url.indexOf("v=") + 2));
            Reply reply = queue.size() > 1 ? queue.poll() : queue.peek();
            reply.lines().forEach(onLine);
            return reply.exit();
        }
    }

    private static final class Ctx implements DownloadContext {
        final List<String> logs = new ArrayList<>();
        volatile boolean stop;

        @Override
        public void log(String message) {
            logs.add(message);
        }

        @Override
        public void progress(double percent, String speed, String eta) {
        }

        @Override
        public boolean shouldStop() {
            return stop;
        }
    }

    private final List<Long> pauses = new ArrayList<>();

    private CodeRunner runner(FakeYtDlp fake) {
        return new CodeRunner("yt-dlp", fake, json -> fake.parsed.get(json), (ms, stop) -> pauses.add(ms),
                new ScreenReader("ffmpeg", "tesseract", fake), new DownloadLimits(0, 5000, 900, 0));
    }

    private static CodeRunner.CodeJob job(CodeOptions options, String... ids) {
        List<CodeRunner.Video> videos = new ArrayList<>();
        for (String id : ids) {
            videos.add(new CodeRunner.Video(id, null));
        }
        return new CodeRunner.CodeJob("Course", videos, options);
    }

    private static Path newJobDir() throws IOException {
        return Files.createTempDirectory("nextube-code").resolve("job");
    }

    private static Map<String, Object> comment(String text, boolean pinned, boolean uploader) {
        Map<String, Object> c = new HashMap<>();
        c.put("text", text);
        c.put("is_pinned", pinned);
        c.put("author_is_uploader", uploader);
        return c;
    }

    @Test
    void savesCodeGithubLinksAndAnIndex() throws IOException {
        FakeYtDlp fake = new FakeYtDlp();
        fake.video(A, "Bank Account Demo", JAVA_DESCRIPTION, List.of());
        Path dir = newJobDir();

        CodeRunner.Summary s = runner(fake).run(job(CodeOptions.defaults(), A), new Ctx(), dir, Path.of("c.txt"), "http://p:1");

        assertEquals(1, s.videosWithFiles());
        Path folder = dir.resolve("files/01_Bank Account Demo");
        String code = Files.readString(folder.resolve("Account.java"));
        assertTrue(code.startsWith("public class Account {\n"), code);
        assertFalse(code.contains("Source:"));
        assertEquals("https://github.com/foo/bank-demo\n", Files.readString(folder.resolve("github_links.txt")));
        String index = Files.readString(dir.resolve("files/index.csv"));
        assertTrue(index.contains(A + ",Bank Account Demo,code_found,Description,Java,01_Bank Account Demo/Account.java,"
                + "https://github.com/foo/bank-demo,"), index);

        List<String> cmd = fake.commands.get(0);
        assertTrue(cmd.contains("--ignore-config") && cmd.contains("--dump-json") && cmd.contains("--write-comments"));
        assertEquals("youtube:max_comments=50,all,0,0;comment_sort=top", cmd.get(cmd.indexOf("--extractor-args") + 1));
        assertEquals("c.txt", cmd.get(cmd.indexOf("--cookies") + 1));
        assertEquals("http://p:1", cmd.get(cmd.indexOf("--proxy") + 1));
        assertEquals("--", cmd.get(cmd.size() - 2));
    }

    @Test
    void savesEveryClassOfAJavaVideoInItsOwnFile() throws IOException {
        FakeYtDlp fake = new FakeYtDlp();
        fake.video(A, "Inheritance", "public class Main {\n    int a = 1;\n}\npublic class Dog {\n    int b = 2;\n}\n", null);
        Path dir = newJobDir();
        runner(fake).run(job(CodeOptions.defaults(), A), new Ctx(), dir, null, null);
        assertEquals("public class Main {\n    int a = 1;\n}\n", Files.readString(dir.resolve("files/01_Inheritance/Main.java")));
        assertEquals("public class Dog {\n    int b = 2;\n}\n", Files.readString(dir.resolve("files/01_Inheritance/Dog.java")));
        assertTrue(Files.readString(dir.resolve("files/index.csv")).contains("01_Inheritance/Main.java,,2 files: one per Java class."));
    }

    private static final CodeOptions SCREEN = CodeOptions.of(null, null, null, null, null, 0, null, true);

    private static FakeYtDlp withCodeOnScreen() throws IOException {
        FakeYtDlp fake = new FakeYtDlp();
        fake.video(A, "Guess", "Just a talk about games, nothing else in here.", null);
        fake.screen = Files.readAllLines(Path.of("src/test/resources/screen/game.tsv"));
        return fake;
    }

    @Test
    void readsThePictureWhenTheTextHasNoCode() throws IOException {
        FakeYtDlp fake = withCodeOnScreen();
        Path dir = newJobDir();

        runner(fake).run(job(SCREEN, A), new Ctx(), dir, Path.of("c.txt"), "http://p:1");

        String text = Files.readString(dir.resolve("files/01_Guess/on_screen_code.txt"));
        assertTrue(text.contains("expect mistakes"), text);
        assertTrue(text.contains("----- 3:35  https://www.youtube.com/watch?v=" + A + "&t=215s -----\n\nimport random\n"), text);
        assertTrue(Files.exists(dir.resolve("files/01_Guess/description.txt")));
        assertTrue(Files.readString(dir.resolve("files/index.csv")).contains(
                ",code_found,On screen (Beta),Python,01_Guess/on_screen_code.txt,"));
        assertFalse(Files.exists(dir.resolve("screen")), "the video and its pictures are deleted");
        List<String> download = fake.commands.get(1);
        assertEquals("5000", download.get(download.indexOf("--max-filesize") + 1));
        assertEquals("c.txt", download.get(download.indexOf("--cookies") + 1));
        assertEquals("http://p:1", download.get(download.indexOf("--proxy") + 1));
    }

    @Test
    void doesNotDownloadTheVideoUnlessAskedAndNeeded() throws IOException {
        FakeYtDlp fake = withCodeOnScreen();
        runner(fake).run(job(CodeOptions.defaults(), A), new Ctx(), newJobDir(), null, null);
        assertEquals(1, fake.commands.size());

        fake.video(B, "Bank", JAVA_DESCRIPTION, null);
        runner(fake).run(job(SCREEN, B), new Ctx(), newJobDir(), null, null);
        assertEquals(2, fake.commands.size());
    }

    @Test
    void aPictureThatCannotBeReadStillSavesTheDescription() throws IOException {
        FakeYtDlp fails = withCodeOnScreen();
        fails.videoExit = 1;
        FakeYtDlp large = withCodeOnScreen();
        large.videoTooLarge = true;
        FakeYtDlp tooLong = withCodeOnScreen();
        tooLong.parsed.values().forEach(v -> put(v, "duration", 901));
        FakeYtDlp live = withCodeOnScreen();
        live.parsed.values().forEach(v -> v.remove("duration"));
        for (Map.Entry<FakeYtDlp, String> c : Map.of(fails, "the download failed", large, "larger than this server allows",
                tooLong, "longer than this server allows", live, "length of the video is not known").entrySet()) {
            Path dir = newJobDir();
            runner(c.getKey()).run(job(SCREEN, A), new Ctx(), dir, null, null);
            String index = Files.readString(dir.resolve("files/index.csv"));
            assertTrue(index.contains(",description_only,") && index.contains(c.getValue()), index);
            assertFalse(Files.exists(dir.resolve("screen")));
        }
    }

    @SuppressWarnings("unchecked")
    private static void put(Map<?, ?> map, String key, Object value) {
        ((Map<String, Object>) map).put(key, value);
    }

    @Test
    void usesThePinnedCommentWhenTheDescriptionHasNoCode() throws IOException {
        FakeYtDlp fake = new FakeYtDlp();
        String python = "def greet(name):\n    print(\"Hello, \" + name)\n\ngreet(\"World\")";
        fake.video(A, "Py", "A talk about greetings, mostly words and no code at all in here.",
                List.of(comment("nice!", false, false), comment(python, true, true), comment("thanks", false, true)));
        Path dir = newJobDir();

        runner(fake).run(job(CodeOptions.defaults(), A), new Ctx(), dir, null, null);

        assertTrue(Files.readString(dir.resolve("files/01_Py/main.py")).startsWith("def greet(name):"));
        assertTrue(Files.readString(dir.resolve("files/index.csv")).contains(",code_found,Pinned comment,Python,"));
    }

    @Test
    void commentsAreNotRequestedOrReadWhenSearchIsOff() throws IOException {
        FakeYtDlp fake = new FakeYtDlp();
        fake.video(A, "T", "Only words in this description, nothing technical in here at all.",
                List.of(comment("int a = 1;\nint b = 2;\nSystem.out.println(a + b);", true, true)));
        CodeOptions off = CodeOptions.of(null, null, false, null, null, null);
        Path dir = newJobDir();

        CodeRunner.Summary s = runner(fake).run(job(off, A), new Ctx(), dir, null, null);

        assertFalse(fake.commands.get(0).contains("--write-comments"));
        assertEquals(CodeStatus.DESCRIPTION_ONLY, s.entries().get(0).status());
        assertTrue(Files.readString(dir.resolve("files/01_T/description.txt")).startsWith("Only words"));
    }

    @Test
    void reportsVideosWithNothingToSave() throws IOException {
        FakeYtDlp fake = new FakeYtDlp();
        fake.video(A, "Empty", "", List.of());
        fake.video(B, "Links", "", List.of(comment("see github.com/x/y", true, true)));
        fake.video(C, "Fine", JAVA_DESCRIPTION, List.of());
        Path dir = newJobDir();

        CodeRunner.Summary s = runner(fake).run(job(CodeOptions.defaults(), A, B, C), new Ctx(), dir, null, null);

        assertEquals(CodeStatus.NOTHING_FOUND, s.entries().get(0).status());
        assertEquals(CodeStatus.NOTHING_FOUND, s.entries().get(1).status());
        assertEquals(List.of("https://github.com/x/y"), s.entries().get(1).repos());
        assertTrue(Files.exists(dir.resolve("files/02_Links/github_links.txt")), "links alone are still worth saving");
        assertFalse(Files.exists(dir.resolve("files/01_Empty")));
        assertEquals(2, s.videosWithFiles());
        s.requireFiles();
    }

    @Test
    void aJobThatSavedNothingFailsWithAnExplanation() throws IOException {
        FakeYtDlp fake = new FakeYtDlp();
        fake.video(A, "Empty", "", List.of());
        fake.script(B, Reply.fail("ERROR: [youtube] BBBBBBBBBBB: Private video"));
        CodeRunner.Summary s = runner(fake).run(job(CodeOptions.defaults(), A, B), new Ctx(), newJobDir(), null, null);
        DownloadFailedException e = assertThrows(DownloadFailedException.class, s::requireFiles);
        assertEquals("Nothing could be saved: 1 nothing found, 1 unavailable.", e.getMessage());
    }

    @Test
    void retriesTemporaryFailuresAndStopsAskingAfterABlock() throws IOException {
        FakeYtDlp fake = new FakeYtDlp();
        fake.video(A, "Fine", JAVA_DESCRIPTION, List.of());
        fake.script(B, Reply.fail("ERROR: unable to download webpage: HTTP Error 429: Too Many Requests"));
        fake.video(C, "Never asked", JAVA_DESCRIPTION, List.of());
        Ctx ctx = new Ctx();

        CodeRunner.Summary s = runner(fake).run(job(CodeOptions.of(null, null, null, null, 350, 2), A, B, C), ctx,
                newJobDir(), null, null);

        assertTrue(s.blocked());
        assertEquals(CodeStatus.CODE_FOUND, s.entries().get(0).status());
        assertEquals(CodeStatus.BLOCKED, s.entries().get(1).status());
        assertEquals(CodeStatus.SKIPPED, s.entries().get(2).status());
        assertEquals(3, fake.callsFor(B), "first try plus two retries");
        assertEquals(0, fake.callsFor(C));
        assertEquals(List.of(350L, 700L, 1400L), pauses);
        assertTrue(ctx.logs.stream().anyMatch(l -> l.contains("blocking requests")));
    }

    @Test
    void failsWithTheRateLimitMessageWhenABlockMeansNothingWasSaved() throws IOException {
        FakeYtDlp fake = new FakeYtDlp();
        fake.script(A, Reply.fail("ERROR: HTTP Error 429: Too Many Requests"));
        DownloadFailedException e = assertThrows(DownloadFailedException.class,
                () -> runner(fake).run(job(CodeOptions.of(null, null, null, null, null, 0), A), new Ctx(), newJobDir(), null, null));
        assertEquals(ReasonCode.BLOCKED, e.reason());
        assertTrue(e.getMessage().contains("HTTP Error 429"));
    }

    @Test
    void permanentFailuresAreNotRetriedAndBadIdsNeverReachYtDlp() throws IOException {
        FakeYtDlp fake = new FakeYtDlp();
        fake.script(A, Reply.fail("ERROR: [youtube] AAAAAAAAAAA: Sign in to confirm your age. This video may be inappropriate"));
        CodeRunner.Summary s = runner(fake).run(job(CodeOptions.defaults(), A, "--exec=evil", "short"), new Ctx(),
                newJobDir(), null, null);
        assertEquals(CodeStatus.AGE_RESTRICTED, s.entries().get(0).status());
        assertEquals(CodeStatus.ERROR, s.entries().get(1).status());
        assertEquals(CodeStatus.ERROR, s.entries().get(2).status());
        assertEquals(1, fake.commands.size());
    }

    @Test
    void stopsWhenTheJobIsCancelled() throws IOException {
        FakeYtDlp fake = new FakeYtDlp();
        fake.video(A, "A", JAVA_DESCRIPTION, List.of());
        fake.video(B, "B", JAVA_DESCRIPTION, List.of());
        Ctx ctx = new Ctx();
        ctx.stop = true;
        assertThrows(JobInterruptedException.class,
                () -> runner(fake).run(job(CodeOptions.defaults(), A, B), ctx, newJobDir(), null, null));
        assertEquals(0, fake.commands.size());
    }

    @Test
    void optionsAreValidatedAndClamped() {
        CodeOptions o = CodeOptions.of("C++", false, false, 99, 5, 99);
        assertEquals(CodeLanguage.CPP, o.language());
        assertFalse(o.wrapInClass() || o.searchComments());
        assertEquals(CodeOptions.MAX_MIN_LINES, o.minCodeLines());
        assertEquals(250, o.delayMillis());
        assertEquals(5, o.retries());
        assertEquals(CodeOptions.defaults(), CodeOptions.of("auto", null, null, null, null, null));
        assertEquals(1, CodeOptions.of(null, null, null, 0, null, null).minCodeLines());
        assertThrows(dev.nextube.core.NextubeException.class, () -> CodeOptions.of("cobol", null, null, null, null, null));
    }

    @Test
    void videoSourceReadsCommentsFromYtDlpMaps() {
        Map<String, Object> data = new HashMap<>();
        data.put("title", "T");
        data.put("description", "D");
        data.put("comments", List.of(comment("viewer", false, false), comment("pinned one", true, true),
                comment("second pinned", true, false), comment("uploader reply", false, true), comment(" ", false, true)));
        VideoSource v = VideoSource.fromMap(data);
        assertEquals("pinned one", v.pinnedComment());
        assertEquals(List.of("uploader reply"), v.uploaderComments());
        VideoSource none = VideoSource.fromMap(Map.of("id", "x"));
        assertEquals(null, none.description());
        assertTrue(none.uploaderComments().isEmpty());
    }
}
