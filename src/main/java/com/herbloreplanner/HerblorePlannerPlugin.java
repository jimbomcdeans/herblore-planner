package com.herbloreplanner;

import com.google.inject.Provides;
import com.herbloreplanner.engine.Inventory;
import com.herbloreplanner.engine.InventoryLayout;
import com.herbloreplanner.engine.PlanResult;
import com.herbloreplanner.engine.Planner;
import com.herbloreplanner.engine.Recipe;
import com.herbloreplanner.engine.RecipeBook;
import com.herbloreplanner.engine.Settings;
import java.awt.image.BufferedImage;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import javax.inject.Inject;
import javax.swing.SwingUtilities;
import net.runelite.api.Client;
import net.runelite.api.EnumComposition;
import net.runelite.api.EnumID;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.ScriptID;
import net.runelite.api.Skill;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.StatChanged;
import net.runelite.api.events.VarbitChanged;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDependency;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.banktags.BankTagsPlugin;
import net.runelite.client.plugins.banktags.BankTagsService;
import net.runelite.client.plugins.banktags.TagManager;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.util.AsyncBufferedImage;
import net.runelite.client.util.ImageUtil;
import net.runelite.http.api.item.ItemPrice;

@PluginDescriptor(
	name = "Herblore Planner",
	description = "Reads your bank and Herblore level and recommends the highest-XP potions, with a full shopping list",
	tags = {"herblore", "herb", "potion", "bank", "xp", "calculator", "planner"}
)
@PluginDependency(BankTagsPlugin.class)
public class HerblorePlannerPlugin extends Plugin
{
	private static final String BANK_KEY = "bankSnapshot";
	/** Our custom bank tag: shows only the items for the selected setup step. */
	private static final String BANK_TAG = "herblore planner";
	private static final int MAX_BOOST = 6;
	/** Used if an item's id isn't known yet (not in your bank and price data not loaded). */
	private static final Set<String> KNOWN_STACKABLE = Set.of("zulrah's scales", "amylase crystal", "lava scale shard");

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private ItemManager itemManager;

	@Inject
	private ConfigManager configManager;

	@Inject
	private HerblorePlannerConfig config;

	@Inject
	private BankTagsService bankTagsService;

	@Inject
	private TagManager tagManager;

	private final RecipeBook book = RecipeBook.standard();
	private HerblorePlannerPanel panel;
	private NavigationButton navButton;

	/** Main bank items from the last time the bank was open. */
	private Map<String, Long> bankItems;
	/** Potion storage contents (finished potions as "Name(1)" x doses, unfinished as count). */
	private Map<String, Long> potionStore = new LinkedHashMap<>();
	/** bankItems + potionStore: what the planner treats as "the bank". Saved between sessions. */
	private Map<String, Long> bank;

	/** Item name to quantity in your inventory right now. */
	private Map<String, Long> inventory = new LinkedHashMap<>();

	/** Set when the bank or inventory changes; the plan is redone on the next game tick. */
	private boolean dirty;
	private boolean potionStoreDirty;

	/** GE price per unit (per dose for potions) for every item the planner knows, refreshed now and then. */
	private Map<String, Double> priceCache = new HashMap<>();
	private long priceCacheTime;

	/** Lower-case item name to item id, from your bank/inventory or GE price data. */
	private final Map<String, Integer> idsByName = new HashMap<>();

	// Setup view state (client thread).
	private String detailPotion;
	private String detailStep;
	private Set<Integer> filterIds = Collections.emptySet();
	private String lastFilterSig;

	@Override
	protected void startUp()
	{
		panel = new HerblorePlannerPanel(this, book);
		BufferedImage icon = ImageUtil.loadImageResource(HerblorePlannerPlugin.class, "icon.png");
		navButton = NavigationButton.builder()
			.tooltip("Herblore Planner")
			.icon(icon)
			.priority(7)
			.panel(panel)
			.build();
		clientToolbar.addNavigation(navButton);
		tagManager.registerTag(BANK_TAG, itemId -> filterIds.contains(itemManager.canonicalize(itemId)));
		clientThread.invokeLater(() ->
		{
			if (client.getGameState() == GameState.LOGGED_IN)
			{
				loadSavedBank();
				inventory = readContainer(client.getItemContainer(InventoryID.INV));
			}
			recompute();
		});
	}

	@Override
	protected void shutDown()
	{
		clientToolbar.removeNavigation(navButton);
		panel = null;
		// Everything else is reset on the client thread, so a plan that is being worked out right now
		// doesn't see half-cleared data.
		clientThread.invokeLater(() ->
		{
			if (BANK_TAG.equals(bankTagsService.getActiveTag()))
			{
				bankTagsService.closeBankTag();
			}
			tagManager.unregisterTag(BANK_TAG);
			clearAccountData();
			inventory = new LinkedHashMap<>();
			detailPotion = null;
			detailStep = null;
			filterIds = Collections.emptySet();
		});
	}

	/** Forgets the bank of the account that was logged in. */
	private void clearAccountData()
	{
		bank = null;
		bankItems = null;
		potionStore = new LinkedHashMap<>();
	}

	@Provides
	HerblorePlannerConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(HerblorePlannerConfig.class);
	}

	// ---------------------------------------------------------------- events

	@Subscribe
	public void onGameStateChanged(GameStateChanged e)
	{
		if (e.getGameState() == GameState.LOGIN_SCREEN)
		{
			// Logged out: forget this account's bank, so the next account doesn't see it.
			clearAccountData();
		}
		else if (e.getGameState() == GameState.LOGGED_IN && bank == null)
		{
			// LOGGED_IN also fires after every loading screen, so only load the saved bank once.
			loadSavedBank();
			dirty = true;
		}
	}

	@Subscribe
	public void onItemContainerChanged(ItemContainerChanged e)
	{
		if (e.getContainerId() == InventoryID.BANK)
		{
			bankItems = readContainer(e.getItemContainer());
			potionStoreDirty = true;
			mergeBank();
			dirty = true;
		}
		else if (e.getContainerId() == InventoryID.INV)
		{
			inventory = readContainer(e.getItemContainer());
			dirty = true;
		}
	}

	@Subscribe
	public void onVarbitChanged(VarbitChanged e)
	{
		int varp = e.getVarpId();
		if (varp == VarPlayerID.POTIONSTORE_BASE_VAR_1 || varp == VarPlayerID.POTIONSTORE_BASE_VAR_2
			|| varp == VarPlayerID.POTIONSTORE_BASE_VAR_3 || varp == VarPlayerID.POTIONSTORE_BASE_VAR_4
			|| varp == VarPlayerID.POTIONSTORE_BASE_VAR_5 || varp == VarPlayerID.POTIONSTORE_BASE_VAR_6)
		{
			potionStoreDirty = true;
		}
	}

	@Subscribe
	public void onWidgetLoaded(WidgetLoaded e)
	{
		if (e.getGroupId() == InterfaceID.BANKMAIN)
		{
			// The bank was just opened: re-apply the setup filter if one is selected.
			lastFilterSig = null;
			potionStoreDirty = true;
			dirty = true;
		}
	}

	/** Redo the plan at most once per tick, so mixing a potion every tick doesn't lag the client. */
	@Subscribe
	public void onGameTick(GameTick e)
	{
		if (potionStoreDirty && bankOpen())
		{
			potionStoreDirty = false;
			Map<String, Long> store = readPotionStorage();
			if (store != null)
			{
				potionStore = store;
				mergeBank();
				dirty = true;
			}
		}
		if (dirty)
		{
			dirty = false;
			recompute();
		}
	}

	@Subscribe
	public void onStatChanged(StatChanged e)
	{
		if (e.getSkill() == Skill.HERBLORE)
		{
			dirty = true;
		}
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged e)
	{
		if (HerblorePlannerConfig.GROUP.equals(e.getGroup()) && !BANK_KEY.equals(e.getKey()))
		{
			clientThread.invokeLater(() ->
			{
				if (!config.filterBank())
				{
					clearBankFilter();
				}
				lastFilterSig = null;
				recompute();
			});
		}
	}

	// ---------------------------------------------------------------- panel callbacks

	HerblorePlannerConfig getConfig()
	{
		return config;
	}

	/** Pinned potions (recipe output keys). */
	Set<String> getPinned()
	{
		Set<String> set = new LinkedHashSet<>();
		for (String k : config.pinned().split(","))
		{
			if (!k.trim().isEmpty())
			{
				set.add(k.trim());
			}
		}
		return set;
	}

	void togglePin(String outputKey)
	{
		Set<String> set = getPinned();
		if (!set.remove(outputKey))
		{
			set.add(outputKey);
		}
		setConfig("pinned", String.join(",", set));
	}

	/** Lets the panel's own controls change a setting. The settings menu stays in sync. */
	void setConfig(String key, Object value)
	{
		configManager.setConfiguration(HerblorePlannerConfig.GROUP, key, value);
	}

	/** Opens the setup view for a potion (from the panel, any thread). */
	void openDetail(String outputKey)
	{
		clientThread.invokeLater(() ->
		{
			detailPotion = outputKey;
			detailStep = null;
			lastFilterSig = null;
			recompute();
		});
	}

	void closeDetail()
	{
		clientThread.invokeLater(() ->
		{
			detailPotion = null;
			detailStep = null;
			clearBankFilter();
			recompute();
		});
	}

	void selectStep(String recipeName)
	{
		clientThread.invokeLater(() ->
		{
			detailStep = recipeName;
			lastFilterSig = null;
			recompute();
		});
	}

	/** Item icon for the panel. Safe from any thread; the image fills in once loaded. */
	AsyncBufferedImage itemImage(int itemId, long quantity, boolean stackable)
	{
		return itemManager.getImage(itemId, (int) Math.min(Integer.MAX_VALUE, quantity), stackable);
	}

	// ---------------------------------------------------------------- bank

	private boolean bankOpen()
	{
		return client.getWidget(InterfaceID.Bankmain.UNIVERSE) != null;
	}

	/** Must be called on the client thread (item compositions). */
	private Map<String, Long> readContainer(ItemContainer container)
	{
		Map<String, Long> items = new LinkedHashMap<>();
		if (container == null)
		{
			return items;
		}
		for (Item item : container.getItems())
		{
			if (item == null || item.getId() <= 0 || item.getQuantity() <= 0)
			{
				continue;
			}
			// Bank placeholders are reported as quantity 1 of a special placeholder item, so skip them by
			// type, not by quantity.
			if (itemManager.getItemComposition(item.getId()).getPlaceholderTemplateId() != -1)
			{
				continue;
			}
			// Turns noted items (e.g. noted herbs in your inventory) into the normal item.
			int id = itemManager.canonicalize(item.getId());
			String name = itemManager.getItemComposition(id).getName();
			if (name == null || name.isEmpty() || "null".equalsIgnoreCase(name))
			{
				continue;
			}
			idsByName.put(name.toLowerCase(), id);
			items.merge(name, (long) item.getQuantity(), Long::sum);
		}
		return items;
	}

	/**
	 * Reads the bank's potion storage the same way RuneLite's Bank Tags plugin does. Finished potions
	 * come back as "Name(1)" x total doses; unfinished potions as a plain count. Returns null if it
	 * can't be read right now.
	 */
	private Map<String, Long> readPotionStorage()
	{
		Map<String, Long> out = new LinkedHashMap<>();
		try
		{
			for (int listId : new int[]{EnumID.POTIONSTORE_POTIONS, EnumID.POTIONSTORE_UNFINISHED_POTIONS})
			{
				EnumComposition list = client.getEnum(listId);
				for (int potionEnumId : list.getIntVals())
				{
					EnumComposition potionEnum = client.getEnum(potionEnumId);
					// Total doses of this potion stored.
					client.runScript(ScriptID.POTIONSTORE_DOSES, potionEnumId);
					int doses = client.getIntStack()[0];
					// Which dose it's withdrawn at, e.g. 4: we use that item ("Prayer potion(4)") for its name.
					client.runScript(ScriptID.POTIONSTORE_WITHDRAW_DOSES, potionEnumId);
					int withdrawDoses = client.getIntStack()[0];
					if (doses <= 0 || withdrawDoses <= 0)
					{
						continue;
					}
					int itemId = potionEnum.getIntValue(withdrawDoses);
					String name = itemManager.getItemComposition(itemId).getName();
					if (name == null || "null".equalsIgnoreCase(name))
					{
						continue;
					}
					idsByName.put(name.toLowerCase(), itemId);
					Matcher m = Inventory.DOSED.matcher(name);
					out.merge(m.matches() ? m.group(1) + "(1)" : name, (long) doses, Long::sum);
				}
			}
		}
		catch (RuntimeException ex)
		{
			return null;
		}
		return out;
	}

	private void mergeBank()
	{
		if (bankItems == null)
		{
			return;
		}
		Map<String, Long> merged = new LinkedHashMap<>(bankItems);
		potionStore.forEach((k, v) -> merged.merge(k, v, Long::sum));
		bank = merged;
		saveBank();
	}

	private void saveBank()
	{
		if (bank == null)
		{
			return;
		}
		StringBuilder sb = new StringBuilder();
		for (Map.Entry<String, Long> e : bank.entrySet())
		{
			sb.append(e.getKey().replace(";", "").replace("=", "")).append('=').append(e.getValue()).append(';');
		}
		configManager.setRSProfileConfiguration(HerblorePlannerConfig.GROUP, BANK_KEY, sb.toString());
	}

	private void loadSavedBank()
	{
		String saved = configManager.getRSProfileConfiguration(HerblorePlannerConfig.GROUP, BANK_KEY);
		if (saved == null || saved.isEmpty())
		{
			return;
		}
		Map<String, Long> items = new LinkedHashMap<>();
		for (String part : saved.split(";"))
		{
			int eq = part.lastIndexOf('=');
			if (eq <= 0)
			{
				continue;
			}
			try
			{
				items.put(part.substring(0, eq), Long.parseLong(part.substring(eq + 1)));
			}
			catch (NumberFormatException ignored)
			{
				// skip bad entries
			}
		}
		bank = items;
	}

	// ---------------------------------------------------------------- planning

	/** Must be called on the client thread. */
	private void recompute()
	{
		final HerblorePlannerPanel p = panel;
		if (p == null)
		{
			return;
		}
		if (client.getGameState() != GameState.LOGGED_IN)
		{
			SwingUtilities.invokeLater(() -> p.showMessage("Log in and open your bank to get recommendations."));
			return;
		}
		if (bank == null)
		{
			SwingUtilities.invokeLater(() -> p.showMessage("Open your bank once so the planner can see your herbs."));
			return;
		}

		int real = client.getRealSkillLevel(Skill.HERBLORE);
		int boosted = client.getBoostedSkillLevel(Skill.HERBLORE);
		int level = config.useBoostedLevel() ? boosted : real;
		int currentXp = client.getSkillExperience(Skill.HERBLORE);
		String levelNote = config.useBoostedLevel() && boosted != real ? "boosted level " + level : "level " + level;

		boolean wantPrices = config.showPrices() || config.rankBy() == HerblorePlannerConfig.RankBy.COST;
		Map<String, Double> prices = wantPrices ? unitPrices() : new HashMap<>();

		Settings settings = new Settings(level, config.buyIntermediates(), config.buyUnfinished(), config.keepPotions(), config.excluded())
			.withRankBy(config.rankBy() == HerblorePlannerConfig.RankBy.COST ? Settings.RankBy.COST : Settings.RankBy.XP)
			.withPrices(prices);
		HerblorePlannerConfig.Mode mode = config.mode();
		boolean bankOnlyMode = mode == HerblorePlannerConfig.Mode.BANK_ONLY;

		// Plan from bank + inventory, so withdrawing doesn't change totals and each potion you make updates the plan.
		Map<String, Long> items = new LinkedHashMap<>(bank);
		inventory.forEach((name, qty) -> items.merge(name, qty, Long::sum));

		PlanResult result = bankOnlyMode ? Planner.bankOnly(book, items, settings) : Planner.herbPlan(book, items, settings);

		// Setup view for one potion.
		if (detailPotion != null)
		{
			DetailModel detail = buildDetail(result);
			SwingUtilities.invokeLater(() -> p.showDetail(detail));
			return;
		}

		// Not in a setup view, so our bank filter shouldn't be open. Bank Tags' "Remember last tag tab"
		// can reopen it after a restart, which shows an empty bank. Close it if so.
		if (bankOpen())
		{
			clearBankFilter();
		}

		// Shopping list prices, per item you'd buy (4-dose potions for potions), and the total to spend.
		// Only when "Show GE prices" is on, and never in Bank only mode (nothing is bought there).
		Map<String, Long> buyPrices = new HashMap<>();
		long spend = -1;
		if (config.showPrices() && !bankOnlyMode)
		{
			for (Map.Entry<String, Long> it : result.getTotalShopping().entrySet())
			{
				Double unit = prices.get(it.getKey());
				if (unit != null)
				{
					long each = Math.round(book.isDosed(it.getKey()) ? unit * 4 : unit);
					buyPrices.put(it.getKey(), each);
					spend = Math.max(spend, 0) + each * book.purchaseUnits(it.getKey(), it.getValue());
				}
			}
		}
		final long totalSpend = spend;
		final boolean showGpPerXp = wantPrices && !prices.isEmpty();
		final List<Planner.BoostOption> boosts = Planner.boostOptions(book, items, settings, bankOnlyMode,
			result.getTotalXp(), MAX_BOOST);
		SwingUtilities.invokeLater(() -> p.showResult(mode, result, levelNote, currentXp, buyPrices, showGpPerXp, totalSpend, boosts));
	}

	// ---------------------------------------------------------------- setup view

	private DetailModel buildDetail(PlanResult result)
	{
		PlanResult.Entry entry = null;
		for (PlanResult.Entry e : result.getEntries())
		{
			if (e.getRecipe().getOutput().equals(detailPotion))
			{
				entry = e;
			}
		}
		Recipe finalRecipe = book.producerOf(detailPotion);
		String title = finalRecipe != null ? finalRecipe.getName() : book.displayName(detailPotion);
		if (entry == null || entry.getSteps().isEmpty())
		{
			clearBankFilter();
			return new DetailModel(detailPotion, title, true, 0, 0);
		}

		DetailModel model = new DetailModel(detailPotion, title, false, entry.getCrafts(), entry.getXp());
		Inventory inv = Inventory.fromItemNames(inventory, book);

		// The step you picked, or else the first one still to do.
		String active = entry.getSteps().keySet().iterator().next().getName();
		for (Recipe r : entry.getSteps().keySet())
		{
			if (r.getName().equals(detailStep))
			{
				active = r.getName();
			}
		}

		Set<Integer> bankFilter = new HashSet<>();
		int number = 1;
		for (Map.Entry<Recipe, Long> step : entry.getSteps().entrySet())
		{
			Recipe r = step.getKey();
			InventoryLayout layout = InventoryLayout.of(book, r, step.getValue(), this::isStackable);
			boolean isActive = r.getName().equals(active);
			DetailModel.StepModel sm = new DetailModel.StepModel(number++, r.getName(), step.getValue(), r.isPerDose(),
				layout.getTrips(), isActive);

			for (InventoryLayout.Slot slot : layout.getSlots())
			{
				sm.slots.add(new DetailModel.SlotModel(idFor(slot.getItemName()), slot.getItemName(), slot.getQuantity(), slot.isStackable()));
			}
			for (Map.Entry<String, Long> pt : layout.getPerTrip().entrySet())
			{
				String key = pt.getKey();
				String itemName = layout.getItemNames().get(key);
				sm.perTripLines.add(toItems(key, itemName, pt.getValue()) + " \u00d7 " + itemName);
				if (isActive)
				{
					// Compare with your inventory, and show these items when the bank is filtered.
					long missing = pt.getValue() - inv.get(key);
					if (missing > 0)
					{
						sm.missing.add(toItems(key, itemName, missing) + " \u00d7 " + itemName);
					}
					bankFilter.addAll(idsForKey(key));
				}
			}
			model.steps.add(sm);
		}

		applyBankFilter(bankFilter, model);
		return model;
	}

	/** Doses to potions to carry, e.g. 12 doses as "Super restore(4)" is 3 potions. Other items stay as they are. */
	private long toItems(String key, String itemName, long qty)
	{
		int size = 1;
		Matcher m = Inventory.DOSED.matcher(itemName);
		if (book.isDosed(key) && m.matches())
		{
			size = Integer.parseInt(m.group(2));
		}
		return (qty + size - 1) / size;
	}

	private void applyBankFilter(Set<Integer> ids, DetailModel model)
	{
		filterIds = ids;
		if (!config.filterBank())
		{
			model.filterNote = "Bank filter is off (Options).";
			return;
		}
		if (!bankOpen())
		{
			model.filterNote = "Open your bank: it will show only this step's items.";
			return;
		}
		model.filterNote = "Bank is filtered to this step's items.";
		String sig = ids.toString();
		if (BANK_TAG.equals(bankTagsService.getActiveTag()) && sig.equals(lastFilterSig))
		{
			return;
		}
		lastFilterSig = sig;
		bankTagsService.openBankTag(BANK_TAG, BankTagsService.OPTION_HIDE_TAG_NAME | BankTagsService.OPTION_NO_LAYOUT);
	}

	private void clearBankFilter()
	{
		filterIds = Collections.emptySet();
		lastFilterSig = null;
		if (BANK_TAG.equals(bankTagsService.getActiveTag()))
		{
			bankTagsService.closeBankTag();
		}
	}

	/** Item id for an exact in-game name, from your items or the GE price data. -1 if unknown. */
	private int idFor(String name)
	{
		String lower = name.toLowerCase();
		Integer id = idsByName.get(lower);
		if (id != null)
		{
			return id;
		}
		try
		{
			for (ItemPrice match : itemManager.search(name))
			{
				if (match.getName().equalsIgnoreCase(name))
				{
					idsByName.put(lower, match.getId());
					return match.getId();
				}
			}
		}
		catch (RuntimeException ignored)
		{
			// price data not loaded yet
		}
		return -1;
	}

	/** All item ids for an ingredient: every dose of a potion, or the single item. */
	private Set<Integer> idsForKey(String key)
	{
		Set<Integer> out = new HashSet<>();
		if (book.isDosed(key))
		{
			for (int d = 1; d <= 4; d++)
			{
				int id = idFor(book.displayName(key) + "(" + d + ")");
				if (id > 0)
				{
					out.add(id);
				}
			}
		}
		else
		{
			int id = idFor(book.displayName(key));
			if (id > 0)
			{
				out.add(id);
			}
		}
		return out;
	}

	private boolean isStackable(String key)
	{
		if (book.isDosed(key))
		{
			return false;
		}
		int id = idFor(book.displayName(key));
		if (id > 0)
		{
			ItemComposition c = itemManager.getItemComposition(id);
			return c != null && c.isStackable();
		}
		return KNOWN_STACKABLE.contains(key);
	}

	// ---------------------------------------------------------------- prices

	/**
	 * GE prices per unit for every item in the recipe book. Cached for 10 minutes once they load.
	 * (Until RuneLite has loaded its price data, nothing is found and this runs again next time.
	 * That's about 110 quick lookups, so it's fine.)
	 */
	private Map<String, Double> unitPrices()
	{
		long now = System.currentTimeMillis();
		if (!priceCache.isEmpty() && now - priceCacheTime < 10 * 60_000)
		{
			return priceCache;
		}
		Map<String, Double> fresh = new HashMap<>();
		for (String key : book.allKeys())
		{
			String name = book.purchaseName(key);
			Long price = lookUpPrice(name);
			if (price != null && price > 0)
			{
				fresh.put(key, book.isDosed(key) ? price / 4.0 : price);
			}
		}
		if (!fresh.isEmpty())
		{
			priceCache = fresh;
			priceCacheTime = now;
		}
		return fresh;
	}

	/** GE price for an exact item name, or null if unknown or untradeable. */
	private Long lookUpPrice(String name)
	{
		int id = idFor(name);
		// RuneLite's own price lookup: follows the client's GE-guide vs. wiki-price setting.
		long price = id > 0 ? itemManager.getItemPrice(id) : 0;
		return price > 0 ? price : null;
	}
}
