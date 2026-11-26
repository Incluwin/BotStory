package server.agents.capabilities.partyquest.opq;

import client.Character;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import server.agents.capabilities.partyquest.lobby.AgentPartyQuestDirectedAdmissionRuntime;
import server.agents.integration.AgentPartyGatewayRuntime;
import server.agents.runtime.AgentRuntimeEntry;
import server.agents.runtime.AgentRuntimeRegistry;
import server.agents.runtime.activity.session.AgentActivityAdmissionResult;

import java.util.GregorianCalendar;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

/** Director-facing OPQ admission through the shared unpartied queue and lobby contract. */
public final class AgentOpqLobbyAdmissionRuntime {
    private static final Logger log = LoggerFactory.getLogger(AgentOpqLobbyAdmissionRuntime.class);
    static final String WEDNESDAY_REFUSAL =
            "Wednesday: the lobby's LP box is out of reach (all-Agent run)";
    /** One log line per refusal reason a day (epoch day) or per lobby, not one per tick. */
    private static final Set<String> LOGGED = ConcurrentHashMap.newKeySet();
    private static final AgentPartyQuestDirectedAdmissionRuntime RUNTIME =
            new AgentPartyQuestDirectedAdmissionRuntime(
                    AgentOpqLobbyProfile.profile(), AgentOpqDefinition.PARTY_SIZE,
                    AgentOpqDefinition.PARTY_SIZE,
                    (engagement, lobby, operator, leader, members, seed, nowMs) -> {
                        Character eventLeader = leaderForHandOff(engagement.engagementId(), leader, members,
                                AgentOpqLobbyDay.today(), AgentOpqLobbyAdmissionRuntime::isAgent,
                                AgentPartyGatewayRuntime.party()::changeAgentPartyLeader);
                        if (eventLeader == null) {
                            return AgentPartyQuestDirectedAdmissionRuntime.Result.rejected(
                                    "no member reaches today's LP box");
                        }
                        AgentOpqAdmissionService.AdmissionResult result =
                                AgentOpqAdmissionService.admitFromLobby(
                                        engagement, lobby, operator, eventLeader, members, seed, nowMs,
                                        isAgent(eventLeader)
                                                ? AgentOpqSession.Mode.AUTONOMOUS
                                                : AgentOpqSession.Mode.HUMAN_ASSISTED);
                        return new AgentPartyQuestDirectedAdmissionRuntime.Result(
                                result.success(), result.message());
                    });

    private AgentOpqLobbyAdmissionRuntime() { }

    public static String blocker(Character agent, String scenarioId, int partySize, int maximumRuns) {
        String refusal = dayRefusal(AgentOpqLobbyDay.today(), AgentOpqLobbyDay.clock.getAsLong());
        if (!refusal.isEmpty()) return refusal;
        return RUNTIME.blocker(agent, scenarioId, partySize, maximumRuns);
    }

    /**
     * The day's refusal for an all-Agent OPQ ("" on a day its box can be reached), logged once a day. 2026-11-25 (user,
     * "fix both"): Wednesday's box is out of reach at any movement, so no all-Agent lobby opens or takes a member then;
     * nothing is said in the game. Human-led and companion runs keep their own Wednesday rule.
     */
    /** Today's refusal ("" when none), for the queue's own entry (AgentPartyQuestRuntime) and the GM fixture. */
    public static String dayRefusalNow() {
        return dayRefusal(AgentOpqLobbyDay.today(), AgentOpqLobbyDay.clock.getAsLong());
    }

    static String dayRefusal(int day, long nowMs) {
        if (day != GregorianCalendar.WEDNESDAY) return "";
        if (LOGGED.add("wednesday " + Math.floorDiv(nowMs, 86_400_000L))) {
            log.info("OPQ lobby refused: {}", WEDNESDAY_REFUSAL);
        }
        return WEDNESDAY_REFUSAL;
    }

    /**
     * The event leader at the lobby's hand-off: the party's leader when it reaches the day's LP box. When it does not
     * and every member is an Agent, the lead goes to the first member that does (a party window shows the change, so
     * never with a human in the party); with none, null (the hand-off is refused, logged once for the lobby). With a
     * human in the party nothing changes: the party enters as it is, as before.
     */
    static Character leaderForHandOff(String lobbyKey, Character leader, List<Character> members, int day,
                                      Predicate<Character> agent, BiPredicate<Character, Character> changeLeader) {
        if (AgentOpqLobbyDay.reachesBox(leader, day)) return leader;
        if (!members.stream().allMatch(agent)) return leader;
        Character chosen = AgentOpqLobbyDay.leaderFor(leader, members, day);
        if (chosen != null && changeLeader.test(leader, chosen)) {
            log.info("OPQ lobby leader: {} leads for the day's LP box (day={}, was {})",
                    chosen.getName(), day, leader == null ? "-" : leader.getName());
            return chosen;
        }
        if (LOGGED.add("lobby " + lobbyKey)) {
            log.info("OPQ lobby refused: no member reaches the day's LP box (day={}, lobby={})", day, lobbyKey);
        }
        return null;
    }

    private static boolean isAgent(Character character) {
        return character != null && AgentRuntimeRegistry.findByAgentCharacterId(character.getId()) != null;
    }

    public static AgentActivityAdmissionResult requestEntry(
            AgentRuntimeEntry entry, Character agent, String scenarioId,
            int partySize, int maximumRuns, long nowMs) {
        String refusal = dayRefusal(AgentOpqLobbyDay.today(), nowMs);
        if (!refusal.isEmpty()) return AgentActivityAdmissionResult.rejected(refusal);
        return RUNTIME.requestEntry(entry, agent, scenarioId, partySize, maximumRuns, nowMs);
    }

    public static boolean tick(int characterId, long nowMs) {
        return RUNTIME.tick(characterId, nowMs);
    }

    public static void releaseTracking(int characterId) {
        RUNTIME.releaseTracking(characterId);
    }
}
