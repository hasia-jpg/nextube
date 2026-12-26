package dev.nextube.code;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class CodeExtractorTest {

    private static final String JAVA_DESCRIPTION = String.join("\n",
            "In this video we build a simple bank account class in Java. Hope you enjoy it!",
            "",
            "00:00 Intro",
            "01:30 The Account class",
            "05:12 Testing",
            "",
            "Source code:",
            "public class Account {",
            "    private double balance;",
            "",
            "    public void deposit(double amount) {",
            "        balance += amount;",
            "    }",
            "",
            "    public double getBalance() {",
            "        return balance;",
            "    }",
            "}",
            "",
            "Follow me on Twitter: https://twitter.com/foo",
            "Subscribe for more!",
            "GitHub: https://github.com/foo/bank-demo.");

    private static final String PYTHON = String.join("\n",
            "Here is the code from the video:",
            "def greet(name):",
            "    print(\"Hello, \" + name)",
            "",
            "greet(\"World\")",
            "Thanks for watching, see you next time everyone!");

    private static CodeExtractor.VideoCode run(String description, String pinned, List<String> uploader) {
        return CodeExtractor.extract(description, pinned, uploader, CodeExtractor.Options.defaults());
    }

    @Test
    void cutsTheJavaClassOutOfADescription() {
        CodeExtractor.VideoCode result = run(JAVA_DESCRIPTION, null, List.of());
        CodeExtractor.Extraction e = result.extraction();
        assertEquals(CodeSource.DESCRIPTION, e.source());
        assertEquals(CodeLanguage.JAVA, e.language());
        assertEquals("Account.java", e.fileName());
        assertFalse(e.wrapped());
        assertTrue(e.code().startsWith("public class Account {\n    private double balance;\n"), e.code());
        assertTrue(e.code().endsWith("    }\n}\n"), e.code());
        assertFalse(e.code().contains("Subscribe") || e.code().contains("Source code") || e.code().contains("00:00"));
        assertEquals(List.of("https://github.com/foo/bank-demo"), result.githubRepos());
        assertNull(result.descriptionFallback());
    }

    @Test
    void fallsBackToThePinnedCommentThenToUploaderComments() {
        CodeExtractor.VideoCode pinned = run("Just a chat about programming today. Enjoy the video and tell me what you think.",
                PYTHON, List.of("nice video", "thanks"));
        assertEquals(CodeSource.PINNED_COMMENT, pinned.extraction().source());
        assertEquals(CodeLanguage.PYTHON, pinned.extraction().language());
        assertEquals("main.py", pinned.extraction().fileName());
        assertTrue(pinned.extraction().code().startsWith("def greet(name):\n"));
        assertFalse(pinned.extraction().code().contains("Thanks for watching"));

        CodeExtractor.VideoCode uploader = run("No code here, only words and more words to read.", "first!",
                List.of("great video", PYTHON));
        assertEquals(CodeSource.UPLOADER_COMMENT, uploader.extraction().source());
    }

    @Test
    void theDescriptionBeatsCommentsAndCommentsCanBeSwitchedOff() {
        assertEquals(CodeSource.DESCRIPTION, run(JAVA_DESCRIPTION, PYTHON, List.of(PYTHON)).extraction().source());
        CodeExtractor.VideoCode off = CodeExtractor.extract("Words only in this description, nothing else to see.", PYTHON,
                List.of(PYTHON), new CodeExtractor.Options(null, true, false, 2));
        assertNull(off.extraction());
        assertEquals("Words only in this description, nothing else to see.", off.descriptionFallback());
    }

    @Test
    void keepsTheDescriptionWhenThereIsNoCode() {
        String description = "Welcome to my channel! Today we talk about career advice.\n\n00:00 Intro\n03:10 Salaries\n\n"
                + "Code and notes: https://github.com/Foo-Bar/notes.git, also github.com/sponsors/foo and https://github.com/foo\n#java #career";
        CodeExtractor.VideoCode result = run(description, "Pinned: see https://github.com/baz/qux/tree/main/src for the files",
                List.of("my repo is https://github.com/uploader/ignored"));
        assertNull(result.extraction());
        assertEquals(description, result.descriptionFallback());
        assertEquals(List.of("https://github.com/Foo-Bar/notes", "https://github.com/baz/qux"), result.githubRepos());
        assertNull(run(null, null, null).descriptionFallback());
        assertTrue(run("   ", null, null).githubRepos().isEmpty());
    }

    @Test
    void wrapsLooseStatementsInAMainMethod() {
        String text = "Try this:\nint a = 5;\nint b = 7;\nSystem.out.println(a + b);\nThat prints twelve, as you would expect.";
        CodeExtractor.Extraction e = run(text, null, null).extraction();
        assertEquals("Main.java", e.fileName());
        assertTrue(e.wrapped());
        assertEquals("public class Main {\n    public static void main(String[] args) {\n        int a = 5;\n"
                + "        int b = 7;\n        System.out.println(a + b);\n    }\n}\n", e.code());
    }

    @Test
    void wrapsLooseMethodsInAClassAndHoistsImports() {
        String wrapped = JavaWrapper.wrap("import java.util.List;\n\n    static int twice(int x) {\n        return x * 2;\n    }\n", true).code();
        assertEquals("import java.util.List;\n\npublic class Main {\n    static int twice(int x) {\n        return x * 2;\n    }\n}\n", wrapped);
    }

    @Test
    void leavesCodeThatDeclaresATypeAndHonoursTheSwitch() {
        JavaWrapper.Result own = JavaWrapper.wrap("class Helper {}\npublic record Point(int x, int y) {}", true);
        assertFalse(own.wrapped());
        assertEquals("Point", own.className(), "the public type names the file");
        assertEquals("Helper", JavaWrapper.wrap("class Helper {}\nclass Other {}", true).className());
        JavaWrapper.Result off = JavaWrapper.wrap("int a = 1;", false);
        assertEquals("int a = 1;", off.code());
        assertFalse(off.wrapped());
        assertEquals("Main", off.className());
    }

    @Test
    void detectsOtherLanguages() {
        String js = "Run it:\nconst add = (a, b) => a + b;\nconsole.log(add(2, 3));\nfunction greet(name) {\n  return `hi ${name}`;\n}\n";
        assertEquals(CodeLanguage.JAVASCRIPT, run(js, null, null).extraction().language());
        assertEquals("main.js", run(js, null, null).extraction().fileName());
        String cpp = "#include <iostream>\nint main() {\n    std::cout << \"hi\" << std::endl;\n    return 0;\n}\n";
        assertEquals(CodeLanguage.CPP, run(cpp, null, null).extraction().language());
        assertEquals("main.cpp", run(cpp, null, null).extraction().fileName());
    }

    @Test
    void aChosenLanguageIsUsedAsGiven() {
        CodeExtractor.Options python = new CodeExtractor.Options(CodeLanguage.PYTHON, true, true, 2);
        assertEquals(CodeLanguage.PYTHON, CodeExtractor.extract(PYTHON, null, null, python).extraction().language());
    }

    @Test
    void oneLineIsNotACodeBlockUnlessTheMinimumIsLowered() {
        String text = "Run this:\nSystem.out.println(\"hi\");\nthat is all you need to know for today, thanks.";
        assertNull(run(text, null, null).extraction());
        CodeExtractor.Options one = new CodeExtractor.Options(null, true, true, 1);
        assertEquals(CodeLanguage.JAVA, CodeExtractor.extract(text, null, null, one).extraction().language());
    }

    @Test
    void proseNeverBecomesCode() {
        String prose = String.join("\n",
                "Welcome back to the channel everyone, today we are going to talk about something very exciting.",
                "If you like this video please leave a like and subscribe to the channel.",
                "00:00 Intro", "02:15 Main topic", "10:40 Wrap up",
                "Follow me: https://instagram.com/someone", "Business inquiries: me@example.com",
                "#programming #tutorial", "Music: Some Artist - Some Song (Creative Commons)");
        assertTrue(CodeFinder.blocks(prose, null).isEmpty(), CodeFinder.blocks(prose, null).toString());
    }

    @Test
    void blankLinesInsideBracesKeepABlockWholeAndProseSplitsBlocks() {
        String text = "class A {\n\n\n\n    void f() {\n        run();\n    }\n}\n"
                + "Now the second example, which is shorter than the first one above.\n"
                + "x = 1\ny = 2\nprint(x + y)\n";
        List<CodeFinder.Block> blocks = CodeFinder.blocks(text, null);
        assertEquals(2, blocks.size());
        assertEquals(0, blocks.get(0).startLine());
        assertEquals(7, blocks.get(0).endLine());
        assertEquals(CodeLanguage.JAVA, CodeFinder.detect(blocks.get(0).text()).orElseThrow());
        assertEquals(blocks.get(0), CodeFinder.best(text, null, 2).orElseThrow(), "the bigger block wins");
    }

    @Test
    void githubLinkHandling() {
        assertEquals(List.of("https://github.com/a/b", "https://github.com/c-d/e.f"),
                GitHubLinks.find("see github.com/a/b, and (https://www.github.com/c-d/e.f/issues/3).",
                        "again https://github.com/A/B", "notgithub.com/x/y and https://github.com/orgs/foo/people"));
        assertTrue(GitHubLinks.find((String) null).isEmpty());
        assertTrue(GitHubLinks.find("https://github.com/someone").isEmpty());
    }

    @Test
    void languageNamesParse() {
        assertEquals(CodeLanguage.CPP, CodeLanguage.parse(" C++ ").orElseThrow());
        assertEquals(CodeLanguage.PYTHON, CodeLanguage.parse("py").orElseThrow());
        assertTrue(CodeLanguage.parse("auto").isEmpty());
        assertTrue(CodeLanguage.parse(null).isEmpty());
        assertEquals("Java", CodeLanguage.JAVA.label());
        assertEquals("Pinned comment", CodeSource.PINNED_COMMENT.label());
    }

    /** Shaped like a real course video: comment lines between two examples must not cost the first one. */
    @Test
    void commentsBetweenExamplesDoNotSplitTheCode() {
        String text = String.join("\n", "00:00:00 functions", "",
                "# ----------  EXAMPLE 1  ----------", "def invoice(name, amount):", "   print(f\"Hello {name}\")", "",
                "# invoice(\"Ann\", 42.50)", "# invoice(\"Joe\", 100.99)", "",
                "# ----------  EXAMPLE 2  ----------", "def full_name(first, last):", "    return first + last", "",
                "print(full_name(\"a\", \"b\"))");
        String code = run(text, null, List.of()).extraction().code();
        assertTrue(code.startsWith("def invoice(name, amount):\n"), code);
        assertTrue(code.endsWith("print(full_name(\"a\", \"b\"))\n"), code);
    }

    @Test
    void severalPublicJavaClassesBecomeOneFileEach() {
        String text = String.join("\n", "import java.util.List;", "public class Main {",
                "    public static void main(String[] args) {", "        System.out.println(\"}\"); // {",
                "        new Dog().speak();", "    }", "}", "//*****", "public class Dog extends Animal {",
                "    void speak() {", "    }", "}", "class Animal {", "}");
        CodeExtractor.Extraction e = run(text, null, List.of()).extraction();
        assertEquals("Main.java", e.fileName());
        assertEquals(List.of("Main.java", "Dog.java", "Animal.java"), List.copyOf(e.files().keySet()));
        assertEquals("import java.util.List;\n\n//*****\npublic class Dog extends Animal {\n    void speak() {\n    }\n}\n",
                e.files().get("Dog.java"));
    }

    @Test
    void javaStaysInOneFileWhenSplittingIsNotNeededOrNotSafe() {
        String onePublic = "public class A {\n    int a = 1;\n}\nclass B {\n    int b = 2;\n}\n";
        String sameName = "public class A {\n    int a = 1;\n}\npublic class A {\n    int a = 2;\n}\n";
        String notClosed = "public class A {\n    int a = 1;\n}\npublic class B {\n    int b = 2;\n";
        String twoPackages = "package a;\npublic class A {\n    int a = 1;\n}\npackage b;\npublic class B {\n    int b = 2;\n}\n";
        for (String code : List.of(onePublic, sameName, notClosed, twoPackages)) {
            assertEquals(java.util.Map.of("A.java", code), run(code, null, List.of()).extraction().files());
        }
    }
}
