package kiwi.ingenuity.netbeans.plugin.aicoder.serialization;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The sessions folder follows the IDE's user folder root, so an IDE with a root of its own (NetPy: ~/.netpy)
 * writes nothing under ~/.netbeans, and a stock NetBeans (root ~/.netbeans) keeps the folder it always had.
 */
class SessionPersistenceManagerBaseDirTest {

    @Test
    void aStockNetBeansKeepsItsFolder() {
        assertEquals(Path.of("/home/u/.netbeans/.aicoder"),
                     SessionPersistenceManager.baseDirFor("/home/u/.netbeans", "/home/u"));
    }

    @Test
    void anIdeWithItsOwnRootKeepsItsSessionsThere() {
        assertEquals(Path.of("/home/u/.netpy/.aicoder"),
                     SessionPersistenceManager.baseDirFor("/home/u/.netpy", "/home/u"));
    }

    @Test
    void withoutTheLauncherPropertyItIsTheStockFolder() {
        assertEquals(Path.of("/home/u/.netbeans/.aicoder"), SessionPersistenceManager.baseDirFor(null, "/home/u"));
        assertEquals(Path.of("/home/u/.netbeans/.aicoder"), SessionPersistenceManager.baseDirFor(" ", "/home/u"));
    }
}
