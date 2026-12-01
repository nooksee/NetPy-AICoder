package kiwi.ingenuity.netbeans.plugin.aicoder.ai.impl.claude;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Pins the per-process {@code --settings} argument on the Claude spawn command: it carries the plugin's PreToolUse
 * HTTP hook for this one process (and the session's memory directory when there is a session config dir), on fresh
 * and resumed launches, as a file in the session config dir when there is one and inline otherwise. This is what lets
 * the plugin leave the user's shared {@code ~/.claude/settings.json} alone (see
 * {@code ClaudeAiMcpRegistrarSharedSettingsTest}).
 */
class ClaudeAiProcessManagerLaunchSettingsTest {

    private static final String SESSION_URL = "http://127.0.0.1:6969/mcp/claude/route-1234";
    private static final String HOOK_URL = "http://127.0.0.1:6969/";
    private static final String SETTINGS_FILE = "launch-settings.json";

    @TempDir
    Path tempDir;

    // Every launch in this class runs with user.home redirected here, and after every test the user's shared Claude
    // settings must still be absent: the hook travels with the process, so no launch path, resume or stop may write it.
    @TempDir
    Path tempHome;

    private String originalUserHome;

    private final List<Object> events = new CopyOnWriteArrayList<>();
    private TestManager manager;
    private File workDir;

    private static void awaitTrue(BooleanSupplier cond, String desc) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 5000;
        while (!cond.getAsBoolean()) {
            if (System.currentTimeMillis() > deadline) {
                fail("timeout waiting for " + desc);
            }
            Thread.sleep(20);
        }
    }

    private static final class TestManager extends ClaudeAiProcessManagerEffortTest.CapturingClaudeAiProcessManager {

        volatile String hookUrl = HOOK_URL;

        TestManager(List<Object> events) {
            super(events::add);
        }

        @Override
        protected String sessionMcpEndpointUrl() {
            return SESSION_URL;
        }

        @Override
        protected String hookEndpointUrl() {
            return hookUrl;
        }
    }

    @BeforeEach
    void setup() throws IOException {
        originalUserHome = System.getProperty("user.home");
        System.setProperty("user.home", tempHome.toString());
        manager = new TestManager(events);
        manager.setupForTest();
        workDir = Files.createDirectory(tempDir.resolve("work")).toFile();
    }

    @AfterEach
    void teardown() {
        try {
            manager.stop();
            assertFalse(Files.exists(tempHome.resolve(".claude").resolve("settings.json")),
                        "no launch, resume or stop may write the user's shared Claude settings");
        }
        finally {
            System.setProperty("user.home", originalUserHome);
        }
    }

    /**
     * The values following each {@code --settings} in the command.
     */
    private static List<String> settingsValues(List<String> cmd) {
        List<String> values = new CopyOnWriteArrayList<>();
        for (int i = 0; i < cmd.size(); i++) {
            if ("--settings".equals(cmd.get(i))) {
                assertTrue(i + 1 < cmd.size(), "--settings must be followed by its value: " + cmd);
                values.add(cmd.get(i + 1));
            }
        }
        return values;
    }

    private static JsonObject parse(String json) {
        return JsonParser.parseString(json).getAsJsonObject();
    }

    private static JsonObject settingsOfFile(Path file) throws IOException {
        return parse(Files.readString(file, StandardCharsets.UTF_8));
    }

    /**
     * Asserts the one hook the plugin hands over: a catch-all PreToolUse entry holding a single http hook at the given
     * URL, and no other hook event.
     */
    private static void assertCarriesOnlyThePluginHook(JsonObject settings, String url) {
        JsonObject hooks = settings.getAsJsonObject("hooks");
        assertEquals(1, hooks.size(), "PreToolUse is the only hook event: " + hooks);
        JsonArray preToolUse = hooks.getAsJsonArray("PreToolUse");
        assertEquals(1, preToolUse.size(), preToolUse.toString());
        JsonObject entry = preToolUse.get(0).getAsJsonObject();
        assertEquals("*", entry.get("matcher").getAsString(), "the hook server decides per tool, so the matcher is a catch-all");
        JsonArray inner = entry.getAsJsonArray("hooks");
        assertEquals(1, inner.size(), inner.toString());
        JsonObject hook = inner.get(0).getAsJsonObject();
        assertEquals("http", hook.get("type").getAsString());
        assertEquals(url, hook.get("url").getAsString());
    }

    @Test
    void withASessionConfigDirTheSettingsAreAFileCarryingTheHookAndTheMemoryDir() throws Exception {
        Path configDir = tempDir.resolve("config");
        manager.setSessionConfigDir(configDir);
        manager.sendPrompt("prompt", workDir, List.of());

        List<String> cmd = manager.launchCommand(0);
        List<String> values = settingsValues(cmd);
        assertEquals(1, values.size(), cmd.toString());
        assertFalse(values.get(0).startsWith("{"), "the JSON is not inlined: " + values.get(0));
        Path file = Path.of(values.get(0));
        assertTrue(file.isAbsolute(), values.get(0));
        assertEquals(configDir.resolve(SETTINGS_FILE).toAbsolutePath(), file);

        JsonObject settings = settingsOfFile(file);
        assertCarriesOnlyThePluginHook(settings, HOOK_URL);
        assertEquals(configDir.resolve("memory").toString(), settings.get("autoMemoryDirectory").getAsString());
        assertTrue(Files.isDirectory(configDir.resolve("memory")), "the memory directory is created as before");
        assertTrue(cmd.contains("--session-id"), "this is the fresh-launch branch");
    }

    @Test
    void withoutASessionConfigDirTheHookStillTravelsInline() throws Exception {
        manager.sendPrompt("prompt", workDir, List.of());

        List<String> cmd = manager.launchCommand(0);
        List<String> values = settingsValues(cmd);
        assertEquals(1, values.size(), "the hook must not depend on a session config dir: " + cmd);
        assertTrue(values.get(0).startsWith("{"), values.get(0));
        JsonObject settings = parse(values.get(0));
        assertCarriesOnlyThePluginHook(settings, HOOK_URL);
        assertFalse(settings.has("autoMemoryDirectory"), "no config dir, so no memory directory: " + settings);
    }

    @Test
    void aResumedLaunchAlsoCarriesTheHook() throws Exception {
        Path configDir = tempDir.resolve("config");
        Path file = configDir.resolve(SETTINGS_FILE);
        manager.setSessionConfigDir(configDir);
        manager.configureEffort("low");
        manager.sendPrompt("turn 1", workDir, List.of());
        manager.launchCommand(0);
        assertCarriesOnlyThePluginHook(settingsOfFile(file), HOOK_URL);

        manager.getSession().sendRawLine("{\"type\":\"result\",\"subtype\":\"success\"}");
        awaitTrue(() -> !manager.isProcessing(), "turn 1 complete");
        // The server came back on another port between the two launches: the file must follow it.
        manager.hookUrl = "http://127.0.0.1:7070/";
        manager.configureEffort("high");
        manager.recycleForModelChange();
        manager.sendPrompt("turn 2", workDir, List.of());

        List<String> resumed = manager.launchCommand(1);
        assertTrue(resumed.contains("--resume"), "the second launch resumes the conversation: " + resumed);
        List<String> values = settingsValues(resumed);
        assertEquals(1, values.size(), resumed.toString());
        assertEquals(file.toAbsolutePath(), Path.of(values.get(0)));
        assertCarriesOnlyThePluginHook(settingsOfFile(file), "http://127.0.0.1:7070/");
    }

    @Test
    void theFileIsOverwrittenOnEachLaunch() throws Exception {
        Path configDir = Files.createDirectory(tempDir.resolve("config"));
        Path file = configDir.resolve(SETTINGS_FILE);
        Files.writeString(file, "stale", StandardCharsets.UTF_8);
        manager.setSessionConfigDir(configDir);

        manager.sendPrompt("prompt", workDir, List.of());
        manager.launchCommand(0);

        assertCarriesOnlyThePluginHook(settingsOfFile(file), HOOK_URL);
    }

    @Test
    void withNoHookServerTheSettingsCarryNoHooksKey() throws Exception {
        Path configDir = tempDir.resolve("config");
        manager.setSessionConfigDir(configDir);
        manager.hookUrl = null;
        manager.sendPrompt("prompt", workDir, List.of());

        List<String> values = settingsValues(manager.launchCommand(0));
        assertEquals(1, values.size(), "the memory directory alone still needs the flag");
        JsonObject settings = settingsOfFile(Path.of(values.get(0)));
        assertFalse(settings.has("hooks"), "a hook with no server behind it must not be handed over: " + settings);
        assertEquals(configDir.resolve("memory").toString(), settings.get("autoMemoryDirectory").getAsString());
    }

    @Test
    void withNeitherAConfigDirNorAHookServerTheFlagIsOmitted() throws Exception {
        manager.hookUrl = null;
        manager.sendPrompt("prompt", workDir, List.of());

        List<String> cmd = manager.launchCommand(0);
        assertTrue(settingsValues(cmd).isEmpty(), cmd.toString());
        assertFalse(cmd.contains("--settings"), cmd.toString());
    }

    @Test
    void aConfigDirThatCannotHoldTheFileFallsBackToTheInlineHook() throws Exception {
        Path notADirectory = Files.createFile(tempDir.resolve("not-a-dir.tmp"));
        manager.setSessionConfigDir(notADirectory);
        manager.sendPrompt("prompt", workDir, List.of());

        List<String> values = settingsValues(manager.launchCommand(0));
        assertEquals(1, values.size(), values.toString());
        assertTrue(values.get(0).startsWith("{"), values.get(0));
        JsonObject settings = parse(values.get(0));
        assertCarriesOnlyThePluginHook(settings, HOOK_URL);
        assertFalse(settings.has("autoMemoryDirectory"), "its memory directory could not be created either: " + settings);
    }

    /**
     * The Windows case, as for {@code --mcp-config}: spaces in a parent component of the path. The value is one list
     * element handed straight to {@link ProcessBuilder}, so it must be the raw, unquoted absolute path.
     */
    @Test
    void aNestedConfigDirWithSpacesStaysOneUnquotedArgument() throws Exception {
        Path configDir = tempDir.resolve("John Smith").resolve("claude config");
        manager.setSessionConfigDir(configDir);
        manager.sendPrompt("prompt", workDir, List.of());

        List<String> cmd = manager.launchCommand(0);
        List<String> values = settingsValues(cmd);
        assertEquals(1, values.size(), cmd.toString());
        Path file = configDir.resolve(SETTINGS_FILE).toAbsolutePath();
        assertEquals(file.toString(), values.get(0), "one list element, unquoted absolute path with the spaces: " + cmd);
        assertCarriesOnlyThePluginHook(settingsOfFile(file), HOOK_URL);
    }

    @Test
    void stopRemovesTheGeneratedSettingsFileButKeepsTheSessionConfigDirectory() throws Exception {
        Path configDir = tempDir.resolve("config");
        Path file = configDir.resolve(SETTINGS_FILE);
        manager.setSessionConfigDir(configDir);
        manager.sendPrompt("prompt", workDir, List.of());
        manager.launchCommand(0);
        assertTrue(Files.exists(file), file.toString());

        manager.stop();

        assertFalse(Files.exists(file), file.toString());
        assertTrue(Files.isDirectory(configDir), "stop must retain the session configuration directory");
        assertTrue(Files.isDirectory(configDir.resolve("memory")), "and the session's memory");
    }

    @Test
    void theSettingsAreBuiltWithGsonSoAnyValueSurvivesVerbatim() {
        Path memoryDir = Path.of("some dir", "a&b\"c", "memory");
        String url = "http://127.0.0.1:6969/a&b\"c";

        JsonObject settings = parse(ClaudeAiProcessManager.launchSettingsJson(memoryDir, url));

        assertEquals(memoryDir.toString(), settings.get("autoMemoryDirectory").getAsString());
        assertCarriesOnlyThePluginHook(settings, url);
        assertTrue(ClaudeAiProcessManager.launchSettingsJson(memoryDir, url).contains("a&b"),
                   "HTML escaping is off, as for the other JSON handed to the CLI");
    }

    @Test
    void thereAreNoSettingsWhenThereIsNothingToHandOver() {
        assertNull(ClaudeAiProcessManager.launchSettingsJson(null, null));
    }
}
