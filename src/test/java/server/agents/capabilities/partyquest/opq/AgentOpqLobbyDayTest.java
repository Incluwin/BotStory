package server.agents.capabilities.partyquest.opq;

import client.BuffStat;
import client.Character;
import client.SkillFactory;
import constants.skills.Bandit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import server.agents.capabilities.combat.AgentCombatBuffRuntime;

import javax.script.ScriptEngine;
import javax.script.ScriptEngineManager;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

/** 2026-11-25 (user, "fix both"): the all-Agent OPQ's lobby day, its leader by day and its Tuesday Haste. */
class AgentOpqLobbyDayTest {
    private final MockedStatic<SkillFactory> skills = mockStatic(SkillFactory.class); // Haste speed falls back to Skill.wz's 2 a level
    private final TimeZone zone = TimeZone.getDefault();

    @AfterEach
    void tearDown() {
        skills.close();
        TimeZone.setDefault(zone);
        AgentOpqLobbyDay.clock = System::currentTimeMillis;
    }

    @Test
    void theDayIsTheScriptsDayEitherSideOfMidnightInTheServersZone() throws Exception {
        for (String id : List.of("GMT", "America/New_York")) {
            TimeZone.setDefault(TimeZone.getTimeZone(id));
            ZoneId zoneId = ZoneId.of(id);
            long beforeMidnight = ZonedDateTime.of(2026, 11, 24, 23, 59, 59, 500_000_000, zoneId).toInstant().toEpochMilli();
            long afterMidnight = beforeMidnight + 1_000L;
            ScriptEngine engine = new ScriptEngineManager().getEngineByName("graal.js");
            for (long ms : new long[]{beforeMidnight, afterMidnight}) {
                int script = ((Number) engine.eval("new Date(" + ms + ").getDay()")).intValue() + 1;
                assertEquals(script, AgentOpqLobbyDay.dayOf(ms), id + " at " + ms);
            }
            assertEquals(Calendar.TUESDAY, AgentOpqLobbyDay.dayOf(beforeMidnight), id);
            assertEquals(Calendar.WEDNESDAY, AgentOpqLobbyDay.dayOf(afterMidnight), id);
        }
    }

    @Test
    void eachDaysBoxTakesItsOwnMovement() {
        Character base = agent(1, 100, 100, 0);
        Character shoes = agent(2, 100, 120, 0);
        Character haste = agent(3, 100, 120, 20);
        Character fast = agent(4, 140, 123, 0);
        for (int day = Calendar.SUNDAY; day <= Calendar.SATURDAY; day++) {
            boolean anyDay = day != Calendar.SUNDAY && day != Calendar.TUESDAY && day != Calendar.WEDNESDAY;
            assertEquals(anyDay, AgentOpqLobbyDay.reachesBox(base, day), "base, day " + day);
        }
        assertTrue(AgentOpqLobbyDay.reachesBox(shoes, Calendar.SUNDAY));
        assertFalse(AgentOpqLobbyDay.reachesBox(shoes, Calendar.TUESDAY), "jump shoes are no speed");
        assertTrue(AgentOpqLobbyDay.reachesBox(haste, Calendar.TUESDAY), "Haste 20: speed 100 + 40");
        for (Character any : List.of(base, shoes, haste, fast)) {
            assertFalse(AgentOpqLobbyDay.reachesBox(any, Calendar.WEDNESDAY));
        }
    }

    @Test
    void onWednesdayTheLobbyIsRefusedAndOnOtherDaysNot() {
        for (int day = Calendar.SUNDAY; day <= Calendar.SATURDAY; day++) {
            assertEquals(day == Calendar.WEDNESDAY, !AgentOpqLobbyAdmissionRuntime.dayRefusal(day, 0L).isEmpty(),
                    "day " + day);
        }
    }

    @Test
    void anAllAgentPartyOnTuesdayIsLedByItsHasteMember() {
        Character leader = agent(1, 100, 120, 0);
        Character bandit = agent(2, 100, 120, 20);
        AtomicInteger changes = new AtomicInteger();
        assertSame(bandit, AgentOpqLobbyAdmissionRuntime.leaderForHandOff("a", leader, List.of(leader, bandit),
                Calendar.TUESDAY, c -> true, (from, to) -> changes.incrementAndGet() > 0));
        assertEquals(1, changes.get());
    }

    @Test
    void withAHumanInThePartyTheLeaderNeverChanges() {
        Character human = agent(1, 100, 120, 0);
        Character bandit = agent(2, 100, 120, 20);
        AtomicInteger changes = new AtomicInteger();
        assertSame(human, AgentOpqLobbyAdmissionRuntime.leaderForHandOff("b", human, List.of(human, bandit),
                Calendar.TUESDAY, c -> c != human, (from, to) -> changes.incrementAndGet() > 0));
        assertEquals(0, changes.get(), "the party enters as it is");
    }

    @Test
    void anAllAgentPartyWithNobodyForTheBoxIsRefused() {
        Character a = agent(1, 100, 120, 0);
        Character b = agent(2, 100, 100, 0);
        AtomicInteger changes = new AtomicInteger();
        assertNull(AgentOpqLobbyAdmissionRuntime.leaderForHandOff("c", a, List.of(a, b), Calendar.TUESDAY,
                c -> true, (from, to) -> changes.incrementAndGet() > 0));
        assertEquals(0, changes.get());
        assertNull(AgentOpqLobbyAdmissionRuntime.leaderForHandOff("d", a, List.of(a, agent(3, 100, 120, 20)),
                Calendar.TUESDAY, c -> true, (from, to) -> false), "a lead change that fails refuses too");
    }

    @Test
    void onAnOrdinaryDayTheLeaderStays() {
        Character a = agent(1, 100, 100, 0);
        AtomicInteger changes = new AtomicInteger();
        assertSame(a, AgentOpqLobbyAdmissionRuntime.leaderForHandOff("e", a, List.of(a, agent(2, 100, 120, 20)),
                Calendar.THURSDAY, c -> true, (from, to) -> changes.incrementAndGet() > 0));
        assertEquals(0, changes.get());
    }

    @Test
    void aStockTuesdayRunnerInJumpShoesCastsItsHasteForTheBox() {
        assertEquals(1, tuesdayLobbyCasts(false));
    }

    @Test
    void aHumanLedTuesdayRunnerInJumpShoesCastsItsHasteForTheBoxToo() {
        // 2026-11-26 (user approved): the human-led Tuesday lobby, same rule as the stock one.
        assertEquals(1, tuesdayLobbyCasts(true));
    }

    @Test
    void aHumanLedTuesdayLobbyGoesToTheCompanionThatReachesTheBox() {
        // Read from code 2026-11-25: the conductor seated Tuesday's lobby by the lounge's jump-only climber rule, so a
        // companion in jump shoes without Haste (first by id) took it and could not reach the box. Pel has Haste.
        AgentOpqLobbyDay.clock = () -> ZonedDateTime.of(2026, 11, 24, 12, 0, 0, 0, ZoneId.systemDefault())
                .toInstant().toEpochMilli();
        try (OpqRunFixture run = new OpqRunFixture()) {
            Character lead = run.human(1, "Crewfriend");
            Character shoes = run.companion(2, "Vex");
            Character pel = run.companion(3, "Pel");
            Character base = run.companion(4, "Kes");
            Character hal = run.companion(5, "Hal");
            Character ivy = run.companion(6, "Ivy");
            AgentOpqSession session = run.session(AgentOpqSession.Mode.HUMAN_ASSISTED, true,
                    AgentOpqSession.Phase.SPLIT_ROOMS, lead, shoes, pel, base, hal, ivy);
            for (Character c : List.of(shoes, pel, base, hal, ivy)) {
                when(c.getTotalMoveSpeedStat()).thenReturn(100);
                when(c.getTotalJumpStat()).thenReturn(100);
                when(c.getBuffedValue(BuffStat.JUMP)).thenReturn(null);
                when(c.getBuffedValue(BuffStat.SPEED)).thenReturn(null);
            }
            when(shoes.getTotalJumpStat()).thenReturn(120);
            when(ivy.getTotalJumpStat()).thenReturn(120);
            when(pel.getSkillLevel(Bandit.HASTE)).thenReturn(20);

            AgentOpqConductor.assignRooms(session, lead, 3_000L);

            assertEquals(AgentOpqDefinition.Room.LOBBY, session.member(pel.getId()).assignedRoom());
            assertFalse(session.member(shoes.getId()).assignedRoom() == AgentOpqDefinition.Room.LOBBY);
        }
    }

    /** One lobby pass of a jump-shoed Bandit (jump 120, Haste 20, speed 100) on a Tuesday; the Haste casts it made. */
    private int tuesdayLobbyCasts(boolean humanLed) {
        AgentOpqLobbyDay.clock = () -> ZonedDateTime.of(2026, 11, 24, 12, 0, 0, 0, ZoneId.systemDefault())
                .toInstant().toEpochMilli();
        assertEquals(Calendar.TUESDAY, AgentOpqLobbyDay.today());
        try (OpqRunFixture run = new OpqRunFixture();
             MockedStatic<AgentCombatBuffRuntime> buffs = mockStatic(AgentCombatBuffRuntime.class)) {
            AtomicInteger casts = new AtomicInteger();
            buffs.when(() -> AgentCombatBuffRuntime.tryCastExplicitUtilityBuff(any(), any(), anyInt()))
                    .thenAnswer(invocation -> casts.incrementAndGet() > 0);
            Character lead = humanLed ? run.human(1, "Crewfriend") : run.companion(1, "Lead");
            Character runner = run.companion(2, "Vex");
            AgentOpqSession session = run.session(
                    humanLed ? AgentOpqSession.Mode.HUMAN_ASSISTED : AgentOpqSession.Mode.AUTONOMOUS, humanLed,
                    AgentOpqSession.Phase.SPLIT_ROOMS, lead, runner, run.companion(3, "Kes"),
                    run.companion(4, "Pel"), run.companion(5, "Hal"), run.companion(6, "Ivy"));
            when(run.map.getItems()).thenReturn(List.of());
            when(runner.getMapId()).thenReturn(AgentOpqDefinition.LOBBY_MAP);
            when(runner.getPosition()).thenReturn(new java.awt.Point(-112, -321));
            when(runner.getTotalJumpStat()).thenReturn(120);
            when(runner.getTotalMoveSpeedStat()).thenReturn(100);
            when(runner.getSkillLevel(Bandit.HASTE)).thenReturn(20);
            when(runner.getBuffedValue(BuffStat.JUMP)).thenReturn(null);
            when(runner.getBuffedValue(BuffStat.SPEED)).thenReturn(null);
            session.member(runner.getId()).assign(AgentOpqMemberState.Role.LOBBY_RUNNER, AgentOpqDefinition.Room.LOBBY, 0);
            AgentOpqCoordinator.tickMember(session, run.entries.get(runner.getId()), runner, 3_500L);
            return casts.get();
        }
    }

    private static Character agent(int id, int speed, int jump, int hasteLevel) {
        Character c = mock(Character.class);
        when(c.getId()).thenReturn(id);
        when(c.getName()).thenReturn("A" + id);
        when(c.getTotalMoveSpeedStat()).thenReturn(speed);
        when(c.getTotalJumpStat()).thenReturn(jump);
        when(c.getSkillLevel(Bandit.HASTE)).thenReturn(hasteLevel);
        when(c.getBuffedValue(BuffStat.JUMP)).thenReturn(null);
        when(c.getBuffedValue(BuffStat.SPEED)).thenReturn(null);
        return c;
    }
}
