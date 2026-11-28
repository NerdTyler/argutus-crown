# ArgutusCrown — an addon for ArgutusFactions

The grand-strategy layer ("the Paradox pack") for the Argutus
Minecraft stack: subjects, claims & cores, war exhaustion, legitimacy
& pretenders, coalitions, mission trees, BlueMap map modes, silent
occupation, and personal unions — as an **optional addon**.
ArgutusFactions runs fully and unchanged without this jar; drop
ArgutusCrown in alongside it and the crown layer turns on. Full
design record in [SPEC.md](SPEC.md).

**Governing law (§C0):** it must happen TO the player or PAY the
player — never require maintenance. The Director (a daily cycle,
04:00 Detroit) carries tribute, exhaustion, settling, liberty desire,
decay and renewal. If a mechanic would ping a player with a chore, it
is not in this plugin.

**Install:** put `ArgutusCrown.jar` in `plugins/` next to
ArgutusFactions. Optional unlocks:

- **+ ArgutusNpcs** → citizen counts feed mission conditions and
  subject strength. Without it those inputs read as 0.
- **+ ArgutusFaith** → faith sanction/censure feeds legitimacy;
  holy-site claims generate. Without it, faith inputs are off.
- **+ ArgutusCore** → Crown's significant events (subjugations,
  integrations, unions, United Kingdoms, coalitions, pretenders,
  monuments) are written into the Annals, the append-only world
  chronicle. Without it, they go to the server log.
- **+ BlueMap** → the map layers. **The political layer is a hard
  deliverable:** every faction's claims drawn live as filled,
  labelled territory in a stable per-faction colour (derived from
  the faction's UUID — Factions carries no colour field), subjects
  shaded with their overlord's colour as border. It re-draws every
  minute by default, so the map follows claims without a restart.
  Further layers: Faith and Claims & Cores (exact-public);
  Est. Unrest and Est. Exhaustion (estimates, hidden by default).
- Install order does not matter: on first run Crown baselines the
  world as it stands (no retroactive occupations or infamy), and
  recognises cores from current holdings + demographics.

## Status (2026-11-27): v1.2.0 — IMPLEMENTED (§C12 Charters + wave seams)

- **Charters (§C12):** Personal / Standard / Grand exploration
  charters (75/radius 8/14d · 400/20/30 · 1500/40/60), company
  charters under license, Nether/End in scope. Structure discovery
  detection is QUERY-FIRST (public `Chunk#getStructures` /
  `World#getStructures` / `hasStructureAt` — javap-verified on both
  platform API jars) with the spec's locate-polling design as the
  automatic fallback; QC3 verdict + the Youer-runtime caveat are in
  SPEC §C12's implementation record. First refusal is a TRUE
  BLOCKING VETO on the Factions 1.6.0 pre-claim hook (consumed
  exactly as published); charter fees feed the Frontier Bounty
  Fund; rights = claim-discount rebate, exploitation gating with
  MANUAL per-structure guests, first refusal; prospects ship ON
  (R14 measured: 3.97 ms avg per full chunk column on the build
  VM, async + capped). Hub GUI + `/crown charters …` full parity.
- **Wave seams:** Blockades exhaustion term
  (`exhaustion.blockade-per-day: 0.8`, trailing pressure param);
  Letters §L7.2 verdict consumption (declarer's accrual ×factor
  for the verdict's first days); Companies §18.8 sovereign-default
  consumption (`CROWN_EVENT|…` → priced ledger event); Schemes'
  four Crown writes live on CrownManager (fabricated claims,
  legitimacy events, claim destruction, casus belli); the priced
  legitimacy append `recordLegitimacyEvent(UUID,String,String)`
  (+ aliases) closes Artifacts' A5.1b and Factions' R37 filings,
  and Crown calls REGALIA_ENTHRONED into Artifacts at succession
  and United Kingdom. 98/98 tests per variant. Staged in
  `staged-phase10/`; NOT deployed (coordinator's train).

## Status (2026-11-27): v1.1.0 — IMPLEMENTED (§C11 runtime wave)

- **Personal unions (§C11) — now a living system, not just a
  proposal:** the daily cycle FORMS unions from NPCs §28.13
  succession data — one person first in two factions' active lines
  (the trigger math is NPCs' UnionMath, cited reflectively, never
  re-implemented) — on top of the v1.0 diplomacy-proposal path.
  Union law is enforced Crown-side: no tribute, no liberty ledger,
  no protection duty, no absorption (one tested invariant in
  UnionMath); mutual defence is a standing relation
  (`isUnionPartner` / `hasMutualDefense` public API); a junior's
  separate war needs the sovereign's assent — granted in the GUI or
  `/crown unions assent`, recorded in Crown (Factions exposes no
  war-declaration veto seam — named remainder in SPEC §C11).
  Strain accrues when the sovereign rules the junior's constitution
  by decree (Factions amendment ledger), decays slowly, and
  sustained strain dissolves the union at the next succession;
  every succession re-tests the union against both lines — a
  different heir parts the crowns, peacefully or contested by
  strain. The UNITED KINGDOM now archives the junior's charter into
  the senior constitution's own archive (Factions seam) with
  Crown's charter record as the standing copy.
- **Exhaustion fog narrowing (§C3 consumer):** the war panel asks
  NPCs' espionage API for a narrowed fog width per pair; until
  espionage ships in NPCs the config default rules — byte-for-byte
  the 1.0.0 behaviour, covered by a fallback test.

## Status (2026-11-27): v1.0.0 — IMPLEMENTED

- **Subjects (§C1):** vassals/tributaries/puppets by leader proposal
  or protection-seeking; tribute auto-transfers daily; liberty desire
  is derived (strength, overlord legitimacy, burden, kinship) and
  drives demands → rebellion → independence; integration over 30
  days for willing subjects (their leader keeps a seat of rank);
  release for goodwill. The Director never offers a player faction's
  own subjugation — proposals come only from leaders.
- **Claims & cores (§C2):** claims from history (land you lost within
  memory), holy sites, fabrication projects (treasury + time +
  attribution risk), mission rewards and claim chips. Cores are
  automatic and invisible: long holding + demographic majority; the
  word appears only as a fact in info views.
- **War exhaustion (§C3):** automatic per-war-day accrual (occupied
  home claims and score deficit weigh in), recovery in peace, both
  sides shown in the war panel — yours exact, theirs an honest band.
  No ration sliders, no management surface.
- **Legitimacy & pretenders (§C4):** legitimacy is DERIVED from an
  append-only event ledger (successions, victories, faith sanction,
  reigns, pretenders) — there is no API, command or action that adds
  it any other way. At low legitimacy a plausible rival (deposed
  leader, senior officer) may emerge as a pretender: pressure and a
  claimant record that foreign crowns can fund. Phase 9 arms
  pretenders into civil wars; v1.0 ships the pressure, not the war.
- **Coalitions (§C5):** crossing the infamy line invites the world to
  organise against you — publicly. Membership is a stance; the
  coalition dissolves when infamy cools or its punitive war resolves.
- **Mission trees (§C6):** a shared statehood starter tree plus one
  short tree per government (5 nodes). Optional, reward-only,
  faction-level conditions only — never the leader's personal labour.
- **Map modes (§C7):** see BlueMap above. Trade/ideology layers wait
  on their data owners (Phase 9) and are named as remainders in the
  release report, not silently absent.
- **Occupation (§C8):** conquered claims carry ONE settling number.
  It advances daily (cores, kin, temples speed it; war stalls it),
  drives the garrison bill the Director posts and the tax factor
  exposed via API — and dispatches ZERO notifications, an invariant
  enforced by a structural unit test.
- **Personal unions (§C11):** one sovereign, two crowns — the junior
  keeps its government, constitution and people; successions re-test
  the union; a union held a full generation with high legitimacy in
  both partners unlocks the UNITED KINGDOM: the only peaceful
  full-merge path in the game (double leader confirmation, Crown
  state snapshotted first, junior charter archived in the Annals).
- **Interface law:** every function ships twice — the `/crown` GUI
  hub and the `/crown` text command with full parity, tab completion
  and help — plus the `/crown admin` RCON surface.

Both variants (Paper 26.3 `1.1.0`, hybrid 1.21.1 `1.1.0-hybrid1`)
share one Java tree, like the rest of the stack.
