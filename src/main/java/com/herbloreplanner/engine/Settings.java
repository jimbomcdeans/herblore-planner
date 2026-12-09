package com.herbloreplanner.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class Settings
{
	public enum RankBy
	{
		/** Most XP per herb. */
		XP,
		/** Lowest GP per XP: cost of what you'd buy minus what the potions sell for. */
		COST
	}

	private RankBy rankBy = RankBy.XP;
	private Map<String, Double> unitPrices = new HashMap<>();

	private final int level;
	private final boolean buyIntermediates;
	private final boolean buyUnfinished;
	private final boolean keepPotions;
	private final Set<String> excluded;

	/**
	 * @param level            Herblore level to plan for
	 * @param buyIntermediates shopping list buys finished intermediates (e.g. Super attack(4)) instead of their ingredients
	 * @param buyUnfinished    shopping list buys unfinished potions instead of herb + vial of water
	 * @param keepPotions      never use finished potions already in the bank (e.g. PvM supplies)
	 * @param excludedList     potions never to recommend, separated by commas or new lines
	 */
	public Settings(int level, boolean buyIntermediates, boolean buyUnfinished, boolean keepPotions, String excludedList)
	{
		this.level = level;
		this.buyIntermediates = buyIntermediates;
		this.buyUnfinished = buyUnfinished;
		this.keepPotions = keepPotions;
		this.excluded = new HashSet<>(splitList(excludedList));
	}

	public int getLevel()
	{
		return level;
	}

	public boolean isBuyIntermediates()
	{
		return buyIntermediates;
	}

	public boolean isBuyUnfinished()
	{
		return buyUnfinished;
	}

	/** The same settings at another level (used to see what a boost would unlock). */
	public Settings atLevel(int newLevel)
	{
		Settings c = new Settings(newLevel, buyIntermediates, buyUnfinished, keepPotions, "");
		c.excluded.addAll(excluded);
		c.rankBy = rankBy;
		c.unitPrices = unitPrices;
		return c;
	}

	/**
	 * Splits a pasted or typed list on commas, new lines, semicolons or tabs. Drops dose suffixes
	 * ("Prayer potion(4)" becomes "prayer potion"), extra spaces and blanks.
	 */
	public static List<String> splitList(String text)
	{
		List<String> out = new ArrayList<>();
		if (text == null)
		{
			return out;
		}
		for (String part : text.split("[,;\\t\\r\\n]+"))
		{
			String k = part.trim().replaceAll("\\s*\\(\\d\\)$", "").replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
			if (!k.isEmpty() && !out.contains(k))
			{
				out.add(k);
			}
		}
		return out;
	}

	// withRankBy / withPrices change this object and return it, so they can be chained:
	// new Settings(...).withRankBy(...).withPrices(...)

	public Settings withRankBy(RankBy rankBy)
	{
		this.rankBy = rankBy == null ? RankBy.XP : rankBy;
		return this;
	}

	/** GE price per unit, keyed like the inventory (per dose for potions). */
	public Settings withPrices(Map<String, Double> unitPrices)
	{
		this.unitPrices = unitPrices == null ? new HashMap<>() : new HashMap<>(unitPrices);
		return this;
	}

	public RankBy getRankBy()
	{
		return rankBy;
	}

	boolean hasPrices()
	{
		return !unitPrices.isEmpty();
	}

	/** Price per unit, or null if unknown or untradeable. */
	Double price(String key)
	{
		return unitPrices.get(key);
	}

	public boolean isKeepPotions()
	{
		return keepPotions;
	}

	boolean isExcluded(Recipe r)
	{
		String n = r.getName().toLowerCase(Locale.ROOT);
		String out = r.getOutput();
		return excluded.contains(n) || excluded.contains(out);
	}
}
