package server.agents.capabilities.partyquest.opq;

import client.BuffStat;
import client.Character;
import client.SkillFactory;
import constants.skills.Bandit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import server.agents.capabilities.movement.AgentMovementProfile;
import server.agents.capabilities.navigation.AgentNavigationGraph;
import server.agents.capabilities.navigation.AgentNavigationGraphService;
import server.agents.capabilities.navigation.AgentNavigationMapLoader;
import server.agents.capabilities.partyquest.AgentPartyQuestHaste;
import server.maps.MapItem;
import server.maps.MapleMap;
import server.maps.Reactor;

import java.awt.Point;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 2026-11-24, two headless runs on a (GMT) Tuesday: the stock six-Agent layout sends its leader for the day's LP box
 * whatever its movement, and gives it no other room until the lobby is done. Both leaders stood at the lobby's door
 * (-112,-321) until the no-progress timeout. Characterizes today's behaviour, limits included.
 */
class AgentOpqStockLayoutTest {
    private static final Point LOBBY_DOOR = new Point(-112, -321);
    /** Sunday..Saturday: 2002004-2002010. */
    private static final int[] BOX_X = {-838, -1_717, -3_055, -357, -2_615, -1_285, -2_176};

    private final OpqRunFixture run = new OpqRunFixture();
    private final MockedStatic<SkillFactory> skills = mockStatic(SkillFactory.class);
    private final Character lead = run.companion(1, "Lead");
    private final Character mira = run.companion(2, "Mira");
    private final Character kes = run.companion(3, "Kes");
    private final Character pel = run.companion(4, "Pel");
    private final Character hal = run.companion(5, "Hal");
    private final Character ivy = run.companion(6, "Ivy");

    @BeforeAll
    static void wz() {
        System.setProperty("wz-path", Path.of("wz").toAbsolutePath().toString());
    }

    @AfterEach
    void tearDown() {
        skills.close();
        run.close();
    }

    @Test
    void whichMovementReachesEachDaysBoxFromTheLobbysDoor() {
        int[][] profiles = {{100, 100}, {100, 115}, {100, 123}, {138, 100}, {138, 119}, {140, 123}};
        for (int[] profile : profiles) {
            AgentNavigationGraph graph = graph(profile[0], profile[1]);
            for (int day = Calendar.SUNDAY; day <= Calendar.SATURDAY; day++) {
                boolean expected = switch (day) {
                    case Calendar.SUNDAY -> profile[1] >= 115;   // jump
                    case Calendar.TUESDAY -> profile[0] >= 138;  // speed; 100/123 does not do
                    case Calendar.WEDNESDAY -> false;
                    default -> true;
                };
                assertEquals(expected, reachesBox(graph, day), "day " + day + " at " + profile[0] + "/" + profile[1]);
            }
        }
    }

    @Test
    void tuesdaysBoxTakesSpeedBetween128And130() {
        assertFalse(reachesBox(graph(128, 100), Calendar.TUESDAY));
        assertTrue(reachesBox(graph(130, 100), Calendar.TUESDAY));
        assertTrue(reachesBox(graph(128, 123), Calendar.TUESDAY), "a high jump lowers the threshold a little");
    }

    @Test
    void jumpShoesPassTheClimberAndHasteRulesButDoNotReachTuesdaysBox() {
        // The rule reads jump only (LOUNGE_JUMP): a Bandit with jump shoes counts as Tuesday's climber and never casts
        // the Haste whose speed the box needs. Human-led runs seat the lobby by the same rule.
        when(pel.getTotalJumpStat()).thenReturn(120);
        when(pel.getSkillLevel(Bandit.HASTE)).thenReturn(20);
        when(pel.getBuffedValue(BuffStat.JUMP)).thenReturn(null);

        assertTrue(AgentOpqCoordinator.lobbyWantsClimber(Calendar.TUESDAY));
        assertTrue(AgentOpqCoordinator.climbsLounge(pel.getId()));
        assertFalse(AgentPartyQuestHaste.needsHaste(pel, AgentOpqCoordinator.LOUNGE_JUMP));
        assertFalse(reachesBox(graph(100, 120), Calendar.TUESDAY));
        assertTrue(reachesBox(graph(140, 120), Calendar.TUESDAY));
    }

    @Test
    void theLeaderIsGivenTheLobbyWhateverItsMovement() {
        when(lead.getTotalJumpStat()).thenReturn(100);
        AgentOpqSession session = pastSealed();
        AgentOpqCoordinator.tickSession(session, 3_000L);
        assertEquals(AgentOpqMemberState.Role.LOBBY_RUNNER, session.member(lead.getId()).role());
    }

    @Test
    void withFortyFragmentsALoungeRunnerStandsUntilTheLeaderComes() {
        tickPel(10, 30);
        verify(run.actions, never()).navigate(any(), any(), anyBoolean());
    }

    @Test
    void belowFortyTheSameRunnerGoesForItsSubroom() {
        tickPel(10, 29);
        verify(run.actions, atLeastOnce()).navigate(any(), any(), anyBoolean());
    }

    private void tickPel(int pelHeld, int ivyHeld) {
        AgentOpqSession session = loungeHolding(pelHeld, ivyHeld);
        when(run.actions.portalPosition(any(), org.mockito.ArgumentMatchers.anyInt()))
                .thenReturn(new Point(-42, -1_266));
        AgentOpqCoordinator.tickSession(session, 3_000L);
        AgentOpqCoordinator.tickMember(session, run.entries.get(pel.getId()), pel, 3_500L);
    }

    @Test
    void theLeaderKeepsClimbingTheWayUpWhenTheWalkwayFills() {
        // 2026-11-25 (A3T): the walkway's thirtieth fragment came while the leader climbed the way up. Re-picked for the
        // walkway, a member inside another unfinished room neither works it nor leaves it: it stood 7 minutes and the
        // run timed out. The leader now keeps the call it is on until that room is COMPLETE.
        AgentOpqSession session = leaderClimbingTheWayUp(30);
        assertEquals(AgentOpqDefinition.Room.ON_WAY_UP, session.member(lead.getId()).assignedRoom());
        verify(run.actions, atLeastOnce()).navigate(any(), any(), anyBoolean());
    }

    @Test
    void onceTheWayUpIsDoneTheLeaderTakesTheWalkwaysCall() {
        AgentOpqSession session = leaderClimbingTheWayUp(30);
        session.rooms().advance(AgentOpqDefinition.Room.ON_WAY_UP, hal.getId(), AgentOpqRoomLedger.State.COMPLETE, 4_000L);
        AgentOpqCoordinator.tickSession(session, 4_100L);
        assertEquals(AgentOpqDefinition.Room.WALKWAY, session.member(lead.getId()).assignedRoom());
    }

    @Test
    void withTheWalkwayShortTheLeaderKeepsClimbing() {
        AgentOpqSession session = leaderClimbingTheWayUp(29);
        assertEquals(AgentOpqDefinition.Room.ON_WAY_UP, session.member(lead.getId()).assignedRoom());
        verify(run.actions, atLeastOnce()).navigate(any(), any(), anyBoolean());
    }

    private AgentOpqSession leaderClimbingTheWayUp(int walkwayFragments) {
        when(run.map.getItems()).thenReturn(java.util.List.of());
        AgentOpqSession session = pastSealed();
        session.rooms().claim(AgentOpqDefinition.Room.LOBBY, lead.getId(), 2_600L);
        session.rooms().advance(AgentOpqDefinition.Room.LOBBY, lead.getId(), AgentOpqRoomLedger.State.COMPLETE, 2_600L);
        when(lead.getMapId()).thenReturn(AgentOpqDefinition.ON_WAY_UP_MAP);
        when(lead.getPosition()).thenReturn(new Point(96, -3_229));
        when(hal.getMapId()).thenReturn(AgentOpqDefinition.ON_WAY_UP_MAP); // the way-up runner, at the top
        when(hal.getPosition()).thenReturn(new Point(-45, -5_061));
        when(run.actions.portalPosition(any(), org.mockito.ArgumentMatchers.anyInt())).thenReturn(new Point(0, -3_300));
        when(run.actions.npcPosition(lead, AgentOpqDefinition.EAK_NPC)).thenReturn(EAK);
        when(mira.getItemQuantity(AgentOpqDefinition.WALKWAY_FRAGMENT, false)).thenReturn(29);
        AgentOpqCoordinator.tickSession(session, 3_000L); // the way-up runner is at the top: the leader's call
        assertEquals(AgentOpqDefinition.Room.ON_WAY_UP, session.member(lead.getId()).assignedRoom());
        when(mira.getItemQuantity(AgentOpqDefinition.WALKWAY_FRAGMENT, false)).thenReturn(walkwayFragments);
        AgentOpqCoordinator.tickSession(session, 3_200L);
        AgentOpqCoordinator.tickMember(session, run.entries.get(lead.getId()), lead, 3_500L);
        return session;
    }

    // 2026-11-25 headless (B1T, B2U): every other room was done by minute 14, the way up never. Its runner stood at the
    // levers; the leader, who alone both set a pair and went down to Eak, was sent back up the doors as soon as it was
    // below the top, for eleven minutes, and never spoke to him. Now the runner sets the pairs and the leader stays at Eak.

    @Test
    void withTheRunnerAtTheLeversTheLeaderGoesToEakNotThroughTheDoors() {
        AgentOpqSession session = leaderAndRunnerOnTheWayUp(new Point(96, -3_229));
        AgentOpqCoordinator.tickMember(session, run.entries.get(lead.getId()), lead, 3_500L);
        verify(run.actions).navigate(any(), eq(EAK), eq(true));
        verify(run.partyQuest, never()).enterPortal(any(), anyInt());
        verify(run.partyQuest, never()).runNpc(lead, AgentOpqDefinition.EAK_NPC);
    }

    @Test
    void belowTheLongRopeTheLeaderClimbsToEaksPlatformFirst() {
        AgentOpqSession session = leaderAndRunnerOnTheWayUp(new Point(-33, -502));
        AgentOpqCoordinator.tickMember(session, run.entries.get(lead.getId()), lead, 3_500L);
        verify(run.actions).navigate(any(), eq(new Point(-176, -551)), eq(true));
    }

    @Test
    void theLeaderTalksToEakOnlyWhenThePairIsSetAndThenTheNextPairIsWanted() {
        AgentOpqSession session = leaderAndRunnerOnTheWayUp(EAK);
        List<Reactor> levers = new ArrayList<>(levers(true, false, false, false, false));
        when(run.actions.reactors(hal)).thenReturn(levers);
        when(run.partyQuest.runNpc(lead, AgentOpqDefinition.EAK_NPC)).thenReturn(true);

        AgentOpqCoordinator.tickMember(session, run.entries.get(lead.getId()), lead, 3_500L);
        verify(run.partyQuest, never()).runNpc(lead, AgentOpqDefinition.EAK_NPC);
        assertEquals(0, session.wayUpLeverAttempt());

        levers.clear();
        levers.addAll(levers(true, true, false, false, false)); // attempt 0: levers 1 and 2
        AgentOpqCoordinator.tickMember(session, run.entries.get(lead.getId()), lead, 5_000L);
        verify(run.partyQuest).runNpc(lead, AgentOpqDefinition.EAK_NPC);
        assertEquals(1, session.wayUpLeverAttempt(), "he said no: the runner sets levers 1 and 3 next");

        AgentOpqCoordinator.tickMember(session, run.entries.get(lead.getId()), lead, 6_500L);
        verify(run.partyQuest).runNpc(lead, AgentOpqDefinition.EAK_NPC); // not again until that pair stands
    }

    @Test
    void theRunnerAtTheTopSetsTheAttemptsPair() {
        assertEquals(List.of(0, 1), pair(0));
        assertEquals(List.of(0, 2), pair(1));
        assertEquals(List.of(1, 2), pair(4));
        assertEquals(List.of(3, 4), pair(9));
        AgentOpqSession session = leaderAndRunnerOnTheWayUp(EAK);
        List<Reactor> levers = levers(true, false, false, false, false);
        when(run.actions.reactors(hal)).thenReturn(levers);
        AgentOpqCoordinator.tickMember(session, run.entries.get(hal.getId()), hal, 3_500L);
        assertEquals(levers.get(1).getObjectId(), session.member(hal.getId()).committedReactorObjectId(),
                "lever 2 is the one that does not stand as levers 1 and 2 pushed");
    }

    private static final Point EAK = new Point(-217, -1_625);

    private static List<Integer> pair(int attempt) {
        int[] pair = AgentOpqCoordinator.wayUpLeverPair(attempt);
        return List.of(pair[0], pair[1]);
    }

    /** The leader at {@code leaderAt} on the way up, given that room because its runner (Hal) stands at the levers. */
    private AgentOpqSession leaderAndRunnerOnTheWayUp(Point leaderAt) {
        when(run.map.getItems()).thenReturn(List.of());
        AgentOpqSession session = pastSealed();
        session.rooms().claim(AgentOpqDefinition.Room.LOBBY, lead.getId(), 2_600L);
        session.rooms().advance(AgentOpqDefinition.Room.LOBBY, lead.getId(), AgentOpqRoomLedger.State.COMPLETE, 2_600L);
        when(lead.getMapId()).thenReturn(AgentOpqDefinition.ON_WAY_UP_MAP);
        when(lead.getPosition()).thenReturn(leaderAt);
        when(hal.getMapId()).thenReturn(AgentOpqDefinition.ON_WAY_UP_MAP);
        when(hal.getPosition()).thenReturn(new Point(-45, -5_061));
        when(run.actions.npcPosition(lead, AgentOpqDefinition.EAK_NPC)).thenReturn(EAK);
        AgentOpqCoordinator.tickSession(session, 3_000L);
        assertEquals(AgentOpqDefinition.Room.ON_WAY_UP, session.member(lead.getId()).assignedRoom());
        return session;
    }

    private List<Reactor> levers(boolean... pushed) {
        List<Reactor> levers = new ArrayList<>();
        for (int i = 0; i < pushed.length; i++) {
            Reactor lever = mock(Reactor.class);
            when(lever.getId()).thenReturn(2_008_007);
            when(lever.getObjectId()).thenReturn(500 + i);
            when(lever.getName()).thenReturn(String.valueOf(i + 1));
            when(lever.isAlive()).thenReturn(true);
            when(lever.isActive()).thenReturn(true);
            when(lever.getState()).thenReturn((byte) (pushed[i] ? 1 : 0));
            when(lever.getPosition()).thenReturn(new Point(-283 + 100 * i, -4_980));
            when(lever.getMap()).thenReturn(run.map);
            levers.add(lever);
        }
        return levers;
    }

    // 2026-11-29 headless (C3): Papa Pixie fell, the leader dropped the Even Stranger Seed at the root pot and the
    // party stood there for twenty minutes. The pot takes the seed and then wants four hits before it gives the Root.

    @Test
    void theSeederHitsThePlantedPotUntilTheStageCloses() {
        Reactor pot = rootPot(1);
        AgentOpqSession session = leaderAtTheRootPot(pot, "-1");
        AgentOpqCoordinator.tickMember(session, run.entries.get(lead.getId()), lead, 3_500L);
        assertEquals(pot.getObjectId(), session.member(lead.getId()).committedReactorObjectId());
    }

    @Test
    void anEmptyPotIsNotHit() {
        AgentOpqSession session = leaderAtTheRootPot(rootPot(0), "-1");
        AgentOpqCoordinator.tickMember(session, run.entries.get(lead.getId()), lead, 3_500L);
        assertEquals(0, session.member(lead.getId()).committedReactorObjectId());
    }

    @Test
    void thePotIsLeftAloneOnceTheRootHasDropped() {
        AgentOpqSession session = leaderAtTheRootPot(rootPot(5), "1");
        AgentOpqCoordinator.tickMember(session, run.entries.get(lead.getId()), lead, 3_500L);
        assertEquals(0, session.member(lead.getId()).committedReactorObjectId());
    }

    private Reactor rootPot(int state) {
        Reactor pot = mock(Reactor.class);
        when(pot.getId()).thenReturn(AgentOpqCoordinator.ROOT_POT_REACTOR);
        when(pot.getObjectId()).thenReturn(700);
        when(pot.isAlive()).thenReturn(true);
        when(pot.isActive()).thenReturn(true);
        when(pot.getState()).thenReturn((byte) state);
        when(pot.getPosition()).thenReturn(new Point(-755, 19));
        when(pot.getMap()).thenReturn(run.map);
        return pot;
    }

    /** The garden after Papa Pixie: the leader, its seeder, stands at the root pot holding nothing. */
    private AgentOpqSession leaderAtTheRootPot(Reactor pot, String stageSeven) {
        when(run.map.getItems()).thenReturn(List.of());
        AgentOpqSession session = run.session(AgentOpqSession.Mode.AUTONOMOUS, false,
                AgentOpqSession.Phase.GARDEN, lead, mira, kes, pel, hal, ivy);
        when(lead.getMapId()).thenReturn(AgentOpqDefinition.GARDEN_MAP);
        when(lead.getPosition()).thenReturn(new Point(-755, 28));
        when(run.actions.reactors(lead)).thenReturn(List.of(pot));
        when(run.partyQuest.property(lead, "statusStg7")).thenReturn(stageSeven);
        AgentOpqCoordinator.tickSession(session, 3_000L);
        assertEquals(AgentOpqMemberState.Role.GARDEN_SEEDER, session.member(lead.getId()).role());
        return session;
    }

    // 2026-11-30 headless (C6 run 3): the leader looted two Strange Seeds, planted them, and nine more lay on the floor
    // until they expired, because its reservation stayed PICKED_UP.

    @Test
    void theSeederMayLootAgainOnceItsSeedsArePlanted() {
        AgentOpqSession session = leaderAtTheRootPot(rootPot(0), "-1");
        session.loot().reserve(AgentOpqDefinition.STRANGE_SEED, lead.getId(), AgentOpqDefinition.GARDEN_MAP, 3_050L);
        assertTrue(session.loot().pickedUp(AgentOpqDefinition.STRANGE_SEED, lead.getId(), 3_100L));
        AgentOpqCoordinator.tickMember(session, run.entries.get(lead.getId()), lead, 3_500L);
        assertTrue(session.loot().canLoot(AgentOpqDefinition.STRANGE_SEED, lead.getId(), AgentOpqDefinition.GARDEN_MAP));
    }

    @Test
    void aSeedInTheBagKeepsItsCustody() {
        AgentOpqSession session = leaderAtTheRootPot(rootPot(0), "-1");
        session.loot().reserve(AgentOpqDefinition.STRANGE_SEED, lead.getId(), AgentOpqDefinition.GARDEN_MAP, 3_050L);
        assertTrue(session.loot().pickedUp(AgentOpqDefinition.STRANGE_SEED, lead.getId(), 3_100L));
        when(lead.getItemQuantity(AgentOpqDefinition.STRANGE_SEED, false)).thenReturn(1);
        AgentOpqCoordinator.tickMember(session, run.entries.get(lead.getId()), lead, 3_500L);
        assertEquals(AgentOpqLootLedger.State.PICKED_UP,
                session.loot().reservation(AgentOpqDefinition.STRANGE_SEED).state());
    }

    // 2026-12-01 headless (C8 run 1): with the custody released, the seeder looted its own planted seed back before the
    // pot could take it, and dropped it again, for 24 minutes.

    @Test
    void theSeederLeavesItsOwnPlantedSeedForThePot() {
        AgentOpqSession session = leaderAtTheRootPot(rootPot(0), "-1");
        AgentOpqCoordinator.tickMember(session, run.entries.get(lead.getId()), lead, 3_500L);
        int leadId = lead.getId();
        MapItem planted = mock(MapItem.class);
        when(planted.getItemId()).thenReturn(AgentOpqDefinition.STRANGE_SEED);
        when(planted.isPlayerDrop()).thenReturn(true);
        when(planted.getOwnerId()).thenReturn(leadId);
        MapItem fallen = mock(MapItem.class);
        when(fallen.getItemId()).thenReturn(AgentOpqDefinition.STRANGE_SEED);
        assertTrue(AgentOpqSessionRegistry.canLootExclusive(lead, fallen), "a monster's seed");
        assertFalse(AgentOpqSessionRegistry.canLootExclusive(lead, planted));
    }

    @Test
    void aDeathInAStockRunIsLogged() {
        AgentOpqSession session = pastSealed();
        java.util.concurrent.atomic.AtomicInteger respawns = new java.util.concurrent.atomic.AtomicInteger();
        try (OpqLogLines log = new OpqLogLines(AgentOpqDeathDepartureGate.class)) {
            assertTrue(AgentOpqDeathDepartureGate.respawnOrHold(pel, respawns::incrementAndGet, 10_000L));
            assertEquals(1, respawns.get());
            assertEquals(1, log.startingWith("OPQ departure: session=" + session.sessionId() + " member=Pel").size());
            assertTrue(log.all().get(0).contains("companionRun=false"), log.all().get(0));
        }
    }

    private AgentOpqSession pastSealed() {
        AgentOpqSession session = run.session(AgentOpqSession.Mode.AUTONOMOUS, false,
                AgentOpqSession.Phase.SPLIT_ROOMS, lead, mira, kes, pel, hal, ivy);
        session.rooms().claim(AgentOpqDefinition.Room.SEALED, lead.getId(), 2_500L);
        session.rooms().advance(AgentOpqDefinition.Room.SEALED, lead.getId(), AgentOpqRoomLedger.State.COMPLETE, 2_500L);
        return session;
    }

    /** Pel and Ivy in the lounge with {@code pelHeld} and {@code ivyHeld} fragments, the leader in the lobby. */
    private AgentOpqSession loungeHolding(int pelHeld, int ivyHeld) {
        when(run.map.getItems()).thenReturn(java.util.List.of());
        AgentOpqSession session = pastSealed();
        when(lead.getMapId()).thenReturn(AgentOpqDefinition.LOBBY_MAP);
        for (Character runner : new Character[]{pel, ivy}) {
            when(runner.getMapId()).thenReturn(AgentOpqDefinition.LOUNGE_MAP);
            when(runner.getPosition()).thenReturn(new Point(-47, -1_829));
            when(runner.getTotalJumpStat()).thenReturn(120);
        }
        when(pel.getItemQuantity(AgentOpqDefinition.LOUNGE_FRAGMENT, false)).thenReturn(pelHeld);
        when(ivy.getItemQuantity(AgentOpqDefinition.LOUNGE_FRAGMENT, false)).thenReturn(ivyHeld);
        return session;
    }

    private static AgentNavigationGraph graph(int speed, int jump) {
        return AgentNavigationGraphService.rebuildGraph(
                AgentNavigationMapLoader.loadMapGeometry(AgentOpqDefinition.LOBBY_MAP),
                new AgentMovementProfile(speed, jump));
    }

    private static boolean reachesBox(AgentNavigationGraph graph, int day) {
        MapleMap map = AgentNavigationMapLoader.loadMapGeometry(AgentOpqDefinition.LOBBY_MAP);
        return AgentOpqNavigationGraphTest.reaches(graph, map, LOBBY_DOOR, new Point(BOX_X[day - 1], -907));
    }
}
