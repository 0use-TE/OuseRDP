package io.github.ouse.ouserdp;

/** One sample per completed TCP probe. Unknown results never force a resize. */
final class AdaptiveDisplay {
    private int slow, fast;
    private boolean reduced;

    boolean sample(int ms) {
        slow = ms >= 180 ? slow + 1 : 0;
        fast = ms >= 0 && ms < 90 ? fast + 1 : 0;
        if (!reduced && slow >= 3) { reduced = true; return true; }
        if (reduced && fast >= 4) { reduced = false; return true; }
        return false;
    }

    void reset() { slow = fast = 0; reduced = false; }
    boolean reduced() { return reduced; }
}
