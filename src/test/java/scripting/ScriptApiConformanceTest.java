package scripting;

import org.junit.jupiter.api.Test;
import scripting.event.EventManager;
import scripting.map.MapScriptMethods;
import scripting.npc.NPCConversationManager;
import scripting.portal.PortalPlayerInteraction;
import scripting.quest.QuestActionManager;
import scripting.reactor.ReactorActionManager;
import server.Marriage;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * A script that calls a method its API object does not have loads fine and fails when a player reaches that line, often
 * after it took the payment. Names only: a wrong argument is not seen here.
 */
class ScriptApiConformanceTest {
    private record Api(String directory, String variable, Class<?> type) {
    }

    private static final List<Api> APIS = List.of(
            new Api("npc", "cm", NPCConversationManager.class),
            new Api("item", "im", NPCConversationManager.class),
            new Api("quest", "qm", QuestActionManager.class),
            new Api("portal", "pi", PortalPlayerInteraction.class),
            new Api("map", "ms", MapScriptMethods.class),
            new Api("reactor", "rm", ReactorActionManager.class),
            new Api("event", "em", EventManager.class),
            new Api("event", "eim", Marriage.class));

    /**
     * Scenes of later classes (Cannoneer, Evan, Resistance), whose maps, portals and quests v83 does not have, and two
     * NPCs nothing of ours puts a player in front of. Anything else has to be fixed, not added here.
     */
    private static final Map<String, Set<String>> UNREACHABLE = Map.ofEntries(
            Map.entry("map/onUserEnter/Resi_tutor10.js", Set.of("setStandAloneMode")),
            Map.entry("map/onUserEnter/Resi_tutor50.js", Set.of("setDirectionMode")),
            Map.entry("map/onUserEnter/Resi_tutor70.js", Set.of("setDirectionMode")),
            Map.entry("map/onUserEnter/Resi_tutor80.js", Set.of("setDirectionMode")),
            Map.entry("map/onUserEnter/cannon_tuto_01.js", Set.of("lockUI2", "setDirection", "setDirectionStatus", "startDirection")),
            Map.entry("map/onUserEnter/cannon_tuto_direction.js", Set.of("setDirectionStatus")),
            Map.entry("map/onUserEnter/cannon_tuto_direction1.js", Set.of("sendDirectionInfo", "setDirectionStatus")),
            Map.entry("map/onUserEnter/cannon_tuto_direction2.js", Set.of("setDirectionStatus")),
            Map.entry("npc/1096003.js", Set.of("sendDirectionInfo")),
            Map.entry("npc/1096005.js", Set.of("removeNPC", "sendDirectionInfo", "updateInfo")),
            Map.entry("npc/2141000.js", Set.of("forceStartReactor", "removeNpc")),
            Map.entry("npc/9000004.js", Set.of("clear", "mapMobCount", "warpMembers")),
            Map.entry("portal/DragonEggNotice.js", Set.of("sendImage")),
            Map.entry("portal/cannon_tuto_06.js", Set.of("lockUI2", "setDirectionStatus")),
            Map.entry("portal/cannon_tuto_07.js", Set.of("lockUI2", "sendDirectionInfo", "setDirectionStatus", "setNPCValue", "spawnNPC", "updateInfo")),
            Map.entry("portal/evanRoom1.js", Set.of("sendImage")),
            Map.entry("quest/22000.js", Set.of("sendImage")),
            Map.entry("quest/22002.js", Set.of("sendImage")),
            Map.entry("quest/22003.js", Set.of("sendImage")),
            Map.entry("quest/22004.js", Set.of("sendImage")),
            Map.entry("quest/22007.js", Set.of("sendImage")),
            Map.entry("quest/22008.js", Set.of("sendImage")),
            Map.entry("quest/22500.js", Set.of("sendImage")),
            Map.entry("quest/22502.js", Set.of("sendImage")),
            Map.entry("quest/23011.js", Set.of("showItemGain")),
            Map.entry("quest/2570.js", Set.of("showItemGain")));

    @Test
    void scriptsOnlyCallMethodsTheirApiHas() throws IOException {
        Map<String, Set<String>> missing = new TreeMap<>();
        for (Api api : APIS) {
            Set<String> known = Arrays.stream(api.type().getMethods()).map(Method::getName).collect(Collectors.toSet());
            Pattern call = Pattern.compile("(?<![\\w.])" + api.variable() + "\\.(\\w+)\\s*\\(");
            for (Path script : scripts(api.directory())) {
                Matcher matcher = call.matcher(withoutComments(Files.readString(script, StandardCharsets.UTF_8)));
                while (matcher.find()) {
                    if (!known.contains(matcher.group(1))) {
                        missing.computeIfAbsent(name(script), ignored -> new TreeSet<>()).add(matcher.group(1));
                    }
                }
            }
        }

        assertEquals(new TreeMap<>(UNREACHABLE), missing);
    }

    private static List<Path> scripts(String directory) throws IOException {
        try (Stream<Path> files = Files.walk(Path.of("scripts", directory))) {
            return files.filter(path -> path.toString().endsWith(".js")).toList();
        }
    }

    private static String name(Path script) {
        return Path.of("scripts").relativize(script).toString().replace('\\', '/');
    }

    static String withoutComments(String script) {
        return script.replaceAll("(?s)/\\*.*?\\*/", " ").replaceAll("(?m)(?<![:\"'])//.*$", "");
    }
}
