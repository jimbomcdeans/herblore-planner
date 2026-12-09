package com.herbloreplanner.engine;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Works out a crafting chain against an inventory. It uses what is in the inventory first and
 * crafts any intermediates that are missing. In buy mode, whatever can't be crafted goes on a
 * shopping list. Otherwise the attempt fails.
 */
final class Simulation
{
	private final RecipeBook book;
	private final Settings settings;
	/** True: anything we can't take or craft goes on the shopping list. False: the attempt fails. */
	private final boolean buy;
	/** Keys treated as empty, e.g. other herbs in the bank that are kept for their own plans. */
	private final Set<String> hidden;
	/** Keys on the planned herb's own chain. They are always crafted, never bought as a shortcut. */
	private Set<String> pathKeys = Collections.emptySet();

	final Inventory inv;
	/** Each recipe crafted and how many times, in the order they finished. */
	final Map<Recipe, Long> steps = new LinkedHashMap<>();
	/** What to buy (doses for potions). */
	final Map<String, Long> shopping = new LinkedHashMap<>();
	/** What was taken from the bank. Items this chain made itself and then used again aren't counted. */
	final Map<String, Long> fromBank = new LinkedHashMap<>();
	/** What this chain has made so far (so we can tell it apart from bank items in fromBank). */
	private final Map<String, Long> produced = new HashMap<>();
	double xp;

	Simulation(RecipeBook book, Settings settings, boolean buy, Set<String> hidden, Inventory inv)
	{
		this.book = book;
		this.settings = settings;
		this.buy = buy;
		this.hidden = hidden == null ? Collections.emptySet() : hidden;
		this.inv = inv;
	}

	Simulation withPathKeys(Set<String> keys)
	{
		this.pathKeys = keys;
		return this;
	}

	private long visible(String key)
	{
		return hidden.contains(key) ? 0 : inv.get(key);
	}

	/** Crafts {@code r} this many times. It always crafts, even if some of the output is already in the inventory. */
	boolean craft(Recipe r, long crafts)
	{
		if (crafts <= 0)
		{
			return true;
		}
		for (Map.Entry<String, Integer> in : r.getInputs().entrySet())
		{
			if (!take(in.getKey(), crafts * in.getValue()))
			{
				return false;
			}
		}
		record(r, crafts);
		inv.add(r.getOutput(), crafts * r.getOutputQty());
		produced.merge(r.getOutput(), crafts * r.getOutputQty(), Long::sum);
		return true;
	}

	/** Takes {@code use} units out of the inventory, noting how much came from the bank. */
	private void consume(String key, long use)
	{
		if (use <= 0)
		{
			return;
		}
		inv.add(key, -use);
		long own = Math.min(use, produced.getOrDefault(key, 0L));
		if (own > 0)
		{
			produced.merge(key, -own, Long::sum);
		}
		if (use - own > 0)
		{
			fromBank.merge(key, use - own, Long::sum);
		}
	}

	private void record(Recipe r, long crafts)
	{
		steps.merge(r, crafts, Long::sum);
		xp += r.getXp() * crafts;
	}

	/** Removes {@code qty} of {@code key}, crafting or buying whatever is missing. */
	boolean take(String key, long qty)
	{
		// 1) Use what's already in the inventory (hidden keys count as empty).
		long use = Math.min(visible(key), qty);
		consume(key, use);
		long rem = qty - use;
		if (rem == 0)
		{
			return true;
		}

		// 2) Craft the rest if we can, by taking its inputs (which may craft further back, step by step).
		//    In buy mode the settings can say to buy some things instead of crafting them.
		Recipe r = book.producerOf(key);
		boolean craftable = r != null && settings.getLevel() >= r.getLevel();
		if (craftable && buy && !pathKeys.contains(key))
		{
			if (settings.isBuyIntermediates() && r.getKind() == Recipe.Kind.POTION)
			{
				craftable = false;
			}
			if (settings.isBuyUnfinished() && r.getKind() == Recipe.Kind.UNFINISHED
				&& book.getHerbs().stream().anyMatch(h -> h.getUnf().equals(key)))
			{
				craftable = false;
			}
		}

		if (craftable && r.getKind() == Recipe.Kind.CLEAN)
		{
			// Clean only the grimy herbs we actually have. Buy clean herbs for the rest, never grimy ones.
			String grimy = r.getInputs().keySet().iterator().next();
			long c = Math.min(visible(grimy), rem);
			if (c > 0)
			{
				consume(grimy, c);
				record(r, c);
				rem -= c;
			}
			if (rem == 0)
			{
				return true;
			}
		}
		else if (craftable)
		{
			long crafts = (rem + r.getOutputQty() - 1) / r.getOutputQty();
			for (Map.Entry<String, Integer> in : r.getInputs().entrySet())
			{
				if (!take(in.getKey(), crafts * in.getValue()))
				{
					return false;
				}
			}
			record(r, crafts);
			// Any spare (e.g. 2 leftover doses) goes back into the inventory.
			long spare = crafts * r.getOutputQty() - rem;
			inv.add(key, spare);
			produced.merge(key, spare, Long::sum);
			return true;
		}

		// 3) Whatever is still missing: buy it (buy mode), or the attempt fails.
		if (buy)
		{
			shopping.merge(key, rem, Long::sum);
			return true;
		}
		return false;
	}
}
