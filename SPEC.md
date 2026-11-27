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
telegraphed well in advance).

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
