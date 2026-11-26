package server.agents.capabilities.partyquest.opq;

import client.BuffStat;
import client.Character;
import client.SkillFactory;
import constants.skills.Assassin;
import constants.skills.Bandit;
import constants.skills.NightWalker;
import server.agents.capabilities.partyquest.AgentPartyQuestHaste;

import java.util.GregorianCalendar;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * The lobby's day and who reaches its LP box, for all-Agent runs. OrbisPQ.js picks the box with
 * {@code new Date().getDay()}, which reads the JVM's default time zone (server.TIMEZONE, GMT on this server); this reads
 * the same clock, so a refusal and the box never disagree (AgentOpqLobbyDayTest pins it at a midnight).
 *
 * 2026-11-24 (offline route checks, Map.wz 920010400, from the lobby's door): Sunday's box takes jump 115 or more,
 * Tuesday's a speed of 130 or more (Haste), Wednesday's no movement at all; the other days any.
 */
final class AgentOpqLobbyDay {
    /** Tuesday's box: the lowest speed the route checks reached it at, jump 100. */
    static final int TUESDAY_SPEED = 130;
    private static final int[] HASTE_SKILL_IDS = {Assassin.HASTE, Bandit.HASTE, NightWalker.HASTE};

    /** The wall clock; a test sets a fixed one. */
    static LongSupplier clock = System::currentTimeMillis;

    private AgentOpqLobbyDay() { }

    static int today() {
        return dayOf(clock.getAsLong());
    }

    /** Calendar.DAY_OF_WEEK of {@code epochMs} in the JVM's default zone (= Date.getDay() + 1 in the script). */
    static int dayOf(long epochMs) {
        GregorianCalendar calendar = new GregorianCalendar();
        calendar.setTimeInMillis(epochMs);
        return calendar.get(GregorianCalendar.DAY_OF_WEEK);
    }

    /** Whether {@code agent}, with its Haste where it has one, reaches the LP box of {@code day}. */
    static boolean reachesBox(Character agent, int day) {
        if (agent == null) return false;
        return switch (day) {
            case GregorianCalendar.WEDNESDAY -> false;
            case GregorianCalendar.TUESDAY -> speedWithHaste(agent) >= TUESDAY_SPEED;
            case GregorianCalendar.SUNDAY -> AgentPartyQuestHaste.jumpWithHaste(agent) >= AgentOpqCoordinator.LOUNGE_JUMP;
            default -> true;
        };
    }

    /** {@code leader} when it reaches the day's box, else the first member that does; null when none does. */
    static Character leaderFor(Character leader, List<Character> members, int day) {
        if (reachesBox(leader, day)) return leader;
        return members.stream().filter(member -> reachesBox(member, day)).findFirst().orElse(null);
    }

    /** Whether its Haste must go on for Tuesday's box: its speed is short and its Haste would add more than it has. */
    static boolean needsHasteSpeed(Character agent) {
        return agent.getTotalMoveSpeedStat() < TUESDAY_SPEED && hasteSpeed(agent) > speedBuff(agent);
    }

    static int speedWithHaste(Character agent) {
        int buff = speedBuff(agent);
        return agent.getTotalMoveSpeedStat() - buff + Math.max(buff, hasteSpeed(agent));
    }

    /** The speed its best Haste adds (Skill.wz statups; 0 without Haste). */
    static int hasteSpeed(Character agent) {
        int best = 0;
        for (int skillId : HASTE_SKILL_IDS) {
            int level = agent.getSkillLevel(skillId);
            if (level <= 0) continue;
            int speed = 0;
            try {
                for (var statup : SkillFactory.getSkill(skillId).getEffect(level).getStatups()) {
                    if (statup.getLeft() == BuffStat.SPEED) speed = statup.getRight();
                }
            } catch (RuntimeException | LinkageError unreadable) {
                speed = 2 * level; // Skill.wz 4101004/4201003: two speed a level below 20 (45 at 20)
            }
            best = Math.max(best, speed);
        }
        return best;
    }

    private static int speedBuff(Character agent) {
        Integer buff = agent.getBuffedValue(BuffStat.SPEED);
        return buff == null ? 0 : buff;
    }
}
