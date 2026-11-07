# Optional Ars Zero casting

Version 0.1.6 requires Conflux 0.1.56+. Its native backend uses the neutral `PhasedToolCasts` API, without importing Zero implementation classes or making Zero mandatory. Zero 2.0.2 is currently supported on NeoForge 1.21.1. Forge retains ordinary Ars casting and the shared provider API.

For an already opted-in mob, place an actual Zero multi-phase tool in its casting hand. Its ten logical slots become ten candidate programs, not thirty unrelated phase recipes. The actor needs a native mana pool capable of funding the program. Installation, targets, equipment and species behavior remain the consumer's responsibility.

Server configuration:

```toml
[phased_casting]
enabled = true
hold_ticks = 60
```

The hold time starts after preparation; sixty ticks is three seconds. The staff's native per-slot interval controls repetitions. Subclasses may override `NativeSpellBackend.phasedHoldTicks` for a content-specific hold policy. Disabling support hides phase programs from this backend; it never falls through to casting their physical slots separately.

The backend is caller-owned: use one instance per actor/controller when it can hold a channel. `busy` covers pending and running uses, and the supplied goal maintains aim while busy. Call `SpellCombatController.stop(actor)` when retiring a custom controller; the supplied goal does this automatically. `clear()` remains a planning reset and does not cancel a successfully submitted cast.

`CombatBackend.Program.spell()` is the **AI description**, while `phases()` contains the actual executable recipes. Existing two-argument construction still represents a single ordinary spell. Multi-phase descriptions combine the first recognized direct form and its leading augments with the first labelled ability; they are never used for resource costs or execution. Readiness, cooldown keys, enabled-glyph checks, initial resource estimates and the provider's native dispatch use the real phases. This supports a common arrangement such as BEGIN `Touch → Select`, repeat `Temporal Context → Harm`, END `Temporal Context → Heal`, without guessing the purpose of unlabelled programs.

This is deliberately shallow planning. A program requiring unrelated recipient policies in different phases is not fully interpreted. Player-only native effects, accessory-slot casting and NPC terrain-lifting permission emulation are not added. Core owns native temporal state, actual payment, preparation/cooldowns, native circle/sounds/emitters, interruption and unload cleanup; Instinct owns the AI decision and duration. See [Core execution boundaries](../../Ars-Conflux/docs/non-player-phased-tools.md).

## Validation for 0.1.6

- Actual native JARs: Ars Nouveau 5.13.4, Ars Zero 2.0.2 and required Ars Elemental; NeoForge 21.1.250, Java 21.
- Eight focused server GameTests passed: logical grouping/config disable; real NPC touch selection with temporal repeat and END; full controller planning/execution; native repeat interval/payment and hold duration; hand-change cancellation; funding exhaustion; one chant/one cooldown commit for the whole use; separate actors and idempotent controller stop.
- Thirteen ordinary Instinct server GameTests passed with Zero and its optional dependencies absent, including native touch and real resource regressions.
- Java 17 Forge 1.20.1 builds passed for both projects; Core's final reobfuscated Jar-in-Jar distribution and refmap verification passed. No Zero runtime support is claimed for Forge.
- No client was launched; visual appearance and creature-specific tactics still need manual testing. No shared instance deployment or external publication is included.

Commands were run sequentially from this isolated Instinct worktree, using `--offline --no-daemon --max-workers=1`. Neo tests used 700–800 MB heaps. Optional tests: `:runGameTestServer -PwithZero=true -PwithElemental=true -PgameTestNamespaces=ars_instinct_zero`. Ordinary regression: `:runGameTestServer` without optional flags. The optional test source is excluded when Zero is not selected. Build/test logs and final artifact hashes are archived outside the repositories under `MinecraftDev/releases/instinct-zero-20261108`.

## Worktree handoff

Coordinated Core + Instinct task, created from Core `2734517a9a2472f34b038beafe6b03e69a06dc4d` and Instinct `80549dfea459018fab617fd1de1bce76ab368f6a`. The final Core API/execution commit is `eb4c80aeb504221d106baab5a90ae0e2a84d32b9`. Both isolated worktrees are under `C:/Users/57991/Documents/MinecraftDev/parallel-workspaces/instinct-zero-20261107`, branch `feature/zero-npc-casting-20261107`. Core changes were explicitly part of this task. No other Nouveau providers, pack source or shared test instance were changed. Continue from these records without rerunning passed tests unless implementation changes or a new failure warrants it.
