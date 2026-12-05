package server.agents.capabilities.supplies;

import client.Character;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import server.agents.capabilities.contracts.AgentProcurementMethod;
import server.agents.capabilities.contracts.AgentProcurementRequest;
import server.agents.capabilities.contracts.AgentResourceCategory;
import server.agents.capabilities.contracts.AgentSupplyNeed;
import server.agents.capabilities.contracts.AgentSupplyUrgency;
import server.agents.capabilities.navigation.AgentRouteOutcome;
import server.agents.capabilities.navigation.AgentRouteStatus;
import server.agents.integration.AgentPrimitiveCapabilityGatewayRuntime;
import server.agents.integration.AgentShopGatewayRuntime;
import server.agents.integration.PrimitiveCapabilityGateway;
import server.agents.integration.ShopGateway;
import server.agents.objectives.AgentObjectiveDefinition;
import server.agents.objectives.AgentObjectiveKernel;
import server.agents.objectives.AgentObjectiveSource;
import server.agents.progression.AgentCareerBuildBundleRepository;
import server.agents.progression.AgentCareerProgressionState;
import server.agents.runtime.AgentRuntimeEntry;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * A potion trip starts from the regions whose only way in is a travel leg that costs nothing: the shop is a walk away,
 * and the way back boards the leg. Live 2026-12-02..05 no trip started from Ulu City, the Lion King's Castle, the
 * Temple of Time's Three Doors or the Ninja Castle (21,700 "no supplier the portal router can reach" lines): the way
 * back was measured on foot only.
 */
class AgentSupplyFreeRideTripTest {
    private static final int ULU_ESTATE = 541020100;
    private static final int BOAT_QUAY = 541000000;
    private static final int BOAT_QUAY_SHOP_NPC = 9270022;
    private static final int CASTLE_WALLS = 211060010;
    private static final int ICE_VALLEY_II = 211040200;
    private static final int ICE_VALLEY_SHOP_NPC = 2030009;
    private static final int THREE_DOORS = 270000000;
    private static final int LEAFRE_SHOP = 240000002;
    private static final int LEAFRE_SHOP_NPC = 2080001;
    private static final int ROAD_TO_OBLIVION = 270030100;

    private MockedStatic<AgentShopGatewayRuntime> shopData;

    @BeforeEach
    void knowNoShop() {
        shopData = mockStatic(AgentShopGatewayRuntime.class);
        shopData.when(AgentShopGatewayRuntime::shop).thenReturn(mock(ShopGateway.class));
    }

    @AfterEach
    void forgetShopData() {
        shopData.close();
    }

    @Test
    void uluCityWalksToBoatQuayBecauseTheBusBringsItBack() {
        Character agent = agent(501, ULU_ESTATE, 90);
        AgentRuntimeEntry entry = entry(agent);
        planShortage(entry, agent);

        AgentSupplyProcurementRuntime.tick(entry, agent, 20L);

        AgentSupplyProcurementState execution = execution(entry);
        assertTrue(execution.isActive());
        assertEquals(BOAT_QUAY, execution.supplierMapId());
        assertEquals(BOAT_QUAY_SHOP_NPC, execution.supplierNpcId());
        assertEquals(AgentSupplyProcurementState.Phase.TRAVEL_TO_SUPPLIER, execution.phase());
    }

    @Test
    void threeDoorsWalksToLeafreBecauseCorbaFliesItBack() {
        Character agent = agent(502, THREE_DOORS, 120);
        AgentRuntimeEntry entry = entry(agent);
        planShortage(entry, agent);

        AgentSupplyProcurementRuntime.tick(entry, agent, 20L);

        assertTrue(execution(entry).isActive());
        assertEquals(LEAFRE_SHOP, execution(entry).supplierMapId());
        assertEquals(LEAFRE_SHOP_NPC, execution(entry).supplierNpcId());
    }

    @Test
    void theLionKingsCastleWalksToIceValleyOnlyWhenTheWayBackLetsItOn() {
        Character grown = agent(503, CASTLE_WALLS, 120);
        AgentRuntimeEntry entry = entry(grown);
        planShortage(entry, grown);

        AgentSupplyProcurementRuntime.tick(entry, grown, 20L);

        assertTrue(execution(entry).isActive());
        assertEquals(ICE_VALLEY_II, execution(entry).supplierMapId());
        assertEquals(ICE_VALLEY_SHOP_NPC, execution(entry).supplierNpcId());

        // Jeff lets nobody under level 50 back up to Sharp Cliff: no trip, as before.
        Character small = agent(504, CASTLE_WALLS, 49);
        AgentRuntimeEntry smallEntry = entry(small);
        planShortage(smallEntry, small);

        AgentSupplyProcurementRuntime.tick(smallEntry, small, 20L);

        assertFalse(execution(smallEntry).isActive());
        assertTrue(execution(smallEntry).suppressed(AgentResourceCategory.HP_POTION, 21L));
    }

    @Test
    void behindATimeGateItNeverOpenedNoTripStarts() {
        // Leafre is a walk away, but the Road to Oblivion's gates ask for quests it has not done: no way back.
        Character agent = agent(505, ROAD_TO_OBLIVION, 120);
        AgentRuntimeEntry entry = entry(agent);
        planShortage(entry, agent);

        AgentSupplyProcurementRuntime.tick(entry, agent, 20L);

        assertFalse(execution(entry).isActive());
        assertTrue(execution(entry).suppressed(AgentResourceCategory.HP_POTION, 21L));
    }

    @Test
    void theWalkBackBoardsTheFreeLegWhereNoPortalLeadsIn() {
        Character agent = agent(506, LEAFRE_SHOP, 120);
        AgentRuntimeEntry entry = entry(agent);
        returning(entry, agent, LEAFRE_SHOP, LEAFRE_SHOP_NPC, THREE_DOORS);
        PrimitiveCapabilityGateway gateway = mock(PrimitiveCapabilityGateway.class);
        when(gateway.rideTo(entry, agent, THREE_DOORS, 200L, 0L)).thenReturn(
                new AgentRouteOutcome(AgentRouteStatus.MOVING, LEAFRE_SHOP, 240000000, THREE_DOORS, false));
        try (var gatewayRuntime = mockStatic(AgentPrimitiveCapabilityGatewayRuntime.class)) {
            gatewayRuntime.when(AgentPrimitiveCapabilityGatewayRuntime::gateway).thenReturn(gateway);

            assertTrue(AgentSupplyProcurementRuntime.tick(entry, agent, 200L));
        }

        verify(gateway).rideTo(entry, agent, THREE_DOORS, 200L, 0L);
        verify(gateway, never()).travelTo(any(), any(), anyInt(), anyLong());
        assertTrue(execution(entry).isActive());
    }

    @Test
    void aWalkBackAPortalPathServesStaysOnFoot() {
        Character agent = agent(507, BOAT_QUAY, 90);
        AgentRuntimeEntry entry = entry(agent);
        returning(entry, agent, BOAT_QUAY, BOAT_QUAY_SHOP_NPC, 540000000);
        PrimitiveCapabilityGateway gateway = mock(PrimitiveCapabilityGateway.class);
        when(gateway.travelTo(entry, agent, 540000000, 200L)).thenReturn(
                new AgentRouteOutcome(AgentRouteStatus.MOVING, BOAT_QUAY, 540020000, 540000000, false));
        try (var gatewayRuntime = mockStatic(AgentPrimitiveCapabilityGatewayRuntime.class)) {
            gatewayRuntime.when(AgentPrimitiveCapabilityGatewayRuntime::gateway).thenReturn(gateway);

            assertTrue(AgentSupplyProcurementRuntime.tick(entry, agent, 200L));
        }

        verify(gateway).travelTo(entry, agent, 540000000, 200L);
        verify(gateway, never()).rideTo(any(), any(), anyInt(), anyLong(), anyLong());
    }

    private static Character agent(int id, int mapId, int level) {
        Character agent = mock(Character.class);
        when(agent.getId()).thenReturn(id);
        when(agent.getName()).thenReturn("Supply" + id);
        when(agent.getMapId()).thenReturn(mapId);
        when(agent.getLevel()).thenReturn(level);
        when(agent.getChair()).thenReturn(-1);
        when(agent.getMeso()).thenReturn(50_000);
        return agent;
    }

    private static AgentRuntimeEntry entry(Character agent) {
        AgentRuntimeEntry entry = new AgentRuntimeEntry(agent, null, null);
        entry.capabilityStates().require(AgentCareerProgressionState.STATE_KEY).assign(
                AgentCareerBuildBundleRepository.defaultRepository().find("warrior-standard-v1").orElseThrow());
        return entry;
    }

    private static void planShortage(AgentRuntimeEntry entry, Character agent) {
        String requestId = "supply:HP_POTION:" + agent.getId();
        entry.capabilityStates().require(AgentResourcePlanningState.STATE_KEY).update(
                new AgentSupplyNeed(AgentResourceCategory.HP_POTION, 0, 50, AgentSupplyUrgency.EMPTY, "", 1L),
                new AgentProcurementRequest(requestId, AgentResourceCategory.HP_POTION, 50, Long.MAX_VALUE,
                        List.of(AgentProcurementMethod.NPC_SHOP), AgentSupplyUrgency.EMPTY, "", Long.MAX_VALUE));
    }

    private static void returning(AgentRuntimeEntry entry, Character agent, int supplierMapId, int supplierNpcId,
                                  int returnMapId) {
        planShortage(entry, agent);
        String requestId = "supply:HP_POTION:" + agent.getId();
        AgentObjectiveDefinition maintenance = new AgentObjectiveDefinition(
                "maintenance:resupply:" + requestId, "maintenance.resupply", 1_000,
                Long.MAX_VALUE, 2, AgentObjectiveSource.RECOVERY_POLICY,
                "supply-procurement-v2", "maintenance:resupply:" + requestId);
        AgentObjectiveKernel.start(entry, maintenance, 5L);
        execution(entry).start(requestId, maintenance.objectiveId(), AgentResourceCategory.HP_POTION,
                supplierMapId, supplierNpcId, returnMapId, AgentSupplyProcurementState.Phase.RETURNING);
        execution(entry).rememberForegroundMode(false, false);
    }

    private static AgentSupplyProcurementState execution(AgentRuntimeEntry entry) {
        return entry.capabilityStates().require(AgentSupplyProcurementState.STATE_KEY);
    }
}
