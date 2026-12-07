package server.life.simulation;

import client.status.MonsterStatus;
import client.status.MonsterStatusEffect;
import server.agents.capabilities.mobcontrol.AgentMobPhysicsConfig;
import server.life.Monster;

/**
 * A monster's stats as its statuses leave them, for the combat the server itself resolves (an Agent's damage, a
 * monster's touch on an Agent, the monster's walk). A player's client applies these in its own maths; the server
 * set and broadcast them but never read them (SERVER_FACTS, 2026-12-06).
 *
 * Values follow the skill data: Threaten and Disorder take flat points off weapon attack and defence (negative
 * values); Blind takes a percentage off accuracy (positive value); Slow and Hamstring take points off speed.
 * A positive attack or defence value (Taunt raises defence) is left alone here.
 */
public final class MobStatusStats {
    private MobStatusStats() {
    }

    /** The weapon attack a touch is rolled from. */
    public static int weaponAttack(Monster monster, int base) {
        int value = value(monster, MonsterStatus.WATK);
        return value < 0 ? Math.max(0, base + value) : base;
    }

    /** The weapon defence an Agent's hit is reduced by. */
    public static int weaponDefense(Monster monster) {
        int base = monster.getWdef();
        int value = value(monster, MonsterStatus.WDEF);
        return value < 0 ? Math.max(0, base + value) : base;
    }

    /** The accuracy the monster's touch lands with. */
    public static int accuracy(Monster monster) {
        int base = monster.getAccuracy();
        int value = value(monster, MonsterStatus.ACC);
        if (value > 0) {
            return (int) Math.round(base * (1.0 - Math.min(100, value) / 100.0));
        }
        return value < 0 ? Math.max(0, base + value) : base;
    }

    /** The share of its walking and flying speed the monster keeps (1.0 = unslowed, never under a tenth). */
    public static double speedFactor(Monster monster) {
        int value = value(monster, MonsterStatus.SPEED);
        if (value >= 0) {
            return 1.0;
        }
        int raw = monster.getStats() == null ? 0 : monster.getStats().getRawSpeed();
        double base = Math.max(10.0, 100.0 + raw);
        return Math.max(0.1, (base + value) / base);
    }

    private static int value(Monster monster, MonsterStatus status) {
        if (!AgentMobPhysicsConfig.STATUS_STATS_ENABLED || monster == null) {
            return 0;
        }
        MonsterStatusEffect effect = monster.getStati(status);
        if (effect == null || effect.getStati() == null) {
            return 0;
        }
        Integer value = effect.getStati().get(status);
        return value == null ? 0 : value;
    }
}
