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
unatoned"). PRETENDERS: at low legitimacy with a plausible rival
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
charters are a config-gated class flag, QC8). The center is set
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
permission — that is the point of them. FEES are a system sink,
the same species as Factions claim costs: money leaves the
economy at issue; nothing in §C12 mints money, ever. TRADING:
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
3. FIRST REFUSAL — when a THIRD PARTY claims a chunk inside
   the region covering a DISCOVERED structure, the holder may,
   within the refusal window (config days), BUY THE CLAIM at
   its paid cost from the claimer (transfer on Factions rails)
   or release it; if the holder releases or lets the window
   lapse, the claimer pays the holder CHARTER COMPENSATION
   (config fraction of the claim cost, transfer, never a
   faucet) and keeps the land. HONEST LIMIT, named not buried:
   a true blocking first-refusal (the third party's claim
   cannot complete until the holder passes) needs a Factions
   pre-claim veto seam — the SAME missing API as §C11
   remainder R1. Until Factions grows it, first refusal is
   economic (buyout-or-compensation), not procedural; if the
   seam lands, this right upgrades to blocking without a spec
   change to anything else in §C12.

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
caps, off the main thread) and prove the tick cost on both
variants, or prospects ship OFF by config (QC4).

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

A charter confers NO land rights and blocks NO claim. If a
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
specifies. A PERSONAL charter has no faction to infiltrate —
its locations can only be stolen by stealing the paper: the
charter instrument item/record itself is out of espionage
scope in v1 (QC6). The victim is not notified (espionage is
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
charters.prospects.enabled true (pending QC4 proof) ·
scan-caps per chunk per block type
charters.dimensions.nether false · end false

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

## Open questions — §C12 (for Tyler)

QC3: STRUCTURE DETECTION FEASIBILITY (the build's first
proof): is a structure-at-position query (NMS) viable
IDENTICALLY on Paper 26.3 and the 1.21.1 hybrid? §C12 is
specced on the public-API locate-polling baseline so the
system survives a NO — but vicinity circles are approximate
law at structure edges, and Tyler should know the precision
he is buying before the build starts.
QC4: PROSPECT SCAN COST: chunk-generation block scans must be
proven cheap on both variants or prospects ship config-OFF.
Does Tyler want prospects at all if they cost real tick time
on the hybrid?
QC5: FIRST REFUSAL, ECONOMIC VS BLOCKING: §C12.4 ships the
buyout-or-compensation form because Factions has no pre-claim
veto seam (same gap as §C11 R1). If Tyler wants true blocking
refusal, the ask is a Factions veto-seam build — his call
whether charters justify it.
QC6: PERSONAL CHARTER ESPIONAGE: v1 puts a loner's discovery
locations outside espionage scope (no faction to infiltrate).
Fair protection for the small player, or an exploit factions
will route around (a faction leader scouting on a personal
charter to keep finds unstealable)? Options: personal finds
by a faction MEMBER are stealable through their faction;
or personal charters held by faction officers count as
faction instruments. Tyler's call.
QC7: FEE DESTINATION: issue fees are specced as a system sink
(like claim costs). Alternative: fees accrue to a Crown
frontier fund that pays discovery bounties — but bounties are
a faucet unless the fund is strictly fee-fed (transfers only
in aggregate). Sink is the safe default; flagging because it
is a real design fork.
QC8: DIMENSION CHARTERS: Nether/End charters are config-gated
OFF in the defaults. The Nether has no frontier politics today
(vampire night rules aside) — does Tyler want fortress/bastion
charters in the first build or a later wave?
QC9: VILLAGE EXPLOITATION EDGE: gating villager trade inside
vicinity bounds also gates the holder's own casual visitors
unless named as guests. Guest lists are per-structure manual
adds in this spec — acceptable friction, or should faction
ALLIANCE (Factions relations) auto-extend guest rights?
