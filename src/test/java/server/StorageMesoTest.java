package server;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CountDownLatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StorageMesoTest {
    private static Storage storage(int meso) {
        return Storage.fromPersistenceSnapshot(new Storage.PersistenceSnapshot(1, (byte) 4, meso, List.of()));
    }

    @Test
    void aDepositTakesWhatFits() {
        Storage storage = storage(Integer.MAX_VALUE - 120);

        assertEquals(120, storage.depositMeso(3_120L));
        assertEquals(Integer.MAX_VALUE, storage.getMeso());
        assertEquals(0, storage.depositMeso(1L));
    }

    @Test
    void aChangeThatDoesNotFitChangesNothing() {
        Storage storage = storage(100);

        assertFalse(storage.addMeso(-101));
        assertFalse(storage.addMeso(Integer.MAX_VALUE));
        assertEquals(100, storage.getMeso());
        assertTrue(storage.addMeso(-100));
        assertEquals(0, storage.getMeso());
    }

    @Test
    void aCompanionBankingWhileItsOwnerWithdrawsLosesAndCopiesNothing() throws InterruptedException {
        int rounds = 50_000;
        Storage storage = storage(rounds);
        CountDownLatch start = new CountDownLatch(1);
        Thread owner = new Thread(() -> {
            await(start);
            for (int i = 0; i < rounds; i++) {
                storage.addMeso(-1);
            }
        });
        Thread companion = new Thread(() -> {
            await(start);
            for (int i = 0; i < rounds; i++) {
                storage.depositMeso(1);
            }
        });
        owner.start();
        companion.start();
        start.countDown();
        owner.join();
        companion.join();

        assertEquals(rounds, storage.getMeso());
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
