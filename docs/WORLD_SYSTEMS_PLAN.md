# A world that talks about itself (plan)

Written 2026-11-22 for main line `feat/companion-manager` ae5918203 (merged, not deployed; live is ce5393948). It
covers the sixteen ideas from the 11-22 review: nine new systems (N1-N9), four improvements (I1-I4) and the loose ends
(L). Each section gives what exists, the design, phases with a "done when", and live checks. Sections 15-17 cover
order, allocations and the decisions the user still has to make.

**Evidence.** The "what exists" tables come from five read-only passes over the ce5393948 working tree on 11-22 (one
merge behind the main line; the missing merge is the public-client NPC fix and touches none of this). Line numbers are
pointers, not proof: each build session re-reads its seams before it designs against them.

| Id | Piece | One line | Size |
|---|---|---|---|
| L | Loose ends | Two unmerged fixes, two Repack findings, seal cure, companion GPQ live checks | S-M |
| I3 | Scripted live checks | The open live-check lists become take scripts that run against a test server | M |
| I4 | Public-client smoke test | The fresh-server + stock-client repro as one script, run before every push | S-M |
| N1 | Town paper | A weekly paper of what happened on the server, read at the board, cried in towns | M |
| N2 | Word of mouth | Citizens have ties to each other, and what you do travels from those who saw it | L |
| N3 | Citizen-led runs | Citizens ask you along from anywhere; OPQ, Zakum and (last) LPQ led by citizens | L |
| N9 | Companion traits | Traits earned from what a companion lived through, on the card and in its lines | M |
| N5 | Guild life | Guild chat that answers, weekly guild goals with GP, a guild ladder, guild GPQ | L |
| N6 | Bounties and field bosses | Field-boss kills on the records, citizen-funded bounties, citizens at boss spawns | L |
| N7 | Crew camp | A private map where your benched crew sits, with the full away report | M |
| I2 | Learned prices | A bandit sets stall asks and board offers in place of fixed premiums | S-M |
| N4 | World events | Invasions near towns, market days, festivals, on a calendar set by when people play | L |
| N8 | Professions | Citizen crafters take commissions; buy orders; a price page | L |
| I1 | Learning | Combat policies for every job; a learned duel brain; learned heal and buff points | L |

Three of the 11-22 "unfinished" items turned out to be done and are not in this plan: the background attack cadence
(merged as economy R4, c37039efc), `fix/jq-noise-falls` (merged as 147c0683b) and the Crew window tabs (DLL shipped
11-21; only the later Orders/Supplies tabs are unbuilt, section L).

## 0. Rules for every piece

The rules of `BOT_CONCEPT_PLAN.md` section 0 hold unchanged: the immersion test, learn-don't-script, no client files,
flat Jev cost (templated YAML catalogs, no new per-tick model calls), a `*_ENABLED` kill switch per feature that is off
until its live checks pass, no new per-Agent timers, `# Technical:` notes of 100+ characters on new config keys. On top
of those:

- **Sessions run on Opus 5.5** (`claude-opus-5-5`), one piece per session, each in its own worktree cut from the
  then-current `feat/companion-manager`. A session does not merge, deploy, restart the server or touch the client. The
  coordinator integrates each wave (`int/world-<wave>`), runs the split suite, and lands it only on the user's go.
- **No new money.** Every reward in this plan is either a transfer from a citizen's purse (the `NEED_FULFILLED`
  pattern, `LiveNeedHands.java:89-119`), an item from a fixed table, GP, fame or standing. The economy controller has
  two of its three levers at their bounds (`ECONOMY_PLAN.md:402-425`), so nothing here may add a meso faucet. A piece
  that cannot avoid one books it as `MesoAccount.EVENT` and states the daily ceiling in its config note.
- **No extra deaths, no long idling.** The F8 rule (D16) covers every behaviour change here: per-class death rate
  stays within the tell-audit baseline, and no citizen is idle for more than 2 minutes outside town and the FM.
- **Watched or abstract.** A mob attacks only while a human's client controls it (`AgentBossScope.java:55-61` for
  field bosses; unverified for ordinary mobs). Any fight this plan stages for citizens is real when a human is on the
  map and is resolved by a roll when nobody is, as the scale platform already does for unwatched play.
- **One paper desk.** After N1 lands, every piece reports its news through `PaperDesk.file(...)` rather than its own
  megaphone.
- **Testing.** Full suite `tools\suite\run-split-suite.ps1 -Worktree <wt>`; baseline 16,464/0/33 (ae5918203). No
  `mvn` during a suite in the same worktree. Touch a restored file after a mutation check. After I3 lands, each
  piece's live checks ship as take scripts next to its code.

---

## L. Loose ends

One session; nothing here needs design.

| # | Item | State | Work |
|---|---|---|---|
| L1 | `fix/claw-star-trip` 76618b28a | 1 commit ahead, 35 behind, 5 files in the Agent shop/ammo services | Rebase, suite, merge. Re-count starless assassins a day after deploy (11 of 90 on 11-16). |
| L2 | `fix/hpq-moon-reactor-map` 7d1e8c684 | 1 ahead, 61 behind; main still has `rm.getClient().getMap()` at `scripts/reactor/9101000.js:33-34` | Rebase, merge, run `tools\knowledge-export.bat` (scripts changed). |
| L3 | Stacked venue pairs | Five rumor pairs share one venue point, so a double-click opens only the top one (Hayate/Fumiko, Brand/Eskil, Ottoline/Oren, Yrsa/Vidar, Seori/Gwang) | Offset the second of each pair; add a content-lint rule that no two Residents share a point. |
| L4 | Beginner job prompt | Beginner Residents say "hey i can change jobs now!!" (`AgentBuildService` buildJobPrompt) | Gate the prompt on the persona being free to advance. |
| L5 | Seal cure | `COMPANION_BOSS_CURE_TOWNS` has only Horntail (`config.yaml:922`); no cure item is carried and Leafre sells none | Carry a small stock of the all-cure item on boss trips whose boss seals, bought on the restock trip from a town that sells it. |
| L6 | Companion GPQ | Built, off: `gpq` is missing from `COMPANION_BOSS_ENABLED_TYPES` (`config.yaml:1021`); live checks M0-M7 never run | Run M0-M7 (with I3's harness if it has landed), fix, turn on. N5.4 needs this. |
| L7 | Crew window Orders/Supplies tabs | Needs server fields; DLL work | Listed only. It is client work and waits for the next DLL round. |

Not in scope, listed so they are not lost: the Konpei map crash (needs two humans and the crash-logger DLL), Cryssea
(needs the Masteria Custom.wz), the hair-sway mod (held, no stated reason), economy ramp step 3 (waits for a close at
or under 2 %).

---

## I3. Scripted live checks

### What exists

| Piece | Where | The gap |
|---|---|---|
| Client driver | `tools\cua\maple_client.py` (`gm`, `press`, `dialog`, `hold`, `clicktext`, `run <take>`); 23 take scripts in `tools\cua\takes`, step syntax with `warp`, `expectlog`, `signoff` (maple-client skill) | Takes were written for filming, not for pass/fail. |
| GM queue | `gm` appends to `logs/gm-command-queue.txt` (`ENABLE_GM_TEST_QUEUE`) | |
| Admin port | 127.0.0.1:8480: `/runtime/living`, `/citizens`, `/companions`, `/tells`, `/imperfections`, `/stats/*`; POST `/actions/gm-command`, `/actions/sql/run`, `/actions/living-reload` (`AdminControlPort.java:184-264`) | No single "assert this" route; a check can read state through these. |
| Open lists | `LIVE_CHECKS_2026-11-02.md`: 17 not run (B8-B18, B20, B22-B24, B26, B27), 6 FAIL, 4 PARTLY, 1 waiting; section D has about 11 two-human or soak items. `FOLLOW_UPS_2026-10-29.md` sections 2-3 | Every one is run by hand, once. |
| Test server | Only as a technique: detached worktree, `repro.loginPort`/`repro.channelBase`, database `cosmic_repro`, admin port off (public-client-npc-crash note) | Not scripted. |

### Design

- **A second stack, never the live one.** `tools\checks\start-check-stack.ps1` starts a server from a given worktree on
  the repro ports with its own database (seeded from a nightly dump of the live schema plus the two test accounts) and
  its own admin port. The live server is never restarted by a check run.
- **Checks are takes with asserts.** A check is a take script whose steps end in one of `expectlog <regex>`,
  `expectadmin <route> <jsonpath> <op> <value>` (new) or `expectsql <query> <op> <value>` (new, through the check
  stack's own admin port). `run-live-checks.ps1 -Feature <name>` runs a folder of them and writes a Markdown report
  with a screenshot per failure.
- **Two clients.** Two-human checks run two clients on the one desktop (ohboyohboy and crewfriend24), driven in turn.
  Whether the client allows a second instance is checked first; if not, those checks stay manual and are listed.
- **Nightly.** A scheduled task runs the whole set against the main-line tip and files the report in `docs/checks/`.

### Phases

- **I3.1** Check stack script and `expectadmin` / `expectsql`. *Done when* one existing take runs green against a
  server that is not the live one.
- **I3.2** Port the 17 not-run checks and re-run the 6 FAIL and 4 PARTLY ones. *Done when* each has a script and a
  recorded result, and every FAIL has a note or a fix branch.
- **I3.3** Nightly run and report; two-client checks.

---

## I4. Public-client smoke test

### What exists

`setup.bat` -> `tools\setup\setup.ps1`; `docker-compose.yml` (`maplestory`, `db`); Inno Setup `installer\setup.iss`;
`make_release.ps1`. GitHub workflows build only `master` (`run-build.yml`), so nothing builds the branch that is
actually pushed. GitHub issues #1 and #3 (NPC ids a stock client lacks) were found by users, and the repro that caught
them exists only as a note.

### Design

`tools\release\public-smoke.ps1`: build the public tree exactly as the scrub push would publish it, start it on the
repro ports with a fresh database and every `MOD_*` at its public default, start a stock v83 client with the public
launcher and stock WZ, then log in, enter the game, open one Resident menu, open the Crew window, walk three towns and
enter one Repack map. It fails on a client exit or on any server-side "unknown NPC/map sent" line. Run it before every
scrub push; add the pushed branch to `run-build.yml`. The stock client cannot run on a GitHub runner, so the client
half stays local.

### Phases

- **I4.1** The script, and the repro written into `docs/SETUP.md`. *Done when* it fails on a tree with
  `fix/public-client-npcs` reverted and passes on ae5918203.
- **I4.2** Workflow change; the installer path (`/BASE=` both ways) as a second smoke run.

---

## N1. Town paper

### What exists

| Piece | Where | How it works | The gap |
|---|---|---|---|
| Event log | `living_event_log` (`029-living-world.sql:113`); `LivingStore.event` :1855 | Already holds `rival.news`, `coliseum.tournament`, `job.advanced`, `bench.report`, hire and roster rows | Rows are mostly per owner. Nothing ever deletes from it. |
| Records | `living_clear`, `living_clear_member` (`044`); `records/RecordsView.java` on the board | Every cleared instance with members and time | Event instances only. |
| PvP | `pvp_match`, `pvp_rating`, weekly climb (052), `pvp_tournament`, `pvp_tournament_seat` (053) | | |
| Prices | `economy_cpi_daily` (per basket item per day), `economy_close_daily` (046) | 43 basket items | |
| Weddings | Stock `marriages`, `CompanionWeddings`, `LoreCouples` | | No event row is written for a wedding. |
| Reading surface | `LivingTalk.java:20-48` (pages, menus); board 9040011 spawned by `NeedBoards`, clicks in `LivingWorldHooks.markerClicked` :1172-1188, menu in `NeedScreens.java:43-63` | | A new menu line is the seam. |
| Notes | `CompanionLetters` through `NoteService` | 200 characters, 100 unread | Too small for a paper; fine as "the paper is out". |
| Megaphones | `ChatterEngine.megaphone` :727; `serverNotice(6, ...)` | | |
| Weekly schedule | Only the tournament: day + hour + `week_of`, skipped if over 3 h late (`Tournament.java:71,194`) | | No shared weekly-job helper. |

### Design

- **`living_paper`** (`week_of` unique, `issued_at`, `body` JSON): one row per week, so composing twice is harmless.
- **`PaperDesk`** (`server.living.population.paper`): `file(section, weight, slots)` writes a `paper.item` row to
  `living_event_log` at the moment something happens. `compose(week)` picks the heaviest items per section and adds
  the sections it computes itself. It rides the 60 s social lane and issues at Sunday 00:00 server zone, four hours
  after the Saturday tournament, using the tournament's day/hour/`week_of` pattern.
- **Sections**, each from a catalog `paper.yaml` (headline and body templates, several voices):
  - *Arena*: tournament winners per bracket, biggest weekly climb.
  - *Records*: fastest clear per party quest and boss, first clears, your rival crew's week.
  - *Market*: three biggest risers and fallers in the basket over seven days, in words ("ores are dear this week").
  - *Town*: weddings, guilds founded and alliances made, job advances at 3rd and 4th, level 70/120/200.
  - *Notices*: next week's world events (after N4), open bounties (after N6).
- **New writers**: wedding (stock, companion and lore couple), level milestones for humans and citizens, guild and
  alliance founding. Each is one `PaperDesk.file` call at an existing hook.
- **Where you meet it**:
  - the board gets "This week's paper" (and "Last week's");
  - at login the letters digest adds one note, "the paper is out", when an unread issue exists;
  - for the first day of an issue, citizens in towns talk about its top three headlines (`chatter/paper.yaml`,
    triggered from the 20 s chatter tick, each headline at most once per town per hour).
- **Names.** Humans are named, as the records board already does (D13 of the concept plan). A human named in the
  paper gets a line from a citizen who knows them ("saw u in the paper lol").
- **Retention.** The paper is the first heavy new writer, so it brings a sweep: rows older than 90 days are deleted in
  small batches at the daily economy close, except the marker kinds the letters and hire offers read
  (`letters.*`, `hire.offer`). Decision D1.

### Phases

- **N1.1** Table, `PaperDesk`, compose from existing data, `!paper [week]` (GM). *Done when* a composed issue for a
  past week reads correctly against the tables by hand.
- **N1.2** Board pages, letters pointer, new writers.
- **N1.3** Town talk about headlines; retention sweep.
- *Done when* a Sunday issue appears with no GM action, a human can read it at any board, and a citizen mentions a
  headline unprompted.

### Live checks

P1 force an issue and read every section at a board. P2 win a tournament match as a test account, see the name in
*Arena*. P3 log in after an issue: one note, not two. P4 stand in a town on issue day and hear a headline. P5 restart
during issue hour: exactly one issue.

---

## N2. Word of mouth: citizen ties and gossip

### What exists

| Piece | Where | How it works | The gap |
|---|---|---|---|
| Authored ties | `Content.java:68`, `ContentLoader.java:219-221`; 350 blocks across 64 persona files; about 600 free-text kinds | `TieKind.of` (`crew/TieKind.java:41-60`) maps them to RIVAL/OWES/BLAMES/FRIEND; read by `CrewTies` for crew banter and by `StoryRivals` | Residents and companions only, and only inside one owner's crew. Never used for town talk. |
| Citizens | `living_citizen` (`030-population.sql:5`): cohort, `circle_id`, `guild_id`, career, personality, voice, `flags` | 737 target, 240 online | The only citizen-to-citizen links are circles and guilds. No memory, friendship or feud between two citizens. |
| Memory of humans | `PersonMemory`, `PersonMemories`, `living_acquaintance` (030:64 + 040) | Warmth -100..100 (WARM 15, FOND 40, COOL -10, COLD -30), half-life 14 d; up to 8 episodes in VARCHAR(600); kinds TALK, HELPED, PARTY, PQ_CLEAR/FAIL/LEFT, BOUGHT/SOLD, FAMED/DEFAMED, FULFILLED | First-hand only. No writer for tournament results, rival races or kill-stealing. |
| Co-presence | `SocialFabric.acquaintances` :685-715, minute tick | Counts a citizen's minutes on a map and in a party with each human; skips Agents (:693) | Citizen pairs are cheap to see and nothing records them. |
| Lines | `ChatterEngine` (`event` :218, `react` :266 picks up to 2 citizens on the map); 18 catalogs in `scripts/config/population/chatter/`; `banter.yaml` call/answer exchanges for crews | | A line names a human only through the event subject or a memory slot. |
| Damage at death | `Monster.takenDamage` (:133), `damageBy` :571, passed through `LivingWorldHooks.mobKilled` :49 | | No kill-steal detection anywhere. |

### Design

- **Ties** (`living_tie`: `a`, `b`, `kind` FRIEND/RIVAL, `strength`, `updated_at`; a < b; at most 6 per citizen).
  - Grown only from pairs the server already has in hand: members of one party at the minute tick, members of one
    circle, the two sides of a coliseum match. Never an all-pairs scan.
  - A cleared party quest together strengthens FRIEND; a failed one, a lost duel or a member who left mid-run can
    start RIVAL. Strength decays like warmth.
  - Used for: who a citizen calls first when it forms a party (`CitizenPartyQuests` mate call), who it will not party
    with, town small talk between two citizens who share a tie (`chatter/ties.yaml`, in the `banter.yaml`
    call/answer shape with the same `TieKind` filter), and grudge matches the paper can report.
- **Residents talk about each other.** The authored kinds already map through `TieKind`; a Resident's idle talk and one
  dialogue branch gain lines about a tied Resident in the same town ("ask Brand, he still owes me"). Catalog lines by
  tie kind, no authoring per pair.
- **Hearsay.** A citizen holding a strong first-hand episode about a human can pass it on.
  - *When*: on the minute tick, between two citizens who share a tie, circle or guild and are on the same map in a
    town or in one party. A server-wide cap (default 20 tellings a minute) bounds the work.
  - *What the listener gets*: an episode `HEARD_GOOD` or `HEARD_BAD` with the teller's name and the deed in the
    detail, and a small warmth change. Hearsay alone is capped at +/-10 warmth, so a stranger who has heard well of
    you is friendlier but is never a friend, and it does not travel further than two tellings from the witness.
  - *Rows*: hearsay may create a `living_acquaintance` row, inside the existing `MEMORY_TOTAL_MAX` (20,000); rows
    that hold only hearsay are the first evicted.
  - *How you meet it*: greetings and recall pick up the new kinds (`chatter/hearsay.yaml`): "oh ur the one who
    helped Ann with her scrolls". Invite decisions and prices read warmth as they do today, so reputation moves real
    behaviour without new rules.
- **New first-hand deeds**: a tournament or ranked win seen by citizens on the map, a rival race won, a bounty paid
  (N6), a commission (N8), a guild goal carried (N5).
- **Kill-stealing**, both ways.
  - A human repeatedly finishing mobs that one citizen had already taken most of the way down, on a map where the
    citizen was first, writes a `KS` episode (cool). The threshold is high (default: 8 such kills in 5 minutes, the
    citizen dealing at least 60 % of each) because two players on one map overlap all the time.
  - Citizens get manners first: a citizen arriving on a map where a human is training picks another platform or
    another field when one exists. A check pass over the tell audit confirms citizens are not doing to humans what
    this rule punishes.

### Phases

- **N2.1** `living_tie`, growth from parties, circles and duels, `!ties <citizen>` (GM). Read-only otherwise.
- **N2.2** Ties used in party calls and refusals; tie small talk; Resident tie lines.
- **N2.3** Hearsay episodes, caps, greeting and recall lines.
- **N2.4** New deed writers; kill-steal detection and citizen manners.
- *Done when* a human who fulfils needs in Henesys for a few days is greeted by name by a citizen in Kerning they
  have never met, and the memory row shows who told whom.

### Live checks

W1 clear KPQ with two citizens three times, see a FRIEND tie and the two calling each other next time. W2 fulfil three
needs for one citizen; with GM time-skip see a `HEARD_GOOD` row on a circle mate and the greeting. W3 hearsay stops at
two tellings and at +10. W4 grief one citizen's mobs past the threshold: cool greeting, invite refused. W5 train
beside a citizen normally for 30 minutes: no `KS` row. W6 `MEMORY_TOTAL_MAX` holds under a 24 h run.

---

## N3. Citizen-led runs

### What exists

Most of this is built. Citizens already form parties, lead, click the entry NPC and invite humans.

| Piece | Where | How it works | The gap |
|---|---|---|---|
| Citizen party quests | `CitizenPartyQuests.java:43-51`; `PQ_RUN_QUESTS: "kpq,hpq"` (`config.yaml:1359`) | 10 s tick; a citizen at the lobby opens a party, calls mates, leads the run | KPQ and HPQ only. |
| Balrog expeditions | `CitizenBossDoor.java:38`, `CitizenPqDoor.java:83-120`; `config.yaml:1460` | Citizen leader opens the list; humans sign up | Easy and normal Balrog only. |
| Humans in citizen parties | `CitizenPartyQuests.java:633-656` (lobby invite, once per 10 min, seat held), `:495-537` (`whisperJoin`) | A party-less human of the right level at the lobby is invited and the run waits for them | Only at the lobby, by whisper or by megaphone. A human's own companions block the run (`:716-718`). |
| Megaphones and whispers | `PartyMegaphones.java`; `CitizenWhispers.java:31,114` | "LF1M KPQ 21-30 ch2, whisper Ann"; "me" / "inv" to the leader gets a real invite | Both on. |
| Board PARTY needs | `NeedLedger.java:686-700`, `NeedScreens.java:343-360` | An info page only | No hand-over. |
| Rival help requests | `RivalCrews.java:738-769`; off (`config.yaml:1491`) | Posts a Zakum PARTY need; a "yes" gets "see u there" and no run | Off until a citizen Zakum run exists. |
| Companion PQ play | `server/agents/capabilities/partyquest/*` | Assumes a human leader throughout (`AgentCompanionRunSession`, `AgentOpqConductor.java:21-30`, `AgentLpqAdmissionService.java:146-147`) | Cannot be reused as-is under a citizen leader. |
| Why LPQ waits | `CITIZEN_PARTY_QUESTS_PLAN.md:228-233, 266-273` | `LudiPQ.js` has one lobby; admission needs four fixed roles; the Agent-led path has never cleared; stage 9 wiped Lv 48 crews; about 40 rescue paths are visible to humans | |
| Why OPQ waits | same, `:119` | "After the OPQ coordinator changes land"; no later decision found | Eak answers only the event leader. |

### Design

- **Asked along from anywhere.** A citizen forming a run whispers an invitation to a human it knows (standing REGULAR
  or better, same channel, level fits, not in a party, PQ, boss run or the Cash Shop): "doing kpq in a few, wanna
  come?". At most one such whisper per human per 30 minutes across all citizens, none in the first 10 minutes after
  login. A "yes" holds the seat for the travel time; the party waits at the lobby and says so. The board's PARTY page
  gains "Ask to join", which does the same from the other side.
- **Bring your crew.** Lift the "never another Agent" rule for companions of a human who has joined: they fill free
  seats and play under the citizen run's engine mark (full-rate simulation, tap-out on death), not under companion
  play. A spike decides this first; if the two modes cannot share a party cleanly, companions stay out and the invite
  says how many seats are open.
- **OPQ.** A citizen door for OPQ where the citizen leader makes every Eak click. The human-led OPQ runs (six over the
  clock so far) are the reference for stage order.
- **Zakum.** A citizen expedition through `CitizenBossDoor`, for citizens that hold the prerequisites, with the
  Balrog expedition's sign-up and supply handling. Landing it turns on `RIVAL_HELP_REQUESTS_ENABLED`: a rival's "we
  need one more for Zakum" then leads to a real run.
- **LPQ last, and maybe never.** Only after OPQ is stable: a second lobby in `LudiPQ.js` if the event script allows
  it, a citizen-run mark for the LPQ engine, and the human-visible rescue paths removed from that mode. The session
  reports whether this is worth building after the spike. Decision D5.
- **Learning.** Whether an invitation is accepted, by context (hour, the human's activity, standing rung, how long
  since they last ran this quest), feeds a small bandit that picks when to ask, so citizens stop asking people who
  never say yes.

### Phases

- **N3.1** Whispered invitations and "Ask to join". **N3.2** Companions in citizen runs (spike, then build or
  document). **N3.3** Citizen OPQ. **N3.4** Citizen Zakum and rival help requests. **N3.5** LPQ spike and report.
  **N3.6** Invitation bandit.
- *Done when* a human training in a field is asked to KPQ by a citizen they know, says yes, arrives, and plays the
  run under the citizen's lead; and a rival crew's Zakum request ends in a Zakum run.

### Live checks

G1 invitation arrives, rate limits hold, a "no" is taken well. G2 accept from another map: seat held, run waits.
G3 bring two companions (if built). G4 citizen-led OPQ to the end with a human in the party. G5 citizen Zakum with a
human signed up. G6 answer a rival help request. G7 believability: nothing in the invite or the lead looks scripted.

---

## N9. Companion traits

### What exists

| Piece | Where | The gap |
|---|---|---|
| Run records | `companion_performance` (`031-companion-manager.sql:15-29`): activity, outcome, duration, deaths, damage share, party size | No lowest-HP figure, so a close call and an easy run look the same. |
| Clears | `living_clear` with members | |
| Bond | `living_bond.flags` TEXT, points, party seconds; story arc state in flags and quest rows | |
| Card | `CompanionCardScreens.java:81-93`, `records()` :286-297 | A trait line can be appended. |
| Banter | `CrewBanter`, `BanterCatalog.java:80-82`, `banter.yaml` (`ties`, `moments`, `min/maxAffinity`) | No trait condition. |
| Safe knob | `AgentImperfections.hpAlert`, clamped at the 0.45 potion floor; `CompanionSettings` hp/mp percent; per-boss potion floors (`AgentSupplyReadiness.java:611`) | A trait may only raise a drink point. |

### Design

- **Signals.** Add `min_hp_percent` and `close_calls` (times under 20 % HP) to `companion_performance`, written by the
  run recorder from the HP it already sees.
- **`Traits.of(history)`**, pure: at most three traits per companion, with a higher bar to gain a trait than to keep
  it, so traits do not flicker.

  | Trait | Earned by | Effect |
  |---|---|---|
  | WARY of a boss or PQ | Died there, or two close calls | Drinks 5-10 points earlier there; says so on the way in |
  | VETERAN of a boss or PQ | 10 clears | Calls the next stage or phase a moment early; teaches a newer crew mate in banter |
  | STEADY | 20 runs in a row without a death | Calm lines when others are low |
  | SHAKEN | Three deaths in one week | Asks for a rest; the trait goes after three clean runs |
  | HOMEBODY | Benched for most of a month | Lines about the camp (N7); gladder when called |
  | TRADER | Stall or sell duty earnings over a bar | Haggling lines; better at spotting a price (I2 uses it as a prior) |

- **Where it shows.** A line on the card ("Wary of Horntail since the wing got her"), one spoken line when a trait is
  earned or lost, an optional `traits` filter on banter exchanges, and the camp notice (N7).
- **Behaviour.** Only the drink point moves, only upward, only inside the F8 clamp. Nothing else changes how a
  companion fights.

### Phases

- **N9.1** Columns, `Traits.of`, card line, `!traits <companion>`. **N9.2** Earn and lose lines, banter filter, a
  first set of trait exchanges. **N9.3** The WARY drink point, with a death-rate comparison before the switch goes on.
- *Done when* a companion that dies at a boss comes back wary of it, says so, and loses the trait after clean runs.

### Live checks

T1 kill a companion at Zakum by GM, clear, see WARY on the card and hear the line. T2 ten KPQ clears by GM time: the
VETERAN line. T3 traits survive a restart. T4 death rate with traits on is inside the baseline.

---

## N5. Guild life

### What exists

Bot guilds are real stock guilds and humans can already be in them.

| Piece | Where | How it works | The gap |
|---|---|---|---|
| Bot guilds | `SocialFabric.java:254-304, 400-454`; `living_guild` (stance, level band, motto, cohort); capacity 30, target 24 guilds | Founded and joined by citizens; emblems from the name | |
| Humans | `SocialFabric.java:489-508`, promotion `:468-486` | A recruiter sends the stock invite after enough shared minutes; rank 5, Jr. Master after 180 minutes | |
| Guild chat | `ChatterEngine.java:577-581` | Citizens post to it | A human's guild chat is not heard: `MultiChatHandler.java:76-78` has no living hook (party chat has one at :75). |
| Alliances | `CitizenAlliances.java`, on | Found, join, leave; invite a player's guild after 240 minutes | |
| GP | `Guild.java:693`, `Server.java:1600` | Only GPQ gives GP; the login grant is commented out | Bot guilds sit at 0 GP, so the ranking NPC (`9040004.js`, `9040008.js`) shows nothing. |
| Guild BBS | `BBSOperationHandler.java:38`, `bbs_threads` | Stock; no living code touches it | |
| Coliseum teams | `TeamRules.java:49-75`, `TeamLadder.java:679-698` | A citizen team is picked from one guild when it has enough free members | No guild ladder; a human's guild is never used; the guild-team pick has never been seen live (`PVP_PLAN.md:1344`). |
| GPQ | Companion GPQ built, off (L6) | | No citizen-guild GPQ. |

### Design

- **Guild chat answers.** Hook `MultiChatHandler` at the guild branch the way party chat is hooked. Online citizen
  members answer through the existing conversation path, at most two repliers per line with a human delay, greetings
  on login and logout, and a guild line when a member levels or clears something.
- **Weekly guild goal.** Each bot guild picks one goal a week from its level band: clears of a party quest, field-boss
  kills (after N6.1), needs fulfilled by members, coliseum wins. Progress counts members' real deeds, the human's
  included, from `living_clear` and the need and match tables. Meeting it pays GP through `Server.gainGP`, a guild
  megaphone, and a line in the paper. With GP moving, the stock ranking NPC shows a live table. Stored in
  `living_guild_goal` (`guild_id`, `week_of`, goal, target, progress, done).
- **Guild ladder.** A guild book in `LadderStore`: guild-versus-guild team matches, rated as a guild. A human in a
  guild fights for it, with guild mates filling the team before strangers. The first job is to see the existing
  guild-team pick work live.
- **Guild GPQ** (after L6): the guild master, a citizen, registers and leads; the human member joins as any member
  would. This is N3's citizen-led pattern applied to GPQ and needs six or more members in the level band with the
  thief roles, so it is last and may be limited to the bigger guilds.
- **Guild notice thread** (small, optional): the master posts the week's goal on the stock guild BBS. Check the
  client's limits on bot-authored threads first.

### Phases

- **N5.1** Guild chat hook and replies. **N5.2** Weekly goals, GP, ranking. **N5.3** Guild ladder, live proof of the
  team pick. **N5.4** Guild GPQ. **N5.5** BBS notice.
- *Done when* a human in a bot guild says "anyone up for kpq" in guild chat and gets an answer and a party, the
  guild meets a weekly goal the human helped with, and the ranking NPC shows it.

### Live checks

U1 guild chat question answered by an online member, not by all of them. U2 a goal completes from real clears; GP
and ranking move. U3 guild team match with the human on the team. U4 guild GPQ (if built). U5 leave the guild: goal
credit stops.

---

## N6. Bounties and field bosses

### What exists

| Piece | Where | How it works | The gap |
|---|---|---|---|
| Area bosses | 27 `scripts/event/AreaBoss*.js` (Mano, Stumpy, Faust, King Clang, Timer, Zeno, Dyle, Deo, ...); others from map life with `mobTime` (`MapFactory.java:84-130`); catalogue in `COMPANION_BOSSING_P13.md`, `P16.md:30-34` | Scripts check every 3 h and respawn | P13 (decision 20) says about 10 s after death. The two disagree; settle it first. |
| Who fights them | `CompanionBossRuns.java:1561` `mayEngageFieldBoss`, `AgentBossTargetGate.java:31` | A companion engages only after a human in its party has hit the boss | Citizens never attack a listed boss and avoid the map after dying there (`PresenceScheduler.java:1148-1194`). |
| Kill data | `Monster.java:1028` -> `LivingWorldHooks.mobKilled`; `takenDamage`, `getHighestDamagerId` :1111 | Loot goes to the highest damager (:955) | The hook passes ids, but the damage map is still there. |
| Records | `living_clear` (kind HUMAN/COMPANION/CITIZEN/BOT), written only by `PopulationHooks.eventCleared` :241 | | Field-boss kills are never recorded, so rivals and the paper cannot see them. |
| Board payout | `NeedKind` SUPPLY/SCROLL/GEAR/PARTY/MENTOR; `LiveNeedHands.java:89-119`; escrow type 14 | A citizen's purse pays the player | No bounty kind, no proof-of-kill path. |

### Design

- **Field-boss kills go on the records.** `mobKilled` writes a `living_clear` row for a catalogued boss: the party of
  the top damager as members, the time from spawn to death as the duration, the boss key as the quest. The board's
  records page and the paper pick it up with no further work, and rival crews see field-boss kills.
- **Bounties.** `NeedKind.BOUNTY`, posted by citizens from their own purse:
  - *Boss bounty*: a citizen who died to a field boss, or whose training field it sits on, posts a price on it.
  - *Hunt bounty*: a citizen posts a price on a count of a monster whose drops it needs and cannot farm.
  - A human claims at the board. A boss bounty pays when the boss dies with the claimant's party at 30 % of its
    damage or more; a hunt bounty counts the claimant's kills. Payment is the `NEED_FULFILLED` transfer, so no new
    money, and it writes the HELPED-style episode N2 spreads.
- **Citizens at boss spawns.** Under its own switch, a citizen party of the right level may camp a field boss.
  - With a human on the map the fight is real; with none, it is resolved by a roll on the party's level and size and
    the kill is recorded as usual.
  - Manners come first, because loot follows damage: citizens never start on a boss a human party is already
    fighting. One asks ("want a hand?") and they join only on a yes, and a citizen party that was there first says so
    and offers the human a seat.
  - Deaths stay inside the F8 rule: the party checks its potion floor before engaging and leaves below it.
- **Rivals.** A rival crew near your level races your field-boss times like any other clear.

### Phases

- **N6.0** Settle the respawn question; boss catalogue as data. **N6.1** Kill records. **N6.2** Bounties.
  **N6.3** Citizens at spawns, manners, abstract resolution. **N6.4** Rival races.
- *Done when* a human takes a bounty on Stumpy at the board, kills it, is paid by the citizen who posted it, and the
  kill is on the records page and in the paper.

### Live checks

B1 kill Mano: records row, right members. B2 claim and complete a boss bounty; purse to player, no new meso in the
flow table. B3 hunt bounty counts only the claimant. B4 arrive at a boss a citizen party is fighting: the offer.
B5 start a boss, citizens arrive: they ask first. B6 citizen death rate unchanged over 24 h.

---

## N7. Crew camp

### What exists

| Piece | Where | How it works | The gap |
|---|---|---|---|
| Bench report | `BenchReport.java:17-27, 81-134`; `BenchLedger.java:53, 553-571` | Per owner and persona tally in memory, spoken once on call-back; drained to `bench.report` rows only while letters are on | The spoken report is lost at a restart. |
| Live duties | `BenchGatherForm`, `BenchStallForm`, `BenchRestForm`; `BENCH_LIVE_DUTIES_PLAN.md:22-49` | A duty that goes live spawns a real Agent at its camp, an FM room or its camp's town | No duty has a home map. |
| Pools | `config.yaml:654-674`, `CompanionBudget.java:131-147` | 5 companions per human; BENCH_LIVE 2 per owner (4 server-wide); BENCH_TOWN 1 (4); COMMERCE 1 (2); roster 10 | Showing the whole bench breaks every per-owner pool. |
| Private instances | `story/SceneInstance.java:4-22`, `Stagehand.java:63-79`, `DuelGround.java:16` | An event instance with its own map manager, driven from Java | Built for one-off scenes; ends on disconnect. |
| Crew window | `NativeCrewPackets.java:12-123` | Verbs CARD, CALL, BENCH, ...; protocol 2 has server-driven pages | No "go to" verb; a server-driven page needs no DLL change. |
| Letters | `CompanionLetters.java` | Already reports levels, finds, job advances, gifts, deaths, rival and tournament news in 200-character notes | The camp must show the same rows in full, not a second report. |

### Design

- **The place.** A private instance of one stock indoor map, one per owner, made on entry and dropped when the owner
  leaves or disconnects. The session picks the map in a spike: it must be in stock v83 WZ, have no mobs and no stock
  NPC scripts, and not be one the Repack cannot draw. Decision D10.
- **Getting there.** A "Camp" page in the Crew window (server-driven page) and a line on any board. Leaving returns
  you to where you were. No entry from party quests, boss maps, the coliseum or the FM.
- **Who is there.** Benched companions not on a live duty elsewhere, in a new idle form (`BenchCampForm`) with its
  own pool: spawned only while the owner is in the camp, all removed when they leave, 16 server-wide. They sit, wander
  and talk to each other (crew banter in map chat, tie and trait lines). A companion out on a live duty is absent,
  and the notice says where it is.
- **What you can do.**
  - Talk to each companion: its own report since you last asked, read from `bench.report` rows after its last
    "told" marker, so a restart loses nothing. Writing those rows becomes unconditional.
  - The camp notice (a server-spawned NPC in the instance): the full away report in pages, the crew's records
    and firsts, each companion's traits, and who is out where.
  - Call or bench from here as from the window.
- **Later, not in this plan**: decorating the camp, storage, guests.

### Phases

- **N7.1** Map spike, instance per owner, entry and exit. **N7.2** `BenchCampForm` and its pool; idle life and
  banter. **N7.3** Per-companion reports from rows; the notice.
- *Done when* a human opens the Crew window, goes to the camp, finds the benched crew there, hears what each did
  while they were away, and returns to the map they left.

### Live checks

H1 enter and leave from three kinds of map; position restored. H2 the bench is there; one on gather duty is not, and
the notice says where. H3 restart the server, come back: reports intact. H4 disconnect inside the camp, log in: in a
sane town, no orphan Agents (`/runtime/budget`). H5 two owners in their camps at once; pool cap holds.

---

## I2. Learned prices

### What exists

Fixed numbers everywhere: stall ask `index x (0.9 + rand x 0.3)` (`Market.java:669`), citizens buy below
`0.9 x index` (:63, :788), index step 0.08 (:64), unsold step-down 0.9 (:70), `NEEDS_SUPPLY_PREMIUM` 1.15
(`PopulationConfig.java:356`), bench `STALL_MARKUP` 1.8 (`BenchLedger.java:57`). Stalls rarely sell because buyers sit
under the asks (`BENCH_LIVE_DUTIES_PLAN.md:15-18`). The one bandit in the codebase is the UCB in
`CitizenSpots.java:22-40`.

### Design

- Lift the UCB arithmetic out of `CitizenSpots` into a small shared class now that it has a second user; behaviour of
  spot learning unchanged (its tests pin it).
- **Asks.** Arms are ask multipliers 0.85 to 1.30 in steps of 0.05, per item class (potion, ore, scroll, equip,
  etc). Reward is margin over index if the bundle sells within its window, else zero. Today's 0.9-1.2 range is the
  prior.
- **Board offers and bench markups** the same way: arms around 1.15 and 1.8, reward from fulfil rate and time to
  fulfil.
- The buy side (`0.9 x index`) stays fixed in v1. Moving both sides at once makes the index chase itself.
- Guard: watch the daily close for a week after the switch goes on. Asks only move meso between holders, so growth
  should not move; if it does, the switch goes off.

### Phases

- **I2.1** Shared UCB, ask arms, `/runtime/stats/market` shows arm counts. **I2.2** Board offers and bench markup.
- *Done when* stall sell-through over a week is measurably above the week before at an equal or better margin.

---

## N4. World events

### What exists

No calendar, no invasion system. The pieces:

| Piece | Where | How it works | The gap |
|---|---|---|---|
| Stock events | 108 `scripts/event/*.js`; GM-started OX, Snowball, Ola, Fitness, Coconut (`server/events/gm/`); `Boats.js:97-103` spawns Balrogs | | Nothing runs by date; citizens take no part. |
| Helpers | `MapleMap.spawnMonsterOnGroundBelow` :2061, `startMapEffect` :2493; `PacketCreator.getClock` :4175, `serverNotice` :1273 | Stock packets | |
| Citizen plans | `CitizenSession.java:18`: TRAIN, TOWN, PQ, MARKET, AFK, JOB, PLAY, JQ, CASINO; `PresenceScheduler.plan()` :733-799 rolls over cohort weights | Re-plan every 25-45 min; `lastPlanAtMs = 0` forces one on the next sweep | No EVENT activity and no world-wide bias term. |
| Rallying | `PresenceScheduler.hold/release` :1638-1672, `travel()` :1221; the tournament holds its entrants for 4 h (`Tournament.java:567-614`) | | Citizens stay in their own region; the visible-per-map cap (60) bounces a crowd. |
| Fighting anywhere | Nav graph built on demand for any map; only TRAIN registers a combat agent; a town visit runs TownLife | | Combat inside a town map is untested and may be filtered. |
| Stalls | `Market.java:448-449, 570`; `MARKET_STALLS_MAX` 6 | | |
| On-demand sends | `!citizens pq/jq/casino send`; minigames pick only from `MINIGAME_TOWNS`; the drop game has a fixed map | | Nothing hosts an activity at a chosen map. |
| Day and hour | Cohort weekday/weekend curves; tournament day/hour; economy close on UTC | | |

### Design

- **Calendar.** `events.yaml` lists event kinds with a cadence (weekly, fortnightly, seasonal dates) and a duration.
  `WorldEvents` rides the 60 s social lane and keeps `living_world_event` (`event_id`, `occurrence` unique, state,
  result) so a restart neither repeats nor loses one. The hour is not hand-set: each week it takes the hour with the
  most humans online over the last four weeks (`/runtime/stats/player-samples/h`), skipping the tournament's slot.
  Next week's events are announced in the paper and by citizens the day before.
- **One bias term.** `plan()` gains a single world modifier: per activity and region, a weight multiplier and an
  optional target map. Events set it and clear it. A new activity EVENT carries citizens who were rallied.
- **Invasion.**
  - *Where*: the field map just outside a town's gate, not the town itself, in v1. That avoids town combat filters
    and stock NPC clutter. Decision D12.
  - *What happens*: a notice and a map clock, then waves from `spawnMonsterOnGroundBelow` sized to the region's
    level band, ending in one stronger mob.
  - *Who comes*: up to 12 citizens of the region near that level, held and sent like tournament entrants, plus
    whoever was already there. They fight beside humans, call out waves, and thank the people who helped.
  - *Nobody watching*: resolved by a roll, with the same news.
  - *Outcome*: held or overrun. Held pays fame and a small item from a fixed table to everyone who dealt real
    damage, and warm episodes from the citizens present (which N2 then spreads). Overrun means the field stays
    dangerous for an hour and citizens complain about it. No meso.
- **Market day.** For a few hours the stall cap doubles, MARKET weight rises, stall asks carry a discount and more
  citizens shop. Discounts move meso between holders only. The paper lists the day's bargains.
- **Festival.** One town per season: minigame tables, a jump-quest meet and the drop game hosted there for an
  evening. `CitizenMiniGames.townFor` and the drop game's host post take the festival town from the world modifier
  for its duration. Prizes are items from a fixed table and a line in the paper.

### Phases

- **N4.1** Calendar, table, hour picker, the bias term, `!worldevent start|stop <id>` (GM). **N4.2** Market day (the
  cheapest; it proves the modifier). **N4.3** Invasion, watched and abstract. **N4.4** Festival.
- *Done when* an invasion announced in the paper starts at the picked hour, citizens arrive and fight beside a human,
  the outcome is in the next paper, and a restart mid-event resumes or ends it cleanly.

### Live checks

E1 the picked hour matches the samples. E2 market day: stall count, discount, citizens buying; daily close
unaffected. E3 invasion with a human present: waves, clock, citizens fighting, rewards, no meso minted. E4 invasion
with nobody there: result and news only. E5 restart mid-invasion. E6 visible cap holds on the event map. E7 citizen
death rate on an invasion day inside the baseline.

---

## N8. Professions and commissions

### What exists

| Piece | Where | How it works | The gap |
|---|---|---|---|
| Recipes | Stock Maker (`MakerProcessor`, `020-maker.sql`); 22 forging NPC scripts with `matSet`/`mats` arrays (`scripts/npc/1022003.js`, `2040016.js`, ...); `ItcgRecipes.java:17-24` as a Java record | | Three shapes, none for citizens. |
| Friend forge | `quest/FriendForge.java:5-20` | A Resident scrolls a piece for a friend | Scrolling, not making. |
| Board | `living_need` (`042`): `citizen_id` NOT NULL, `kind` VARCHAR(8), item, qty, offer, state, claim, deadline | Only citizens post | Humans cannot post. |
| Operations | `EconomyOperationKind`: SHOP_*, PLAYER_SHOP_*, PLAYER_TRADE, SCROLL_APPLY, COMPANION_GIFT, NEED_FULFILLED, ... | | No craft or commission kind. |
| Prices | `living_price_index` (current); `economy_cpi_daily` (history, the 43 basket items only) | | |
| Citizen traits | `living_citizen.flags` VARCHAR(255) | | Room for a profession tag. |

### Design

- **Professions.** About one citizen in ten gets one, by career and personality, as a flag: SMITH (warrior gear and
  ore refining), TAILOR (gloves, shoes, mage and thief gear), ALCHEMIST (potions), SCROLLER (the existing scrolling,
  now as a service). A crafter's stall, megaphone lines and guild chat mention the trade.
- **Recipes** in one YAML, in the `ItcgRecipes` record shape, generated by a tool from the stock forging scripts and
  the Maker tables, so nothing craftable here is unobtainable in stock play and the fee is always under the stock
  NPC's.
- **Commissions** (`living_commission`: customer, crafter, recipe, materials held, fee, state, due):
  - *Order*: at a board ("Commission a crafter"), or by talking to the crafter. You hand over the materials and
    the fee, which go into escrow.
  - *Wait*: the crafter works while it is online. Minutes to hours by tier, shown as a due time.
  - *Delivery*: in person if you are near, otherwise by Duey, with a note in the crafter's voice.
  - *Why use one*: no trip to the forging NPC, a lower fee, a further discount at FRIEND standing, and a crafter
    that knows you takes your order first. The fee is a human-to-citizen transfer under a new
    `EconomyOperationKind.COMMISSION`. Output stats are stock rolls; a crafter adds no stats.
  - Crafters also work for citizens: a GEAR need can be met by a crafter, which gives ores and leathers a use.
- **Buy orders.** `NeedKind.BUY`: a citizen (crafters most of all) posts a standing order for a material at a price
  from I2's learner. A nullable `poster_character_id` on `living_need` lets a human post a buy order too; citizens
  holding the item sell into it when the price beats their own reservation. This gives humans a way to sell to the
  population that does not depend on a stall being visited.
- **Prices page** on the board: for each basket item, today, a week ago and a month ago, in words and numbers, from
  `economy_cpi_daily`. Whether to widen the basket is decision D14.

### Phases

- **N8.1** Profession flags, recipe tool and YAML, `!profession <citizen>`. **N8.2** Commissions end to end.
  **N8.3** Buy orders, human posts. **N8.4** Prices page; crafters serving citizen needs.
- *Done when* a human hands ore and a fee to a citizen smith at a board, receives the item by Duey with a note an
  hour later, and the flow table shows a transfer and no new meso.

### Live checks

C1 commission in person and through the board. C2 the crafter logs off mid-order: resumes, nothing lost. C3 cancel
before work starts: full refund. C4 a human buy order filled by a citizen. C5 a citizen buy order filled by a
human. C6 prices page against the table. C7 seven daily closes after turn-on inside the usual range.

---

## I1. Learning

### What exists

- **Combat learner** (`server/agents/capabilities/combat/learning/`): SMDP Q-learning over skill choice; state buckets
  in `AgentCombatLearningContext.java:24-33`; policies in `scripts/config/agents/combat-policy/<jobId>.json`. Adopted
  policies exist for three jobs only (112, 232, 512); every other job plays the estimated-DPS priors. Benched
  companions on maps with no human learn (`BenchCombatLearning.java:15-24`); adoption is by hand through
  `!combatarena <agent> policy=candidate`.
- **Support**: heals and buffs are hand-written rules (`AgentCombatSupportPolicy`, `AgentCombatHealRuntime`,
  `AgentCombatBuffRuntime`). Roles are fixed enums per content.
- **PvP**: `DuelBrain.java:41` is "priors only, no learning yet". The duel learner (state, actions, reward, bot-vs-bot
  self-play) is designed in `PVP_PLAN.md:436-443` as V2.3 and unbuilt; V2.4 is a job-scale bandit.

### Design

- **A policy for every job.** A pipeline, not a new learner: for each job with candidates, run the arena comparison
  of candidate against priors, adopt when the candidate wins by a margin over repeated runs, and record the result.
  Jobs without enough bench learning get scheduled arena time. This is the cheapest large gain in the plan.
- **Duel brain** as designed in PVP_PLAN V2.3, trained by citizen-versus-citizen self-play in closed coliseum
  instances at off-peak hours, adopted per job through the same compare-and-adopt gate. Then V2.4.
- **Support points.** A bandit per job over two numbers the rules already use: the HP share at which to heal, and
  how early to refresh a buff. Reward is party damage uptime minus a heavy penalty for a party death. Arms are a
  narrow band around today's values and never below the F8 floors.

### Phases

- **I1.1** Adoption pipeline and a table of jobs and results. **I1.2** Duel learner and self-play. **I1.3** PvP job
  scale. **I1.4** Support bandit.
- *Done when* every job a citizen can hold has either an adopted policy or a recorded "priors won", and the learned
  duel brain beats the prior brain over a fixed set of matchups.

---

## 15. Order and dependencies

- **L, I3 and I4 first.** They carry no design risk, and I3 makes every later live check a script.
- **N1 before the pieces that make news** (N4, N5, N6, N8), so they file to the paper desk from their first commit.
- **N6.1 before** N5.2 (guild goals count field-boss kills). **L6 before** N5.4. **N3.4 before** rival help requests.
- **I2 before** N8.3 (buy-order prices). **N9 before** N7.3 (the camp notice shows traits).
- **N2 before** N6.3 (citizen manners at bosses use the same "who was here first" reading as kill-stealing).

| Wave | Pieces (one Opus 5.5 session each) |
|---|---|
| 0 | L, I3, I4 |
| 1 | N1, N2, N3, N9 |
| 2 | N5, N6, N7, I2 |
| 3 | N4, N8, I1 |

**Hot files** (one writer per wave; later waves rebase):
- `ChatterEngine.java`: N1, N2, N4, N5
- `PresenceScheduler.java`: N3 (invites), N6.3, N4
- `SocialFabric.java`: N2, N5
- `CitizenPartyQuests.java`: N3; N2.2 touches the mate call only, after N3 merges or by agreement in wave 1
- `NeedScreens.java`, `NeedKind.java`, `NeedLedger.java`: N1 (menu line), N6, N8
- `LivingWorldHooks.java`: N2.4, N6, N7
- `Market.java`: I2, N4.2, N8
- `CompanionCardScreens.java`, `banter.yaml`: N9, N7
- `config.yaml` (separate sections) and `changelog-tables.xml`: all

## 16. Allocations

- **Changesets** (last used: 63, `054-luxury-roll.sql`):

  | Changeset | SQL file | Piece | Contents |
  |---|---|---|---|
  | 64 | `055` | N1 | `living_paper` |
  | 65 | `056` | N2 | `living_tie` |
  | 66 | `057` | N9 | `min_hp_percent`, `close_calls` on `companion_performance` |
  | 67 | `058` | N5 | `living_guild_goal`; guild book for the ladder |
  | 68 | `059` | N4 | `living_world_event` |
  | 69 | `060` | N8 | `living_commission`; `poster_character_id` on `living_need` |
  | 70 | `061` | spare | |

  N3, N6, N7, I1, I2, I3, I4 and L need no schema change (`BOUNTY` and `BUY` fit `kind` VARCHAR(8); new episode
  kinds fit the existing column).
- **Quest-log ids:** none needed. 32600-32767 stays free.
- **Kill switches:** `PAPER_ENABLED`, `CITIZEN_TIES_ENABLED`, `HEARSAY_ENABLED`, `KS_MEMORY_ENABLED`,
  `CITIZEN_RUN_INVITES_ENABLED`, `CITIZEN_RUN_COMPANIONS_ENABLED`, `CITIZEN_ZAKUM_ENABLED` (OPQ and LPQ through
  `PQ_RUN_QUESTS`), `TRAITS_ENABLED`, `GUILD_CHAT_ENABLED`, `GUILD_GOALS_ENABLED`, `GUILD_LADDER_ENABLED`,
  `FIELD_BOSS_RECORDS_ENABLED`, `BOUNTIES_ENABLED`, `CITIZEN_FIELD_BOSS_ENABLED`, `CREW_CAMP_ENABLED`,
  `PRICE_LEARNING_ENABLED`, `WORLD_EVENTS_ENABLED` (plus one per event kind), `PROFESSIONS_ENABLED`,
  `COMMISSIONS_ENABLED`, `BUY_ORDERS_ENABLED`, `DUEL_LEARNING_ENABLED`, `SUPPORT_LEARNING_ENABLED`.
- **Other sessions.** Before each integration, check for another coordinator on `feat/companion-manager` and tell it
  before merging or restarting, as in waves A-D.

## 17. Decisions

Recommended defaults; nothing starts until the user accepts or changes them.

| # | Decision | Recommended |
|---|---|---|
| D1 | `living_event_log` rows older than 90 days are deleted (marker kinds kept) | yes |
| D2 | The paper names humans (wins, records, weddings) | yes, as the records board does |
| D3 | Hearsay can change warmth by at most +/-10 and travels at most two tellings | yes |
| D4 | Kill-stealing by a human cools the citizens it was done to (high threshold) | yes, after citizens' own manners are verified |
| D5 | Citizen LPQ | spike only; build if the spike says it is clean |
| D6 | Citizens whisper invitations to humans they know, at most one per 30 minutes | yes |
| D7 | A human's companions may fill seats in a citizen-led run | yes if the spike is clean, else no |
| D8 | Traits change behaviour only by drinking earlier | yes |
| D9 | Citizens camp field bosses, and never start on one a human party is fighting without asking | yes |
| D10 | Crew camp map | the session proposes two or three stock maps with screenshots; the user picks |
| D11 | Guild goals pay GP only | yes |
| D12 | Invasions happen on the field outside the gate, not inside the town | yes for v1 |
| D13 | Event and festival prizes are items, fame and standing, never meso | yes |
| D14 | Widen the price basket beyond 43 items for the prices page | not in v1 |
| D15 | Crafters add no stats; a commission is cheaper and closer, not stronger | yes |
| D16 | The buy side of citizen pricing stays fixed while asks are learned | yes |
| D17 | Self-play duels run in closed instances at off-peak hours | yes |
| D18 | Start wave 0 before the other decisions are settled (it depends on none of them) | yes |
