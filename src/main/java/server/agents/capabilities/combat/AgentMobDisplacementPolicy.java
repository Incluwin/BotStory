package server.agents.capabilities.combat;

import client.Character;
import client.Skill;
import client.SkillFactory;
import constants.skills.Aran;
import constants.skills.Bowmaster;
import constants.skills.Brawler;
import constants.skills.Buccaneer;
import constants.skills.Crossbowman;
import constants.skills.DarkKnight;
import constants.skills.Hero;
import constants.skills.Hunter;
import constants.skills.Marksman;
import constants.skills.Paladin;
import constants.skills.ThunderBreaker;
import constants.skills.WindArcher;
import server.StatEffect;

import java.util.Set;

/**
 * Where a monster ends up when a skill that moves monsters hits it. A player's client does this itself and
 * reports the monster's new position; a headless Agent has no client, so the server has to. The distances were
 * measured in the client on 2026-12-06 (tools/balance/SERVER_FACTS.md): what a dash hits lands on one spot beyond
 * the dash's end wherever it stood, so a dash gathers; Assaulter moves only the character.
 */
public final class AgentMobDisplacementPolicy {
    /** Rush, Corkscrew Blow, Final Charge: the monster lands this far beyond where the dash ends (measured 180-240). */
    static final int DASH_THROW_BEYOND_END_PX = 200;
    /** Backspin Blow: the monster lands this far behind where the caster started (measured 140-240). */
    static final int BACKSPIN_THROW_PX = 190;
    /** Dragon's Breath: thrown to this distance from the caster (measured 380-390). */
    static final int DRAGONS_BREATH_LAND_PX = 390;
    /** Power Knock-Back: pushed this far (measured 100-130), on the skill's own chance. */
    static final int POWER_KNOCKBACK_PUSH_PX = 125;
    /** Monster Magnet: the monsters land together this far past the caster (measured about 80). */
    static final int MAGNET_PAST_CASTER_PX = 80;
    /** Snatch: pulled to just in front of the caster. */
    static final int SNATCH_FRONT_PX = 40;

    private static final Set<Integer> THROWING_DASHES = Set.of(Hero.RUSH, Paladin.RUSH, DarkKnight.RUSH,
            Brawler.CORKSCREW_BLOW, ThunderBreaker.CORKSCREW_BLOW, Aran.FINAL_CHARGE);
    private static final Set<Integer> DRAGONS_BREATH = Set.of(Bowmaster.DRAGONS_BREATH, Marksman.DRAGONS_BREATH);
    private static final Set<Integer> POWER_KNOCKBACK = Set.of(Hunter.POWER_KNOCKBACK, Crossbowman.POWER_KNOCKBACK);

    private AgentMobDisplacementPolicy() {
    }

    /** True for a skill that moves a monster without having to damage it. */
    public static boolean movesWithoutDamage(int skillId) {
        return AgentCombatSkillClassifier.isMonsterMagnet(skillId);
    }

    /**
     * @param originX   where the caster stood when it cast
     * @param towardMob -1 or 1: the side of the caster the monster is on
     * @param facing    -1 or 1: the way the caster faced. A dash, a push and Snatch go by this, not by the side the
     *                  monster is on: a wide monster hit by a Rush can stand slightly behind the caster, and it
     *                  is still thrown forward (seen live 2026-12-06: thrown 440 px backwards before this)
     * @param roll      0..1, for skills that only push on a chance
     * @return the x the monster lands on, or null when the skill moves nothing
     */
    public static Integer landingX(Character caster, int skillId, int originX, int towardMob, int facing, int monsterX,
                                   double roll) {
        Skill skill = skillId <= 0 || caster == null ? null : SkillFactory.getSkill(skillId);
        int level = skill == null ? 0 : caster.getSkillLevel(skill);
        return level <= 0 ? null : landingX(skillId, skill.getEffect(level), originX, towardMob, facing, monsterX, roll);
    }

    static Integer landingX(int skillId, StatEffect effect, int originX, int towardMob, int facing, int monsterX,
                            double roll) {
        if (facing == 0) {
            facing = towardMob;
        }
        if (effect == null || facing == 0) {
            return null;
        }
        if (THROWING_DASHES.contains(skillId)) {
            int dash = AgentCombatDashPolicy.dashDistancePx(skillId, effect);
            return dash <= 0 ? null : originX + facing * (dash + DASH_THROW_BEYOND_END_PX);
        }
        if (skillId == Brawler.BACK_SPIN_BLOW) {
            return originX - facing * BACKSPIN_THROW_PX;   // thrown behind the caster
        }
        if (DRAGONS_BREATH.contains(skillId)) {
            return originX + facing * DRAGONS_BREATH_LAND_PX;
        }
        if (POWER_KNOCKBACK.contains(skillId)) {
            return roll < effect.getProp() ? monsterX + facing * POWER_KNOCKBACK_PUSH_PX : null;
        }
        if (skillId == WindArcher.STORM_BREAK) {
            return roll < effect.getProp() ? monsterX + facing * Math.max(0, effect.getX()) : null;
        }
        if (AgentCombatSkillClassifier.isMonsterMagnet(skillId)) {
            return towardMob == 0 ? null : originX - towardMob * MAGNET_PAST_CASTER_PX;
        }
        if (skillId == Buccaneer.SNATCH) {
            return originX + facing * SNATCH_FRONT_PX;
        }
        return null;
    }
}
