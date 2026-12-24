package server.living.roster;

import client.BotClient;
import client.Character;
import config.LivingWorldConfig;
import net.server.world.Party;
import net.server.world.PartyCharacter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import server.agents.auth.AgentClaimGuard;
import server.agents.integration.AgentCharacterGatewayRuntime;
import server.agents.integration.AgentIdentityGateway;
import server.agents.integration.AgentIdentityGatewayRuntime;
import server.agents.integration.AgentPersistenceGateway;
import server.agents.integration.AgentPersistenceGatewayRuntime;
import server.agents.integration.CharacterGateway;
import server.agents.integration.cosmic.CosmicAgentWhisperCommandBridge;
import server.agents.registry.AgentResolvedCharacter;
import server.agents.runtime.AgentRuntimeRegistry;
import server.integration.AgentPresence;
import server.living.LivingWorld;
import server.living.config.Content.Persona;
import server.living.config.LivingContent;
import server.living.population.Citizen;
import server.living.population.Population;
import server.living.resident.ResidentRuntime;
import server.living.roster.CompanionDirectory.Relation;
import server.living.store.LivingStore;
import server.living.store.LivingStore.Assignment;
import server.living.store.LivingStore.RosterEntry;
import server.living.store.LivingStore.RosterState;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** CompanionDirectory relations and the AgentClaimGuard rule it installs (docs/BOT_MANAGEMENT_PLAN.md P1). */
class CompanionDirectoryTest {
    private static final int ALICE = 10;
    private static final int BOB = 20;
    private static final int ADMIN = 30;
    private static final int OLWEN = 900;   // Alice's companion
    private static final int BRIN = 901;    // Bob's companion
    private static final int CATO = 902;    // an unrecruited Resident
    private static final int MIRA = 950;    // a citizen
    private static final int PROBE = 960;  // a plain Agent Alice leads
    private static final int IDLE = 961;   // a plain Agent nobody leads

    private final LivingWorld world = mock(LivingWorld.class);
    private final LivingStore store = mock(LivingStore.class);
    private final ResidentRuntime residents = mock(ResidentRuntime.class);
    private final BenchDutyDispatcher bench = mock(BenchDutyDispatcher.class);
    private final LivingContent content = mock(LivingContent.class);
    private final Population population = mock(Population.class);
    private final CompanionLeases leases = new CompanionLeases();
    private final RosterEntry olwenRow = row(ALICE, "olwen");
    private final Character alice = character(ALICE, "Alice");
    private final Character bob = character(BOB, "Bob");
    private final Character admin = character(ADMIN, "Admin");

    private MockedStatic<Population> populations;
    private MockedStatic<AgentRuntimeRegistry> registry;
    private String oldAdministrators;
    private CompanionDirectory directory;

    @BeforeEach
    void wireWorld() {
        when(store.allActive()).thenReturn(List.of(olwenRow, row(BOB, "brin")));
        when(store.rosterEntry(ALICE, "olwen")).thenReturn(olwenRow);
        persona(OLWEN, "olwen", "Olwen");
        persona(BRIN, "brin", "Brin");
        persona(CATO, "cato", "Cato");
        when(world.store()).thenReturn(store);
        when(world.residents()).thenReturn(residents);
        when(world.benchDuty()).thenReturn(bench);
        when(world.content()).thenReturn(content);
        when(world.leases()).thenReturn(leases);
        when(world.slots()).thenReturn(new CompanionSlots(world));
        RosterService roster = new RosterService(world);
        when(world.roster()).thenReturn(roster);
        Citizen mira = mock(Citizen.class);
        when(mira.characterId()).thenReturn(MIRA);
        when(population.isCitizen(MIRA)).thenReturn(true);
        when(population.citizenByName("Mira")).thenReturn(mira);
        populations = mockStatic(Population.class);
        populations.when(Population::get).thenReturn(population);
        registry = mockStatic(AgentRuntimeRegistry.class);
        registry.when(() -> AgentRuntimeRegistry.leaderIdForAgentCharacter(PROBE)).thenReturn(ALICE);
        registry.when(() -> AgentRuntimeRegistry.leaderIdForAgentCharacter(IDLE)).thenReturn(IDLE);
        Set<Integer> agents = Set.of(OLWEN, BRIN, CATO, MIRA, PROBE, IDLE);
        AgentPresence.install(chr -> agents.contains(chr.getId()));
        oldAdministrators = config.AgentYamlConfig.config.agent.AGENT_AUTHORITY_ADMINISTRATOR_NAMES;
        config.AgentYamlConfig.config.agent.AGENT_AUTHORITY_ADMINISTRATOR_NAMES = "Admin";
        directory = new CompanionDirectory(world);
    }

    @AfterEach
    void restore() {
        config.AgentYamlConfig.config.agent.AGENT_AUTHORITY_ADMINISTRATOR_NAMES = oldAdministrators;
        AgentPresence.install(null);
        registry.close();
        populations.close();
    }

    // ---- mayControl matrix ---------------------------------------------------------------

    @Test
    void ownersControlTheirCompanionsAndNobodyElseDoes() {
        assertTrue(directory.mayControl(alice, OLWEN));
        assertFalse(directory.mayControl(bob, OLWEN));
        assertFalse(directory.mayControl(alice, BRIN));
        assertTrue(directory.mayControl(bob, BRIN));
    }

    @Test
    void aBenchLiveCompanionIsLeftToItsBenchSessionEvenByItsOwner() {
        when(bench.live("olwen")).thenReturn(true);

        assertFalse(directory.mayControl(alice, OLWEN));
        assertTrue(directory.mayControl(admin, OLWEN));
    }

    @Test
    void residentsAndCitizensTakeOrdersFromNoPlayer() {
        assertFalse(directory.mayControl(alice, CATO));
        assertFalse(directory.mayControl(alice, MIRA));
        assertTrue(directory.mayControl(admin, CATO));
        assertTrue(directory.mayControl(admin, MIRA));
    }

    @Test
    void aPlainAgentAnswersOnlyToItsRuntimeLeader() {
        assertTrue(directory.mayControl(alice, PROBE));
        assertFalse(directory.mayControl(bob, PROBE));
        assertFalse(directory.mayControl(alice, IDLE));
        assertTrue(directory.mayControl(admin, IDLE));
    }

    @Test
    void nobodyIsNeverInControl() {
        assertFalse(directory.mayControl(null, PROBE));
    }

    // ---- mayLoad: no administrator override for a claimed character -----------------------

    @Test
    void anAdministratorLoadsNoCompanionResidentOrCitizen() {
        assertFalse(directory.mayLoad(admin, OLWEN));
        assertFalse(directory.mayLoad(admin, CATO));
        assertFalse(directory.mayLoad(admin, MIRA));
        assertTrue(directory.mayLoad(admin, IDLE));
    }

    @Test
    void anOwnerLoadsTheirCompanionOnlyThroughTheRosterWhichHoldsItsLease() {
        assertFalse(directory.mayLoad(alice, OLWEN)); // an @spawnbot of it: the roster did not take the lease

        leases.tryAcquire(OLWEN, CompanionLeases.Kind.COMPANION, ALICE);

        assertTrue(directory.mayLoad(alice, OLWEN));
        assertFalse(directory.mayLoad(bob, OLWEN));
        when(bench.live("olwen")).thenReturn(true);
        assertFalse(directory.mayLoad(alice, OLWEN));
    }

    @Test
    void mayLoadStaysCompanionOnlyForAnExpeditionLease() {
        // P7 Part B: a bench ally on its trip to a boss run holds an EXPEDITION lease; it loads only on its arrival,
        // never through a spawn or an invite (the party-invite gate asks mayLoad), while its owner still controls it
        leases.tryAcquire(OLWEN, CompanionLeases.Kind.EXPEDITION, ALICE);

        assertFalse(directory.mayLoad(alice, OLWEN));
        assertFalse(directory.mayLoad(bob, OLWEN));
        assertFalse(directory.mayLoad(admin, OLWEN));
        assertTrue(directory.mayControl(alice, OLWEN), "the boss run adopts it for its owner");
    }

    @Test
    void aPlainAgentLoadsForWhoeverMayControlIt() {
        assertTrue(directory.mayLoad(alice, PROBE));
        assertFalse(directory.mayLoad(bob, PROBE));
        assertFalse(directory.mayLoad(null, PROBE));
    }

    @Test
    void companionsResidentsAndCitizensAreClaimedPlainAgentsAreNot() {
        assertTrue(directory.isClaimed(OLWEN));
        assertTrue(directory.isClaimed(CATO));
        assertTrue(directory.isClaimed(MIRA));
        assertFalse(directory.isClaimed(PROBE));
    }

    @Test
    void ofTheClaimedOnlyAPlayersCompanionIsACompanion() {
        assertTrue(directory.isCompanion(OLWEN));
        assertTrue(directory.isCompanion(BRIN));
        assertFalse(directory.isCompanion(CATO), "an unrecruited Resident");
        assertFalse(directory.isCompanion(MIRA), "a citizen");
        assertFalse(directory.isCompanion(PROBE));
    }

    // ---- relations -----------------------------------------------------------------------

    @Test
    void resolvesEveryKindOfCharacterFromTheViewersSide() {
        assertEquals(new Relation.OwnCompanion(olwenRow), directory.resolve(alice, character(OLWEN, "Olwen")));
        assertEquals(new Relation.OthersCompanion(ALICE, "olwen"), directory.resolve(bob, character(OLWEN, "Olwen")));
        assertEquals(new Relation.Resident("cato"), directory.resolve(alice, character(CATO, "Cato")));
        assertEquals(new Relation.Citizen(MIRA), directory.resolve(alice, character(MIRA, "Mira")));
        assertEquals(new Relation.PlainAgent(PROBE), directory.resolve(alice, character(PROBE, "Probe")));
        assertEquals(new Relation.Human(BOB), directory.resolve(alice, bob));
        assertSame(Relation.UNKNOWN, directory.resolve(alice, null));
    }

    @Test
    void resolvesPersonaAndCitizenNamesFromMemory() {
        assertEquals(new Relation.OwnCompanion(olwenRow), directory.resolveName(alice, "Olwen"));
        assertEquals(new Relation.OthersCompanion(BOB, "brin"), directory.resolveName(alice, "brin"));
        assertEquals(new Relation.Resident("cato"), directory.resolveName(bob, "Cato"));
        assertEquals(new Relation.Citizen(MIRA), directory.resolveName(bob, "Mira"));
        assertSame(Relation.UNKNOWN, directory.resolveName(bob, " "));
    }

    @Test
    void aHiredCitizenIsItsOwnersCompanionAndNobodyElses() {
        RosterEntry hire = row(ALICE, "hire:950");
        when(store.allActive()).thenReturn(List.of(olwenRow, row(BOB, "brin"), hire));
        when(store.rosterEntry(ALICE, "hire:950")).thenReturn(hire);
        RosterService roster = new RosterService(world); // as at boot, with Alice's hire:950 row
        when(world.roster()).thenReturn(roster);
        Character mira = character(MIRA, "Mira");

        assertEquals(new Relation.OwnCompanion(hire), directory.resolve(alice, mira));
        assertEquals(new Relation.OthersCompanion(ALICE, "hire:950"), directory.resolve(bob, mira));
        assertEquals(new Relation.OwnCompanion(hire), directory.resolveName(alice, "Mira"));
        assertEquals(ALICE, directory.ownerOfCharacter(MIRA));
        assertTrue(directory.mayControl(alice, MIRA));
        assertFalse(directory.mayControl(bob, MIRA));
        assertTrue(directory.isClaimed(MIRA));
        assertTrue(directory.isCompanion(MIRA));
        assertFalse(directory.mayLoad(alice, MIRA), "only through the roster, which holds its lease");
        leases.tryAcquire(MIRA, CompanionLeases.Kind.COMPANION, ALICE);
        assertTrue(directory.mayLoad(alice, MIRA));
        assertFalse(directory.mayLoad(bob, MIRA));
    }

    @Test
    void resolvesOfflineNamesThroughTheCharacterTable() throws Exception {
        CharacterGateway characters = mock(CharacterGateway.class);
        AgentPersistenceGateway persistence = mock(AgentPersistenceGateway.class);
        AgentIdentityGateway identities = mock(AgentIdentityGateway.class);
        when(persistence.findCharacterByName("Idle")).thenReturn(new AgentResolvedCharacter(IDLE, "Idle", 1, null));
        when(persistence.findCharacterByName("Carol")).thenReturn(new AgentResolvedCharacter(40, "Carol", 2, null));
        when(identities.isActiveAgent(IDLE)).thenReturn(true);

        try (MockedStatic<AgentCharacterGatewayRuntime> characterRuntime = mockStatic(AgentCharacterGatewayRuntime.class);
             MockedStatic<AgentPersistenceGatewayRuntime> persistenceRuntime = mockStatic(AgentPersistenceGatewayRuntime.class);
             MockedStatic<AgentIdentityGatewayRuntime> identityRuntime = mockStatic(AgentIdentityGatewayRuntime.class)) {
            characterRuntime.when(AgentCharacterGatewayRuntime::characters).thenReturn(characters);
            persistenceRuntime.when(AgentPersistenceGatewayRuntime::persistence).thenReturn(persistence);
            identityRuntime.when(AgentIdentityGatewayRuntime::identities).thenReturn(identities);

            assertEquals(new Relation.PlainAgent(IDLE), directory.resolveName(alice, "Idle"));
            assertEquals(new Relation.Human(40), directory.resolveName(alice, "Carol"));
            assertSame(Relation.UNKNOWN, directory.resolveName(alice, "Nobody"));
        }
    }

    @Test
    void ownerOfCharacterReadsTheRosterCache() {
        assertEquals(ALICE, directory.ownerOfCharacter(OLWEN));
        assertEquals(BOB, directory.ownerOfCharacter(BRIN));
        assertEquals(0, directory.ownerOfCharacter(CATO));
        assertEquals(0, directory.ownerOfCharacter(PROBE));
    }

    // ---- own party -----------------------------------------------------------------------

    @Test
    void anOwnPartyHasOneHumanAndNoOtherPlayersCompanion() {
        assertTrue(directory.isCompanionParty(party(member(alice), member(character(OLWEN, "Olwen")),
                member(character(MIRA, "Mira")))));
        // Olwen logged off with Alice's party: an offline persona member still counts as an Agent
        assertTrue(directory.isCompanionParty(party(member(alice), offline(OLWEN))));

        assertFalse(directory.isCompanionParty(party(member(alice), member(bob))));
        assertFalse(directory.isCompanionParty(party(member(alice), member(character(BRIN, "Brin")))));
        assertFalse(directory.isCompanionParty(party(member(character(OLWEN, "Olwen")), member(character(PROBE, "Probe")))));
        assertFalse(directory.isCompanionParty(null));
    }

    // ---- whisper refusals ----------------------------------------------------------------

    /** The lines a companion whispers when a whisper gate turns its owner away (CompanionWhisperRefusals). */
    private static final List<String> ON_THE_BENCH = List.of(
            "i'm off doing my own thing right now, call me back first.",
            "busy out here atm. call me back if u need me.",
            "can't from out here, call me back first.");
    private static final List<String> NOT_READY = List.of(
            "can't right now, try again in a sec.",
            "one sec, still getting my stuff together.",
            "hold on, gimme a sec.");

    /**
     * Live 2026-10-10: Bossfriend whispered his companion and heard nothing. On a live bench slice the gate keeps her
     * from him: she now whispers why, once in a while (a second whisper right after gets nothing), and nothing else
     * happens; a stranger's whisper still gets nothing. Bob (an operator who does not own her) whispers first, so the
     * once-in-a-while gap cannot hide a line said to him, and his whisper must not use up Alice's line.
     */
    @Test
    void anOwnerWhisperingACompanionOnItsBenchSliceHearsWhyOnce() {
        when(bench.live("olwen")).thenReturn(true);
        Persona olwenPersona = whisperable();
        Character olwen = bot(OLWEN, "Olwen");

        whisper(bob, olwen, "sell my junk");
        whisper(alice, olwen, "sell my junk");
        whisper(alice, olwen, "sell my junk");

        verify(residents, never()).whisper(any(),
                eq(bob), any());
        ArgumentCaptor<String> said = ArgumentCaptor.forClass(String.class);
        verify(residents).whisper(eq(olwenPersona),
                eq(alice), said.capture());
        assertTrue(ON_THE_BENCH.contains(said.getValue()), said.getValue());
        registry.verify(() -> AgentRuntimeRegistry.findByAgentCharacterId(OLWEN), never());
    }

    /** Loaded but with no running Agent yet (a spawn or a relog in flight): its owner is told to try again. */
    @Test
    void anOwnerWhisperingACompanionWithNoRunningAgentIsToldToWait() {
        Persona olwenPersona = whisperable();
        Character olwen = bot(OLWEN, "Olwen");

        whisper(alice, olwen, "follow me");
        whisper(alice, olwen, "follow me");

        ArgumentCaptor<String> said = ArgumentCaptor.forClass(String.class);
        verify(residents).whisper(eq(olwenPersona),
                eq(alice), said.capture());
        assertTrue(NOT_READY.contains(said.getValue()), said.getValue());
    }

    /** living_world.COMPANION_WHISPER_REFUSAL_GAP_MS 0 answers every refused whisper; the lines are the class's own. */
    @Test
    void aZeroGapAnswersEveryRefusedWhisper() {
        when(bench.live("olwen")).thenReturn(true);
        Persona olwenPersona = whisperable();
        LivingWorldConfig config = new LivingWorldConfig();
        config.COMPANION_WHISPER_REFUSAL_GAP_MS = 0;
        when(world.config()).thenReturn(config);
        Character olwen = bot(OLWEN, "Olwen");

        whisper(alice, olwen, "stats"); // a call ("follow me") calls her first (ResidentDialogue.onWhisper)
        whisper(alice, olwen, "stats");

        verify(residents, times(2)).whisper(eq(olwenPersona), eq(alice), any());
        assertEquals(ON_THE_BENCH, CompanionWhisperRefusals.ON_THE_BENCH);
        assertEquals(NOT_READY, CompanionWhisperRefusals.NOT_READY);
    }

    /** The persona Olwen whispers as, with the shipped living_world gap. */
    private Persona whisperable() {
        Persona olwenPersona = residents.personaOfCharacterId(OLWEN);
        when(content.persona("olwen")).thenReturn(olwenPersona);
        when(world.config()).thenReturn(new LivingWorldConfig());
        return olwenPersona;
    }

    /** The stock whisper's Agent path for an operator (the names allowlist), with this directory as the claim rule. */
    private void whisper(Character from, Character to, String text) {
        String oldOperators = config.AgentYamlConfig.config.agent.AGENT_AUTHORITY_OPERATOR_NAMES;
        config.AgentYamlConfig.config.agent.AGENT_AUTHORITY_OPERATOR_NAMES = "Alice,Bob";
        AgentClaimGuard.install(directory);
        try {
            CosmicAgentWhisperCommandBridge.handleWhisperToAgent(from, to, text);
        } finally {
            AgentClaimGuard.install(null);
            config.AgentYamlConfig.config.agent.AGENT_AUTHORITY_OPERATOR_NAMES = oldOperators;
        }
    }

    private static Character bot(int id, String name) {
        Character character = character(id, name);
        when(character.getClient()).thenReturn(new BotClient(0, 0));
        return character;
    }

    // ---- lending: who may do what with a companion out on loan (COMPANION_LENDING_PLAN 3.3) ----

    /** Alice's Olwen out on loan to Bob; Cato's id stands in for a third player who is no friend of theirs. */
    private CompanionLoans lendOlwenToBob() {
        CompanionLoans loans = mock(CompanionLoans.class);
        CompanionLoans.Loan loan = new CompanionLoans.Loan(1L, ALICE, BOB, "olwen", OLWEN, 30, 0L, Long.MAX_VALUE,
                CompanionLoans.Stage.OUT, 0L, 0);
        when(loans.any()).thenReturn(true);
        when(loans.onLoan(OLWEN)).thenReturn(true);
        when(loans.loanOf(OLWEN)).thenReturn(loan);
        when(loans.lentOut("olwen")).thenReturn(loan);
        when(world.loans()).thenReturn(loans);
        return loans;
    }

    @Test
    void aCompanionOutOnLoanTakesOrdersFromNobodyButAnAdministrator() {
        lendOlwenToBob();
        Character stranger = character(40, "Stranger");

        assertFalse(directory.mayControl(alice, OLWEN), "its owner directs it again once it is back");
        assertFalse(directory.mayControl(bob, OLWEN), "the friend directs it from its card, never with control");
        assertFalse(directory.mayControl(stranger, OLWEN));
        assertTrue(directory.mayControl(admin, OLWEN));
        assertFalse(directory.mayLoad(bob, OLWEN));
        assertFalse(directory.mayLoad(stranger, OLWEN));
        assertFalse(directory.mayLoad(admin, OLWEN));
        assertTrue(directory.mayControl(bob, BRIN), "the friend's own companion is unaffected");
    }

    @Test
    void noTypedLineReachesACompanionOutOnLoan() {
        lendOlwenToBob();

        assertTrue(directory.restrictsChat());
        assertFalse(directory.mayCommandByChat(bob, OLWEN));
        assertFalse(directory.mayCommandByChat(alice, OLWEN));
        assertTrue(directory.mayCommandByChat(admin, OLWEN));
        assertTrue(directory.mayCommandByChat(bob, BRIN));
        assertTrue(directory.mayCommandByChat(alice, PROBE));
    }

    @Test
    void withNoLoanOutChatIsNotFiltered() {
        assertFalse(directory.restrictsChat()); // no loans service at all
        CompanionLoans loans = mock(CompanionLoans.class);
        when(world.loans()).thenReturn(loans);
        assertFalse(directory.restrictsChat());
        assertTrue(directory.mayCommandByChat(alice, OLWEN));
        assertTrue(directory.mayControl(alice, OLWEN));
    }

    @Test
    void onlyTheFriendItIsLentToSeesItAsBorrowed() {
        lendOlwenToBob();
        Character olwen = character(OLWEN, "Olwen");

        assertEquals(new Relation.BorrowedCompanion(ALICE, "olwen"), directory.resolve(bob, olwen));
        assertEquals(new Relation.OthersCompanion(ALICE, "olwen"), directory.resolve(character(40, "Stranger"), olwen));
        assertEquals(new Relation.OthersCompanion(ALICE, "olwen"), directory.resolve(admin, olwen));
        assertEquals(new Relation.OwnCompanion(olwenRow), directory.resolve(alice, olwen));
    }

    @Test
    void aBorrowedCompanionCountsAsItsFriendsInTheirOwnParty() {
        lendOlwenToBob();
        Character olwen = character(OLWEN, "Olwen");

        assertTrue(directory.isCompanionParty(party(member(bob), member(olwen), member(character(BRIN, "Brin")))));
        assertFalse(directory.isCompanionParty(party(member(character(40, "Stranger")), member(olwen))));
    }

    @Test
    void aWhisperTurnedAwayFromACompanionOnLoanIsAnsweredByTheLoan() {
        CompanionLoans loans = lendOlwenToBob();
        Character olwen = bot(OLWEN, "Olwen");

        directory.refused(bob, olwen, AgentClaimGuard.Refusal.KEPT);

        verify(loans).whisperRefused(bob, olwen);
    }

    // ---- helpers -------------------------------------------------------------------------

    private void persona(int characterId, String id, String name) {
        Persona persona = mock(Persona.class);
        when(persona.id()).thenReturn(id);
        when(persona.name()).thenReturn(name);
        when(residents.personaOfCharacterId(characterId)).thenReturn(persona);
        when(content.personaByName(name)).thenReturn(persona);
        when(content.personaByName(name.toLowerCase())).thenReturn(persona);
    }

    private static Party party(PartyCharacter... members) {
        Party party = mock(Party.class);
        when(party.getMembers()).thenReturn(List.of(members));
        return party;
    }

    private static PartyCharacter member(Character player) {
        PartyCharacter member = mock(PartyCharacter.class);
        int id = player.getId();
        when(member.getPlayer()).thenReturn(player);
        when(member.getId()).thenReturn(id);
        return member;
    }

    private static PartyCharacter offline(int characterId) {
        PartyCharacter member = mock(PartyCharacter.class);
        when(member.getId()).thenReturn(characterId);
        return member;
    }

    private static RosterEntry row(int ownerId, String personaId) {
        return new RosterEntry(ownerId, personaId, RosterState.ACTIVE, Assignment.TRAIN, 0, 0, 104000000, 0L,
                0L, 0L, 1_000L, 1_000L, 1_000L, 0, null);
    }

    private static Character character(int id, String name) {
        Character character = mock(Character.class);
        when(character.getId()).thenReturn(id);
        when(character.getName()).thenReturn(name);
        when(character.isGM()).thenReturn(id == ADMIN);
        return character;
    }
}
