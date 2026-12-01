package kiwi.ingenuity.netbeans.plugin.aicoder.process.server;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import kiwi.ingenuity.netbeans.plugin.aicoder.PluginSettings;
import kiwi.ingenuity.netbeans.plugin.aicoder.ai.impl.claude.ClaudeAiMcpRegistrar;
import org.junit.jupiter.api.AfterEach;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Pins {@link McpServerRegistry#hookUrl()}, the one place the Claude PreToolUse hook route is built, and that a whole
 * Claude session life through the real supervisor (register, deregister, stop) leaves no shared Claude settings file
 * behind. Set up as {@code McpServerRegistryTest} is.
 */
class McpServerRegistryHookUrlTest {

    @TempDir
    Path tempHome;

    private String originalUserHome;

    @BeforeAll
    static void warmPluginPreferences() {
        PluginSettings.isDebugJson();
    }

    @BeforeEach
    void setUp() {
        originalUserHome = System.getProperty("user.home");
        System.setProperty("user.home", tempHome.toString());
        McpServerRegistry.stopAll();
        McpServerRegistry.portOverride = 0;
        McpServerRegistry.pollIntervalMillis = 100;
    }

    @AfterEach
    void tearDown() {
        McpServerRegistry.isResponsiveOverride = null;
        McpServerRegistry.stopAll();
        McpServerRegistry.portOverride = null;
        McpServerRegistry.pollIntervalMillis = 60000;
        System.setProperty("user.home", originalUserHome);
    }

    private static boolean awaitServerStopped(long timeoutMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (McpServerRegistry.getServer() == null) {
                return true;
            }
            Thread.sleep(20);
        }
        return false;
    }

    @Test
    void thereIsNoHookUrlWithoutAServer() {
        assertNull(McpServerRegistry.getServer());
        assertNull(McpServerRegistry.hookUrl());
    }

    @Test
    void theHookUrlIsTheRunningServersRoot() throws Exception {
        // A null executable: the registrar's CLI calls return at once without spawning anything.
        ClaudeAiMcpRegistrar claude = new ClaudeAiMcpRegistrar("c1", null);
        assertTrue(McpServerRegistry.register(claude).get(5, TimeUnit.SECONDS));

        McpHookServer server = McpServerRegistry.getServer();
        assertNotNull(server);
        assertEquals(server.getBaseUrl() + "/", McpServerRegistry.hookUrl());
        assertTrue(McpServerRegistry.hookUrl().startsWith("http://127.0.0.1:"), McpServerRegistry.hookUrl());
    }

    @Test
    void theHookUrlIsGoneOnceTheServerHasStopped() throws Exception {
        ClaudeAiMcpRegistrar claude = new ClaudeAiMcpRegistrar("c1", null);
        assertTrue(McpServerRegistry.register(claude).get(5, TimeUnit.SECONDS));
        assertNotNull(McpServerRegistry.hookUrl());

        McpServerRegistry.deregister(claude);
        assertTrue(awaitServerStopped(5000), "the last session's deregistration stops the server");

        assertNull(McpServerRegistry.hookUrl());
    }

    @Test
    void aWholeClaudeSessionLifeLeavesNoSharedSettingsFile() throws Exception {
        ClaudeAiMcpRegistrar claude = new ClaudeAiMcpRegistrar("c1", null);

        assertTrue(McpServerRegistry.register(claude).get(5, TimeUnit.SECONDS));
        assertFalse(Files.exists(tempHome.resolve(".claude")), "after the first registration");

        McpServerRegistry.deregister(claude);
        assertTrue(awaitServerStopped(5000));
        McpServerRegistry.stopAll();

        assertFalse(Files.exists(tempHome.resolve(".claude")), "after deregistration and stop");
    }
}
