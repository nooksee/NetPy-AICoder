package kiwi.ingenuity.netbeans.plugin.aicoder.serialization;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The sessions folder is ~/.netbeans/.aicoder on every system unless an IDE names another one with the system
 * property aicoder.store.dir (NetPy names ~/.netpy/.aicoder, so it writes nothing under ~/.netbeans).
 */
class SessionPersistenceManagerBaseDirTest {

    @Test
    void withoutThePropertyItIsTheFolderItAlwaysWas() {
        assertEquals(Path.of("/home/u/.netbeans/.aicoder"), SessionPersistenceManager.baseDirFor(null, "/home/u"));
        assertEquals(Path.of("/home/u/.netbeans/.aicoder"), SessionPersistenceManager.baseDirFor(" ", "/home/u"));
    }

    @Test
    void anIdeThatNamesAFolderKeepsItsSessionsThere() {
        assertEquals(Path.of("/home/u/.netpy/.aicoder"),
                     SessionPersistenceManager.baseDirFor("/home/u/.netpy/.aicoder", "/home/u"));
    }

    @Test
    void thePropertyNameIsStable() {
        assertEquals("aicoder.store.dir", SessionPersistenceManager.STORE_DIR_PROPERTY);
    }
}
