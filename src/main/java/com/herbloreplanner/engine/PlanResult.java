package com.herbloreplanner.engine;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class PlanResult
{
	public static final class Entry
	{
		private final Recipe recipe;
		private final String herbName;
		private long crafts;
		private long herbsUsed;
		private double xp;
		private final double xpPerHerb;
		private final double gpPerXp;
		private final boolean pricesComplete;
		private final Map<Recipe, Long> steps = new LinkedHashMap<>();
		private final Map<String, Long> shopping = new LinkedHashMap<>();
		private final Map<String, Long> fromBank = new LinkedHashMap<>();
		private final List<String> alternatives = new ArrayList<>();

		Entry(Recipe recipe, String herbName, double xpPerHerb, double gpPerXp, boolean pricesComplete)
		{
			this.recipe = recipe;
			this.herbName = herbName;
			this.xpPerHerb = xpPerHerb;
			this.gpPerXp = gpPerXp;
			this.pricesComplete = pricesComplete;
		}

		/**
		 * GP spent per XP: cost of what you'd buy minus what the finished potions sell for (the herb
		 * itself isn't counted). Negative means profit. NaN when there are no prices.
		 */
		public double getGpPerXp()
		{
			return gpPerXp;
		}

		/** False if some ingredient has no GE price (untradeable), so gp/xp leaves it out. */
		public boolean isPricesComplete()
		{
			return pricesComplete;
		}

		void absorb(Simulation sim, long crafts, long herbsUsed)
		{
			this.crafts += crafts;
			this.herbsUsed += herbsUsed;
			this.xp += sim.xp;
			sim.steps.forEach((r, n) -> steps.merge(r, n, Long::sum));
			sim.shopping.forEach((k, n) -> shopping.merge(k, n, Long::sum));
			sim.fromBank.forEach((k, n) -> fromBank.merge(k, n, Long::sum));
		}

		/** What this plan uses from your bank (keys, quantities in doses for potions). */
		public Map<String, Long> getFromBank()
		{
			return fromBank;
		}

		/** The final recipe. */
		public Recipe getRecipe()
		{
			return recipe;
		}

		/** The herb this plan is built around (null if none applies). */
		public String getHerbName()
		{
			return herbName;
		}

		/** Crafts of the final recipe (potions, or doses for per-dose recipes). */
		public long getCrafts()
		{
			return crafts;
		}

		public long getHerbsUsed()
		{
			return herbsUsed;
		}

		/** Total XP for the whole chain, cleaning and intermediates included. */
		public double getXp()
		{
			return xp;
		}

		/** XP per herb along this herb's own path (shown on the card). */
		public double getXpPerHerb()
		{
			return xpPerHerb;
		}

		/** Every crafting step in the order you'd do it. */
		public Map<Recipe, Long> getSteps()
		{
			return steps;
		}

		/** What to buy (keys, quantities in doses for potions). Empty in bank-only mode. */
		public Map<String, Long> getShopping()
		{
			return shopping;
		}

		/** Other good uses for this herb, best first, as "Name (xp/herb)". */
		public List<String> getAlternatives()
		{
			return alternatives;
		}
	}

	private final List<Entry> entries = new ArrayList<>();
	private final List<String> notes = new ArrayList<>();
	private final Map<String, Long> totalShopping = new LinkedHashMap<>();

	public List<Entry> getEntries()
	{
		return entries;
	}

	/** Messages such as herbs you can't use yet. */
	public List<String> getNotes()
	{
		return notes;
	}

	public double getTotalXp()
	{
		return entries.stream().mapToDouble(Entry::getXp).sum();
	}

	public Map<String, Long> getTotalShopping()
	{
		return totalShopping;
	}

	void finish()
	{
		// Biggest XP first.
		entries.sort((a, b) -> Double.compare(b.getXp(), a.getXp()));
		totalShopping.clear();
		for (Entry e : entries)
		{
			e.getShopping().forEach((k, n) -> totalShopping.merge(k, n, Long::sum));
		}
	}
}
