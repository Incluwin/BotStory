package net.server.coordinator.session;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * One-time tickets for the step from one connection to the next (character select, channel change, leaving the cash
 * shop). The client's first packet on a channel is only a character id, so without a ticket any connection could name
 * another player's character while that account was in transition and take its session. The server issues a ticket
 * when it sends a client to a channel; the new connection must come from the same address and claim it.
 *
 * <p>Keyed by character, so players behind one address do not overwrite each other. A claim from another address
 * leaves the ticket for its owner.
 */
public final class CharacterTransitions {
    /** The account's own transition state expires after 30 s (Client.getLoginState); a ticket outlives it a little. */
    static final long TICKET_MS = 60_000L;

    private static final CharacterTransitions INSTANCE = new CharacterTransitions();

    private record Ticket(String remoteAddress, long expiresAtMs) {
    }

    private final Map<Integer, Ticket> tickets = new ConcurrentHashMap<>();

    CharacterTransitions() {
    }

    public static CharacterTransitions getInstance() {
        return INSTANCE;
    }

    public void issue(int characterId, String remoteAddress) {
        issue(characterId, remoteAddress, System.currentTimeMillis());
    }

    public boolean claim(int characterId, String remoteAddress) {
        return claim(characterId, remoteAddress, System.currentTimeMillis());
    }

    void issue(int characterId, String remoteAddress, long nowMs) {
        tickets.values().removeIf(ticket -> ticket.expiresAtMs() < nowMs);
        if (remoteAddress != null) {
            tickets.put(characterId, new Ticket(remoteAddress, nowMs + TICKET_MS));
        }
    }

    /** True once per ticket, for the address it was issued to, before it expires. */
    boolean claim(int characterId, String remoteAddress, long nowMs) {
        Ticket ticket = tickets.get(characterId);
        return ticket != null
                && ticket.expiresAtMs() >= nowMs
                && ticket.remoteAddress().equals(remoteAddress)
                && tickets.remove(characterId, ticket);
    }

    int size() {
        return tickets.size();
    }
}
