package server.life.simulation;

import client.status.MonsterStatus;
import client.status.MonsterStatusEffect;
import org.junit.jupiter.api.Test;
import server.life.Monster;
import server.life.MonsterStats;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MobStatusStatsTest {
    private static Monster mob(MonsterStatus status, int value) {
        Monster monster = mock(Monster.class);
        when(monster.getWdef()).thenReturn(300);
        when(monster.getAccuracy()).thenReturn(200);
        if (status != null) {
            MonsterStatusEffect effect = mock(MonsterStatusEffect.class);
            when(effect.getStati()).thenReturn(Map.of(status, value));
            when(monster.getStati(status)).thenReturn(effect);
        }
        return monster;
    }

    @Test
    void withoutAStatusNothingChanges() {
        Monster monster = mob(null, 0);
        assertEquals(500, MobStatusStats.weaponAttack(monster, 500));
        assertEquals(300, MobStatusStats.weaponDefense(monster));
        assertEquals(200, MobStatusStats.accuracy(monster));
        assertEquals(1.0, MobStatusStats.speedFactor(monster), 1e-9);
    }

    @Test
    void threatenTakesItsPointsOffWeaponAttackAndDefence() {
        assertEquals(480, MobStatusStats.weaponAttack(mob(MonsterStatus.WATK, -20), 500));
        assertEquals(0, MobStatusStats.weaponAttack(mob(MonsterStatus.WATK, -20), 12), "never below zero");
        assertEquals(280, MobStatusStats.weaponDefense(mob(MonsterStatus.WDEF, -20)));
    }

    @Test
    void tauntsRaisedDefenceIsNotApplied() {
        assertEquals(300, MobStatusStats.weaponDefense(mob(MonsterStatus.WDEF, 40)));
    }

    @Test
    void blindTakesItsPercentageOffAccuracy() {
        assertEquals(140, MobStatusStats.accuracy(mob(MonsterStatus.ACC, 30)));
    }

    @Test
    void slowTakesItsPointsOffTheMobsSpeed() {
        Monster slowed = mob(MonsterStatus.SPEED, -40);
        assertEquals(0.6, MobStatusStats.speedFactor(slowed), 1e-9, "base speed 100");
        MonsterStats stats = mock(MonsterStats.class);
        when(stats.getRawSpeed()).thenReturn(-50);
        when(slowed.getStats()).thenReturn(stats);
        assertEquals(0.2, MobStatusStats.speedFactor(slowed), 1e-9, "a mob at speed 50 keeps 10 of it");
        when(stats.getRawSpeed()).thenReturn(-70);
        assertEquals(0.1, MobStatusStats.speedFactor(slowed), 1e-9, "never under a tenth");
    }
}
