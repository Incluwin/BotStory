package server.maps;

import config.YamlConfig;
import constants.id.MapId;

import java.util.concurrent.TimeUnit;

/** Resolves server-wide and Maple Island spawn-delay overrides. */
public final class SpawnTimeOverridePolicy {
    private static final int ELLIN_PQ_FIRST_MAP = 930_000_000;
    private static final int ELLIN_PQ_LAST_MAP = 930_000_800;
    private static final int ORBIS_PQ_FIRST_MAP = 920_010_000;
    private static final int ORBIS_PQ_LAST_MAP = 920_011_300;
    private static final int SHARENIAN_FIRST_MAP = 990_000_000;
    private static final int SHARENIAN_LAST_MAP = 990_001_101;

    private SpawnTimeOverridePolicy() {
    }

    public static int mobRespawnSeconds(int mapId, int sourceSeconds) {
        if (sourceSeconds < 0) {
            return sourceSeconds;
        }
        return overrideSeconds(
                mapId,
                sourceSeconds,
                YamlConfig.config.server.MOB_RESPAWN_TIME_OVERRIDE_SECONDS,
                YamlConfig.config.server.MAPLE_ISLAND_MOB_RESPAWN_TIME_OVERRIDE_SECONDS);
    }

    public static int reactorRespawnMilliseconds(int mapId, int sourceMilliseconds) {
        if (sourceMilliseconds < 0) {
            return sourceMilliseconds;
        }
        // EPQ uses authored zero-delay reactors as persistent stage state: the
        // four-step spine, one-shot randomized boxes, and the boss altar. Applying
        // the global override resets those mechanics and makes the instance loop.
        if (mapId >= ELLIN_PQ_FIRST_MAP && mapId <= ELLIN_PQ_LAST_MAP
                && sourceMilliseconds == 0) {
            return 0;
        }
        // OPQ likewise: a statue scar that has taken its piece must keep it. With the override each scar was
        // emptied ten seconds after its piece, so the six never stood together and the statue could not be
        // restored, by players or Agents (2026-11-29).
        if (mapId >= ORBIS_PQ_FIRST_MAP && mapId <= ORBIS_PQ_LAST_MAP
                && sourceMilliseconds == 0) {
            return 0;
        }
        // Sharenian (guild quest) too: its gate portals let a player through only while the gate reactor stands open
        // (kinggate, metalgate, stonegate, statuegate, watergate, secretgate1-3: reactorTime 0, state 1 in the portal
        // scripts). Found by reading the map data and scripts on 2026-12-04; not seen in a run.
        if (mapId >= SHARENIAN_FIRST_MAP && mapId <= SHARENIAN_LAST_MAP
                && sourceMilliseconds == 0) {
            return 0;
        }
        int seconds = overrideSeconds(
                mapId,
                -1,
                YamlConfig.config.server.REACTOR_RESPAWN_TIME_OVERRIDE_SECONDS,
                YamlConfig.config.server.MAPLE_ISLAND_REACTOR_RESPAWN_TIME_OVERRIDE_SECONDS);
        if (seconds <= 0) {
            return sourceMilliseconds;
        }
        return (int) Math.min(Integer.MAX_VALUE, TimeUnit.SECONDS.toMillis(seconds));
    }

    static int overrideSeconds(int mapId,
                               int sourceSeconds,
                               int genericOverrideSeconds,
                               int mapleIslandOverrideSeconds) {
        int configured = MapId.isMapleIsland(mapId)
                ? mapleIslandOverrideSeconds
                : genericOverrideSeconds;
        return configured > 0 ? configured : sourceSeconds;
    }
}
