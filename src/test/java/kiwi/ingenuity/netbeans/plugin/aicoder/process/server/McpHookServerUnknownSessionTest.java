package kiwi.ingenuity.netbeans.plugin.aicoder.process.server;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A hook call from a session this server does not know gets no permission decision for any tool but a native
 * write, which is deferred; it never gets "allow", which would override the permission mode of a Claude process
 * this IDE did not start.
 */
class McpHookServerUnknownSessionTest {

    @Test
    void anUnknownSessionsToolCallGetsNoDecision() {
        JsonObject reply = JsonParser.parseString(McpHookServer.unknownSessionReply(false)).getAsJsonObject();
        assertTrue(reply.entrySet().isEmpty(), "no decision means an empty object: " + reply);
    }

    @Test
    void anUnknownSessionsWriteIsDeferredNotAllowed() {
        JsonObject out = JsonParser.parseString(McpHookServer.unknownSessionReply(true)).getAsJsonObject()
                .getAsJsonObject("hookSpecificOutput");
        assertEquals("defer", out.get("permissionDecision").getAsString());
    }

    @Test
    void neitherAnswerIsAllow() {
        assertFalse(McpHookServer.unknownSessionReply(false).contains("allow"));
        assertFalse(McpHookServer.unknownSessionReply(true).contains("allow"));
    }
}
