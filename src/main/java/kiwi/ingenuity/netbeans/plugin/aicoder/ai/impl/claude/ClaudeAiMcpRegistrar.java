package kiwi.ingenuity.netbeans.plugin.aicoder.ai.impl.claude;

import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;
import kiwi.ingenuity.netbeans.plugin.aicoder.StringConst;
import kiwi.ingenuity.netbeans.plugin.aicoder.ai.AiTypeEnum;
import kiwi.ingenuity.netbeans.plugin.aicoder.process.server.AiMcpRegistrar;

/**
 * Claude-specific MCP registration strategy. A plugin-launched Claude process receives everything it needs per process:
 * its session endpoint via {@code --mcp-config} and its PreToolUse HTTP hook via {@code --settings}, both built by
 * {@link ClaudeAiProcessManager}. Nothing is written to the user's shared {@code ~/.claude/settings.json}: a hook there
 * fires for every Claude session on the machine, including sessions this plugin never started. The remove operation
 * still cleans a global plugin MCP entry left by older plugin versions.
 */
public class ClaudeAiMcpRegistrar extends AiMcpRegistrar {

    private static final Logger LOG = Logger.getLogger(ClaudeAiMcpRegistrar.class.getName());

    private final String executablePath;

    public ClaudeAiMcpRegistrar(String sessionId, String executablePath) {
        super(sessionId, AiTypeEnum.CLAUDE);
        this.executablePath = executablePath;
    }

    @Override
    public void removeMcpEndpoint() {
        runCommand(3, "mcp", "remove", "--scope", "user", StringConst.PLUGIN_ID);
    }

    /**
     * Nothing to register globally. The hook is handed to each Claude process in its own {@code --settings} at launch
     * (see {@link ClaudeAiProcessManager#launchSettingsJson}), so the shared settings file is neither read nor written
     * here. A hook that an older plugin version left in that file is not touched either: removing it is the user's
     * decision, not a side effect of opening a session.
     */
    @Override
    public boolean registerHooks(String serverBaseUrl) {
        return true;
    }

    /**
     * Nothing to undo: {@link #registerHooks} writes nothing, and a per-process hook ends with its process.
     */
    @Override
    public void unregisterHooks() {
    }

    private int runCommand(int timeoutSeconds, String... args) {
        if (executablePath == null) {
            return -1;
        }
        try {
            List<String> cmd = ClaudeExecutableLocator.buildHostCommand(executablePath, args);
            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
            pb.redirectError(ProcessBuilder.Redirect.DISCARD);
            Process p = pb.start();
            boolean done = p.waitFor(timeoutSeconds, TimeUnit.SECONDS);
            if (!done) {
                p.destroyForcibly();
                return -1;
            }
            return p.exitValue();
        }
        catch (Exception e) {
            LOG.log(Level.FINE, "MCP command error", e);
            return -1;
        }
    }

}
