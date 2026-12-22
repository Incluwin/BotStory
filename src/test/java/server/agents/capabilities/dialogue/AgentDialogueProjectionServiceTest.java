package server.agents.capabilities.dialogue;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AgentDialogueProjectionServiceTest {
    @Test
    void suppressesWithoutObserverAndAppliesCooldownWithObserver() {
        List<AgentDialogueIntentEvent> projected = new ArrayList<>();
        boolean[] observed = {false};
        AgentDialogueProjectionService service = new AgentDialogueProjectionService(
                (agentId, audience) -> observed[0], projected::add);
        AgentDialogueIntentEvent first = intent(100);
        service.onAgentEvent(first);
        observed[0] = true;
        service.onAgentEvent(first);
        service.onAgentEvent(intent(150));
        service.onAgentEvent(intent(201));

        assertEquals(2, projected.size());
    }

    @Test
    void cooldownsThatHaveRunOutAreDropped() {
        AgentDialogueProjectionService service = new AgentDialogueProjectionService((agentId, audience) -> true, event -> { });
        for (int agentId = 1; agentId <= AgentDialogueProjectionService.SWEEP_SIZE; agentId++) {
            service.onAgentEvent(new AgentDialogueIntentEvent(agentId, 100, "supply.hp.low",
                    AgentDialogueAudience.NEARBY_REAL_PLAYER, "hp-low", 100, Map.of()));
        }
        assertEquals(AgentDialogueProjectionService.SWEEP_SIZE, service.rememberedCooldowns());

        service.onAgentEvent(intent(10_000));

        assertEquals(1, service.rememberedCooldowns());
    }

    private static AgentDialogueIntentEvent intent(long nowMs) {
        return new AgentDialogueIntentEvent(1, nowMs, "supply.hp.low",
                AgentDialogueAudience.NEARBY_REAL_PLAYER, "hp-low", 100, Map.of());
    }
}
