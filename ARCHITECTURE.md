# ArgutusCrown — ARCHITECTURE

The grand-strategy layer ("Paradox pack", SPEC §C0–§C12). Two build
trees with identical sources except the `plugin.yml` version line:
`plugin-vanilla-build/` (Paper 26.3, JDK 25) and
`plugin-hybrid-1.21.1/` (Paper 1.21.1, JDK 21). Any source change is
made in one tree and mirrored verbatim to the other.

## Entry points

- `ArgutusCrown` (plugin main) — `onEnable` builds the hooks, then
  `CrownManager`, then registers the surface legs: `CrownHub` (GUI,
  also a listener), `CharterListener` (world events feeding the
  charter engine), and `CrownCommand` (`/crown`, executor + tab
  completer). Timers live in `CrownManager` (map-mode refresh,
  political refresh, discovery poll, the 04:00 America/Detroit daily
  cycle — `logic/DayMath` is the day boundary every rule rolls on).

## Manager map

- `CrownManager` — the political layer: subjects (§C1), claim/core
  observation (§C2), war exhaustion (§C3), legitimacy & pretenders
  (§C4), coalitions (§C5), mission trees (§C6), unions (§C11), claim
  fabrication, and the daily cycle that drives them. Owns the one
  `CharterEngine` (`charters()`).
- `CharterEngine` — the §C12 charter system: issuance/renewal, the
  discovery poll (structure query with locate fallback), rights
  (discount / exploitation gating / first refusal), the Frontier
  Bounty Fund, prospects, and two-party charter sale offers.
- `gui/CrownHub` + `command/CrownCommand` — the two surface legs.
  §C12.11 interface law: same data, same rules, same gates; shared
  pure primitives live in `logic/` (`ConfirmGate`, `ChatCapture`,
  `HubLayout`, `PageMath`, `LeaderGate`).
- `logic/` — pure, unit-tested math and rules (no Bukkit): one class
  per SPEC section, named for its concept (`CharterMath`,
  `LegitimacyMath`, `SaleOfferMath`, …).

## Seams (all reflective softdepends — install-order independent)

- `hook/FactionsHook` — factions, claims, wars, and the treasury
  rails (`treasuryDeposit`/`treasuryWithdraw`/`transfer`). Crown
  moves faction money ONLY through these checked rails.
- `hook/CoreHook` — ArgutusCore's Annals (the world chronicle).
- `hook/FaithHook` — temples / holy sites (feeds §C2 claim math).
- `hook/NpcsHook` — citizens and union-line reads.
- `hook/SiblingHooks` — Blockades pressure, Letters war-declaration
  verdicts (§C3), Artifacts regalia enthronement.
- `hook/BlueMapHook` — the §C7 map-mode marker layers.
- `hook/HookRetryDriver` + `RetryableHook` + `logic/HookRetryMath` —
  hooks resolve lazily and are retried until CONNECTED / FAILED /
  EXHAUSTED; transients are never cached (§C10 + SPEC preamble law).
- Vault (CharterEngine's money rails) — player purses for charter
  fees, bounties, and sale prices: `chargePlayer` / `payPlayer` /
  `payHolder`, all checked.

## Where state lives

- `store/CrownData` — the whole in-memory model (subjects, claims,
  occupations, coalitions, unions, pretenders, fabrications,
  charters, discoveries, sale offers, the bounty-fund ledger figure,
  string-ledger lines for legitimacy events / cores / war assents).
- `store/CrownStore` — YAML persistence to `crown.yml` (atomic
  save). Its codec keys are frozen format. Since 1.2.10 (§C13)
  `crown.yml` carries the WORLD-LOCAL half only.
- `store/StandingsStore` + `model/StandingRec` — the GLOBAL
  per-faction standings (prestige, infamy, exhaustion, claim chips,
  leader history, the per-faction legitimacy ledger slices) as
  per-faction shards in the shared directory named by
  `standings.shared-dir` (default `shared/crown-standings`, resolved
  against the server data root). Revision-checked writes with a
  `.bak` fallback; `logic/StandingMerge` holds the merge law
  (migration MAX/union/first-writer, runtime delta-merge) and
  `store/StandingsMigration` the one-time, fully reported migration
  out of the pre-1.2.10 monolith.
- Crown persists NO faction money: treasuries live in Factions,
  purses in Vault. The one money figure Crown owns is the bounty
  fund ledger (`CrownData.bountyFund`) — fees in, bounties/rebates
  out, decremented only on a checked, successful payment.
- `config.yml` — all design defaults (§C12.12); none are
  Tyler-locked.
