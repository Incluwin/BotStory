package server.agents.capabilities.dialogue;

import server.agents.events.AgentEvent;
import server.agents.events.AgentEventListener;

import java.util.HashMap;
import java.util.Map;

/** Audience/cooldown gate between operational events and visible Maple chat. */
public final class AgentDialogueProjectionService implements AgentEventListener<AgentEvent> {
    static final int SWEEP_SIZE = 1_024;

    private final AgentDialogueObserverView observers;
    private final AgentDialogueProjectionGateway gateway;
    private final Map<String, Long> cooldownUntil = new HashMap<>();

    public AgentDialogueProjectionService(
            AgentDialogueObserverView observers,
            AgentDialogueProjectionGateway gateway) {
        if (observers == null || gateway == null) {
            throw new IllegalArgumentException("Dialogue observer and projection gateways are required");
        }
        this.observers = observers;
        this.gateway = gateway;
    }

    @Override
    public synchronized void onAgentEvent(AgentEvent event) {
        if (!(event instanceof AgentDialogueIntentEvent intent)) {
            return;
        }
        if (!observers.hasAudience(intent.agentId(), intent.audience())) {
            return;
        }
        String cooldownKey = intent.agentId() + ":" + intent.dedupeKey();
        if (intent.occurredAtMs() < cooldownUntil.getOrDefault(cooldownKey, 0L)) {
            return;
        }
        gateway.project(intent);
        if (cooldownUntil.size() >= SWEEP_SIZE) {
            cooldownUntil.values().removeIf(until -> until <= intent.occurredAtMs());
        }
        cooldownUntil.put(cooldownKey, saturatedAdd(intent.occurredAtMs(), intent.cooldownMs()));
    }

    synchronized int rememberedCooldowns() {
        return cooldownUntil.size();
    }

    private static long saturatedAdd(long value, long increment) {
        return Long.MAX_VALUE - value < increment ? Long.MAX_VALUE : value + increment;
    }
}
