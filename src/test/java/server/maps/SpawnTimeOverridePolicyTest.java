package server.maps;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SpawnTimeOverridePolicyTest {
    @Test
    void mapleIslandUsesItsOverride() {
        assertEquals(5, SpawnTimeOverridePolicy.overrideSeconds(1_010_100, 30, 10, 5));
    }

    @Test
    void otherMapsUseGenericOverride() {
        assertEquals(10, SpawnTimeOverridePolicy.overrideSeconds(100_000_000, 30, 10, 5));
    }

    @Test
    void zeroOverridePreservesSourceDelay() {
        assertEquals(30, SpawnTimeOverridePolicy.overrideSeconds(100_000_000, 30, 0, 5));
        assertEquals(30, SpawnTimeOverridePolicy.overrideSeconds(1_010_100, 30, 10, 0));
    }

    @Test
    void oneShotMobDelayIsNeverOverridden() {
        assertEquals(-1, SpawnTimeOverridePolicy.mobRespawnSeconds(1_010_100, -1));
    }

    @Test
    void oneShotReactorDelayIsNeverOverridden() {
        assertEquals(-1_000,
                SpawnTimeOverridePolicy.reactorRespawnMilliseconds(922_010_200, -1_000));
    }

    @Test
    void ellinPqPreservesPersistentZeroDelayReactors() {
        assertEquals(0,
                SpawnTimeOverridePolicy.reactorRespawnMilliseconds(930_000_200, 0));
        assertEquals(0,
                SpawnTimeOverridePolicy.reactorRespawnMilliseconds(930_000_500, 0));
        assertEquals(0,
                SpawnTimeOverridePolicy.reactorRespawnMilliseconds(930_000_600, 0));
    }

    @Test
    void orbisPqPreservesPersistentZeroDelayReactors() {
        // 2026-11-29 headless: each statue scar (2008000-2008005, reactorTime 0) took its piece and was reset to
        // empty ten seconds later, so the six never stood together and Eak never restored the statue.
        assertEquals(0,
                SpawnTimeOverridePolicy.reactorRespawnMilliseconds(920_010_100, 0)); // the scars and Minerva
        assertEquals(0,
                SpawnTimeOverridePolicy.reactorRespawnMilliseconds(920_010_700, 0)); // the way up's piece box
        assertEquals(0,
                SpawnTimeOverridePolicy.reactorRespawnMilliseconds(920_011_300, 0));
    }

    @Test
    void sharenianPreservesItsGateReactors() {
        // 2026-12-04 map-data scan: the guild quest's gates are reactorTime 0 and their portals read state 1.
        assertEquals(0, SpawnTimeOverridePolicy.reactorRespawnMilliseconds(990_000_400, 0)); // stonegate
        assertEquals(0, SpawnTimeOverridePolicy.reactorRespawnMilliseconds(990_000_800, 0)); // kinggate
        assertEquals(0, SpawnTimeOverridePolicy.reactorRespawnMilliseconds(990_001_101, 0));
    }
}
