package com.argutus.crown.logic;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 1.2.8 (shipped-code audit NEW-5): the chat-capture freshness
 * rule. A capture is live only inside its window; outside it, the
 * capture consumes nothing and the player's message is just chat.
 */
class ChatCaptureTest {

    private static final long T0 = 1_700_000_000_000L;

    @Test void aFreshCaptureIsLive() {
        assertTrue(ChatCapture.live(T0, T0, ChatCapture.WINDOW_MS));
        assertTrue(ChatCapture.live(T0, T0 + ChatCapture.WINDOW_MS, ChatCapture.WINDOW_MS));
    }

    @Test void aStaleCaptureConsumesNothing() {
        assertFalse(ChatCapture.live(T0, T0 + ChatCapture.WINDOW_MS + 1, ChatCapture.WINDOW_MS));
        assertFalse(ChatCapture.live(T0, T0 + 86_400_000L, ChatCapture.WINDOW_MS)); // a day later — the relog case
    }

    @Test void aNeverArmedStampIsNeverLive() {
        assertFalse(ChatCapture.live(0, T0, ChatCapture.WINDOW_MS));
        assertFalse(ChatCapture.live(-1, T0, ChatCapture.WINDOW_MS));
    }

    @Test void aCaptureFromTheFutureIsNotLive() {
        assertFalse(ChatCapture.live(T0 + 60_000, T0, ChatCapture.WINDOW_MS));
    }

    @Test void theWindowIsTheConfirmScreensWindow() {
        assertEquals(300_000L, ChatCapture.WINDOW_MS);
    }
}
