# ArgutusCrown — SPEC (v1.0 design of record, 2026-11-27)

The grand-strategy layer ("Paradox pack", approved by Tyler
2026-11-27 with the fun/tedious constraints as DESIGN LAW).
Separate addon jar, both variants, house architecture law:
softdepend Factions/Core/NPCs/Faith/Vault + BlueMap hook,
graceful degradation, INSTALL-ORDER INDEPENDENT with first-run
catch-up (existing factions get claims/cores computed from
current holdings/demographics, legitimacy initialized from
recorded history where ledgers exist, mission tree assigned by
government). Build slot: immediately after the NPCs v1.1 + Faith
+ Factions constitution wave verifies live — AHEAD of
ArgutusJustice (Justice keeps its slot before Phase 9). Crown
does not block on Phase 9: v1.0 scopes to FACTION-level systems
with player factions; NPC-faction behaviors degrade to data +
Director hooks that light up in Phase 9.

## C0. THE LAW (governs every section)

IT MUST HAPPEN TO THE PLAYER OR PAY THE PLAYER — NEVER REQUIRE
MAINTENANCE. Anything that would ping the player with a chore is
cut or automated. The Director carries all upkeep. If any
proposed mechanic would notify the player mid-game to go fix
something, it is OUT by definition.

## C1. Subjects

Vassals/tributaries/puppets — one system, government-flavored
names. Created by: peace terms (a beaten faction kneels instead
of annexation), diplomacy (a weak faction seeks protection),
liberation (release a conquered faction as a subject). Terms:
tribute (money + optionally goods, auto-transferred daily), no
independent war declarations, joins overlord's wars (defensive
always; offensive per subject type), overlord protection duty
(refusing a defensive call costs prestige/legitimacy). LIBERTY
DESIRE: derived from relative strength, overlord legitimacy/
prestige, tribute burden, faith/ideology kinship — rising desire
-> demands -> rebellion (war of independence; may court foreign
sponsors — espionage/diplomacy interlock). INTEGRATION: overlord
may integrate a loyal subject over a long config period (land +
citizens transfer; subject's leader becomes a citizen/officer of
rank — nobody is deleted) or RELEASE it (goodwill/prestige).
NPC factions can be subjects/overlords (handicaps apply; an NPC
subject of a player is the graduation mirror — its members keep
their politics; a player member rising inside a subject faction
is a rebellion waiting to happen). DIRECTOR NEVER: never offers
subjugation of the player's faction; subjugation/integration of
OTHERS requires leader approval (war/diplomacy acts, not upkeep);
Viceroy proposes only.

## C2. Claims & cores

CLAIMS are diplomatic objects. Sources: demographics (your
citizens/faithful are the plurality in a foreign claim), holy
sites (Faith), historical ownership (held within config memory),
fabricated (a faction-level claim PROJECT now — months, cost,
attribution risk; espionage accelerates/improves it when
espionage ships — the claim never blocks on espionage existing),
mission rewards, subject/inheritance chains. A claim grants: a
pressing CB (cheaper war; annexation of THAT claim allowed at
peace), reduced occupation friction there, a diplomatic chip
(renounce for goodwill/concessions). Claims expire (config years,
renewable by presence).
CORES are AUTOMATIC AND INVISIBLE — no button, no menu action,
ever: a claim becomes core by long holding + demographic weight
(your race/faith majority + time). Core status only changes math
(occupation settling speed, resistance cost; losing a core =
permanent-until-retaken claim + prestige wound + citizen anger).
The word "core" appears in info views as a FACT ("Core of
Argutus — held 3 years, 81% Vampire"), never as a task.

## C3. War exhaustion

Automatic accrual during war (casualties weighted by class —
citizens hurt more than soldiers, leaders most; occupied home
claims; food rationing depth; war taxes; duration) vs recovery
in peace. Effects at thresholds: citizen unhappiness -> strike
pressure, migration outflow, coup fuel (politics triggers read
it), soldier morale sag, and a PEACE PRESSURE display in the war
GUI showing BOTH sides honestly (enemy's exact number fogged by
espionage access — a band; spies narrow it). NO player management
surfaces: no ration sliders (rationing is a Director/constitution
policy set once). FORCED-PEACE RISK: at extreme exhaustion the
faction's own politics can compel negotiation (Republics vote,
soldiers mutiny-refuse musters — government-flavored, rare,
telegraphed well in advance). MERCENARY CASUALTIES (cross-
reference — NPCs SPEC §29, Tyler 2026-11-27): soldiers fighting
under a mercenary contract accrue exhaustion to their HIRER at
a reduced weight — rented blood costs money, not exhaustion.
The weight is a single config value
(`mercenaries.exhaustion-casualty-weight`, proposed default
0.25 of the soldier weight above) computed by NPCs'
MercenaryMath; this section CITES that function and never
re-implements it. The class table's other rows are untouched:
a hirer's own citizens who die standing beside the rented line
count at full weight, and a band's dead count in the band's own
ledger and the Annals at full human weight — exhaustion is the
only ledger in the stack where a mercenary's death is cheaper,
and it is cheaper only to the person who rented him.

## C4. Legitimacy & pretenders

LEGITIMACY is a DERIVED, READ-MOSTLY score (0-100). Inputs:
succession smoothness, constitutional obedience (violations bleed
it — constitution interlock), faith sanction (state faith's
approval; Theocracy fusion), victories/triumphs, reign longevity,
pretender existence. Outputs: officer loyalty (coup math), citizen
contentment modifier, migration quality, subject liberty desire,
Director competence confidence. NO grindable actions: legitimacy
is weather made from your record — there is NO API path that adds
legitimacy outside the event ledger (tested invariant). Displayed
in /f as a band + recent causes ("-12: unconstitutional seizure,
unatoned"). One named event class among the triumph band:
TRADITION_REPUDIATED — a faction repudiating its FOUNDING
tradition appends a NEGATIVE triumph-class event through this
ledger (Factions Traditions addendum; ruling R37, 2026-11-27 —
the delta is priced in Crown's config like every triumph-band
event; Factions files the fact, Crown prices it). PRETENDERS:
at low legitimacy with a plausible rival
(deposed leader's heir, popular general, exiled officer), a
pretender may emerge — a named character with a claim, courted/
funded by foreign factions (espionage/diplomacy), rising if
ignored (civil-war trigger in Phase 9). v1.0 SHIPPING DECISION:
pretenders ship as political pressure + claimant records (events,
funding, defection risk) that Phase 9 arms into civil wars —
named here so the report stays truthful.

## C5. Coalitions

When a faction's infamy crosses the config threshold, neighbors
(player + NPC) receive a coalition invitation (diplomacy GUI;
NPC Directors evaluate: join if threatened/kin/offended).
Coalition = shared punitive war goal (humbling: prestige terms,
claim renunciations, tribute — NOT annexation beyond members' own
separate claims), shared war score; exits when infamy falls below
threshold or the punitive war resolves. The target SEES the
coalition forming (gazette + diplomacy view) — dread is the
point. Membership is a stance; war is the only act. No upkeep.

## C6. Mission trees

SHORT (5-8 nodes), government-flavored, OPTIONAL, REWARD-ONLY.
Rewards: claims, prestige, legitimacy events, monuments, one-time
treasury/citizen boons. HARD RULES: missions never gate core
systems; never require the leader's personal labor (faction-level
conditions only — the zero-build guarantee applies); NPC factions
run their trees through their Directors (gazette flavor + growth
steering). One tree per government + a shared "statehood" starter
tree (found -> charter -> first town -> first road) that teaches
the game by rewarding what the player was going to do anyway.

## C7. Map modes (BlueMap layers)

Political (faction colors + subject shading), faith, ideology
sympathy, prestige, unrest/exhaustion, trade/routes with flow
direction, claims/cores overlay for the viewer's faction.
Toggleable in the map UI. EXACT-PUBLIC layers: political,
faith-majority. ESTIMATED layers (fogged by espionage access;
until espionage ships, estimates derive from public signals and
are MARKED as estimates): unrest, ideology, exhaustion. The map
is an intelligence product, not a god view.

## C8. Occupation & resistance — SILENT FORM ONLY

Annexed/occupied claims carry an OCCUPATION STATE number
(settling %): garrison requirement scales with foreignness
(ethnic/faith distance from the holder) and falls as settling
rises; while unsettled, the claim yields reduced taxes,
contributes no citizen growth, and drains posted soldiers
automatically (postings are the Director's job — the player sees
ONE number per claim and a total garrison bill, never an event,
never a ping, never a sabotage popup). Settling accelerates on
cores, with co-ethnic/co-faith population, temples/schools built
(institutions do the assimilating), and time; it stalls under
atrocity/Dread policies (frightened land doesn't settle) and
during renewed war. The occupation module dispatches ZERO
notifications (tested invariant).

## C9. Tests (v1.0 build)

Core formation math; exhaustion accrual bands; legitimacy
derivation incl. the no-grind invariant (no API adds legitimacy
outside the event ledger); coalition trigger/exit; occupation
settling curve + zero-notification invariant; subject liberty
desire curve; claim expiry/presence renewal.

## C10. Interlocks

Espionage (Phase 9 first item) forges claims faster + narrows
exhaustion fog + funds pretenders. Constitution supplies
legitimacy inputs. Faith supplies holy-site claims + sanction.
Military supplies garrison postings + pretender generals. War
goals: subjects as peace terms join the goal/peace GUI.
Nationalization §17: no subject-company interlock (skipped by
design). Justice: none — occupation is not a crime system.

## Open questions

QC1: plugin name — "ArgutusCrown" is the working name (Tyler may
rename). QC2: RESOLVED (2026-11-27 16:08 EST) — NerdTyler/argutus-crown
EXISTS (public, empty, created by Tyler). When the Crown build is
final, push the tree via the connector snapshot route and verify
back, same as argutus-npcs / argutus-faith.


## INTERFACE LAW (Tyler 2026-11-27 — standing rule, all plugins in the stack)

Every player-facing function ships TWICE: (1) a GUI path in the
relevant hub/panel — the primary surface: buttons, lists, confirms,
progress displays — and (2) a TEXT COMMAND with FULL functional
parity: anything doable in the GUI is doable by command and vice
versa, never a stub, never read-only. Commands follow the house
pattern (hub command + subcommands, tab completion, help output).
Admin/RCON surfaces keep the house pattern (console status/override
commands) IN ADDITION, not instead. Controller parity rides on the
GUI side. Every release report carries an interface-parity line per
plugin; an exception is named explicitly as parity debt with the
release that closes it — silence is not a waiver.

## §C11 Personal unions (Tyler 2026-11-27 — spec here per Gord's placement call; data + trigger math shipped in NPCs v1.1.0)

A PERSONAL UNION forms when ONE person stands FIRST in the
active lines of two factions simultaneously (NPCs UnionMath
evaluates the trigger on succession data): the junior partner
(smaller, by claims) becomes a SUBJECT of the senior under §C1,
special-cased — it keeps its own government, constitution,
Director, and citizens. Two kingdoms, one crown: no tribute
between union partners; mutual defense automatic; separate wars
require the sovereign's assent in both crowns. UNION LIFE: the
union's legitimacy in the junior partner depends on the
sovereign respecting its constitution — violations are
union-strain; sustained strain pushes DISSOLUTION at the next
succession. Unions are PER-GENERATION: every succession in
either partner re-tests the union; a different heir in one line
ends it cleanly by inheritance law (gazette records a peaceful
parting or a contested one). INTEGRATION: a union held a full
generation with high legitimacy in BOTH partners unlocks the
UNITED KINGDOM decision (Crown/diplomacy GUI): the factions
merge — claims pooled, citizens keep homes/faiths/jobs, the
senior partner's constitution governs with the junior's charter
archived; the heir's arms quarter both houses (NPCs §28.15).
This is the ONLY peaceful full-merge path in the game.
RUNTIME PLACEMENT: Crown's build or its first follow-on — NOT
the NPCs v1.1 wave (the data model, standing lists, dynasty
records, and trigger math shipped there).

### §C11 IMPLEMENTATION RECORD — ArgutusCrown 1.1.0 (2026-11-27)

SHIPPED (both variants, 72/72 tests green per variant):
- FORMATION, automatic: the daily cycle reads each faction's
  active succession line via NpcsHook -> NpcManager.dynastyLine
  (NPCs §28.13 data) and forms a union when ONE person stands
  FIRST in two lines. The trigger math is NPCs' own UnionMath
  (unionTrigger / juniorPartner / unionSurvivesSuccession),
  invoked reflectively through the NPCs plugin classloader —
  CITED, not re-implemented; if that class is ever unloadable the
  hook falls back to the published rule verbatim and logs that it
  did. The v1.0 diplomacy-proposal path still works (name-only
  sovereigns; line re-tests then ride Factions successions).
  Senior = more claims; junior = fewer (NPCs tie rule). The
  junior becomes a UNION SubjectRec of the senior.
- UNION LAW, hard invariants: type UNION is exempt from tribute,
  liberty desire, protection duty and integration — one predicate
  (UnionMath.exemptFromSubjectObligations) gates every obligation
  branch in the subject machinery and is unit-tested, as are the
  decree-strain, sustained-dissolution and contested-parting
  rules. No government override exists anywhere: Crown never
  touches a partner's government, constitution (except READING
  the junior's amendment ledger), Director or citizens.
- MUTUAL DEFENSE: standing relation, public API on the plugin
  class — isUnionPartner(a,b), hasMutualDefense(a,b) (the same
  fact), canDeclareWarIndependently(faction).
- WAR ASSENT: the junior's separate wars require the sovereign's
  assent — the senior leader grants it in the Unions GUI or
  /crown unions assent (config unions.war-assent-days, default
  7); grants are recorded in CrownData.warAssents and read by
  canDeclareWarIndependently. See remainder R1 for enforcement.
- STRAIN & DISSOLUTION: strain accrues per DECREE-class amendment
  (Factions AmendmentRule CROWN_DECREE / LEADER_DECREE) imposed
  on the JUNIOR's constitution, read from Factions' amendment
  ledger via FactionsHook.constitutionAmendments (watermarked);
  decays unions.strain-decay-per-day (1). Strain at/above
  unions.strain-dissolution (60) for unions.strain-sustained-days
  (3) consecutive days dissolves the union AT the next succession
  re-test. PER-GENERATION: every succession in either partner
  re-tests — Factions leader changes via observeSuccessions, and
  NPCs-side line changes via the daily survival check; a
  different first-in-line ends the union by inheritance,
  peacefully below unions.strain-contested (40), contested at or
  above; both partings are Annals/gazette lines (CoreHook).
- UNITED KINGDOM: unchanged unlock (full generation +
  legitimacy floor in BOTH partners) and double-confirmation
  flow; now the junior's charter is archived BEFORE the merge
  into the SENIOR constitution's own archived list via the
  Factions seam (Constitution.snapshot -> archived), with a
  Crown charter record (CrownData.archivedCharters) kept either
  way; claims pool through FactionsHook.mergeFactions (claims,
  claim times, members — junior leader seated as OFFICER —
  treasury, home); the Annals UNITED_KINGDOM line records the
  union + sovereign so NPCs heraldry (§28.15 quartering) can read
  the event — NPCs itself is never edited. Citizens keep homes,
  faiths and jobs by construction: the merge moves faction
  records only; NPCs citizen records are untouched.
- EXHAUSTION FOG NARROWING (§C3 consumer): NpcsHook queries the
  contracted NPCs manager method espionageFogWidth(UUID, UUID)
  reflectively; a returned width >= 0 replaces the config
  default in the war panel (ExhaustionMath.effectiveFogWidth).
  Espionage has not shipped in NPCs, so today every read falls
  back to exhaustion.enemy-fog — exactly the 1.0.0 behaviour,
  covered by a dedicated fallback unit test.
- SURFACES: subjects page (GUI + /crown subjects) shows union
  partners distinctly (gold, "PERSONAL UNION", no tribute line);
  Unions panel shows strain, assent state, UK status, grant-
  assent button; /crown unions list | info [faction] | assent
  with tab completion; /crown admin status lists every active
  union (partners, sovereign, strain, assent, UK state). All
  tuning under config unions.*.

NAMED REMAINDERS (seams that genuinely do not exist yet):
- R1 WAR-ASSENT ENFORCEMENT inside Factions: war declaration
  lives in ArgutusFactions, which exposes no declaration-veto /
  pre-declare hook. Crown records the rule + assent and exposes
  canDeclareWarIndependently(UUID) as the gate; enforcement
  lands when Factions grows a veto seam (exact missing API: a
  cancellable war-declaration event or a registered veto
  callback on FactionManager's declare path).
- R2 ESPIONAGE FOG SOURCE: the consumer is live; the producer
  (NpcManager.espionageFogWidth(UUID, UUID) -> double, negative
  = no data) ships with the NPCs espionage wave. Until then the
  config fog is the behaviour, by design.
- R3 CONSTITUTION "GATE" VIOLATIONS: Factions exposes no
  violation event feed; Crown's strain signal is the amendment
  ledger (decree-class amendments). A Factions-side violation
  ledger/event would sharpen the signal; the decree reading is
  the honest available proxy and is documented as such.

## §C12 Charters & the frontier (Tyler 2026-11-27 — expansion wave, spec of record)

The world beyond claims is currently unmechanized Minecraft:
villages, strongholds, monuments, ancient cities sit in the
dark as vanilla structures nobody's history records. §C12 makes
the frontier a game. A CHARTER is a named, time-limited
exploration right over a frontier region, issued by Crown. While
it runs, the frontier pays its holder in the only currencies the
frontier has: DISCOVERIES (first visits to vanilla structures,
recorded in the Annals under two names — the discoverer's and
the charter holder's), RIGHTS over what was found, and a head
start on the land around it. This is the SMALL-PLAYER system of
the expansion wave by design: a lone player with a cheap
personal charter and a pair of boots is playing the same game
as a faction's grand expedition, at loner scale and loner
prices. §C0 LAW APPLIES IN FULL: a charter is bought once and
RIDDEN, never fed — no upkeep chore, no check-in, no renewal
nag (expiry is silent; the rights simply end). Zero-build
guarantee: nothing in this section requires the holder to place
a single block; walking is the whole job.

### C12.1 The instrument

A charter is a record: holder (faction / company / player),
class, center chunk, radius in chunks, issue day, expiry day,
state (ACTIVE / EXPIRED / TRANSFERRED-OUT / VOIDED), and its
discovery ledger (structure instances found under it, §C12.3).
CLASSES (all numbers config, §C12.12):
- PERSONAL — held by one player. Small region, short term,
  cheapest fee. One active per player. The loner game.
- STANDARD — held by a faction (leader issues, treasury pays)
  or by a company under license (§C12.2). Medium region/term.
- GRAND — faction only. Largest region/term, and EXCLUSIVE
  (§C12.6): the only class that blocks rival attribution.
Region = the circle of chunks within `radius` of the center
chunk, in ONE dimension (Overworld by default; Nether/End
charters ship in the first build — Tyler's ruling R18,
2026-11-27). The center is set
at issue from the issuer's position or a named map point; it
may sit anywhere — inside claims, outside them, across them.
A charter is NOT land and never behaves like land (§C12.7).

### C12.2 Issuance, license, fees, trading

Crown issues charters; Crown keeps the registry. FACTION
charters: the leader issues in the /crown hub or by command;
the faction treasury pays the fee. COMPANY charters: a company
holds a charter under LICENSE — its home faction's leader
countersigns (one active licensed charter per company,
config), EXCEPT a region lying wholly outside every faction's
claims, which Crown licenses directly (no lord on the frontier
to ask). The countersign is a diplomacy act, not upkeep: the
Director NEVER countersigns or refuses on a player's behalf
(§C0; Viceroy may propose). PERSONAL charters need no one's
permission — that is the point of them. FEES feed the FRONTIER
BOUNTY FUND (Tyler's ruling R17, 2026-11-27): a Crown-held
fund fed ONLY by charter issue/renewal fees — transfers in
aggregate, never a faucet; the fund can only pay out what
fees put in. The fund pays two bounties, both config-governed
(§C12.12): a DISCOVERY bounty on the first MAJOR discovery
recorded under a charter in a region, and a THREAT bounty for
pacifying a discovered hostile structure (its guardians and
spawners cleared, recorded by the same vicinity machinery) —
the frontier pays its explorers out of its explorers' fees,
and an empty fund pays nothing. Nothing in §C12 mints money,
ever. TRADING:
a live charter is a sellable instrument on Companies contract
rails (§6) — sale transfers holder + remaining term + the
charter's UNDISCOVERED region; discoveries already recorded
stay credited to the original discoverer and holder in the
Annals (history is not sold), but EXPLOITATION rights and
claim rights (§C12.4) travel with the instrument. Price is
free between the parties, ledgered as a transfer, never a
faucet. Personal charters trade too — a loner who finds more
frontier than he can ride sells the rest of the ride.

### C12.3 Discoveries

A DISCOVERY is the first recorded visit to a vanilla structure
instance inside an ACTIVE charter's region. Structure tiers
(Bukkit/Paper structure registry names; both variants carry
the same registry):
- MAJOR (full rights, §C12.4): village, stronghold, ocean
  monument, ancient city, trial chambers, woodland mansion,
  nether fortress, bastion remnant, end city (the last three
  only under a dimension-flagged charter).
- MINOR (Annals line + loot-priority window only): mineshaft,
  pillager outpost, shipwreck, ocean ruins, buried treasure,
  desert pyramid, jungle temple, witch hut, igloo, ruined
  portal.
DETECTION — the honest mechanism: there is no Bukkit event for
entering a structure. The baseline design is LOCATE-POLLING on
public API only: on a throttled cycle, for each online player
inside an active charter region, the plugin locates the
nearest instance of each MAJOR/MINOR type from the player's
position (registry locate); when the player is within that
type's vicinity radius (config per type — structures differ
wildly in footprint) of a located anchor that is not yet in
the discovery registry, the instance is DISCOVERED, keyed by
anchor coordinates + type. Attribution: the DISCOVERER is the
player whose position triggered the poll (an NPC citizen
cannot discover — the frontier is walked by people); the
HOLDER credited is the charter under which the region lay at
that moment (§C12.6 for overlaps). A player with no charter
who walks into a structure discovers NOTHING mechanically —
the Annals stay silent; the frontier only speaks to charter
holders. (Unchartered finds are the advertisement for buying
one.) FEASIBILITY FLAG — QC3, the build's first proof: a
structure-at-position query (NMS structure manager) would make
attribution exact (true bounds instead of vicinity circles,
no missed instances between two located anchors of the same
type); it is version-specific and differs between Paper 26.3
and the 1.21.1 hybrid. The locate-polling baseline is the
spec; NMS precision is an optional sharpening only if it
proves up identically on BOTH variants.
RECORDING: every discovery writes to Core's Annals via
CoreHook (the append-only chronicle, com.argutus.core.annals —
CITED, never re-implemented) naming structure, discoverer,
holder, and day; a MAJOR discovery under a FACTION charter also
appends ONE legitimacy ledger event per charter (triumph band,
§C4 — a discovery is a triumph-class fact; per-charter, not
per-structure, so there is nothing to farm: the ledger rule is
the anti-grind rule, §C4's no-API invariant untouched).
Personal and company discoveries mint NO legitimacy — renown
is personal, prestige is the Annals line itself. DISCOVERY
CLAIM: a MAJOR discovery also creates a Crown CLAIM object
(§C2) on the structure's home claim for the holder — source:
discovery — expiring with the charter plus its grace period
(§C12.8); it presses, discounts, and renounces exactly like
any §C2 claim.

### C12.4 Rights while chartered

Three rights, all expiring with the charter:
1. CLAIM DISCOUNT — claims the holder takes inside the region
   cost the Factions tiered price (25/40/50 by holdings,
   Factions balance note 2026-11-27 — CITED) times the charter
   discount factor (config, default 0.5). The discount is the
   charter's rent on the holder's expansion: the frontier
   subsidizes settling what you explored.
2. EXPLOITATION — exclusive use of a discovered MAJOR
   structure, enforced by INTERACTION GATING inside the
   structure's bounds (anchor + per-type radius, the same
   geometry as detection): only the holder's people (faction
   members / company crew / the personal holder, plus guests
   the holder names) may, inside those bounds —
   - open loot containers and trigger trial-chamber VAULTS
     (ominous included);
   - trade with the structure's VILLAGERS (village charters —
     the village's trade is the charter's trade);
   - place eyes into / activate END PORTAL frames
     (stronghold charters — portal rights are the stronghold's
     whole value, and they are the holder's);
   - break the structure's TREASURE blocks (monument gold,
     ancient-city sculk catalysts/shriekers).
   Everyone else is refused at the interaction, with one quiet
   line naming the rights holder — a fact, not an alarm.
   Exploitation is ACCESS, never income: it mints nothing,
   pays nothing, and moves no money; its value is that the
   holder can use the structure and sell the right (§C12.2).
   MINOR discoveries get the container line only, for the
   loot-priority window (config days), then open.
   FEASIBILITY: container/vault/trade/portal interactions are
   all ordinary cancellable Bukkit events — this gating is the
   feasible core of the system. The bounds are vicinity
   geometry, not true structure bounds (QC3) — a chest two
   blocks outside the radius is outside the law, and the spec
   says so rather than pretending otherwise.
3. FIRST REFUSAL — when a THIRD PARTY attempts to claim a
   chunk inside an actively chartered region covering a
   DISCOVERED structure, the holder's first refusal is a TRUE
   BLOCKING VETO for the length of the refusal window (config
   days): the claims system REFUSES the claim outright while
   the window runs, and the ground sits unclaimed until the
   holder acts or the window lapses (Tyler's ruling R15,
   2026-11-27, closing ruling: "yes add it"). Inside the
   window the holder may claim the ground themselves (right
   1's discount applies) or RELEASE the veto early. The
   economic path is the FALLBACK, unchanged: for claims the
   holder declines to veto and claims that fall outside the
   window, the holder may, within the refusal window, BUY
   THE CLAIM at its paid cost from the claimer (transfer on
   Factions rails) or release it; if the holder releases or
   lets the window lapse, the claimer pays the holder CHARTER
   COMPENSATION (config fraction of the claim cost, transfer,
   never a faucet) and keeps the land. BUILD DEPENDENCY,
   named not buried: the veto rides a Factions-side PRE-CLAIM
   HOOK — the same seam as §C11 remainder R1 — approved as a
   named build dependency of the Phase 10 wave. §C12 CITES
   the hook and does not specify it: Factions owns its claims
   internals, and the hook's contract is Factions' to
   publish.

### C12.5 Survey prospects (the honest resource find)

Structures are not the only thing in the ground. On chunk
GENERATION inside an active charter region (new chunks only —
the frontier is by definition ungenerated), a bounded,
early-exit block scan tallies a short notable list (spawner
blocks, sculk, calcite/amethyst shell, ancient debris) and, on
a threshold hit, records a PROSPECT: "spawner cache suspected",
"deep dark below", "geode field", "debris-bearing strata".
A prospect is REGION-LEVEL and APPROXIMATE by design and by
honesty: it names the chunk neighborhood, never coordinates
to the block, and it may be wrong at the margins (the scan
sees counts, not veins). Prospects enter the charter's ledger
and the Annals as survey notes under the discoverer's name.
They carry NO rights — no gating, no discount — only knowledge,
which is itself tradable (§C12.9 is why that matters).
FEASIBILITY FLAG: full-chunk scans are the known cost risk;
the build must bound the scan (block-list match with per-chunk
caps, off the main thread) and MEASURE the tick cost on both
variants. Tyler ruled (R14, 2026-11-27): prospects ship ONLY
if the measured cost is cheap — `charters.prospects.enabled`
defaults to whatever the build-time measurement says; if the
cost is marginal, "is it fun" is the stated tiebreaker, and
the measurement + the call are recorded in the build report.

### C12.6 Competing charters

The frontier is big; charters are NON-EXCLUSIVE by default.
Two holders may charter overlapping regions freely. A discovery
in an overlap credits the charter whose EXPEDITION reached it
first — first visit wins, full stop; the loser's Annals stay
silent on that instance (their charter still rides: other
instances, other ground). A GRAND charter is exclusive in the
strong sense: while it is active, no other charter's polling
attributes discoveries inside its region, and Crown will not
issue a second GRAND overlapping it. Charter REGIONS are
public instruments — issue is a gazette/Annals fact and the
BlueMap frontier shading (§C12.11) shows chartered ground to
everyone (the race is part of the game). DISCOVERY LOCATIONS
are the opposite: private to the holder until the structure is
exploited openly, claimed over, or announced — the map shows
that a charter exists, never what it has found.

### C12.7 Third-party claims (a charter is not land)

A charter confers NO land rights. It blocks exactly one
thing, through exactly one door: a third-party claim over a
DISCOVERED structure inside the region, and only while the
holder's first-refusal window runs — the blocking veto of
§C12.4 right 3, exercised through the Factions pre-claim
hook (Tyler's ruling R15, 2026-11-27). Outside that window
and that door, a charter blocks NOTHING. If a
third party claims inside a chartered region: the claim stands
at full normal cost; the holder is notified once (a fact in
the charter view, not a ping obligation — §C0); §C12.4 right 3
governs discovered structures. For UNDISCOVERED ground, the
charter rides on, but a structure later found inside claimed
land yields discovery credit WITHOUT exploitation gating
(the landowner's rights supersede the charter's inside his
own claims — you cannot gate a man's chests in his own land)
and without the claim discount applying retroactively.
Charters and claims answer different questions — who FOUND it
versus who OWNS it — and the Annals keep both answers.

### C12.8 Expiry, renewal, lapse

At expiry the rights end where they stand: discount gone,
gating lifts after the exploitation GRACE period (config
days — time to finish a delve, not to start one), discovery
claims (§C2) lapse on the same clock, prospects stay in the
ledger as history. The Annals never expire. RENEWAL: while a
charter is active or inside its grace period, the holder may
renew at the renewal factor (config, default 0.75 of fee) —
same region, fresh term, discovery ledger carried over (the
legitimacy event does NOT re-fire; §C12.3's per-charter rule
reads per charter LINEAGE on renewal). A charter bought, sold,
and ridden to the last day by a player who never opened a
single menu after issue day is the system working as designed.

### C12.9 Espionage interplay (consumer, never a rebuild)

Discovery locations are secrets with coordinates — exactly
what espionage eats. §C12 cites the Phase 9 espionage model
(NPCs SPEC §25.11) and the §C7 fog doctrine wholesale and
builds none of it: an agent at DESK/OFFICER access inside the
holder's faction may run the steal-documents mission against
the charter registry — success lifts the fog on ONE discovered-
but-unexploited structure for the thief's faction (they learn
where it is; nothing else changes hands), ledgered and
attribution-rolled under §25.11's existing rules; counter-
intelligence sweeps and turned agents behave as §25.11 already
specifies. PERSONAL charters are IN espionage scope on the
same terms (Tyler's ruling R16, 2026-11-27: the v1 shield was
an exploit — a faction leader scouting on a personal charter
kept his finds unstealable): the steal-documents mission may
target a personal charter's registry record exactly as a
faction's — the registry is a Crown record, and the mission
targets the record, so a loner's discoveries are stealable
whether or not he has a faction to infiltrate. The victim is
not notified (espionage is
silent; §C8's zero-notification spirit applies to secrets too)
unless a sweep catches the agent — then Justice takes its
course under existing law.

### C12.10 NPC factions and the Director

NPC factions may hold STANDARD charters through their
Directors under the Phase 9 handicap block (NPCs §25.12 growth
loop step order — a charter is a TERRITORY-stage instrument:
bought only when population presses and the reserve floor
holds, like a claim). Until Phase 9 lands, NPC charters degrade
to DATA (the registry accepts Director-issued records; no
autonomous buying) — Crown's standing v1.0 posture, unchanged.
A discovery by an NPC faction's expedition names the faction
and its Director's expedition leader in the Annals; citizens
still cannot be DISCOVERERS (§C12.3) — an NPC discovery credits
the expedition, not a person. DIRECTOR NEVER (addition): a
Director never charters over a PLAYER faction's claims to hunt
their structures, and never buys a charter whose region center
sits inside a player faction's home claim.

### C12.11 Surfaces (INTERFACE LAW — full parity, no exceptions)

- /crown hub gains a CHARTERS page: my charters (class, region,
  days left, discoveries with types — locations shown only to
  the holder), issue-a-charter flow (class picker, center =
  here / map point, confirm with fee), renew, sell (Companies
  contract picker), discovery ledger, per-charter rights state.
- TEXT parity: /crown charters list | info <id> | issue
  <class> [here|x,z] | renew <id> | sell <id> <buyer> <price> |
  discoveries <id> — full tab completion (classes, own charter
  ids, online buyers), help output in the house pattern.
- ADMIN/RCON: /crown admin charters (all active charters,
  holders, expiries) + /crown admin charter void <id>.
- BLUEMAP: the claims/cores layer gains FRONTIER shading —
  chartered regions tinted by holder color (public fact,
  §C12.6); discovery pins appear ONLY on the holder's own view
  of their charters in the hub, never on the public map.
- Controller parity rides the hub GUI, per the standing law.

### C12.12 Config (ALL values DESIGN DEFAULTS — none Tyler-locked; awaiting Tyler / the balance audit)

charters.personal.fee 75 · radius-chunks 8 · days 14
charters.standard.fee 400 · radius-chunks 20 · days 30
charters.grand.fee 1500 · radius-chunks 40 · days 60
charters.company-license.max-active 1
charters.claim-discount-factor 0.5
charters.refusal-window-days 3 · compensation-fraction 0.5
charters.renewal-factor 0.75 · grace-days 3
charters.minor-loot-window-days 7
charters.legitimacy-discovery-event 2 (triumph band, per charter)
charters.poll-seconds 10 · vicinity per structure type (village
96, stronghold 128, monument 96, ancient-city 96, trial-chambers
80, mansion 112, fortress 96, bastion 96, end-city 96, minor 48)
charters.prospects.enabled — set by the build-time tick
measurement on both variants (R14); scan-caps per chunk per
block type
charters.dimensions.nether true · end true (R18)
charters.fund.discovery-bounty 100 · threat-bounty 150
(fee-fed only; pays nothing when empty — R17)

### C12.13 Tests (build-time, both variants)

Attribution (first-visit wins in overlap; GRAND suppression);
registry keying/dedupe (same anchor never double-credited);
expiry/grace clock (rights end, gating lifts, claims lapse);
renewal lineage (legitimacy does not re-fire); trading
(holder + term transfer, Annals credit immovable, no faucet —
balances sum-checked); third-party claim interplay (buyout,
compensation, landowner supersession); interaction gating
(container/vault/trade/portal/treasure, holder vs guest vs
stranger); detection fallback correctness (locate-poll finds
an unrecorded anchor in radius, ignores recorded ones);
zero-notification invariant for espionage theft (no event to
the victim on success).

## Open questions — §C12 (RULING PASS 1, Tyler 2026-11-27)

QC3: STRUCTURE DETECTION FEASIBILITY (the build's first
proof): is a structure-at-position query (NMS) viable
IDENTICALLY on Paper 26.3 and the 1.21.1 hybrid? §C12 is
specced on the public-API locate-polling baseline so the
system survives a NO — but vicinity circles are approximate
law at structure edges, and Tyler should know the precision
he is buying before the build starts. **NOT RULED in Pass 1 —
remains open as the build's first proof.**
QC4: PROSPECT SCAN COST — **RESOLVED, CONDITIONAL (R14,
Tyler 2026-11-27):** prospects ship only if the build-time
tick measurement proves cheap on both variants;
`charters.prospects.enabled` defaults to the measurement,
and "is it fun" is the tiebreaker at marginal cost (§C12.5
amended).
QC5: FIRST REFUSAL, ECONOMIC VS BLOCKING — **RESOLVED:
BLOCKING (R15, Tyler 2026-11-27, closing ruling 20:53 EST:
"yes add it").** The Factions pre-claim veto seam is
approved and is a named build dependency of the Phase 10
wave; with it, first refusal is a true blocking veto inside
its window and the economic path is the fallback (§C12.4
right 3 and §C12.7 amended). The Pass 1 explainer is kept
below — it documents why the seam exists.
Plain-language explainer: AS ORIGINALLY SPECCED, first
refusal is money, not a wall. You charter a region, your
expedition finds a stronghold, and the discovery is yours.
If a rival then claims the chunk over that stronghold, the
claim simply happens — you cannot stop it. What you get is a
3-day window to BUY the claim off them at exactly what they
paid for it; if you pass, they keep the land and owe you
compensation (half the claim cost) for building on your find.
A BLOCKING veto would change the claim itself: their claim
could not complete at all until you said yes or the window
ran out — your charter would freeze their settling around
your discoveries. Concrete case: you find the stronghold on
Monday; the rival claims over it Tuesday. Economic form:
claim stands Tuesday, you choose buyout-or-compensation by
Friday. Blocking form: their claim sits frozen, unbuilt and
unowned, until you pass — much stronger protection for the
explorer, but also a brand-new power to stall a rival's
expansion, and it needs a Factions build (a pre-claim veto
seam) that does not exist yet — the same missing API as §C11
remainder R1. The question is only: is the stronger form
worth that build?
QC6: PERSONAL CHARTER ESPIONAGE — **RESOLVED: EXPLOIT,
PATCHED (R16, Tyler 2026-11-27).** The v1 shield is removed:
personal charters are in espionage scope like faction
charters, and a personal charter's discovery locations are
stealable through the registry (§C12.9 amended).
QC7: FEE DESTINATION — **RESOLVED (R17, Tyler 2026-11-27):**
fees feed the FRONTIER BOUNTY FUND (fee-fed only, never a
faucet), paying discovery and frontier-threat bounties
(§C12.2 amended).
QC8: DIMENSION CHARTERS — **RESOLVED (R18, Tyler
2026-11-27):** Nether/End charters are IN the first build
(§C12.1, §C12.12 amended).
QC9: STRUCTURE GUEST RIGHTS / ALLIANCE AUTO-EXTEND —
**RESOLVED: MANUAL (R19, Tyler 2026-11-27, closing ruling
20:53 EST).** Guest rights are granted manually, per
structure, by the holder naming the guest — §C12.4 right 2
already reads this way ("guests the holder names") — and a
faction alliance does NOT auto-extend them: an ally is
refused at the interaction until named, exactly like anyone
else. The Pass 1 explainer is kept below.
Plain-language explainer: when you hold a
discovered structure, the charter GATES it — only your people
and guests you name can open its chests, use its trial
vaults, or trade with its villagers; everyone else is refused
at the interaction. A GUEST is a named outsider you add to
that structure's list by hand. The question is whether a
faction ALLIANCE should do that automatically: if Argutus
and Resurection are allied, does every Resurection member
instantly become a guest at every structure Argutus holds —
the village you chartered, the stronghold you found
yesterday and haven't told anyone about? Concrete case:
Argutus charters a village; Cat (Resurection, allied) rides
over to trade. Manual form (current spec): she is refused at
the villager until an Argutus officer adds her name to that
village's guest list — one deliberate act per structure.
Auto-extend: she trades immediately, because the alliance
exists — convenient, but a brand-new ally gains access to
every gated structure you hold the moment the alliance is
signed, including unannounced finds. The question is only:
convenience, or control?

### §C12 IMPLEMENTATION RECORD — ArgutusCrown 1.2.0 (2026-11-27, Phase 10 pass)

SHIPPED (both variants, 98/98 tests green per variant — 72 baseline + 26 new):

- QC3 VERDICT (the build's first proof): a structure-at-position
  query EXISTS as public API, identically in both platform API jars
  (javap-verified against the exact jars both variants compile
  against): Chunk#getStructures(), World#getStructures(int,int),
  World#hasStructureAt(Position, Structure), and
  GeneratedStructure#getBoundingBox() (true bounds). The NMS route
  is NOT identical across the variants — Paper 26.3's structure
  registry/constants differ from 1.21.1's (26.3 drops the classic
  Structure constants for a registry-driven set) — and is NOT used;
  structures resolve by Registry.STRUCTURE key string on both.
  Detection is QUERY-FIRST (true bounds; anchor = bounding-box
  centre) with the spec's locate-polling baseline implemented in
  full as the automatic fallback for any world where the platform
  query throws/unsupported (per-world latch + log line). CAVEAT,
  stated plainly: Youer's runtime implementation of the Bukkit
  chunk-structure query cannot be proven from the API jar at build
  time (no Youer server jar in the workspace, no stack plugin uses
  it yet) — hybrid detection is proven at deploy by the coordinator;
  if the query misbehaves there, the polling fallback carries
  detection with vicinity-circle precision, exactly the specced
  baseline. Gating bounds remain vicinity geometry per §C12.4.
- CHARTERS: three classes at the §C12.12 design defaults
  (Personal 75/8/14 · Standard 400/20/30 · Grand 1500/40/60);
  personal (one active per player, Vault fee), faction (leader
  issues, treasury pays), company under license (home-faction
  leader countersigns when the region touches claims; Crown
  licenses claim-free frontier directly; one active per company).
  Nether/End charters IN (R18 — the charter's world is its
  dimension; dimension-flagged structure types gate by world).
  GRAND exclusivity at issue + attribution suppression (§C12.6).
  Fees feed the FRONTIER BOUNTY FUND (R17 — ledger balance,
  fee-fed only; discovery bounty 100 on a charter's first MAJOR
  discovery, threat bounty 150 on pacification; an empty fund
  pays nothing). Renewal at 0.75 with lineage carried (legitimacy
  never re-fires). Trading to players (Vault) and factions
  (treasury) — holder + term transfer, discovery credit immovable.
- DISCOVERIES: registry keyed by anchor (world|type|coords) —
  dedupe is structural. Annals line names discoverer + holder.
  MAJOR under a FACTION charter appends ONE legitimacy event per
  charter LINEAGE (DISCOVERY class, priced by
  charters.legitimacy-discovery-event = 2). Discovery claims (§C2,
  kind DISCOVERY) lapse on the grace clock at expiry.
- RIGHTS: (1) claim discount — Factions exposes no price hook, so
  Crown rebates the discounted fraction of Factions' own tiered
  price (25/40/50 CITED from ClaimCost) from the fund when it
  observes the holder taking a claim inside the region (once per
  claim; named approximation of the at-the-till price). (2)
  Exploitation gating on ordinary cancellable events: containers,
  trial vaults, villager trades (village), end-portal frames
  (stronghold), treasure blocks (monument gold, ancient-city
  sculk) — holder's people + holder-NAMED guests only (R19 manual,
  per structure; alliances auto-extend nothing); MINOR gets the
  container line for the 7-day loot window; landowner supersession
  per §C12.7. (3) FIRST REFUSAL as a TRUE BLOCKING VETO through
  the Factions 1.6.0 pre-claim hook, consumed EXACTLY as published
  (registerDiscovery / setCharterActive / releaseClaimVeto /
  activeClaimVeto; claimKey = world:cx:cz; windowEndsAt computed
  from charters.refusal-window-days = 3). The economic fallback
  (buyclaim at paid cost on Factions rails via a live-collection
  claim transfer; release -> compensation at 0.5 of paid cost)
  ships alongside. The war half of the seam now enforces §C11 R1:
  Crown registers ONE WarDeclarationVeto proxy (junior partner
  without assent is refused on every Factions declare path).
- PROSPECTS (R14): SHIP, enabled. Build-time measurement on the
  build VM (1.5 shared CPUs): the bounded tally over a full chunk
  column (98,304 positions) averages 3.97 ms (vanilla tree) /
  3.85 ms (hybrid tree); the live scan runs OFF the main thread on
  a chunk snapshot, only for new chunks inside active charter
  regions, watch-list switch + per-type caps (64) + early exit.
  Verdict: cheap. Prospects are region-level, approximate, Annals
  survey notes, no rights.
- ESPIONAGE (R16): personal charters are ordinary registry
  records — stealable on the same terms as faction charters;
  Crown's records carry no victim-notification path for reads
  (zero-notification invariant unit-tested at the codec level).
- WAVE SEAMS (same build): exhaustion gains the trailing
  blockadePressure term (config exhaustion.blockade-per-day: 0.8;
  ArgutusBlockades#blockadePressureOf(String) pulled reflectively,
  absence/no-data = 0, accrual never breaks); Letters §L7.2
  consumption (Crown finds the war's first-declaration letter in
  Letters' records by warPair, reads ArgutusLetters#declarationBonus,
  scales the DECLARER's accrual by the verdict factor for its
  first days — R61's empty package = no modifier); Companies
  §18.8 consumption (recordSovereignDefault + consumeCrownEventLine
  parse the exact CROWN_EVENT|type=sovereign_default line into a
  priced SOVEREIGN_DEFAULT ledger event; COMPANY_EVENT is Justice's
  pattern and is refused here); Schemes' four Crown writes exposed
  on CrownManager with the exact probed names/signatures
  (createFabricatedClaim(+mint/add aliases) -> String,
  fileLegitimacyEvent(+add alias) (UUID,String,double),
  destroyClaim(+remove/void aliases) (String),
  grantCasusBelli(+add/record aliases + grantAnnexationCasusBelli)
  — all through Crown's own claim store / ledger / chip paths);
  the legitimacy append exposed as recordLegitimacyEvent
  (UUID,String,String) CANONICAL on both ArgutusCrown and
  CrownManager with appendLegitimacyEvent / recordCrownEvent as
  delegating aliases — priced closed class set (LegitimacyEvents:
  TRADITION_REPUDIATED −6, REGALIA_ENTHRONED +4, REGALIA_CAPTURED
  +5, REGALIA_RECOVERED +3, RELIC_ENSHRINED +3, REGALIA_DESTROYED
  −6, SOVEREIGN_DEFAULT −8, DISCOVERY +2; config legitimacy.event.*
  overrides) — closing Artifacts' A5.1b seam and Factions' R37
  filing (plus a dedicated fileTraditionRepudiated twin;
  Factions' adminLegitimacyEvent fallback untouched); Crown's
  succession + United Kingdom moments CALL Artifacts'
  fireCrownEvent("ENTHRONED", …) for the faction's bound REGALIA
  (REGALIA_ENTHRONED's caller now exists).
- SURFACES (Interface Law): hub CHARTERS page (list, issue flows
  incl. company-id chat capture, detail with renew/discoveries/
  sell picker + chat price, discovery detail with per-structure
  guest management) + /crown charters list|info|issue|renew|sell|
  discoveries|guest|unguest|release|buyclaim with full tab
  completion + /crown admin charters + /crown admin charter void
  + BlueMap FRONTIER shading (public regions; discovery pins never
  on the public map). NO parity exceptions.

NAMED APPROXIMATIONS / REMAINDERS:
- A1 CLAIM DISCOUNT is a fund rebate observed at the daily cycle,
  not an at-the-till price (Factions has no price hook — the same
  seam family as R1; the rebate is exact in amount).
- A2 PACIFICATION (threat bounty) reads: a holder-side spawner
  break inside the bounds + a poll finding no CreatureSpawner tile
  entity in the anchor chunk. Structures whose spawners live
  outside the anchor chunk may need the break recorded per chunk.
- A3 COMPANY charter "crew" for gating/polling = home-faction
  members + the issuing officer (Companies exposes no crew roster
  seam); the charter's exploitation holder is the company, read
  through those people.
- A4 QC3 hybrid runtime proof (above) lands at deploy.

---

## CHANGELOG — 1.2.1 / 1.2.1-hybrid1 (2026-11-28 audit-fix sweep)

Fixes from `~/workspace/argutus-audit-2026-11-28.md`; no locked design
number or mechanic changed; by-design mission rewards (flagged faucet)
untouched; CharterEngine rebate-ordering nit left as audited (loss, not mint).

- **HIGH-1 (hooks):** every Crown hook now follows the NPCs 1.4.2
  RetryableHook discipline — transients (target absent / not enabled /
  manager null) NEVER latch, resolution re-attempts at use time, only
  genuine reflective failures against an enabled target hard-cache.
  Applies to FactionsHook main seam, `resolveVeto()` (§C11 war-assent +
  §C12 charter vetoes), `resolveConstitution()`, CoreHook, FaithHook
  (+ temple sub-seam), NpcsHook (+ dynasty / UnionMath / espionage
  sub-seams), SiblingHooks Blockades/Letters/Artifacts (null-seams
  included), and BlueMapHook (plugin absence now transient like its
  existing API-not-ready retry branch). A new HookRetryDriver
  (300 ticks / 40 attempts, config `hooks.retry-*`) guarantees a later
  caller; a late Factions/veto connect re-runs veto registration and
  the deferred catch-up baseline. Enable-path `available()` calls can
  no longer poison state.
- **HIGH-3:** `catchUp()` sets `catchUpDone` ONLY after the
  hook-dependent baseline actually ran; a dead Factions hook leaves it
  false and retries on a later boot / late connect.
- **HIGH-4:** every published API method on `ArgutusCrown`
  null-guards `manager` (degrade to 0/false/empty/-1/1.0), matching
  ArgutusArtifacts/ArgutusJustice.
- **MED-7:** the daily watermark is stamped inside `runDaily()` only
  after the cycle body succeeds; the body is exception-safe (log,
  don't mark done) and a dead Factions hook defers the day instead of
  skipping it permanently.
- **MED-8:** `CrownStore.save()` writes a temp file + atomic rename.
- **MED-14:** `today()` is now the America/Detroit day with the 04:00
  reset the scheduler uses (`logic/DayMath`, also used for
  millis→day conversions and charter veto-window ends) — no more
  19:00–20:00 Detroit roll for charter expiry / term days.
- **LOW-13:** class javadoc version corrected to 1.2.1.
- Tests: 98 → 114 per variant (HookRetryMath, DayMath,
  CrownStoreAtomic added); both variants green.
