package server.agents.diagnostics.arena;

import client.Job;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Parsed arguments of {@code !combatarena <agent> [key=value ...]}.
 *
 * <p>Keys: {@code job} (id or enum name), {@code level}, {@code scenario} ({@code single},
 * {@code multi}, {@code boss} or {@code all}; {@code survival} only when named: real monsters at their own HP, respawned
 * as they die, reporting kills and hits taken and saving nothing; it fights {@code seconds} uncounted first, then
 * {@code long} counted), {@code build} ({@code profile} = the catalog SP
 * build a real Agent has, {@code max} = every skill maxed), {@code seconds} (round-one trial
 * length), {@code long} (confirmation trial length), {@code map}, {@code dummy} (mob id for the
 * pack), {@code bossmob} (mob id for the boss scenario), {@code hp} (HP override for arena mobs),
 * {@code pack} (mobs in the multi-target pack), {@code policy} ({@code tournament} = force each
 * skill in turn and keep the best, {@code learn} = let the Agent learn a situational policy from its
 * own casts and adopt it only if it beats the prior scorer, {@code candidate} = check what bench grinders
 * nobody could see learned for the Agent's job (AgentCombatCandidates) against the current live policy and adopt it
 * only if it is not worse), {@code adopt} ({@code off} = only compare: nothing is written to a policy file or
 * rotation profile, both sides of a pair play as live play would, and every reading goes to ArenaComparisonLog for
 * {@code tools/combat-policy}), {@code pairs} and {@code evalseconds} (evaluation pairs and the length of one run),
 * {@code learn} (seconds of learning per
 * scenario; implies {@code policy=learn}), {@code without} (skill ids the Agent fights without for the whole run:
 * their level is 0 until the run ends), {@code force} (survival only: the one attack skill the Agent may use), {@code priors} ({@code on}, or {@code off} to make the
 * learner rediscover the hand-written rules). Flag {@code noshape} probes the Agent as-is.</p>
 */
public record ArenaOptions(String agentName,
                           Job job,
                           int level,
                           List<String> scenarios,
                           boolean profileBuild,
                           int roundOneSeconds,
                           int confirmSeconds,
                           int mapId,
                           int dummyMobId,
                           int bossMobId,
                           int mobHp,
                           int packSize,
                           boolean shape,
                           boolean trace,
                           boolean learn,
                           int learnSeconds,
                           boolean relaxPriors,
                           boolean candidate,
                           boolean adopt,
                           int pairs,
                           int evalSeconds,
                           List<Integer> without,
                           int forceSkillId) {
    public static final List<String> ALL_SCENARIOS = List.of("single", "multi", "boss");
    /** Never part of {@code all}: it measures what the Agent takes, and its monsters hit back. */
    public static final String SURVIVAL = "survival";

    /** True when the run measures survival only, so no rotation profile or policy comes out of it. */
    public boolean survivalOnly() {
        return scenarios.size() == 1 && SURVIVAL.equals(scenarios.get(0));
    }

    public static ArenaOptions parse(String[] params) {
        if (params == null || params.length < 1 || params[0].isBlank()) {
            throw new IllegalArgumentException("Syntax: !combatarena <agent> [job=<id|name>] [level=<n>] "
                    + "[scenario=single|multi|boss|all] [build=profile|max] [seconds=<n>] [long=<n>] [map=<id>] "
                    + "[dummy=<mobId>] [bossmob=<mobId>] [hp=<n>] [pack=<n>] [policy=tournament|learn|candidate] [learn=<seconds>] "
                    + "[priors=on|off] [adopt=on|off] [pairs=<n>] [evalseconds=<n>] [noshape]");
        }
        String agentName = params[0];
        Job job = null;
        int level = 0;
        List<String> scenarios = new ArrayList<>(ALL_SCENARIOS);
        boolean profileBuild = true;
        int roundOneSeconds = config.AgentTuning.intValue("server.agents.diagnostics.arena.ArenaOptions.ROUND_ONE_SECONDS");
        int confirmSeconds = config.AgentTuning.intValue("server.agents.diagnostics.arena.ArenaOptions.CONFIRM_SECONDS");
        int mapId = 180000000;
        int dummyMobId = 1210102;
        int bossMobId = 6300005;
        int mobHp = config.AgentTuning.intValue("server.agents.diagnostics.arena.ArenaOptions.MOB_HP");
        int packSize = config.AgentTuning.intValue("server.agents.diagnostics.arena.ArenaOptions.PACK_SIZE");
        boolean shape = true;
        boolean trace = false;
        boolean learn = false;
        int learnSeconds = config.AgentTuning.intValue("server.agents.diagnostics.arena.ArenaOptions.LEARN_SECONDS");
        boolean relaxPriors = false;
        boolean candidate = false;
        boolean adopt = true;
        int pairs = AgentCombatArenaService.LEARN_EVAL_REPEATS;
        int evalSeconds = AgentCombatArenaService.LEARN_EVAL_SECONDS;
        List<Integer> without = new ArrayList<>();
        int forceSkillId = 0;
        List<String> unknown = new ArrayList<>();
        for (int i = 1; i < params.length; i++) {
            String token = params[i];
            int eq = token.indexOf('=');
            String key = (eq < 0 ? token : token.substring(0, eq)).toLowerCase(Locale.ROOT);
            String value = eq < 0 ? "" : token.substring(eq + 1);
            switch (key) {
                case "job" -> job = parseJob(value);
                case "level", "lv" -> level = parseInt(key, value);
                case "scenario" -> scenarios = parseScenarios(value);
                case "build" -> profileBuild = switch (value.toLowerCase(Locale.ROOT)) {
                    case "profile" -> true;
                    case "max" -> false;
                    default -> throw new IllegalArgumentException("build must be 'profile' or 'max'");
                };
                case "seconds" -> roundOneSeconds = parseInt(key, value);
                case "long" -> confirmSeconds = parseInt(key, value);
                case "map" -> mapId = parseInt(key, value);
                case "dummy" -> dummyMobId = parseInt(key, value);
                case "bossmob" -> bossMobId = parseInt(key, value);
                case "hp" -> mobHp = parseInt(key, value);
                case "pack" -> packSize = parseInt(key, value);
                case "adopt" -> adopt = switch (value.toLowerCase(Locale.ROOT)) {
                    case "on" -> true;
                    case "off" -> false;
                    default -> throw new IllegalArgumentException("adopt must be 'on' or 'off'");
                };
                case "pairs" -> pairs = parseInt(key, value);
                case "evalseconds" -> evalSeconds = parseInt(key, value);
                case "without" -> {
                    for (String id : value.split(",")) {
                        without.add(parseInt(key, id));
                    }
                }
                case "force" -> forceSkillId = parseInt(key, value);
                case "noshape" -> shape = false;
                case "trace" -> trace = true;
                case "policy" -> {
                    switch (value.toLowerCase(Locale.ROOT)) {
                        case "learn" -> learn = true;
                        case "tournament" -> learn = false;
                        case "candidate" -> candidate = true;
                        default -> throw new IllegalArgumentException("policy must be 'tournament', 'learn' or 'candidate'");
                    }
                }
                case "learn" -> {
                    learn = true;
                    learnSeconds = parseInt(key, value);
                }
                case "priors" -> relaxPriors = switch (value.toLowerCase(Locale.ROOT)) {
                    case "on" -> false;
                    case "off" -> true;
                    default -> throw new IllegalArgumentException("priors must be 'on' or 'off'");
                };
                default -> unknown.add(token);
            }
        }
        if (!unknown.isEmpty()) {
            throw new IllegalArgumentException("Unknown option(s): " + String.join(" ", unknown));
        }
        if (roundOneSeconds < 3 || confirmSeconds < roundOneSeconds) {
            throw new IllegalArgumentException("seconds must be at least 3 and long must be at least seconds");
        }
        if (learn && learnSeconds < 60) {
            throw new IllegalArgumentException("learn needs at least 60 seconds per scenario");
        }
        if (candidate && learn) {
            throw new IllegalArgumentException("policy=candidate checks what bench grinders learned; it learns nothing itself");
        }
        if (relaxPriors && !learn) {
            throw new IllegalArgumentException("priors=off only applies to policy=learn");
        }
        if (!adopt && !learn && !candidate) {
            throw new IllegalArgumentException("adopt=off only applies to policy=learn and policy=candidate");
        }
        if (pairs < 2 || pairs > 100 || evalSeconds < 5 || evalSeconds > 300) {
            throw new IllegalArgumentException("pairs must be between 2 and 100 and evalseconds between 5 and 300");
        }
        if (forceSkillId != 0 && !scenarios.equals(List.of(SURVIVAL))) {
            throw new IllegalArgumentException("force only applies to scenario=survival");
        }
        if (packSize < 2 || packSize > 8) {
            throw new IllegalArgumentException("pack must be between 2 and 8");
        }
        if (job != null && level == 0) {
            level = defaultLevelFor(job);
        }
        return new ArenaOptions(agentName, job, level, scenarios, profileBuild, roundOneSeconds, confirmSeconds,
                mapId, dummyMobId, bossMobId, mobHp, packSize, shape, trace, learn, learnSeconds, relaxPriors, candidate,
                adopt, pairs, evalSeconds, List.copyOf(without), forceSkillId);
    }

    public boolean wantsShaping() {
        return shape && (job != null || level > 0);
    }

    static List<String> parseScenarios(String value) {
        if (value == null || value.isBlank() || "all".equalsIgnoreCase(value)) {
            return new ArrayList<>(ALL_SCENARIOS);
        }
        List<String> chosen = new ArrayList<>();
        for (String part : value.toLowerCase(Locale.ROOT).split(",")) {
            if (!ALL_SCENARIOS.contains(part) && !SURVIVAL.equals(part)) {
                throw new IllegalArgumentException("scenario must be single, multi, boss, survival or all");
            }
            if (!chosen.contains(part)) {
                chosen.add(part);
            }
        }
        return chosen;
    }

    static Job parseJob(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("job needs an id or a name, e.g. job=hero or job=112");
        }
        try {
            Job byId = Job.getById(Integer.parseInt(value));
            if (byId == null) {
                throw new IllegalArgumentException("Unknown job id " + value);
            }
            return byId;
        } catch (NumberFormatException notNumeric) {
            try {
                return Job.valueOf(value.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException invalid) {
                throw new IllegalArgumentException("Unknown job '" + value + "'");
            }
        }
    }

    /** Lowest level at which the job's full tree can be learned: 10/30/70/120 by advancement. */
    static int defaultLevelFor(Job job) {
        int id = job.getId();
        if (id == 0 || id % 100 == 0) {
            return 10;
        }
        return switch (id % 10) {
            case 0 -> 30;
            case 1 -> 70;
            default -> 120;
        };
    }

    private static int parseInt(String key, String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException(key + " needs a number, got '" + value + "'");
        }
    }
}
