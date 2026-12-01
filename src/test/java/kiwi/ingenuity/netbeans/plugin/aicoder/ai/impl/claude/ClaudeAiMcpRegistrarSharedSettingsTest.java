package kiwi.ingenuity.netbeans.plugin.aicoder.ai.impl.claude;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Pins that the Claude registrar leaves the user's shared {@code ~/.claude/settings.json} alone. That file belongs to
 * the user and to every Claude session on the machine; a hook written there fires for sessions the plugin never
 * started. The hook travels with each process the plugin launches instead (see
 * {@code ClaudeAiProcessManagerLaunchSettingsTest}).
 */
class ClaudeAiMcpRegistrarSharedSettingsTest {

    private static final String SERVER_BASE_URL = "http://127.0.0.1:49167";

    // The shared settings path derives from user.home. The redirect keeps these tests away from the real file of
    // whoever runs the build, and gives them a home they can inspect.
    @TempDir
    Path tempHome;

    private String originalUserHome;

    @BeforeEach
    void redirectUserHome() {
        originalUserHome = System.getProperty("user.home");
        System.setProperty("user.home", tempHome.toString());
    }

    @AfterEach
    void restoreUserHome() {
        System.setProperty("user.home", originalUserHome);
    }

    private Path sharedSettings() {
        return tempHome.resolve(".claude").resolve("settings.json");
    }

    @Test
    void registeringHooksCreatesNoSharedClaudeSettings() {
        ClaudeAiMcpRegistrar registrar = new ClaudeAiMcpRegistrar("session-1", null);

        assertTrue(registrar.registerHooks(SERVER_BASE_URL), "registration itself still succeeds");

        assertFalse(Files.exists(sharedSettings()), "no settings.json may appear in the user's Claude folder");
        assertFalse(Files.exists(tempHome.resolve(".claude")), "the folder is not even created");
    }

    @Test
    void anExistingSharedSettingsFileIsLeftByteForByteAsItWas() throws Exception {
        // Another tool's loopback hook, and the user's own formatting. A writer that treats every loopback http
        // PreToolUse entry as its own, and re-serialises the whole file, destroys both.
        String theirs = "{\n"
                + "    \"model\": \"some-model\",\n"
                + "    \"hooks\": {\n"
                + "        \"PreToolUse\": [{\"matcher\": \"Bash\", \"hooks\": [{\"type\": \"http\", \"url\": \"http://127.0.0.1:7777/other-tool\"}]}],\n"
                + "        \"Stop\": [{\"hooks\": [{\"type\": \"command\", \"command\": \"true\"}]}]\n"
                + "    }\n"
                + "}\n";
        Files.createDirectories(sharedSettings().getParent());
        Files.writeString(sharedSettings(), theirs, StandardCharsets.UTF_8);
        ClaudeAiMcpRegistrar registrar = new ClaudeAiMcpRegistrar("session-1", null);

        registrar.registerHooks(SERVER_BASE_URL);
        assertEquals(theirs, Files.readString(sharedSettings(), StandardCharsets.UTF_8), "after registerHooks");

        registrar.unregisterHooks();
        assertEquals(theirs, Files.readString(sharedSettings(), StandardCharsets.UTF_8), "after unregisterHooks");
        assertFalse(Files.exists(sharedSettings().resolveSibling("settings.json.tmp")), "no temp file is left beside it");
    }

    @Test
    void aSharedSettingsFileThatIsNotValidJsonIsNotReplaced() throws Exception {
        // A writer that reads an unparseable file as empty goes on to overwrite it with its own content.
        String broken = "{ \"model\": \"some-model\", \n";
        Files.createDirectories(sharedSettings().getParent());
        Files.writeString(sharedSettings(), broken, StandardCharsets.UTF_8);
        ClaudeAiMcpRegistrar registrar = new ClaudeAiMcpRegistrar("session-1", null);

        registrar.registerHooks(SERVER_BASE_URL);
        registrar.unregisterHooks();

        assertEquals(broken, Files.readString(sharedSettings(), StandardCharsets.UTF_8));
    }
}
