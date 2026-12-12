package dev.nextube.code;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.nextube.core.DownloadFailedException;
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

        void video(String id, String title, String description, List<Map<String, Object>> comments) {
            Map<String, Object> data = new HashMap<>();
            data.put("id", id);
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
        return new CodeRunner("yt-dlp", fake, json -> fake.parsed.get(json), (ms, stop) -> pauses.add(ms));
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
