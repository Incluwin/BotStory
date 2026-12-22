package server.maps;

import client.inventory.Item;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PlayerShopItemPriceTest {
    private static int price(int each, int quantity) {
        return new PlayerShopItem(new Item(2000000, (short) 1, (short) 1), (short) 100, each).priceOf(quantity);
    }

    @Test
    void chargesTheExactPriceAboveWhatAFloatCanHold() {
        assertEquals(16_777_217, price(16_777_217, 1)); // a float makes this 16,777,216
        assertEquals(99_999_999, price(33_333_333, 3));
    }

    @Test
    void neverChargesMoreThanAPurseCanHold() {
        assertEquals(Integer.MAX_VALUE, price(2_000_000_000, 100));
    }
}
