package dev.synapseplayer.brain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EpisodicMemoryTest {

    @Test
    void enforcesRingBufferCapacityAndFormatsLandmarks() {
        EpisodicMemory mem = new EpisodicMemory(4);
        mem.recordEvent("e1");
        mem.recordEvent("e2");
        mem.recordEvent("e3");
        mem.recordEvent("e4");
        mem.recordEvent("e5");
        mem.rememberLandmark("base", 10, 64, -20);

        assertEquals(4, mem.snapshotEntries().size());
        assertEquals("e2", mem.snapshotEntries().get(0).content());
        assertEquals("e5", mem.snapshotEntries().get(3).content());

        String prompt = mem.formatForPrompt();
        assertTrue(prompt.contains("[LANDMARKS] base=(10,64,-20)"));
        assertTrue(prompt.contains("[EVENT] e5"));
        assertFalse(prompt.contains("[EVENT] e1"));
    }
}
