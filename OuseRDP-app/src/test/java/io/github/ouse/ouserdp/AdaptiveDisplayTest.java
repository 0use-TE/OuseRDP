package io.github.ouse.ouserdp;

import org.junit.Test;
import static org.junit.Assert.*;

public class AdaptiveDisplayTest {
    @Test public void customToolOrderIgnoresOldAndInvalidEntries() {
        assertEquals(java.util.List.of(9, 3, 1), SessionTools.parse("9,-1,3,3,bad,1,99"));
    }

    @Test public void requiresSustainedChangeAndIgnoresErrors() {
        AdaptiveDisplay a = new AdaptiveDisplay();
        for (int ms : new int[]{210, 300, -1, 190, 240}) assertFalse(a.sample(ms));
        assertTrue(a.sample(190));
        assertTrue(a.reduced());
        for (int ms : new int[]{50, 120, 42, 80, 75}) assertFalse(a.sample(ms));
        assertTrue(a.sample(44));
        assertFalse(a.reduced());
    }
}
