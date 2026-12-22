package net.server.coordinator.session;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CharacterTransitionsTest {
    private static final long NOW = 1_000_000L;
    private final CharacterTransitions transitions = new CharacterTransitions();

    @Test
    void aTicketWorksOnceForTheAddressItWasIssuedTo() {
        transitions.issue(7, "10.0.0.1", NOW);

        assertTrue(transitions.claim(7, "10.0.0.1", NOW + 500));
        assertFalse(transitions.claim(7, "10.0.0.1", NOW + 600), "a ticket is used up");
    }

    @Test
    void anotherAddressIsRefusedAndCannotUseUpTheOwnersTicket() {
        transitions.issue(7, "10.0.0.1", NOW);

        assertFalse(transitions.claim(7, "10.0.0.2", NOW));
        assertFalse(transitions.claim(7, null, NOW));
        assertTrue(transitions.claim(7, "10.0.0.1", NOW));
    }

    @Test
    void aCharacterTheServerSentNowhereIsRefused() {
        transitions.issue(7, "10.0.0.1", NOW);

        assertFalse(transitions.claim(8, "10.0.0.1", NOW));
    }

    @Test
    void twoPlayersBehindOneAddressDoNotOverwriteEachOther() {
        transitions.issue(7, "10.0.0.1", NOW);
        transitions.issue(8, "10.0.0.1", NOW);

        assertTrue(transitions.claim(7, "10.0.0.1", NOW));
        assertTrue(transitions.claim(8, "10.0.0.1", NOW));
    }

    @Test
    void ticketsExpireAndAreDropped() {
        transitions.issue(7, "10.0.0.1", NOW);
        long late = NOW + CharacterTransitions.TICKET_MS + 1;

        assertFalse(transitions.claim(7, "10.0.0.1", late));
        transitions.issue(8, "10.0.0.1", late);
        assertEquals(1, transitions.size());
    }
}
