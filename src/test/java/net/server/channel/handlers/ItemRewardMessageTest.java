package net.server.channel.handlers;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ItemRewardMessageTest {
    @Test
    void theWorldMessageNamesThePlayerAndTheItem() {
        assertEquals("Ann won a $1 Blue Snowshoes!",
                ItemRewardHandler.worldMessage("/name won a /item!", "Ann", "$1 Blue Snowshoes"));
    }
}
