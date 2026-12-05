package server.agents.capabilities.supplies;

import client.Character;
import client.inventory.InventoryType;
import constants.id.ItemId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import server.Shop;
import server.agents.capabilities.contracts.AgentProcurementMethod;
import server.agents.capabilities.contracts.AgentProcurementRequest;
import server.agents.capabilities.contracts.AgentResourceCategory;
import server.agents.capabilities.contracts.AgentSupplyUrgency;
import server.agents.capabilities.shop.AgentShopService;
import server.agents.capabilities.shop.AgentShopStateRuntime;
import server.agents.capabilities.shop.AgentShopWorkflowPhase;
import server.agents.capabilities.movement.AgentChairService;
import server.agents.capabilities.movement.AgentMovementCommandRuntime;
import server.agents.integration.AgentRelationshipRuntime;
import server.agents.runtime.AgentModeService;
import server.agents.runtime.AgentModeStateRuntime;
import server.agents.capabilities.navigation.AgentRouteOutcome;
import server.agents.capabilities.navigation.AgentRouteStatus;
import server.agents.integration.AgentClientGatewayRuntime;
import server.agents.integration.AgentInventoryGatewayRuntime;
import server.agents.integration.AgentMapGatewayRuntime;
import server.agents.integration.AgentPrimitiveCapabilityGatewayRuntime;
import server.agents.integration.AgentShopGatewayRuntime;
import server.agents.objectives.AgentObjectiveDefinition;
import server.agents.objectives.AgentObjectiveKernel;
import server.agents.objectives.AgentObjectiveSource;
import server.agents.objectives.AgentObjectiveStatus;
import server.agents.progression.AgentCareerBuildBundle;
import server.agents.progression.AgentCareerProgressionState;
import server.agents.progression.AgentCareerShopCatalog;
import server.agents.progression.AgentPotionSupplierCatalog;
import server.agents.progression.AgentTravelLegCatalog;
import server.agents.progression.AgentVictoriaRouteRuntime;
import server.agents.runtime.AgentRuntimeEntry;
import server.agents.runtime.AgentSessionEventRuntime;
import server.agents.events.AgentDomainEvent;
import server.agents.runtime.maintenance.AgentRemediationCoordinator;
import server.agents.runtime.maintenance.AgentRemediationFrame;
import server.agents.runtime.maintenance.AgentRemediationKind;
import server.agents.runtime.maintenance.AgentRemediationState;
import server.maps.MapleMap;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntBinaryOperator;

/** Executes urgent supply requests as route-aware maintenance without destroying foreground intent. */
public final class AgentSupplyProcurementRuntime {
    private static final Logger log = LoggerFactory.getLogger(AgentSupplyProcurementRuntime.class);
    private static final String OBJECTIVE_PREFIX = "maintenance:resupply:";

    private AgentSupplyProcurementRuntime() {
    }

    /** Runs automatic maintenance only for explicitly self-sustaining sessions. */
    public static boolean tickIfSelfSustaining(
            AgentRuntimeEntry entry, Character agent, long nowMs) {
        if (entry == null || agent == null) {
            return false;
        }
        if (!selfSustaining(entry)) {
            releaseInapplicableRestoredMaintenance(entry, agent, nowMs);
            return false;
        }
        return tick(entry, agent, nowMs);
    }

    public static boolean tick(AgentRuntimeEntry entry, Character agent, long nowMs) {
        AgentResourcePlanningState planning = entry.capabilityStates().require(
                AgentResourcePlanningState.STATE_KEY);
        AgentSupplyProcurementState execution = entry.capabilityStates().require(
                AgentSupplyProcurementState.STATE_KEY);
        AgentSupplyMaintenanceEvaluationState evaluations = entry.capabilityStates().require(
                AgentSupplyMaintenanceEvaluationState.STATE_KEY);
        execution.retainPartyAsks(category -> planning.procurement(category) != null);
        if (diedOnTheTrip(agent, execution)) {
            return endAfterDeath(entry, agent, planning, execution, nowMs);
        }
        execution.noteMapStoodOn(agent.getMapId());
        if (!execution.isActive()
                && releaseInapplicableRestoredMaintenance(
                entry, agent, planning, evaluations, nowMs)) {
            return false;
        }
        AgentSupplyThresholdChangedEvent signal = null;
        AgentProcurementRequest request;
        // A duty holder's (AgentSupplyReadiness) critical potion requests pass its affordability check first.
        AgentSupplyReadiness.Activity dutyHolder = null;
        if (execution.isActive()) {
            if (!AgentSupplyReadinessRuntime.readiness(execution.requestId())
                    && !AgentSupplyRecoveryPolicy.requiresAutomaticReserve(
                    agent, execution.category())) {
                finish(entry, agent, planning, execution, AgentObjectiveStatus.CANCELLED,
                        "beginner progression does not require a potion reserve", nowMs);
                return false;
            }
            request = activeRequest(entry, planning, execution, nowMs);
        } else {
            // The standing readiness duty goes first: one visit fills HP and MP to the standard.
            request = AgentSupplyReadinessRuntime.select(entry, agent, nowMs);
            if (request == null) {
                if (hasPotionRequest(planning)) {
                    dutyHolder = AgentSupplyReadiness.standing(agent.getId());
                    dropRestoredPotionRequests(planning, evaluations, agent, dutyHolder != null);
                }
                signal = evaluations.next();
                request = signal == null
                        ? null : selectRequest(planning, execution, agent, nowMs, signal.category());
                if (signal != null && request == null) {
                    evaluations.resolve(signal.category());
                }
                if (request == null) {
                    request = selectRequest(planning, execution, agent, nowMs, null);
                }
            }
        }

        if (request == null) {
            if (!execution.isActive()) {
                return false;
            }
            if (execution.phase() != AgentSupplyProcurementState.Phase.RETURNING
                    && execution.phase() != AgentSupplyProcurementState.Phase.STALLED) {
                stall(entry, agent, planning, execution,
                        "supply request expired before targets were restored", nowMs);
            }
            // The shop leg is over or given up: a request that resolved meanwhile (the
            // purchase already restored the reserve) must not strand the trip home.
            return execution.phase() != AgentSupplyProcurementState.Phase.RETURNING
                    || returnToPlan(entry, agent, planning, execution, nowMs);
        }

        if (!execution.isActive()) {
            boolean readinessTrip = AgentSupplyReadinessRuntime.readiness(request.requestId());
            AgentSupplyReadinessRuntime.CriticalGate gate = dutyHolder != null && potion(request.category())
                    ? AgentSupplyReadinessRuntime.criticalGate(entry, agent, dutyHolder, request, nowMs)
                    : AgentSupplyReadinessRuntime.CriticalGate.ALLOW;
            if (gate != AgentSupplyReadinessRuntime.CriticalGate.ALLOW) {
                // It cannot pay even for the potions back to POT_STOP: it never walks to a shop. Out in
                // the field it still asks its party, once, as before; in a town it does not (it says it
                // cannot afford them) and waits until its purse grows.
                if (gate == AgentSupplyReadinessRuntime.CriticalGate.ASK_ONLY) {
                    awaitingPartySupply(entry, agent, request, execution, nowMs);
                }
                return false;
            }
            if (!readinessTrip && dutyHolder == null && potion(request.category()) && !selfSustaining(entry)
                    && !paysForOne(entry, agent, request, execution, nowMs)) {
                return false;
            }
            if (awaitingPartySupply(entry, agent, request, execution, nowMs)) {
                return false;
            }
            if (!begin(entry, agent, request, execution, nowMs)) {
                if (readinessTrip) {
                    AgentSupplyReadinessRuntime.beginFailed(entry, agent, nowMs);
                    return false;
                }
                // begin() scans the local shops first; retrying a refused start every tick
                // repeats that scan for as long as the shortage lasts.
                execution.suppress(request.category(),
                        nowMs + AgentSupplyRecoveryPolicy.failedProcurementCooldownMs());
                log.warn("Agent '{}' could not start {} resupply; suppressing the category for {} ms",
                        agent.getName(), request.category(),
                        AgentSupplyRecoveryPolicy.failedProcurementCooldownMs());
                return false;
            }
            evaluations.resolve(request.category());
            AgentSupplyReadinessRuntime.ownTrip(entry);
            if (readinessTrip) {
                AgentSupplyReadinessRuntime.began(entry, agent, request, execution, nowMs);
            }
        }

        return switch (execution.phase()) {
            case TRAVEL_TO_SUPPLIER -> travelToSupplier(entry, agent, planning, execution, nowMs);
            case SHOPPING -> shop(entry, agent, planning, execution, nowMs);
            case RETURNING -> returnToPlan(entry, agent, planning, execution, nowMs);
            case RESTING -> restForRecovery(entry, agent, planning, execution, request, nowMs);
            case INCOME_RECOVERY -> recoverIncome(entry, agent, planning, execution, request, nowMs);
            case STALLED -> true;
            case IDLE -> false;
        };
    }

    private static boolean releaseInapplicableRestoredMaintenance(
            AgentRuntimeEntry entry, Character agent, long nowMs) {
        return releaseInapplicableRestoredMaintenance(
                entry,
                agent,
                entry.capabilityStates().require(AgentResourcePlanningState.STATE_KEY),
                entry.capabilityStates().require(AgentSupplyMaintenanceEvaluationState.STATE_KEY),
                nowMs);
    }

    private static boolean releaseInapplicableRestoredMaintenance(
            AgentRuntimeEntry entry,
            Character agent,
            AgentResourcePlanningState planning,
            AgentSupplyMaintenanceEvaluationState evaluations,
            long nowMs) {
        AgentObjectiveDefinition active = AgentObjectiveKernel.active(entry);
        if (active == null || !"maintenance.resupply".equals(active.type())
                || active.objectiveId().contains(AgentSupplyReadinessRuntime.REQUEST_PREFIX)) {
            // A readiness trip is the host's duty, not a beginner's reserve: it is never cancelled here.
            return false;
        }
        AgentResourceCategory category = java.util.Arrays.stream(
                        new AgentResourceCategory[]{
                                AgentResourceCategory.HP_POTION,
                                AgentResourceCategory.MP_POTION})
                .filter(candidate -> active.objectiveId().contains(':' + candidate.name() + ':'))
                .findFirst().orElse(null);
        if (category == null
                || AgentSupplyRecoveryPolicy.requiresAutomaticReserve(agent, category)) {
            return false;
        }
        planning.resolve(category);
        evaluations.resolve(category);
        return AgentObjectiveKernel.finishAndResume(
                entry, active.objectiveId(), AgentObjectiveStatus.CANCELLED,
                "beginner progression does not require a potion reserve", nowMs);
    }

    private static AgentProcurementRequest selectRequest(AgentResourcePlanningState planning,
                                                         AgentSupplyProcurementState execution,
                                                         Character agent,
                                                         long nowMs,
                                                         AgentResourceCategory category) {
        return planning.procurementSnapshot().values().stream()
                .filter(candidate -> candidate.expiresAtMs() >= nowMs)
                .filter(candidate -> !execution.suppressed(candidate.category(), nowMs))
                .filter(candidate -> candidate.urgency().ordinal() >= AgentSupplyUrgency.CRITICAL.ordinal())
                .filter(candidate -> candidate.permittedMethods().contains(AgentProcurementMethod.NPC_SHOP))
                .filter(candidate -> AgentSupplyRecoveryPolicy.requiresAutomaticReserve(
                        agent, candidate.category()))
                .filter(candidate -> category == null || candidate.category() == category)
                .max(Comparator.comparingInt(candidate -> candidate.urgency().ordinal()))
                .orElse(null);
    }

    /**
     * The request the trip under way serves: a readiness trip's own while its time is not up (null after: the trip
     * stalls as expired), else the planning request of its category.
     */
    private static AgentProcurementRequest activeRequest(AgentRuntimeEntry entry,
                                                         AgentResourcePlanningState planning,
                                                         AgentSupplyProcurementState execution,
                                                         long nowMs) {
        if (AgentSupplyReadinessRuntime.readiness(execution.requestId())) {
            return AgentSupplyReadinessRuntime.activeRequest(entry, execution.requestId(), nowMs);
        }
        return planning.procurement(execution.category());
    }

    /**
     * Its owner gave it a movement order (follow, stop, move here, hunt here, patrol) while it was on a readiness trip:
     * the order wins. The trip is given up where it stands, ending in the mode the order asks for ({@code follow}), and
     * counts as interrupted (a short trip's cooldown, no party ask, no broke line). A critical trip is left alone.
     * False when no readiness trip was under way. Thread-safe: it only marks the trip, the Agent tick ends it.
     */
    public static boolean ownerCalledBack(AgentRuntimeEntry entry, boolean follow) {
        AgentSupplyProcurementState execution = entry == null ? null
                : entry.capabilityStates().find(AgentSupplyProcurementState.STATE_KEY).orElse(null);
        if (execution == null || !execution.isActive() || execution.abandoned()
                || !AgentSupplyReadinessRuntime.readiness(execution.requestId())) {
            return false;
        }
        execution.markRecalled("its owner called it back");
        execution.rememberForegroundMode(follow, false);
        log.info("Agent '{}' was called back from its readiness trip {} by its owner", entry.bot() == null ? "?"
                : entry.bot().getName(), execution.requestId());
        return true;
    }

    private static boolean potion(AgentResourceCategory category) {
        return category == AgentResourceCategory.HP_POTION || category == AgentResourceCategory.MP_POTION;
    }

    private static boolean hasPotionRequest(AgentResourcePlanningState planning) {
        return critical(planning.procurement(AgentResourceCategory.HP_POTION))
                || critical(planning.procurement(AgentResourceCategory.MP_POTION));
    }

    private static boolean critical(AgentProcurementRequest request) {
        return request != null && request.urgency().ordinal() >= AgentSupplyUrgency.CRITICAL.ordinal();
    }

    /**
     * A critical potion request that its potions no longer bear out (AgentPotionReserve.tripNeeded) is resolved, so it
     * never starts a trip or a party ask of its own: once they number POT_STOP again (a readiness visit, a share, or the
     * other kind's shop visit, which buys HP and MP both, filled them since it was planned), and for an Agent with no
     * standing duty also once the reserve the shop buys to is met. Found live 2026-10-05: an MP trip went out on a
     * request planned before the HP visit had already bought the MP (40 -> 49, 25 -> 25), and one with twelve bars of
     * MP in nine potions went out every five minutes to buy nothing (9 -> 9).
     */
    private static void dropRestoredPotionRequests(AgentResourcePlanningState planning,
                                                   AgentSupplyMaintenanceEvaluationState evaluations,
                                                   Character agent,
                                                   boolean dutyHolder) {
        for (AgentResourceCategory category : new AgentResourceCategory[]{
                AgentResourceCategory.HP_POTION, AgentResourceCategory.MP_POTION}) {
            if (critical(planning.procurement(category))
                    && !AgentPotionReserve.tripNeeded(agent, category, dutyHolder)) {
                planning.resolve(category);
                evaluations.resolve(category);
            }
        }
    }

    /**
     * A companion following its owner asks the owner and party for the supply first and stays
     * with them; it leaves for a shop only when nobody shared within the wait.
     */
    private static boolean awaitingPartySupply(AgentRuntimeEntry entry,
                                               Character agent,
                                               AgentProcurementRequest request,
                                               AgentSupplyProcurementState execution,
                                               long nowMs) {
        if (selfSustaining(entry)
                || AgentSupplyReadinessRuntime.readiness(request.requestId())
                || !AgentModeStateRuntime.following(entry)
                || AgentRelationshipRuntime.followTarget(entry) == null) {
            return false;
        }
        long askedAtMs = execution.partyAskedAtMs(request.category());
        if (askedAtMs < 0L) {
            execution.markPartyAsked(request.category(), nowMs);
            askPartyForSupply(entry, agent, request.category());
            log.info("Agent '{}' is low on {} and asked its party before leaving to shop",
                    agent.getName(), request.category());
            return true;
        }
        return nowMs < askedAtMs + AgentSupplyRecoveryPolicy.partySupplyWaitMs();
    }

    /**
     * Whether an ordinary potion trip may set off: its purse less its wallet reserve pays for one potion of the kind as
     * the visit buys them (AgentShopService.ordinaryPotionPrice) at the supplier begin() would pick, or no supplier or
     * price is known (begin() and the visit decide as before). A purse within its reserve buys nothing whatever the
     * price, so no shop is looked at for it. A refusal asks the party once, as a trip given up does, and holds until the
     * purse less the reserve reaches that price or the Agent carries more of the kind; an allowance is looked at again
     * after a readiness check interval. Found live 2026-10-13: SilentSin, Lv36 with 1,600-1,675 mesos under a 2,300
     * reserve, walked to Ellinia's potion shop every 8-10 minutes for MP potions it could not buy, and every bench
     * slice (a fresh session, without the cooldown of the last trip given up) set off again at once.
     */
    private static boolean paysForOne(AgentRuntimeEntry entry,
                                      Character agent,
                                      AgentProcurementRequest request,
                                      AgentSupplyProcurementState execution,
                                      long nowMs) {
        AgentResourceCategory category = request.category();
        int count = AgentSupplyInventorySnapshot.quantity(agent, category);
        int mesos = Math.max(0, agent.getMeso());
        int reserve = AgentSupplyRecoveryPolicy.minimumWalletReserve(agent);
        long spendable = (long) mesos - reserve;
        AgentSupplyProcurementState.AffordCheck last = execution.affordCheck(category);
        if (last != null && last.allowed() && nowMs < last.untilMs()) {
            return true;
        }
        if (last != null && !last.allowed() && spendable < last.price() && count <= last.countAt()) {
            return false;
        }
        AgentCareerBuildBundle bundle = entry.capabilityStates().require(
                AgentCareerProgressionState.STATE_KEY).bundle();
        AgentCareerShopCatalog.ShopStop stop = bundle == null ? null : AgentCareerShopCatalog.forSupply(
                bundle, category, agent.getMapId(), routeHops(entry, nowMs));
        int price = 1; // within its reserve no potion is bought
        if (stop == null) {
            price = -1; // begin() finds no supplier either and asks the party, as before
        } else if (spendable > 0L) {
            Shop shop = AgentShopGatewayRuntime.shop().findForNpc(stop.npcId());
            price = AgentShopService.ordinaryPotionPrice(agent, shop, category == AgentResourceCategory.HP_POTION);
        }
        if (price <= 0 || spendable >= price) {
            execution.affordCheck(category, new AgentSupplyProcurementState.AffordCheck(
                    true, nowMs + AgentSupplyReadiness.checkIntervalMs(), 0, count));
            return true;
        }
        execution.affordCheck(category, new AgentSupplyProcurementState.AffordCheck(false, 0L, price, count));
        if (spendable <= 0L) {
            log.info("Agent '{}' cannot pay for {}: mesos {} are within its wallet reserve of {}; no shop trip until"
                    + " it can", agent.getName(), category, mesos, reserve);
        } else {
            log.info("Agent '{}' cannot pay for one {} at NPC {} ({} mesos): mesos {} less its wallet reserve of {}"
                    + " leave {}; no shop trip until it can", agent.getName(), category, stop.npcId(), price, mesos,
                    reserve, spendable);
        }
        if (execution.partyAskedAtMs(category) < 0L) {
            execution.markPartyAsked(category, nowMs);
            askPartyForSupply(entry, agent, category);
        }
        return false;
    }

    /**
     * True while the Agent's supply trip walks to a supplier on a map other than {@code mapId}: a shop it passes on the
     * way is not its stop (AgentShopService.onMapChange).
     */
    public static boolean travellingPast(AgentRuntimeEntry entry, int mapId) {
        AgentSupplyProcurementState execution = entry == null ? null
                : entry.capabilityStates().find(AgentSupplyProcurementState.STATE_KEY).orElse(null);
        return execution != null && execution.isActive()
                && execution.phase() == AgentSupplyProcurementState.Phase.TRAVEL_TO_SUPPLIER
                && execution.supplierMapId() != mapId;
    }

    static boolean begin(AgentRuntimeEntry entry,
                         Character agent,
                         AgentProcurementRequest request,
                         AgentSupplyProcurementState execution,
                         long nowMs) {
        AgentShopService.onMapChange(entry, agent, AgentInventoryGatewayRuntime.inventory());
        if (AgentShopStateRuntime.shopVisitPending(entry)
                && !AgentShopService.pendingVisitStocks(entry, agent, request.category())) {
            // A visit its own map opened for something else (stars to refill, any shop recharges) is no supplier of
            // this trip's: live 10-26..29, Gikoel and HaaTheMage adopted one at El Moth 1032103 on 101010102, a scroll
            // seller, for MP potions every six minutes, bought none, gave up and suppressed, and came back. The trip
            // walks to a shop that sells them, whose visit refills too.
            log.info("Agent '{}' passes NPC {} on map {} for its {} resupply: that shop sells none",
                    agent.getName(), AgentShopService.pendingVisitNpcId(entry, agent), agent.getMapId(),
                    request.category());
            AgentShopService.cancelShopVisit(entry);
        }
        int supplierMapId = agent.getMapId();
        int supplierNpcId = 0;
        AgentSupplyProcurementState.Phase phase = AgentSupplyProcurementState.Phase.SHOPPING;
        if (!AgentShopStateRuntime.shopVisitPending(entry)) {
            AgentCareerBuildBundle bundle = entry.capabilityStates().require(
                    AgentCareerProgressionState.STATE_KEY).bundle();
            if (bundle == null) {
                return false;
            }
            AgentCareerShopCatalog.ShopStop stop = supplier(entry, agent, bundle, request.category(), nowMs);
            if (stop == null) {
                // Off every portal graph (a party quest's stages, Ereve), behind a one-way portal
                // outside Victoria that no free leg leads back through, behind a quest gate it has not
                // opened, or cut off by blocked portals: a trip toward a shop the router cannot reach
                // (or cannot come back from) only strands it.
                log.info("Agent '{}' has no {} supplier the portal router can reach from map {}; asking the party instead",
                        agent.getName(), request.category(), agent.getMapId());
                if (execution.partyAskedAtMs(request.category()) < 0L
                        && !AgentSupplyReadinessRuntime.readiness(request.requestId())) {
                    askPartyForSupply(entry, agent, request.category());
                }
                return false;
            }
            int hostileMapId = hostileMapOnTheWay(entry, agent, stop.mapId(), nowMs);
            AgentSupplyRideStop ride = hostileMapId > 0
                    ? affordableRide(entry, agent, request.category(), nowMs) : null;
            if (hostileMapId > 0 && ride == null) {
                log.info("Agent '{}' stays on map {} instead of walking to its {} supplier on map {}: HP {}/{} and no"
                                + " HP potion, and monsters spawn on map {} on the way", agent.getName(),
                        agent.getMapId(), request.category(), stop.mapId(), agent.getHp(), agent.getCurrentMaxHp(),
                        hostileMapId);
                return false;
            }
            if (ride != null) {
                log.info("Agent '{}' rides to its {} supplier on map {} ({}-meso fare) instead of walking to map {}:"
                                + " HP {}/{} and no HP potion, and monsters spawn on map {} on the way",
                        agent.getName(), request.category(), ride.mapId(), ride.fare(), stop.mapId(), agent.getHp(),
                        agent.getCurrentMaxHp(), hostileMapId);
            }
            supplierMapId = ride != null ? ride.mapId() : stop.mapId();
            supplierNpcId = ride != null ? ride.npcId() : stop.npcId();
            phase = supplierMapId == agent.getMapId()
                    ? AgentSupplyProcurementState.Phase.SHOPPING
                    : AgentSupplyProcurementState.Phase.TRAVEL_TO_SUPPLIER;
        } else {
            // The trip adopts the visit onMapChange opened, and its shopkeeper: a retry after that visit ends
            // BLOCKED or CANCELLED asks the same shopkeeper (live, NPC 0 gave the trip up as "unavailable").
            supplierNpcId = AgentShopService.pendingVisitNpcId(entry, agent);
        }

        String maintenanceId = OBJECTIVE_PREFIX + request.requestId();
        AgentObjectiveDefinition maintenance = new AgentObjectiveDefinition(
                maintenanceId, "maintenance.resupply", 1_000, request.expiresAtMs(), 2,
                AgentObjectiveSource.RECOVERY_POLICY, "supply-procurement-v2",
                request.objectiveId().isBlank() ? maintenanceId : request.objectiveId());
        AgentObjectiveDefinition foreground = AgentObjectiveKernel.active(entry);
        String parentCorrelationId = foreground == null ? request.objectiveId()
                : foreground.correlationId();
        AgentRemediationFrame remediation = new AgentRemediationFrame(
                "resupply:" + request.requestId(),
                AgentRemediationKind.LOW_SUPPLIES,
                maintenanceId,
                parentCorrelationId == null ? "" : parentCorrelationId,
                1,
                nowMs,
                request.expiresAtMs(),
                Map.of("resourceCategory", request.category().name(),
                        "targetQuantity", Integer.toString(request.quantity())));
        if (!AgentRemediationCoordinator.begin(entry, remediation, maintenance,
                request.category() + " is " + request.urgency(), nowMs)) {
            return false;
        }
        execution.start(request.requestId(), maintenanceId, request.category(), supplierMapId,
                supplierNpcId, agent.getMapId(), phase,
                AgentSupplyInventorySnapshot.quantity(agent, request.category()),
                Math.max(0, agent.getMeso()));
        execution.rememberForegroundMode(
                AgentModeStateRuntime.following(entry), AgentModeStateRuntime.grinding(entry));
        journal(entry, agent, request, "started", "supply shortage interrupted foreground work",
                Map.of("phase", phase.name(),
                        "sourceMapId", Integer.toString(agent.getMapId()),
                        "supplierMapId", Integer.toString(supplierMapId),
                        "quantityBefore", Integer.toString(execution.quantityBefore()),
                        "mesosBefore", Integer.toString(execution.mesosBefore())), nowMs);
        log.info("Agent '{}' suspended foreground work for {} resupply: phase={} sourceMap={} supplierMap={} supplierNpc={} existingShopVisit={}",
                agent.getName(), request.category(), phase, agent.getMapId(), supplierMapId,
                supplierNpcId, AgentShopStateRuntime.shopVisitPending(entry));
        if (AgentShopStateRuntime.shopVisitPending(entry)) {
            execution.markShopRequested();
        }
        return true;
    }

    private static boolean travelToSupplier(AgentRuntimeEntry entry,
                                            Character agent,
                                            AgentResourcePlanningState planning,
                                            AgentSupplyProcurementState execution,
                                            long nowMs) {
        if (!keepSupplierWithinReach(entry, agent, planning, execution, nowMs)) {
            return true;
        }
        int hostileMapId = hostileMapOnTheWay(entry, agent, execution.supplierMapId(), nowMs);
        if (hostileMapId > 0) {
            AgentSupplyRideStop ride = affordableRide(entry, agent, execution.category(), nowMs);
            if (ride == null) {
                return giveUpWhereItStands(entry, agent, planning, execution, "HP " + agent.getHp() + "/"
                        + agent.getCurrentMaxHp() + " and no HP potion on map " + agent.getMapId()
                        + ", where no monsters spawn, with monsters on map " + hostileMapId + " ahead", nowMs);
            }
            int hops = supplierHops(entry, agent, ride.mapId(), nowMs);
            log.info("Agent '{}' switched {} resupply from supplier map {} to the ride to map {} ({} hops, {}-meso"
                            + " fare): HP {}/{} and no HP potion, with monsters on map {} ahead", agent.getName(),
                    execution.category(), execution.supplierMapId(), ride.mapId(), hops, ride.fare(), agent.getHp(),
                    agent.getCurrentMaxHp(), hostileMapId);
            execution.redirectSupplier(ride.mapId(), ride.npcId(), hops, agent.getMapId());
        }
        // Only the supplier a ride reaches is paid for; every other is walked to, by the legs that cost nothing where
        // no portal leads on (freeRideHops), so a supply trip never crosses the sea.
        AgentRouteOutcome outcome = AgentPotionSupplierCatalog.rideLegTo(execution.supplierMapId()) != null
                ? AgentPrimitiveCapabilityGatewayRuntime.gateway().rideTo(
                entry, agent, execution.supplierMapId(), nowMs, rideBudget(agent))
                : walkOrRideFree(entry, agent, execution.supplierMapId(), nowMs);
        if (outcome.status() == AgentRouteStatus.NO_ROUTE) {
            recordFailure(entry, agent, execution, AgentSupplyProcurementOutcome.Status.ROUTE_FAILED,
                    "no portal route reaches the selected supplier", nowMs);
            stall(entry, agent, planning, execution,
                    "no portal route reaches the selected supplier", nowMs);
            return true;
        }
        if (outcome.status() != AgentRouteStatus.ARRIVED) {
            String stuck = noProgress(agent, execution, outcome,
                    AgentSupplyProcurementOutcome.NO_PROGRESS_TOWARD_SUPPLIER, nowMs);
            if (stuck != null) {
                avoidStalledHop(entry, agent, outcome, nowMs);
                recordFailure(entry, agent, execution, AgentSupplyProcurementOutcome.Status.ROUTE_FAILED,
                        stuck, nowMs);
                stall(entry, agent, planning, execution, stuck, nowMs);
            }
            return true;
        }
        AgentShopStateRuntime.setShopSellTrashPending(entry, true);
        if (!AgentShopService.requestVisitAtNpc(entry, agent, execution.supplierNpcId(),
                AgentSupplyRecoveryPolicy.minimumWalletReserve(agent))) {
            recordFailure(entry, agent, execution, AgentSupplyProcurementOutcome.Status.SHOP_FAILED,
                    "selected supplier NPC is unavailable", nowMs);
            stall(entry, agent, planning, execution,
                    "selected supplier NPC is unavailable", nowMs);
            return true;
        }
        execution.markShopRequested();
        return true;
    }

    /**
     * Keeps the trip on a supplier the router reaches without a detour. A portal that keeps
     * refusing entry is blocked for a while and the router walks around it, which from
     * Kerning's outskirts means twenty maps through Lith Harbor and Henesys. The trip may
     * never become longer than it was when it started (a stray step through a portal on the
     * way stays inside that, and the first step off the map it was measured on may add one
     * hop: the portal its last walk was already taking); otherwise switch to a supplier
     * within that length or give the trip up. Only a self-sustaining session accepts the
     * detour. Returns false when the trip was given up.
     */
    private static boolean keepSupplierWithinReach(AgentRuntimeEntry entry,
                                                   Character agent,
                                                   AgentResourcePlanningState planning,
                                                   AgentSupplyProcurementState execution,
                                                   long nowMs) {
        int budget = execution.supplierHopBudget();
        int hops = supplierHops(entry, agent, execution.supplierMapId(), nowMs);
        boolean firstStep = budget >= 0 && execution.firstStepOffHopBudgetMap(agent.getMapId());
        if (hops >= 0 && (budget < 0 || hops <= budget)) {
            if (budget < 0) {
                execution.setSupplierHopBudget(hops, agent.getMapId());
            }
            return true;
        }
        if (firstStep && hops == budget + 1) {
            // The portal its last walk (or the walk a ride switch replaced) was already taking. Live 2026-11-02: 18 of
            // 22 trips that "needed one hop more" gave up 0.2-6 s after they set out, BigCookie's sauna ride twice.
            execution.remeasureAfterFirstStep(hops);
            return true;
        }
        boolean selfSustaining = selfSustaining(entry);
        AgentCareerBuildBundle bundle = entry.capabilityStates().require(
                AgentCareerProgressionState.STATE_KEY).bundle();
        AgentCareerShopCatalog.ShopStop nearer = bundle == null ? null
                : supplier(entry, agent, bundle, execution.category(), nowMs);
        int nearerHops = nearer == null ? -1
                : AgentVictoriaRouteRuntime.freeRideHops(entry, agent.getMapId(), nearer.mapId(), nowMs);
        String change = hops < 0 ? "no longer has a route"
                : "needs " + hops + " portal hops, more than the " + budget + " the trip started with";
        if (nearer != null && nearer.mapId() != execution.supplierMapId()
                && (selfSustaining || budget < 0 || nearerHops <= budget)) {
            log.info("Agent '{}' switched {} resupply from supplier map {} to map {} ({} portal hops): the first supplier {}",
                    agent.getName(), execution.category(), execution.supplierMapId(),
                    nearer.mapId(), nearerHops, change);
            execution.redirectSupplier(nearer.mapId(), nearer.npcId(),
                    selfSustaining || budget < 0 ? nearerHops : budget, agent.getMapId());
            return true;
        }
        if (hops >= 0 && selfSustaining) {
            execution.setSupplierHopBudget(hops, agent.getMapId());
            return true;
        }
        String reason = hops < 0 ? "no portal route reaches the selected supplier"
                : "the route to the selected supplier " + change;
        recordFailure(entry, agent, execution, AgentSupplyProcurementOutcome.Status.ROUTE_FAILED,
                reason, nowMs);
        stall(entry, agent, planning, execution, reason, nowMs);
        return false;
    }

    /**
     * Why the walk counts as stuck: it has stood on one map for TRAVEL_NO_PROGRESS_MS without crossing to another
     * (live 2026-10-09: four companions held at Another Entrance's arrival portal for 8+ minutes, the router walking
     * them toward a portal their navigation could not reach, with no line logged). Null while it still has time; else
     * {@code stalled} ("no progress toward ...") and where it stood.
     */
    private static String noProgress(Character agent,
                                     AgentSupplyProcurementState execution,
                                     AgentRouteOutcome outcome,
                                     String stalled,
                                     long nowMs) {
        long stalledMs = execution.travelStalledMs(agent.getMapId(), nowMs);
        if (stalledMs < AgentSupplyRecoveryPolicy.travelNoProgressMs()) {
            return null;
        }
        return stalled + ": " + stalledMs + " ms on map " + agent.getMapId()
                + " without reaching " + (stalledHop(agent, outcome)
                ? "its portal to map " + outcome.nextMapId() : "its next portal");
    }

    /** True when the route named the next map it was walking this map's portal to. */
    private static boolean stalledHop(Character agent, AgentRouteOutcome outcome) {
        return outcome.sourceMapId() == agent.getMapId() && outcome.nextMapId() >= 0
                && outcome.nextMapId() != outcome.sourceMapId();
    }

    /**
     * Keeps this Agent's route off the hop it stood before for STALLED_HOP_BLOCK_MS, so its next trip after the
     * cooldown takes another supplier or way, or asks its party when none is left, instead of walking into the same
     * hold again (a walk out, TRAVEL_NO_PROGRESS_MS standing, a warp back and a party ask, over and over).
     */
    private static void avoidStalledHop(AgentRuntimeEntry entry,
                                        Character agent,
                                        AgentRouteOutcome outcome,
                                        long nowMs) {
        if (!stalledHop(agent, outcome)) {
            return;
        }
        AgentVictoriaRouteRuntime.avoidHop(entry, outcome.sourceMapId(), outcome.nextMapId(),
                nowMs + AgentSupplyRecoveryPolicy.stalledHopBlockMs());
    }

    /**
     * The walk back stood on one map for TRAVEL_NO_PROGRESS_MS, or a restocked one found no route back: the plan
     * resumes where the Agent stands. After a purchase the trip still succeeded, so it neither waits out a cooldown nor
     * asks the party for potions it carries; a trip already given up ends as one.
     */
    private static boolean resumeWhereItStands(AgentRuntimeEntry entry,
                                               Character agent,
                                               AgentResourcePlanningState planning,
                                               AgentSupplyProcurementState execution,
                                               String stuck,
                                               long nowMs) {
        log.warn("Agent '{}' stopped walking back to map {} after its {} resupply ({}): {}",
                agent.getName(), execution.returnMapId(), execution.category(),
                execution.abandoned() ? "not restocked" : "restocked", stuck);
        if (execution.abandoned()) {
            return finishAbandoned(entry, agent, planning, execution, nowMs);
        }
        finish(entry, agent, planning, execution, AgentObjectiveStatus.SUCCEEDED,
                "shop transaction completed; plan resumed where it stands: " + stuck, nowMs);
        return false;
    }

    /** True once the Agent stands again after dying since its trip began; never while it lies dead. */
    private static boolean diedOnTheTrip(Character agent, AgentSupplyProcurementState execution) {
        return execution.isActive() && execution.phase() != AgentSupplyProcurementState.Phase.STALLED
                && execution.diedOnMapId() >= 0 && agent.isAlive();
    }

    /**
     * The Agent died since its trip began and stands again where it respawned (its last map's return map, at the
     * respawn HP): the trip ends there. Live 2026-11-01 (77666f9fc) the citizen SpearArcher, Lv70 with no potions,
     * set off from Cold Cradle (105090311) for Ant Tunnel Park's store (105070001), died in the Ant Tunnel, respawned
     * in Sleepywood and walked straight back in at 50 HP, over and over for 50+ minutes: the trip outlived every
     * death, and its no-progress watchdog starts again on every map. A walk back ends as one that stood still does
     * (restocked, the plan resumes where it stands); a trip that had not bought is given up where it stands, without
     * the walk back through the maps it died on. Its next trip sets off from where it respawned, toward the supplier
     * nearest there.
     */
    private static boolean endAfterDeath(AgentRuntimeEntry entry,
                                         Character agent,
                                         AgentResourcePlanningState planning,
                                         AgentSupplyProcurementState execution,
                                         long nowMs) {
        String died = "died on map " + execution.diedOnMapId();
        String respawned = " and respawned on map " + agent.getMapId();
        if (execution.phase() == AgentSupplyProcurementState.Phase.RETURNING) {
            return resumeWhereItStands(entry, agent, planning, execution, died + " on the way" + respawned, nowMs);
        }
        return giveUpWhereItStands(entry, agent, planning, execution,
                died + " on its way to the supplier on map " + execution.supplierMapId() + respawned, nowMs);
    }

    /**
     * Gives the trip up where the Agent stands, with no walk back to the map it left (it would cross what it could not
     * cross), and asks the party as a trip given up does. Not suppressed: the next trip sets off from here, where
     * {@link #hostileMapOnTheWay} keeps it while it cannot walk out. A self-sustaining session stalls, as its trips do
     * on any failure.
     */
    private static boolean giveUpWhereItStands(AgentRuntimeEntry entry,
                                               Character agent,
                                               AgentResourcePlanningState planning,
                                               AgentSupplyProcurementState execution,
                                               String reason,
                                               long nowMs) {
        log.warn("Agent '{}' gave its {} resupply up where it stands on map {}: {}", agent.getName(),
                execution.category(), agent.getMapId(), reason);
        if (AgentShopStateRuntime.shopVisitPending(entry)) {
            AgentShopService.cancelShopVisit(entry);
        }
        recordFailure(entry, agent, execution, AgentSupplyProcurementOutcome.Status.ROUTE_FAILED, reason, nowMs);
        if (selfSustaining(entry)) {
            stall(entry, agent, planning, execution, reason, nowMs);
            return true;
        }
        // stop() clears the follow target; keep it so the Agent can rejoin its leader.
        Character followTarget = AgentRelationshipRuntime.followTarget(entry);
        AgentPrimitiveCapabilityGatewayRuntime.gateway().stop(entry);
        AgentRelationshipRuntime.setFollowTarget(entry, followTarget);
        execution.markAbandoned(reason);
        return finishAbandoned(entry, agent, planning, execution, nowMs);
    }

    /**
     * The first map on the walk from where the Agent stands to {@code destinationMapId} where monsters spawn, while it
     * should not set out on that walk: under CRITICAL_HP_PERCENT of its HP, with no HP potion to drink, on a map where
     * none spawn (a town, a shop), every hit out there takes HP it cannot win back. -1 when it may walk: its
     * destination is its map, its HP or a potion carries it, it already stands among monsters (walking on is its way
     * out), or no map on the way spawns any (a town's shop next door). At Sleepywood's respawn HP (50) the walk down
     * to Ant Tunnel Park's store died in the Ant Tunnel, again and again (live 2026-11-01).
     */
    private static int hostileMapOnTheWay(AgentRuntimeEntry entry, Character agent, int destinationMapId, long nowMs) {
        if (destinationMapId == agent.getMapId() || !AgentSupplyRecoveryPolicy.criticallyLowHp(agent)
                || !monsterFree(agent.getMap())
                || AgentSupplyInventorySnapshot.quantity(agent, AgentResourceCategory.HP_POTION) > 0) {
            return -1;
        }
        return firstMapWithSpawns(agent,
                AgentVictoriaRouteRuntime.plannedRoute(entry, agent.getMapId(), destinationMapId, nowMs));
    }

    /** The first map {@code way} enters where monsters spawn, or -1. */
    static int firstMapWithSpawns(Character agent, List<AgentVictoriaRouteRuntime.PlannedStep> way) {
        int world = AgentClientGatewayRuntime.clients().world(agent);
        int channel = AgentClientGatewayRuntime.clients().channel(agent);
        for (AgentVictoriaRouteRuntime.PlannedStep step : way) {
            MapleMap map = AgentMapGatewayRuntime.map().resolveMap(world, channel, step.toMapId());
            if (map != null && !monsterFree(map)) {
                return step.toMapId();
            }
        }
        return -1;
    }

    /**
     * Where a potion trip goes while {@link #hostileMapOnTheWay} holds its walk: a supplier only a ride reaches, by a
     * way with no monsters on it (AgentSupplyRideStop.nearest), when its purse less its wallet reserve pays the fare
     * and one potion there. Null when none is in reach or it cannot pay. Live 2026-11-01: SpearArcher, Lv70, respawned
     * in Sleepywood at 50 of 5,111 HP with nothing to drink; every walk to a shop crosses the Ant Tunnel or the forest,
     * and passive regen takes about 38 minutes to get it over CRITICAL_HP_PERCENT. The Hotel next door takes it into
     * the Regular Sauna for 499 mesos, where Mr. Sweatbottom sells potions, as a player there would go.
     */
    private static AgentSupplyRideStop affordableRide(AgentRuntimeEntry entry,
                                                      Character agent,
                                                      AgentResourceCategory category,
                                                      long nowMs) {
        AgentSupplyRideStop ride = potion(category) ? AgentSupplyRideStop.nearest(entry, agent, nowMs) : null;
        if (ride == null) {
            return null;
        }
        int reserve = AgentSupplyRecoveryPolicy.minimumWalletReserve(agent);
        long spendable = (long) Math.max(0, agent.getMeso()) - reserve;
        int price = ride.price(agent, category);
        if (spendable < price) {
            log.info("Agent '{}' cannot ride to its {} supplier on map {}: the {}-meso fare and one potion there"
                            + " cost {}, and mesos {} less its wallet reserve of {} leave {}", agent.getName(), category,
                    ride.mapId(), ride.fare(), price, agent.getMeso(), reserve, spendable);
            return null;
        }
        return ride;
    }

    /** What the purse less the wallet reserve leaves for fares: a ride never spends the reserve. */
    private static long rideBudget(Character agent) {
        return Math.max(0L, (long) Math.max(0, agent.getMeso()) - AgentSupplyRecoveryPolicy.minimumWalletReserve(agent));
    }

    /**
     * Portal hops to the supplier (and the free legs where no portal leads on, AgentVictoriaRouteRuntime.freeRideHops),
     * as keepSupplierWithinReach weighs them; to one only a paid ride reaches, the hops to where the ride boards and
     * the ride as one more. -1 when nothing reaches it.
     */
    private static int supplierHops(AgentRuntimeEntry entry, Character agent, int supplierMapId, long nowMs) {
        AgentTravelLegCatalog.Leg ride = supplierMapId == agent.getMapId() ? null
                : AgentPotionSupplierCatalog.rideLegTo(supplierMapId);
        if (ride == null) {
            return AgentVictoriaRouteRuntime.freeRideHops(entry, agent.getMapId(), supplierMapId, nowMs);
        }
        int walk = AgentVictoriaRouteRuntime.routeHops(entry, agent.getMapId(), ride.fromMapId(), nowMs);
        return walk < 0 ? -1 : walk + 1;
    }

    /**
     * The shop a trip of {@code category} walks to from where the Agent stands: the nearest town shop for potions, and for
     * a claw's throwing stars when it carries a stack any shop refills (AgentShopService.refillsCarriedStarsAtAnyShop);
     * else the career shop. Null when the router reaches none.
     */
    private static AgentCareerShopCatalog.ShopStop supplier(AgentRuntimeEntry entry,
                                                            Character agent,
                                                            AgentCareerBuildBundle bundle,
                                                            AgentResourceCategory category,
                                                            long nowMs) {
        boolean refillsCarriedStacks = category == AgentResourceCategory.THROWING_STAR
                && AgentShopService.refillsCarriedStarsAtAnyShop(agent);
        return AgentCareerShopCatalog.forSupply(bundle, category, agent.getMapId(), routeHops(entry, nowMs),
                refillsCarriedStacks);
    }

    /**
     * travelTo while a portal path leads there, as before; where none does and free legs do (freeRideHops), the travel
     * that boards them, with nothing to spend.
     */
    private static AgentRouteOutcome walkOrRideFree(AgentRuntimeEntry entry,
                                                    Character agent,
                                                    int destinationMapId,
                                                    long nowMs) {
        int mapId = agent.getMapId();
        boolean rides = AgentVictoriaRouteRuntime.routeHops(entry, mapId, destinationMapId, nowMs) < 0
                && AgentVictoriaRouteRuntime.freeRideHops(entry, mapId, destinationMapId, nowMs) >= 0;
        return rides
                ? AgentPrimitiveCapabilityGatewayRuntime.gateway().rideTo(entry, agent, destinationMapId, nowMs, 0L)
                : AgentPrimitiveCapabilityGatewayRuntime.gateway().travelTo(entry, agent, destinationMapId, nowMs);
    }

    private static boolean monsterFree(MapleMap map) {
        return map != null && map.getMonsterSpawn().isEmpty();
    }

    private static IntBinaryOperator routeHops(AgentRuntimeEntry entry, long nowMs) {
        return (sourceMapId, destinationMapId) -> AgentVictoriaRouteRuntime.freeRideHops(
                entry, sourceMapId, destinationMapId, nowMs);
    }

    private static boolean shop(AgentRuntimeEntry entry,
                                Character agent,
                                AgentResourcePlanningState planning,
                                AgentSupplyProcurementState execution,
                                long nowMs) {
        if (!execution.shopRequested()) {
            if (nowMs < execution.shopRetryAtMs()) {
                return true;
            }
            AgentShopStateRuntime.setShopSellTrashPending(entry, true);
            if (!AgentShopService.requestVisitAtNpc(entry, agent, execution.supplierNpcId(),
                    AgentSupplyRecoveryPolicy.minimumWalletReserve(agent))) {
                recordFailure(entry, agent, execution, AgentSupplyProcurementOutcome.Status.SHOP_FAILED,
                        "selected supplier NPC is unavailable", nowMs);
                stall(entry, agent, planning, execution,
                        "selected supplier NPC is unavailable", nowMs);
                return true;
            }
            execution.markShopRequested();
        }
        if (AgentShopStateRuntime.shopVisitPending(entry)) {
            AgentShopService.tickShopVisit(entry, agent, AgentInventoryGatewayRuntime.inventory());
            return true;
        }
        AgentShopWorkflowPhase phase = AgentShopStateRuntime.workflow(entry).phase();
        if (phase == AgentShopWorkflowPhase.COMPLETED) {
            AgentProcurementRequest request = activeRequest(entry, planning, execution, nowMs);
            int after = AgentSupplyInventorySnapshot.quantity(agent, execution.category());
            // An ordinary potion trip is judged by the reserve the shop buys to; a readiness trip and an ammo trip by count.
            AgentPotionReserve reserve = potion(execution.category())
                    && !AgentSupplyReadinessRuntime.readiness(execution.requestId())
                    ? AgentPotionReserve.of(agent, execution.category()) : null;
            int target = request == null ? after : request.quantity() + execution.quantityBefore();
            log.info("Agent '{}' finished shopping at NPC {} on map {}: {} {} -> {} ({}), potions hp {} mp {},"
                            + " mesos {} -> {}", agent.getName(), execution.supplierNpcId(), agent.getMapId(),
                    execution.category(), execution.quantityBefore(), after,
                    reserve == null ? "target " + target
                            : "reserve " + reserve.capacity() + "/" + reserve.target(),
                    AgentSupplyInventorySnapshot.quantity(agent, AgentResourceCategory.HP_POTION),
                    AgentSupplyInventorySnapshot.quantity(agent, AgentResourceCategory.MP_POTION),
                    execution.mesosBefore(), Math.max(0, agent.getMeso()));
            // what the counter left counts, not what it drank since (low on MP, it drinks one the moment it has them)
            boolean restored = reserve == null ? after >= target : reserve.restoredSince(execution.quantityBefore())
                    || AgentShopStateRuntime.potionsRestoredAtCounter(entry,
                    execution.category() == AgentResourceCategory.HP_POTION);
            int unaffordable = reserve != null && !restored && after <= execution.quantityBefore()
                    ? unaffordablePrice(execution, agent) : 0;
            AgentSupplyProcurementOutcome outcome = AgentSupplyReadinessRuntime.judged(entry, agent, execution,
                    reconcile(execution, agent, after, restored, reserve != null, unaffordable, nowMs));
            execution.complete(outcome);
            journalOutcome(entry, agent, execution.requestId(), outcome);
            if (unaffordable > 0 && outcome.status() == AgentSupplyProcurementOutcome.Status.INSUFFICIENT_MESO
                    && !selfSustaining(entry)) {
                // its next trip waits for the purse to pay for one (paysForOne), past the cooldown stall sets
                execution.affordCheck(execution.category(),
                        new AgentSupplyProcurementState.AffordCheck(false, 0L, unaffordable, after));
            }
            if (!outcome.restored()) {
                // Resting and grinding for mesos keeps a companion away from its owner for many
                // minutes; only a self-sustaining session earns its own supplies that way.
                // Everyone else gives the trip up below, rejoins and asks the party.
                if (outcome.requiresRecoveryIncome() && selfSustaining(entry)) {
                    return beginRecovery(entry, agent, planning, execution, request, outcome, nowMs);
                }
                stall(entry, agent, planning, execution, outcome.reason(), nowMs);
                return true;
            }
            execution.markReturning();
            return true;
        }
        if (phase == AgentShopWorkflowPhase.BLOCKED || phase == AgentShopWorkflowPhase.CANCELLED) {
            String workflowReason = AgentShopStateRuntime.workflow(entry).reason();
            String reason = "shop transaction ended in " + phase
                    + (workflowReason == null || workflowReason.isBlank() ? "" : ": " + workflowReason);
            recordFailure(entry, agent, execution, AgentSupplyProcurementOutcome.Status.SHOP_FAILED,
                    reason, nowMs);
            if (execution.shopFailures() < AgentSupplyRecoveryPolicy.shopRetryLimit()) {
                execution.retryShopVisit(agent.getMapId() == execution.supplierMapId(),
                        nowMs + AgentSupplyRecoveryPolicy.shopRetryDelayMs());
                AgentProcurementRequest request = activeRequest(entry, planning, execution, nowMs);
                if (request != null) {
                    journal(entry, agent, request, "shop-retry", reason,
                            Map.of("shopFailures", Integer.toString(execution.shopFailures()),
                                    "retryLimit", Integer.toString(
                                            AgentSupplyRecoveryPolicy.shopRetryLimit())), nowMs);
                }
                log.info("Agent '{}' retrying supplier visit {}/{} after: {}",
                        agent.getName(), execution.shopFailures(),
                        AgentSupplyRecoveryPolicy.shopRetryLimit(), reason);
                return true;
            }
            stall(entry, agent, planning, execution, reason, nowMs);
            return true;
        }
        return true;
    }

    private static boolean returnToPlan(AgentRuntimeEntry entry,
                                        Character agent,
                                        AgentResourcePlanningState planning,
                                        AgentSupplyProcurementState execution,
                                        long nowMs) {
        if (execution.abandoned() && execution.recalled()) {
            // Its owner's order took over where it stands: no walk back to the map it left.
            return finishAbandoned(entry, agent, planning, execution, nowMs);
        }
        if (execution.resumeFollow() && followAnchor(entry) != null
                && AgentModeService.mayStartFollow(entry)) {
            // A companion's plan location is its owner, and follow warps it back beside the
            // owner; walking to the map it left can detour for minutes away from the party.
            // Only while follow may start, though: live, an owner entered a party quest
            // mid-trip and the host held the companion off follow to wait outside, so follow
            // never came and it stood on the shop map for the whole run. A held companion
            // walks back to the map it left, like an Agent with no owner.
            if (execution.abandoned()) {
                return finishAbandoned(entry, agent, planning, execution, nowMs);
            }
            log.info("Agent '{}' is rejoining its owner after its {} resupply", agent.getName(), execution.category());
            finish(entry, agent, planning, execution, AgentObjectiveStatus.SUCCEEDED,
                    "shop transaction completed; rejoining the owner", nowMs);
            return false;
        }
        // Back the way the trip was measured: on foot, and by the legs that cost nothing where no portal leads in.
        AgentRouteOutcome outcome = walkOrRideFree(entry, agent, execution.returnMapId(), nowMs);
        if (outcome.status() == AgentRouteStatus.NO_ROUTE) {
            if (execution.abandoned()) {
                // Nothing left to try: hand the foreground back where the Agent stands.
                return finishAbandoned(entry, agent, planning, execution, nowMs);
            }
            // It holds what it bought, so no way back is no failure: no cooldown, no party ask for potions it
            // carries. Seen with a hop its own stalled walk back blocked (105090200 -> 105090300 for a Drake-side
            // citizen) and from the Balrog stairway (105100000), which no route edge enters.
            return resumeWhereItStands(entry, agent, planning, execution,
                    "no return route from map " + agent.getMapId(), nowMs);
        }
        if (outcome.status() != AgentRouteStatus.ARRIVED) {
            String stuck = noProgress(agent, execution, outcome, "no progress toward the suspended plan", nowMs);
            if (stuck != null) {
                avoidStalledHop(entry, agent, outcome, nowMs);
                return resumeWhereItStands(entry, agent, planning, execution, stuck, nowMs);
            }
            return true;
        }
        logArrived(agent, execution);
        if (execution.abandoned()) {
            return finishAbandoned(entry, agent, planning, execution, nowMs);
        }
        finish(entry, agent, planning, execution, AgentObjectiveStatus.SUCCEEDED,
                "shop transaction completed and plan location restored", nowMs);
        return false;
    }

    /**
     * One line when the walk back arrives. Before it a restocked trip ended in silence (live, the citizen AngryWarrior
     * shopped in Kerning at 07:11:18 and nothing more was logged), so a live check could not tell a walk back that
     * arrived from one still under way; and a trip given up said only "resumed its plan without restocking", as one
     * whose walk back found no route, or one its owner called back, does. A shop on the map it left had no walk back to
     * make (review 2026-10-10: a TOWN citizen in Ariant 260000000 at NPC 2100004 "walked back" to the map it stood on).
     * Nor had a trip given up before its first step (audit 2026-10-10: its request resolved, or its route failed or
     * stood still on the map it left, and it "walked back" to 105090300 without ever leaving it).
     */
    private static void logArrived(Character agent, AgentSupplyProcurementState execution) {
        String name = agent.getName();
        AgentResourceCategory category = execution.category();
        int mapId = execution.returnMapId();
        boolean stayed = execution.supplierMapId() == mapId;
        if (!execution.abandoned()) {
            if (stayed) {
                log.info("Agent '{}' finished its {} resupply on map {}", name, category, mapId);
            } else {
                log.info("Agent '{}' walked back to map {} after its {} resupply", name, mapId, category);
            }
        } else if (!execution.leftReturnMap()) {
            log.info("Agent '{}' finished its {} resupply on map {} without restocking", name, category, mapId);
        } else {
            log.info("Agent '{}' walked back to map {} without restocking its {}", name, mapId, category);
        }
    }

    /**
     * Resumes the suspended plan after a failed resupply, then asks the party for the
     * supply the shop could not provide. Returns false so the resumed plan ticks normally.
     */
    private static boolean finishAbandoned(AgentRuntimeEntry entry,
                                           Character agent,
                                           AgentResourcePlanningState planning,
                                           AgentSupplyProcurementState execution,
                                           long nowMs) {
        AgentResourceCategory category = execution.category();
        String reason = "resupply abandoned: " + execution.abandonedReason();
        if (AgentSupplyReadinessRuntime.readiness(execution.requestId())) {
            // A readiness trip never asks the party: what it lacks waits for its own next trip.
            AgentSupplyReadiness.Outcome outcome =
                    AgentSupplyReadinessRuntime.abandonedOutcome(entry, agent, execution, nowMs);
            finish(entry, agent, planning, execution, AgentObjectiveStatus.FAILED, reason, nowMs, outcome);
            return false;
        }
        finish(entry, agent, planning, execution, AgentObjectiveStatus.FAILED, reason, nowMs);
        log.info("Agent '{}' resumed its plan without restocking {} and is asking the party instead",
                agent.getName(), category);
        askPartyForSupply(entry, agent, category);
        return false;
    }

    private static void askPartyForSupply(AgentRuntimeEntry entry,
                                          Character agent,
                                          AgentResourceCategory category) {
        if (category == null || AgentSupplyAskGuard.keepsQuiet(agent.getId())) {
            return;
        }
        switch (category) {
            case HP_POTION -> AgentPotionService.requestPotShare(entry, agent, true, true);
            case MP_POTION -> AgentPotionService.requestPotShare(entry, agent, false, true);
            case ARROW, CROSSBOW_BOLT, THROWING_STAR, BULLET -> AgentAmmoService.requestLowAmmoShare(
                    entry, agent, true, AgentInventoryGatewayRuntime.inventory());
            default -> { }
        }
    }

    private static boolean beginRecovery(
            AgentRuntimeEntry entry,
            Character agent,
            AgentResourcePlanningState planning,
            AgentSupplyProcurementState execution,
            AgentProcurementRequest request,
            AgentSupplyProcurementOutcome outcome,
            long nowMs) {
        if (request == null) {
            stall(entry, agent, planning, execution,
                    "supply request disappeared before recovery could begin", nowMs);
            return true;
        }
        if (execution.recoveryAttempts()
                >= AgentSupplyRecoveryPolicy.maximumRecoveryAttempts()) {
            stall(entry, agent, planning, execution,
                    "resource recovery exhausted after " + execution.recoveryAttempts()
                            + " attempts: " + outcome.reason(), nowMs);
            return true;
        }
        AgentPrimitiveCapabilityGatewayRuntime.gateway().stop(entry);
        AgentSupplyRecoveryPolicy.RecoveryMap map =
                AgentSupplyRecoveryPolicy.selectRecoveryMap(agent).orElse(null);
        execution.beginRecovery(map == null ? 0 : map.mapId(),
                Math.max(0, agent.getMeso()),
                AgentSupplyRecoveryPolicy.recoveryMesoTarget(agent, request),
                nowMs, nowMs + AgentSupplyRecoveryPolicy.restTimeoutMs());
        journal(entry, agent, request, "recovery-started",
                "shopping did not restore supplies; foreground remains suspended",
                Map.of("attempt", Integer.toString(execution.recoveryAttempts()),
                        "recoveryMapId", Integer.toString(execution.recoveryMapId()),
                        "mesoTarget", Integer.toString(execution.recoveryTargetMeso())), nowMs);
        return true;
    }

    private static boolean restForRecovery(
            AgentRuntimeEntry entry,
            Character agent,
            AgentResourcePlanningState planning,
            AgentSupplyProcurementState execution,
            AgentProcurementRequest request,
            long nowMs) {
        int chairId = ownedRecoveryChair(agent);
        boolean recovered = AgentSupplyRecoveryPolicy.recoveredForCombat(agent);
        if (!recovered && chairId > 0 && nowMs < execution.recoveryDeadlineAtMs()) {
            if (agent.getChair() != chairId) {
                AgentChairService.sit(entry, agent, chairId);
            }
            return true;
        }
        if (agent.getChair() >= 0) {
            AgentChairService.stand(entry, agent);
        }
        if (!recovered && AgentSupplyRecoveryPolicy.criticallyLowHp(agent)) {
            stall(entry, agent, planning, execution,
                    chairId <= 0
                            ? "no owned recovery chair and HP is unsafe for income recovery"
                            : "chair recovery timed out below the safe combat threshold",
                    nowMs);
            return true;
        }
        if (execution.recoveryMapId() <= 0) {
            stall(entry, agent, planning, execution,
                    "no bounded low-risk income map is available for this level and job",
                    nowMs);
            return true;
        }
        execution.markIncomeRecovery(
                nowMs, nowMs + AgentSupplyRecoveryPolicy.incomeTimeoutMs());
        if (request != null) {
            journal(entry, agent, request, "income-recovery",
                    "rest completed; starting bounded low-risk income recovery",
                    Map.of("attempt", Integer.toString(execution.recoveryAttempts()),
                            "mapId", Integer.toString(execution.recoveryMapId()),
                            "mesos", Integer.toString(Math.max(0, agent.getMeso()))), nowMs);
        }
        return true;
    }

    private static boolean recoverIncome(
            AgentRuntimeEntry entry,
            Character agent,
            AgentResourcePlanningState planning,
            AgentSupplyProcurementState execution,
            AgentProcurementRequest request,
            long nowMs) {
        if (AgentSupplyRecoveryPolicy.criticallyLowHp(agent)) {
            AgentPrimitiveCapabilityGatewayRuntime.gateway().stop(entry);
            execution.markResting(nowMs, nowMs + AgentSupplyRecoveryPolicy.restTimeoutMs());
            return true;
        }
        boolean targetReached = agent.getMeso() >= execution.recoveryTargetMeso();
        boolean timedOut = nowMs >= execution.recoveryDeadlineAtMs();
        if (targetReached || timedOut) {
            AgentPrimitiveCapabilityGatewayRuntime.gateway().stop(entry);
            if (timedOut
                    && agent.getMeso() <= execution.recoveryBaselineMeso()
                    && execution.recoveryAttempts()
                    >= AgentSupplyRecoveryPolicy.maximumRecoveryAttempts()) {
                stall(entry, agent, planning, execution,
                        "bounded income recovery produced no mesos after "
                                + execution.recoveryAttempts() + " attempts", nowMs);
                return true;
            }
            execution.retrySupplier(agent.getMapId() == execution.supplierMapId());
            if (request != null) {
                journal(entry, agent, request, "shop-retry",
                        targetReached
                                ? "income target reached; retrying suspended resupply"
                                : "income window ended; retrying with recovered mesos",
                        Map.of("attempt", Integer.toString(execution.recoveryAttempts()),
                                "mesos", Integer.toString(Math.max(0, agent.getMeso())),
                                "targetReached", Boolean.toString(targetReached)), nowMs);
            }
            return true;
        }
        AgentSupplyRecoveryPolicy.RecoveryMap map = AgentSupplyRecoveryPolicy
                .recoveryMap(execution.recoveryMapId(), agent.getLevel()).orElse(null);
        if (map == null) {
            stall(entry, agent, planning, execution,
                    "selected income recovery map is no longer eligible", nowMs);
            return true;
        }
        AgentRouteOutcome travel = AgentPrimitiveCapabilityGatewayRuntime.gateway().travelTo(
                entry, agent, map.mapId(), nowMs);
        if (travel.status() == AgentRouteStatus.NO_ROUTE) {
            stall(entry, agent, planning, execution,
                    "no route reaches the bounded income recovery map " + map.mapId(), nowMs);
            return true;
        }
        if (travel.status() == AgentRouteStatus.ARRIVED) {
            AgentPrimitiveCapabilityGatewayRuntime.gateway().grind(entry, map.mobIds());
        }
        return true;
    }

    private static int ownedRecoveryChair(Character agent) {
        if (agent == null || agent.getInventory(InventoryType.SETUP) == null) {
            return 0;
        }
        if (agent.getInventory(InventoryType.SETUP).countById(ItemId.RELAXER) > 0) {
            return ItemId.RELAXER;
        }
        return agent.getInventory(InventoryType.SETUP)
                .countById(ItemId.SKY_BLUE_WOODEN_CHAIR) > 0
                ? ItemId.SKY_BLUE_WOODEN_CHAIR : 0;
    }

    private static void stall(
            AgentRuntimeEntry entry,
            Character agent,
            AgentResourcePlanningState planning,
            AgentSupplyProcurementState execution,
            String reason,
            long nowMs) {
        // stop() clears the follow target; keep it so the Agent can rejoin its leader later.
        Character followTarget = AgentRelationshipRuntime.followTarget(entry);
        AgentPrimitiveCapabilityGatewayRuntime.gateway().stop(entry);
        AgentRelationshipRuntime.setFollowTarget(entry, followTarget);
        if (agent.getChair() >= 0) {
            AgentChairService.stand(entry, agent);
        }
        String failedPhase = execution.phase().name();
        boolean selfSustaining = selfSustaining(entry);
        if (selfSustaining) {
            // Journey participants must prove they can sustain themselves: keep the
            // suspended foreground exactly as it was so the run can be inspected.
            execution.markStalled(reason);
        } else {
            // Companions and citizens give up, walk back to the plan and ask the party
            // instead of standing at the shop with their foreground suspended forever.
            execution.markAbandoned(reason);
            if (!AgentSupplyReadinessRuntime.readiness(execution.requestId())) {
                // a readiness trip keeps its own cooldowns, and an ammo-only one carries HP_POTION: suppressing it
                // would hold back the critical HP path
                execution.suppress(execution.category(),
                        nowMs + AgentSupplyRecoveryPolicy.failedProcurementCooldownMs());
            }
        }
        publish(entry, agent, "resource.recovery-stalled",
                "resource-stalled:" + execution.requestId() + ':' + nowMs,
                reason, Map.of(
                        "requestId", execution.requestId(),
                        "attempts", Integer.toString(execution.recoveryAttempts()),
                        "shopFailures", Integer.toString(execution.shopFailures()),
                        "phase", failedPhase,
                        "disposition", selfSustaining ? "stalled" : "abandoned"), nowMs);
        if (selfSustaining) {
            log.warn("Agent '{}' left foreground objective suspended after supply recovery stalled: {}",
                    agent.getName(), reason);
        } else {
            log.warn("Agent '{}' abandoned {} resupply after {} failed shop visit(s), returning to map {}"
                            + " and suppressing the category for {} ms: {}",
                    agent.getName(), execution.category(), execution.shopFailures(),
                    execution.returnMapId(),
                    AgentSupplyRecoveryPolicy.failedProcurementCooldownMs(), reason);
        }
    }

    private static boolean selfSustaining(AgentRuntimeEntry entry) {
        return entry.capabilityStates()
                .find(AgentResourceAutonomyState.STATE_KEY)
                .map(AgentResourceAutonomyState::selfSustaining)
                .orElse(false);
    }

    private static void finish(AgentRuntimeEntry entry,
                               Character agent,
                               AgentResourcePlanningState planning,
                               AgentSupplyProcurementState execution,
                               AgentObjectiveStatus status,
                               String reason,
                               long nowMs) {
        finish(entry, agent, planning, execution, status, reason, nowMs, null);
    }

    /** {@code readinessOutcome}: how an abandoned readiness trip ended (null: judged from {@code status}). */
    private static void finish(AgentRuntimeEntry entry,
                               Character agent,
                               AgentResourcePlanningState planning,
                               AgentSupplyProcurementState execution,
                               AgentObjectiveStatus status,
                               String reason,
                               long nowMs,
                               AgentSupplyReadiness.Outcome readinessOutcome) {
        String requestId = execution.requestId();
        String maintenanceObjectiveId = execution.objectiveId();
        var category = execution.category();
        boolean readinessTrip = AgentSupplyReadinessRuntime.readiness(requestId);
        // the mode it ends in, read in the same lock that clears the trip (a host's resumeFollowAfterTrip races it)
        AgentSupplyProcurementState.ForegroundMode mode = execution.clearTakingForegroundMode();
        boolean resumeFollow = mode.follow();
        boolean resumeGrind = mode.grind();
        execution.forgetPartyAsk(category);
        AgentSupplyMaintenanceEvaluationState evaluations =
                entry.capabilityStates().require(AgentSupplyMaintenanceEvaluationState.STATE_KEY);
        if (category != null) {
            planning.resolve(category);
            evaluations.resolve(category);
        }
        if (readinessTrip) {
            // One visit filled both: a critical request of the other category planned before it is spent too.
            for (AgentResourceCategory potion : new AgentResourceCategory[]{
                    AgentResourceCategory.HP_POTION, AgentResourceCategory.MP_POTION}) {
                planning.resolve(potion);
                evaluations.resolve(potion);
            }
        }
        String frameId = "resupply:" + requestId;
        if (entry.capabilityStates().require(AgentRemediationState.STATE_KEY).active() == null) {
            AgentObjectiveDefinition active = AgentObjectiveKernel.active(entry);
            String parentCorrelation = active == null ? "" : active.correlationId();
            AgentRemediationCoordinator.reattach(entry, new AgentRemediationFrame(
                    frameId, AgentRemediationKind.LOW_SUPPLIES, maintenanceObjectiveId,
                    parentCorrelation, 1, nowMs, Long.MAX_VALUE,
                    category == null ? Map.of() : Map.of("resourceCategory", category.name())));
        }
        AgentRemediationCoordinator.finish(entry, frameId, status, reason, nowMs);
        restoreForegroundMode(entry, resumeFollow, resumeGrind);
        AgentSupplyReadinessRuntime.ownTrip(entry);
        if (readinessTrip) {
            AgentSupplyReadinessRuntime.finished(entry, agent, requestId, status, readinessOutcome);
        }
    }

    /**
     * Travelling to the supplier and stopping for recovery clear the movement mode, and no
     * plan handler re-issues it for a plain companion or citizen. Put the Agent back into the
     * mode it was in unless a resumed plan objective now owns the foreground.
     */
    private static void restoreForegroundMode(AgentRuntimeEntry entry,
                                              boolean resumeFollow,
                                              boolean resumeGrind) {
        if (AgentObjectiveKernel.active(entry) != null) {
            return;
        }
        if (resumeFollow && followAnchor(entry) != null) {
            AgentMovementCommandRuntime.followConfiguredTarget(entry);
        } else if (resumeGrind) {
            AgentMovementCommandRuntime.grind(entry);
        }
    }

    /**
     * Who a companion follows again: its follow target, or its owner once travel stopped and
     * cleared the target (portal settling stops the Agent), as followConfiguredTarget does.
     */
    private static Character followAnchor(AgentRuntimeEntry entry) {
        Character target = AgentRelationshipRuntime.followTarget(entry);
        return target != null ? target : AgentRelationshipRuntime.interactionTarget(entry);
    }

    /**
     * What one potion of an ordinary potion trip's kind costs at its supplier when the purse less its wallet reserve
     * cannot pay for it there (as the visit buys them, AgentShopService.ordinaryPotionPrice); 1 for a purse within its
     * reserve, where no price is looked up; 0 when it can pay, or no price is known.
     */
    private static int unaffordablePrice(AgentSupplyProcurementState execution, Character agent) {
        long spendable = (long) Math.max(0, agent.getMeso()) - AgentSupplyRecoveryPolicy.minimumWalletReserve(agent);
        if (spendable <= 0L) {
            return 1;
        }
        Shop shop = execution.supplierNpcId() > 0
                ? AgentShopGatewayRuntime.shop().findForNpc(execution.supplierNpcId()) : null;
        int price = AgentShopService.ordinaryPotionPrice(agent, shop,
                execution.category() == AgentResourceCategory.HP_POTION);
        return price > spendable ? price : 0;
    }

    /**
     * {@code potionReserve}: {@code restored} was judged by the potion reserve the shop buys to; {@code unaffordable}:
     * what one potion of the kind costs when the purse less its wallet reserve cannot pay for it (1 within the reserve,
     * {@link #unaffordablePrice}), else 0. Live 2026-10-13 a purse above 0 but within its reserve bought nothing and was
     * told NO_PROGRESS, as if the shop had failed it.
     */
    private static AgentSupplyProcurementOutcome reconcile(
            AgentSupplyProcurementState execution,
            Character agent,
            int quantityAfter,
            boolean restored,
            boolean potionReserve,
            int unaffordable,
            long nowMs) {
        int mesosAfter = Math.max(0, agent.getMeso());
        AgentSupplyProcurementOutcome.Status status;
        String reason;
        if (restored) {
            status = AgentSupplyProcurementOutcome.Status.RESTORED;
            reason = potionReserve ? "potion reserve restored to the restock target"
                    : "supply target restored after liquidation and purchase";
        } else if (quantityAfter > execution.quantityBefore()) {
            status = AgentSupplyProcurementOutcome.Status.PARTIALLY_RESTORED;
            reason = potionReserve ? "shop improved potions but the reserve is still short of the restock target"
                    : "shop improved supplies but did not restore the resume target";
        } else if (mesosAfter <= 0) {
            status = AgentSupplyProcurementOutcome.Status.INSUFFICIENT_MESO;
            reason = "safe liquidation produced insufficient mesos for the required supply";
        } else if (unaffordable > 0) {
            int reserve = AgentSupplyRecoveryPolicy.minimumWalletReserve(agent);
            status = AgentSupplyProcurementOutcome.Status.INSUFFICIENT_MESO;
            reason = unaffordable == 1
                    ? "cannot pay for one potion: mesos " + mesosAfter + " are within the wallet reserve of " + reserve
                    : "cannot pay for one potion at " + unaffordable + ": mesos " + mesosAfter
                    + " less the wallet reserve of " + reserve + " leave " + (mesosAfter - reserve);
        } else {
            status = AgentSupplyProcurementOutcome.Status.NO_PROGRESS;
            reason = "shop completed without increasing the required supply";
        }
        return new AgentSupplyProcurementOutcome(status, execution.category(),
                execution.quantityBefore(), quantityAfter, execution.mesosBefore(),
                mesosAfter, nowMs, reason);
    }

    private static void recordFailure(
            AgentRuntimeEntry entry,
            Character agent,
            AgentSupplyProcurementState execution,
            AgentSupplyProcurementOutcome.Status status,
            String reason,
            long nowMs) {
        AgentSupplyProcurementOutcome outcome = new AgentSupplyProcurementOutcome(
                status, execution.category(), execution.quantityBefore(),
                AgentSupplyInventorySnapshot.quantity(agent, execution.category()),
                execution.mesosBefore(), Math.max(0, agent.getMeso()), nowMs, reason);
        execution.complete(outcome);
        journalOutcome(entry, agent, execution.requestId(), outcome);
    }

    private static void journalOutcome(
            AgentRuntimeEntry entry,
            Character agent, String requestId, AgentSupplyProcurementOutcome outcome) {
        Map<String, String> evidence = new LinkedHashMap<>();
        evidence.put("status", outcome.status().name());
        evidence.put("category", outcome.category().name());
        evidence.put("quantityBefore", Integer.toString(outcome.quantityBefore()));
        evidence.put("quantityAfter", Integer.toString(outcome.quantityAfter()));
        evidence.put("mesosBefore", Integer.toString(outcome.mesosBefore()));
        evidence.put("mesosAfter", Integer.toString(outcome.mesosAfter()));
        publish(entry, agent, "resource.maintenance-outcome",
                "resource:" + requestId + ':' + outcome.occurredAtMs(),
                outcome.reason(), evidence, outcome.occurredAtMs());
    }

    private static void journal(
            AgentRuntimeEntry entry,
            Character agent,
            AgentProcurementRequest request,
            String phase,
            String reason,
            Map<String, String> facts,
            long nowMs) {
        Map<String, String> evidence = new LinkedHashMap<>(facts);
        evidence.put("phase", phase);
        evidence.put("category", request.category().name());
        evidence.put("targetShortfall", Integer.toString(request.quantity()));
        publish(entry, agent, "resource.maintenance-decision",
                "resource:" + request.requestId() + ':' + phase + ':' + nowMs,
                reason, evidence, nowMs);
    }

    private static void publish(
            AgentRuntimeEntry entry,
            Character agent,
            String type,
            String dedupeKey,
            String reason,
            Map<String, String> evidence,
            long nowMs) {
        Map<String, String> attributes = new LinkedHashMap<>(evidence);
        attributes.put("reason", reason == null ? "" : reason);
        AgentSessionEventRuntime.bus(entry).publish(new AgentDomainEvent(
                agent.getId(), nowMs, type, dedupeKey, attributes));
    }
}
