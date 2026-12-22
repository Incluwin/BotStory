package net.server.channel.handlers;

import client.Client;
import client.inventory.manipulator.InventoryManipulator;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

class UseCashItemHandlerTest {
    @Test
    void validatesChalkboardMessageLength() {
        assertFalse(UseCashItemHandler.isValidChalkboardMessage(null));
        assertFalse(UseCashItemHandler.isValidChalkboardMessage(" "));
        assertTrue(UseCashItemHandler.isValidChalkboardMessage(
                "x".repeat(UseCashItemHandler.MAX_CHALKBOARD_MESSAGE_LENGTH)));
        assertFalse(UseCashItemHandler.isValidChalkboardMessage(
                "x".repeat(UseCashItemHandler.MAX_CHALKBOARD_MESSAGE_LENGTH + 1)));
    }

    @Test
    void theIncubatorGivesItsRewardOrKeepsWhatWentIn() {
        Client client = mock(Client.class);
        UseCashItemHandler.IncubatorReward elixirs = new UseCashItemHandler.IncubatorReward(2000004, (short) 240);
        try (MockedStatic<InventoryManipulator> bag = mockStatic(InventoryManipulator.class)) {
            bag.when(() -> InventoryManipulator.checkSpace(client, 2000004, 240, "")).thenReturn(true);
            bag.when(() -> InventoryManipulator.addById(client, 2000004, (short) 240)).thenReturn(true);
            assertTrue(UseCashItemHandler.giveIncubatorReward(client, elixirs));

            bag.when(() -> InventoryManipulator.checkSpace(client, 2000004, 240, "")).thenReturn(false);
            assertFalse(UseCashItemHandler.giveIncubatorReward(client, elixirs), "no room: nothing is used up");
            bag.verify(() -> InventoryManipulator.addById(client, 2000004, (short) 240)); // the first time only
        }
        assertTrue(UseCashItemHandler.INCUBATOR_REWARDS.stream().allMatch(reward -> reward.quantity() > 0));
    }
}
