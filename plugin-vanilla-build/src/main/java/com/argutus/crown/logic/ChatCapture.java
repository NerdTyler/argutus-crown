package com.argutus.crown.logic;

/**
 * §C12.11 trace: a Surfaces (interface law) primitive — one capture discipline for both legs (§C12.11).
 * The shared chat-capture discipline as one pure state value
 * (1.2.8, shipped-code audit NEW-5). Before 1.2.8 Crown's four GUI
 * chat captures (union sovereign name, charter sell price, company
 * id, issue centre) were plain maps with no timestamp and no quit
 * handling anywhere in the plugin: a capture armed and abandoned
 * consumed the player's next chat message whenever it came — after
 * a relog, hours or days later, a number typed as ordinary chat
 * became a sale price. The ConfirmGate asks already expired by
 * timestamp; the captures were the only unbounded armed state left.
 *
 * The discipline, shared with the house pattern: an armed capture
 * is VISIBLE (its prompt names the window and the cancel word),
 * lives at most {@link #WINDOW_MS}, an expired capture consumes
 * NOTHING (the message posts as ordinary chat), and quitting
 * clears it. The hub holds these records; this class only judges
 * freshness, and ChatCaptureTest pins the transitions.
 */
public final class ChatCapture {
    private ChatCapture() {}

    /** Five minutes — the same life the GUI confirm screen has (CrownHub.CONFIRM_WINDOW_MS). */
    public static final long WINDOW_MS = 300_000L;

    /** One armed capture: what it is for, its payload, and when it was armed. */
    public record Armed(String kind, String payload, long armedAtMillis) {}

    /** True while the armed moment is inside the window. A never-armed stamp (0) is never live. */
    public static boolean live(long armedAtMillis, long nowMillis, long windowMillis) {
        return armedAtMillis > 0 && nowMillis >= armedAtMillis && nowMillis - armedAtMillis <= windowMillis;
    }
}
