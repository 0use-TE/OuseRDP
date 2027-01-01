package io.github.ouse.ouserdp;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static io.github.ouse.ouserdp.DeskKeysLink.*;

public class DeskKeysLinkTest {
    @Test public void onlyFocusedRemoteSessionTakesOver() {
        assertEquals(REMOTE, route(true, true, false));
        assertEquals(LOCAL, route(true, true, true));
        assertEquals(LOCAL, route(true, false, false));
        assertEquals(RELEASE, route(false, true, false));
        assertEquals(RELEASE, route(false, false, true));
    }
}
