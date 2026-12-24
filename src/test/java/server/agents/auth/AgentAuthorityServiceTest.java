package server.agents.auth;

import client.Character;
import config.YamlConfig;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AgentAuthorityServiceTest {
    @Test
    void rolesAreCaseInsensitiveAndHierarchical() {
        String oldAdmins = config.AgentYamlConfig.config.agent.AGENT_AUTHORITY_ADMINISTRATOR_NAMES;
        String oldOperators = config.AgentYamlConfig.config.agent.AGENT_AUTHORITY_OPERATOR_NAMES;
        try {
            config.AgentYamlConfig.config.agent.AGENT_AUTHORITY_ADMINISTRATOR_NAMES = "  Kiwi ";
            config.AgentYamlConfig.config.agent.AGENT_AUTHORITY_OPERATOR_NAMES = "Operator";
            Character kiwi = named("kIwI");
            when(kiwi.isGM()).thenReturn(true);
            Character operator = named("operator");
            Character stranger = named("stranger");

            assertTrue(AgentAuthorityService.mayAdminister(kiwi));
            assertTrue(AgentAuthorityService.mayOperate(kiwi));
            assertTrue(AgentAuthorityService.mayOperate(operator));
            assertFalse(AgentAuthorityService.mayAdminister(operator));
            assertFalse(AgentAuthorityService.mayObserve(stranger));
        } finally {
            config.AgentYamlConfig.config.agent.AGENT_AUTHORITY_ADMINISTRATOR_NAMES = oldAdmins;
            config.AgentYamlConfig.config.agent.AGENT_AUTHORITY_OPERATOR_NAMES = oldOperators;
        }
    }

    @Test
    void anAdministratorNameWithoutGmRankGrantsNothing() {
        String oldAdmins = config.AgentYamlConfig.config.agent.AGENT_AUTHORITY_ADMINISTRATOR_NAMES;
        String oldOperators = config.AgentYamlConfig.config.agent.AGENT_AUTHORITY_OPERATOR_NAMES;
        try {
            config.AgentYamlConfig.config.agent.AGENT_AUTHORITY_ADMINISTRATOR_NAMES = "Kiwi";
            config.AgentYamlConfig.config.agent.AGENT_AUTHORITY_OPERATOR_NAMES = "";
            Character player = named("Kiwi");

            assertFalse(AgentAuthorityService.mayAdminister(player));
            assertFalse(AgentAuthorityService.mayOperate(player));
            assertFalse(AgentAuthorityService.mayObserve(player));

            config.AgentYamlConfig.config.agent.AGENT_AUTHORITY_OPERATOR_NAMES = "Kiwi";
            assertTrue(AgentAuthorityService.mayOperate(player), "the operator list goes by name alone");
            assertFalse(AgentAuthorityService.mayAdminister(player));
        } finally {
            config.AgentYamlConfig.config.agent.AGENT_AUTHORITY_ADMINISTRATOR_NAMES = oldAdmins;
            config.AgentYamlConfig.config.agent.AGENT_AUTHORITY_OPERATOR_NAMES = oldOperators;
        }
    }

    @Test
    void gmRankWithoutAListedNameGrantsNothing() {
        String oldAdmins = config.AgentYamlConfig.config.agent.AGENT_AUTHORITY_ADMINISTRATOR_NAMES;
        try {
            config.AgentYamlConfig.config.agent.AGENT_AUTHORITY_ADMINISTRATOR_NAMES = "Kiwi";
            Character gm = named("SomeOtherGm");
            when(gm.isGM()).thenReturn(true);

            assertFalse(AgentAuthorityService.mayAdminister(gm));
        } finally {
            config.AgentYamlConfig.config.agent.AGENT_AUTHORITY_ADMINISTRATOR_NAMES = oldAdmins;
        }
    }

    private static Character named(String name) {
        Character character = mock(Character.class);
        when(character.getName()).thenReturn(name);
        return character;
    }
}
