# Herblore Planner (RuneLite plugin)

Just got a big pile of herbs, say from Miscellania, and want to know the best thing to do with them? Herblore Planner reads your bank and your current Herblore level and answers two questions:

- **What can I make right now, spending nothing?** (Bank only)
- **What could I make if I bought the missing ingredients, and roughly what would that cost?** (Best + buy)

It's not a level planner. The OSRS Wiki's Herblore calculator already does "how do I get from here to 99". This is about getting the best use out of the herbs you already have.

Switch between the two modes with the buttons at the top of the side panel.

**Best + buy.** For each herb in your bank (grimy, clean or unfinished), it picks the potion with the most XP per herb that you can make at your level. It then lists every step of the chain and everything you still need to buy. Multi-step potions are worked out all the way down. Some examples:
- Anti-venom: clean irit, then antidote++ (unf), then antidote++(3), then anti-venom. You buy coconut milk, magic roots and zulrah's scales.
- Super combat: makes the super attack, strength and defence it needs, using any doses already in your bank first, and buys the herbs, vials and secondaries for the rest.
- Stamina: super energy, then stamina, one amylase crystal per dose.

Each plan only uses its own herb from your bank. Other herbs stay reserved for their own best potion, so a super combat plan won't eat the irits that would earn more XP as anti-venom.

**Bank only.** Shows the most XP you can make right now from your bank and inventory, with nothing bought. It works through potions best first (most XP per herb, or cheapest first with **Rank by: Cheapest XP**) and uses up your secondaries as it goes.

Click **Setup ▸** on any card (or the card itself) for a predefined inventory setup, like the Inventory Setups plugin, and using the same RuneLite Bank Tags feature to filter the bank: a 28-slot layout for each step with item icons, trips needed, a check that your inventory is ready, and the bank filtered to just that step's items. Click **Pin to top** on any card to keep it at the top while you work on it, however its XP changes. Pins are saved between sessions.

A **With a boost** section at the top shows what a temporary boost of up to +6 would unlock from what you have (a botanical pie gives +4), and how much extra XP that's worth.

The panel also shows your total XP, the level you'd end up at, other options for each herb, and a combined shopping list with GE price estimates.

## About the prices

Prices come from RuneLite's own price data, which follows your client's price setting. RuneLite refreshes them about every 30 minutes, so they're averages, not live offers. **The plugin is for deciding what to make, not for flipping.** Check the GE before big purchases.

## Settings

All of these are right in the panel under **Options** (click to collapse). They're also in RuneLite's settings menu, and the two stay in sync.

| Setting | What it does |
|---|---|
| Mode | Same as the panel buttons |
| Rank by | **Most XP** per herb, or **Cheapest XP**: GP per XP, i.e. the GE cost of what you'd buy minus what the finished potions sell for. Your own herbs aren't counted. Each card shows its gp/xp. |
| Use boosted level | Count boosts such as botanical pie |
| Buy intermediate potions | Shopping list buys e.g. Super attack(4) instead of the herbs and secondaries to make it |
| Buy unfinished potions | Shopping list buys unfs instead of herb + vial of water |
| Keep finished potions in bank | Never use finished potions you already have (e.g. your PvM super restores) as ingredients |
| Show GE prices | Prices on the shopping lists, the "To buy" total, and gp/xp on each card |
| Filter bank in setup view | In a potion's setup view, the bank shows only that step's items |
| Never recommend | Potions you don't want (too expensive, or you can't get the secondary), e.g. `Anti-venom, Surge potion`. Commas or new lines both work, so you can paste a list. |

The bank is saved per account, so the panel still works after you close the bank or log in again. Open your bank once to update it. Your inventory counts too, so withdrawing doesn't change the totals, and the plan updates as you make potions.

Potion storage in your bank is counted too. (This follows RuneLite's own Bank Tags code, but hasn't been tested on an account with potion storage unlocked yet. If your numbers look off, please open an issue.)

## Running it

You need JDK 11 or newer, and IntelliJ IDEA is the easiest option.

1. Open this folder in IntelliJ as a Gradle project.
2. Run `src/test/java/com/herbloreplanner/HerblorePlannerPluginTest.java`. This launches RuneLite with the plugin loaded. `build.gradle` already turns on `-ea` and developer mode.
3. Sign in with the Jagex account button in RuneLite's sidebar, pick your character, and press Play Now.
4. Open your bank and click the green potion icon in the sidebar.

Command line: `./gradlew shadowJar`, then `java -ea -jar build/libs/herblore-planner-1.0-all.jar --developer-mode`.

Unit tests: `./gradlew test`.

## Where things live

The planning logic is plain Java with no RuneLite code, so you can read and test it on its own.

| File | What it does |
|---|---|
| `engine/RecipeBook.java` | All potion data: levels, XP, ingredients. One line per potion. |
| `engine/Planner.java` | The two modes, ranking, and the boost section |
| `engine/Simulation.java` | Works out a crafting chain: use what you have, craft what's missing, buy the rest |
| `engine/InventoryLayout.java` | The 28-slot inventory for each step of the setup view |
| `HerblorePlannerPlugin.java` | Talks to RuneLite: reads your bank, inventory and level, prices, bank filter |
| `HerblorePlannerPanel.java` | Everything you see in the side panel |
| `HerblorePlannerConfig.java` | The settings |

## Editing potion data

All potions, levels, XP and ingredients live in `engine/RecipeBook.java`, in `standard()`. Each potion is one line.

**Left out on purpose:** divine potions (about 2 XP each, and they'd use up your super combats), Guthix rest, weapon poison+/++, extended stamina, Armadyl brew, the coral potions, and quest-only potions. Huasca cleaning XP is set to 0 because it hasn't been confirmed.

**Plugin Hub:** the plugin only reads and displays information (no input automation, nothing hidden revealed), so it should be acceptable for submission. To submit, fill in `author` and `support` in `runelite-plugin.properties`, push this to a public GitHub repo, and follow the plugin-hub repo's submission steps.
