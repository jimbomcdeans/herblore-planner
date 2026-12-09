package com.herbloreplanner.engine;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The two planning modes.
 *
 * <ul>
 * <li>{@link #herbPlan}: for every herb in the bank, pick the potion that gives the most XP per
 * herb at your level, then list everything else you'd have to buy for it, through every step of
 * the chain.</li>
 * <li>{@link #bankOnly}: make the most XP using only what is already in the bank. Nothing is
 * bought.</li>
 * </ul>
 *
 * Each recipe's chain is followed through its <b>first</b> input back to a herb (super combat to
 * torstol, anti-venom to antidote++ and then irit, stamina to super energy and then avantoe).
 * That herb is what the potion counts as "using".
 */
public final class Planner
{
	/** Tiny margin so rounding errors like 13.999999 still count as 14. */
	static final double EPS = 1e-9;

	private Planner()
	{
	}

	/**
	 * How a potion "uses" a herb, worked out along the chain of first inputs back to that herb.
	 * Worked example, prayer potion from ranarr:
	 * <pre>
	 *   clean ranarr     : 0 xp,                          1 herb per unit
	 *   ranarr unf       : 0 xp,                          1 herb per unit
	 *   prayer potion(3) : (87.5 + 1 x 0) / 3 = 29.2 xp,  1/3 herb per dose
	 *   => 29.2 / (1/3) = 87.5 xp per herb
	 * </pre>
	 * Cleaning XP is left out on purpose: it's the same whichever potion you pick.
	 */
	static final class Path
	{
		/** XP for one unit (dose, for potions) of the output, counting every step along the path. */
		final double xpPerUnit;
		/** How many of the herb one unit of the output uses up. */
		final double herbsPerUnit;
		/** True if the path goes through this herb's unfinished potion, so banked unfs count as herbs too. */
		final boolean viaUnf;

		Path(double xpPerUnit, double herbsPerUnit, boolean viaUnf)
		{
			this.xpPerUnit = xpPerUnit;
			this.herbsPerUnit = herbsPerUnit;
			this.viaUnf = viaUnf;
		}

		double xpPerHerb()
		{
			return xpPerUnit / herbsPerUnit;
		}
	}

	static Path path(RecipeBook book, String key, RecipeBook.Herb herb)
	{
		if (key.equals(herb.getClean()))
		{
			return new Path(0, 1, false);
		}
		Recipe r = book.producerOf(key);
		if (r == null || r.getKind() == Recipe.Kind.CLEAN || r.getInputs().isEmpty())
		{
			return null;
		}
		Map.Entry<String, Integer> first = r.getInputs().entrySet().iterator().next();
		Path p = path(book, first.getKey(), herb);
		if (p == null)
		{
			return null;
		}
		int q = first.getValue();
		double out = r.getOutputQty();
		return new Path(
			(r.getXp() + q * p.xpPerUnit) / out,
			(q * p.herbsPerUnit) / out,
			p.viaUnf || r.getOutput().equals(herb.getUnf()));
	}

	private static final class Candidate
	{
		final Recipe recipe;
		final RecipeBook.Herb herb;
		final Path path;
		final double gpPerXp;
		final boolean pricesComplete;

		Candidate(RecipeBook book, Settings s, Recipe recipe, RecipeBook.Herb herb, Path path)
		{
			this.recipe = recipe;
			this.herb = herb;
			this.path = path;

			// GP per XP when making this from a herb you already own: everything else is bought at GE
			// price, and the finished potions are valued at GE price. NaN when there are no prices.
			double gp = Double.NaN;
			boolean complete = false;
			if (s.hasPrices())
			{
				// Simulate about 12 herbs' worth, so rounding (e.g. 4-dose potions) doesn't skew the cost.
				long crafts = Math.max(1, Math.round(12 / path.herbsPerUnit / recipe.getOutputQty()));
				Inventory inv = new Inventory();
				inv.add(herb.getClean(), 1_000_000);
				Simulation sim = new Simulation(book, s, true, null, inv).withPathKeys(pathKeys(book, recipe));
				sim.craft(recipe, crafts);
				if (sim.xp > 0)
				{
					complete = true;
					double cost = 0;
					for (Map.Entry<String, Long> e : sim.shopping.entrySet())
					{
						Double price = s.price(e.getKey());
						if (price == null)
						{
							complete = false; // untradeable, e.g. snake weed
						}
						else
						{
							cost += price * e.getValue();
						}
					}
					Double sell = s.price(recipe.getOutput());
					if (sell == null)
					{
						complete = false;
					}
					double value = sell == null ? 0 : sell * crafts * recipe.getOutputQty();
					gp = (cost - value) / sim.xp;
				}
			}
			this.gpPerXp = gp;
			this.pricesComplete = complete;
		}

		PlanResult.Entry newEntry()
		{
			return new PlanResult.Entry(recipe, herb.getName(), path.xpPerHerb(), gpPerXp, pricesComplete);
		}
	}

	/** Best first, by the chosen ranking. Falls back to XP when there are no prices. */
	private static Comparator<Candidate> ranking(Settings s)
	{
		Comparator<Candidate> byXp = Comparator.comparingDouble((Candidate c) -> c.path.xpPerHerb()).reversed();
		if (s.getRankBy() != Settings.RankBy.COST || !s.hasPrices())
		{
			return byXp;
		}
		return Comparator.comparingDouble((Candidate c) -> Double.isNaN(c.gpPerXp) ? Double.MAX_VALUE : c.gpPerXp)
			.thenComparing(byXp);
	}

	private static List<Candidate> candidatesFor(RecipeBook book, RecipeBook.Herb herb, Settings s)
	{
		List<Candidate> list = new ArrayList<>();
		for (Recipe r : book.getRecipes())
		{
			if (r.getKind() != Recipe.Kind.POTION || r.getLevel() > s.getLevel() || s.isExcluded(r))
			{
				continue;
			}
			Path p = path(book, r.getOutput(), herb);
			if (p != null && p.herbsPerUnit > 0)
			{
				list.add(new Candidate(book, s, r, herb, p));
			}
		}
		list.sort(ranking(s));
		return list;
	}

	private static int firstLevelFor(RecipeBook book, RecipeBook.Herb herb)
	{
		int min = Integer.MAX_VALUE;
		for (Recipe r : book.getRecipes())
		{
			if (r.getKind() == Recipe.Kind.POTION && path(book, r.getOutput(), herb) != null)
			{
				min = Math.min(min, r.getLevel());
			}
		}
		return min;
	}

	private static long herbCount(Inventory inv, RecipeBook.Herb h)
	{
		return inv.get(h.getGrimy()) + inv.get(h.getClean()) + inv.get(h.getUnf());
	}

	private static long usable(Inventory inv, Candidate c)
	{
		RecipeBook.Herb h = c.herb;
		return inv.get(h.getGrimy()) + inv.get(h.getClean()) + (c.path.viaUnf ? inv.get(h.getUnf()) : 0);
	}

	/** Keys along a recipe's first-input chain back to its herb. */
	static Set<String> pathKeys(RecipeBook book, Recipe r)
	{
		Set<String> keys = new HashSet<>();
		Recipe cur = r;
		while (cur != null && cur.getKind() != Recipe.Kind.CLEAN && !cur.getInputs().isEmpty())
		{
			String next = cur.getInputs().keySet().iterator().next();
			if (!keys.add(next))
			{
				break;
			}
			cur = book.producerOf(next);
		}
		return keys;
	}

	/** Bank contents as the planner may use them. */
	private static Inventory startingInventory(RecipeBook book, Map<String, Long> bank, Settings s)
	{
		Inventory inv = Inventory.fromItemNames(bank, book);
		if (s.isKeepPotions())
		{
			for (String k : inv.asMap().keySet())
			{
				if (book.isDosed(k) || "weapon poison".equals(k))
				{
					inv.add(k, -inv.get(k));
				}
			}
		}
		return inv;
	}

	private static String alt(Candidate c)
	{
		String gp = Double.isNaN(c.gpPerXp) ? "" : ", " + gpPerXpLabel(c.gpPerXp);
		return c.recipe.getName() + " (" + Math.round(c.path.xpPerHerb()) + " xp/herb" + gp + ")";
	}

	/** "3.2 gp/xp", or "profit 1.1 gp/xp" when it makes money. */
	public static String gpPerXpLabel(double gpPerXp)
	{
		double v = Math.abs(gpPerXp) < 0.05 ? 0 : gpPerXp;
		return v < 0
			? String.format(Locale.US, "profit %.1f gp/xp", -v)
			: String.format(Locale.US, "%.1f gp/xp", v);
	}

	// ---------------------------------------------------------------- mode 1

	/**
	 * Picks the best-XP potion for each herb in the bank and lists the full shopping list.
	 *
	 * @param bank item name to quantity, exactly as the game names items
	 */
	public static PlanResult herbPlan(RecipeBook book, Map<String, Long> bank, Settings s)
	{
		Inventory inv = startingInventory(book, bank, s);
		PlanResult result = new PlanResult();
		Set<String> allHerbForms = book.allHerbFormKeys();

		// Rank herbs by the best XP per herb available to them.
		List<RecipeBook.Herb> order = new ArrayList<>();
		Map<RecipeBook.Herb, List<Candidate>> cands = new HashMap<>();
		for (RecipeBook.Herb h : book.getHerbs())
		{
			if (herbCount(inv, h) == 0)
			{
				continue;
			}
			List<Candidate> c = candidatesFor(book, h, s);
			if (c.isEmpty())
			{
				int lvl = firstLevelFor(book, h);
				result.getNotes().add(h.getName() + " x" + herbCount(inv, h) + ": nothing to make at level "
					+ s.getLevel() + (lvl == Integer.MAX_VALUE ? "" : " (first potion at " + lvl + ")"));
				continue;
			}
			order.add(h);
			cands.put(h, c);
		}
		Comparator<Candidate> rank = ranking(s);
		order.sort((a, b) -> rank.compare(cands.get(a).get(0), cands.get(b).get(0)));

		for (RecipeBook.Herb h : order)
		{
			// Other herbs in the bank are kept for their own plans, so this plan buys them instead.
			Set<String> hidden = new HashSet<>(allHerbForms);
			hidden.remove(h.getClean());
			hidden.remove(h.getGrimy());
			hidden.remove(h.getUnf());

			List<Candidate> list = cands.get(h);
			Map<Recipe, PlanResult.Entry> byRecipe = new LinkedHashMap<>();
			// Usually one go uses up all of this herb. Another go is needed when the plan took
			// intermediates from the bank instead (e.g. super restores), leaving herbs over. 8 is a safe cap.
			for (int attempt = 0; attempt < 8; attempt++)
			{
				// Stick with the best potion that can use this herb's forms. If the herbs left can't fill one
				// craft (1 snapdragon = 3 doses, a sanfew needs 4), round up and buy the shortfall rather than
				// splitting off a worse potion.
				Candidate pick = null;
				long crafts = 0;
				for (Candidate c : list)
				{
					long u = usable(inv, c);
					if (u > 0)
					{
						pick = c;
						crafts = Math.max(1, (long) Math.floor(u / c.path.herbsPerUnit / c.recipe.getOutputQty() + EPS));
						break;
					}
				}
				if (pick == null)
				{
					break;
				}
				long before = usable(inv, pick);
				Simulation sim = new Simulation(book, s, true, hidden, inv).withPathKeys(pathKeys(book, pick.recipe));
				sim.craft(pick.recipe, crafts);
				long used = before - usable(inv, pick);

				final Candidate chosen = pick;
				PlanResult.Entry e = byRecipe.computeIfAbsent(pick.recipe, r -> {
					PlanResult.Entry ne = chosen.newEntry();
					for (Candidate c : list)
					{
						if (c != chosen && ne.getAlternatives().size() < 3)
						{
							ne.getAlternatives().add(alt(c));
						}
					}
					return ne;
				});
				e.absorb(sim, crafts, used);
				if (used <= 0)
				{
					break;
				}
			}
			result.getEntries().addAll(byRecipe.values());
		}

		result.finish();
		return result;
	}

	// ---------------------------------------------------------------- mode 2

	/** Makes the most XP using only what is already in the bank, best XP per herb first. */
	public static PlanResult bankOnly(RecipeBook book, Map<String, Long> bank, Settings s)
	{
		Inventory inv = startingInventory(book, bank, s);
		PlanResult result = new PlanResult();

		List<Candidate> all = new ArrayList<>();
		for (Recipe r : book.getRecipes())
		{
			if (r.getKind() != Recipe.Kind.POTION || r.getLevel() > s.getLevel() || s.isExcluded(r))
			{
				continue;
			}
			Candidate best = null;
			for (RecipeBook.Herb h : book.getHerbs())
			{
				Path p = path(book, r.getOutput(), h);
				if (p != null && p.herbsPerUnit > 0 && (best == null || p.xpPerHerb() > best.path.xpPerHerb()))
				{
					best = new Candidate(book, s, r, h, p);
				}
			}
			if (best != null)
			{
				all.add(best);
			}
		}
		all.sort(ranking(s));

		Map<Recipe, PlanResult.Entry> byRecipe = new LinkedHashMap<>();
		// One pass goes through every potion, best first. A later pass can still find more: e.g. spare
		// doses left over from an earlier potion can complete a multi-step one. Stop when nothing changes.
		for (int pass = 0; pass < 4; pass++)
		{
			boolean progress = false;
			for (Candidate c : all)
			{
				long k = maxCrafts(book, s, inv, c.recipe);
				if (k <= 0)
				{
					continue;
				}
				Simulation sim = new Simulation(book, s, false, null, inv);
				if (!sim.craft(c.recipe, k))
				{
					throw new IllegalStateException("Plan changed between check and commit: " + c.recipe);
				}
				byRecipe.computeIfAbsent(c.recipe, r -> c.newEntry()).absorb(sim, k, 0);
				progress = true;
			}
			if (!progress)
			{
				break;
			}
		}
		result.getEntries().addAll(byRecipe.values());
		result.finish();
		return result;
	}

	private static boolean feasible(RecipeBook book, Settings s, Inventory inv, Recipe r, long k)
	{
		return new Simulation(book, s, false, null, inv.copy()).craft(r, k);
	}

	static long maxCrafts(RecipeBook book, Settings s, Inventory inv, Recipe r)
	{
		if (!feasible(book, s, inv, r, 1))
		{
			return 0;
		}
		long lo = 1;
		long hi = 2;
		while (hi < (1L << 31) && feasible(book, s, inv, r, hi))
		{
			lo = hi;
			hi *= 2;
		}
		// lo is feasible, hi is not
		while (hi - lo > 1)
		{
			long mid = (lo + hi) >>> 1;
			if (feasible(book, s, inv, r, mid))
			{
				lo = mid;
			}
			else
			{
				hi = mid;
			}
		}
		return lo;
	}

	// ---------------------------------------------------------------- boosts

	/** What a temporary boost would unlock compared to the plan at your level. */
	public static final class BoostOption
	{
		private final int boost;
		private final List<String> unlocks;
		private final double extraXp;

		BoostOption(int boost, List<String> unlocks, double extraXp)
		{
			this.boost = boost;
			this.unlocks = unlocks;
			this.extraXp = extraXp;
		}

		/** Levels of boost needed, e.g. 3. */
		public int getBoost()
		{
			return boost;
		}

		/** Newly unlocked potions, e.g. "Zamorak brew(3) from Torstol". */
		public List<String> getUnlocks()
		{
			return unlocks;
		}

		/** Extra XP compared to planning at your level. */
		public double getExtraXp()
		{
			return extraXp;
		}
	}

	/**
	 * For boosts of +1 to +maxBoost, finds potions that become possible with what you have, and how
	 * much more XP the plan would give than {@code baseXp} (the plan at your level). Each potion is
	 * listed once, at the smallest boost it needs.
	 */
	public static List<BoostOption> boostOptions(RecipeBook book, Map<String, Long> items, Settings s,
		boolean bankOnly, double baseXp, int maxBoost)
	{
		List<BoostOption> out = new ArrayList<>();
		int base = s.getLevel();
		Set<Recipe> seen = new HashSet<>();
		for (int b = 1; b <= maxBoost; b++)
		{
			Settings boosted = s.atLevel(base + b);
			PlanResult r = bankOnly ? bankOnly(book, items, boosted) : herbPlan(book, items, boosted);
			List<String> unlocks = new ArrayList<>();
			for (PlanResult.Entry e : r.getEntries())
			{
				Recipe rec = e.getRecipe();
				if (rec.getLevel() > base && seen.add(rec))
				{
					unlocks.add(rec.getName() + (e.getHerbName() != null ? " from " + e.getHerbName() : ""));
				}
			}
			double extra = r.getTotalXp() - baseXp;
			if (!unlocks.isEmpty() && extra > 0.5)
			{
				out.add(new BoostOption(b, unlocks, extra));
			}
		}
		return out;
	}

	// ---------------------------------------------------------------- xp table

	public static int xpForLevel(int level)
	{
		double points = 0;
		for (int i = 1; i < level; i++)
		{
			points += Math.floor(i + 300.0 * Math.pow(2.0, i / 7.0));
		}
		return (int) Math.floor(points / 4);
	}

	public static int levelForXp(double xp)
	{
		int lvl = 1;
		while (lvl < 99 && xpForLevel(lvl + 1) <= xp)
		{
			lvl++;
		}
		return lvl;
	}
}
