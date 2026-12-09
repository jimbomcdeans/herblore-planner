package com.herbloreplanner;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;

@ConfigGroup(HerblorePlannerConfig.GROUP)
public interface HerblorePlannerConfig extends Config
{
	String GROUP = "herbloreplanner";

	enum Mode
	{
		HERB_PLAN("Best + buy"),
		BANK_ONLY("Bank only");

		private final String label;

		Mode(String label)
		{
			this.label = label;
		}

		@Override
		public String toString()
		{
			return label;
		}
	}

	enum RankBy
	{
		XP("Most XP"),
		COST("Cheapest XP");

		private final String label;

		RankBy(String label)
		{
			this.label = label;
		}

		@Override
		public String toString()
		{
			return label;
		}
	}

	@ConfigItem(
		keyName = "mode",
		name = "Mode",
		description = "Best + buy: picks the highest-XP potion for each herb in your bank and lists everything to buy. "
			+ "Bank only: only what you can make right now from your bank.",
		position = 0
	)
	default Mode mode()
	{
		return Mode.HERB_PLAN;
	}

	@ConfigItem(
		keyName = "rankBy",
		name = "Rank by",
		description = "Most XP per herb, or cheapest GP per XP (GE cost of what you'd buy minus what the potions sell for; your own herbs aren't counted).",
		position = 1
	)
	default RankBy rankBy()
	{
		return RankBy.XP;
	}

	@ConfigItem(
		keyName = "useBoostedLevel",
		name = "Use boosted level",
		description = "Count temporary boosts (e.g. botanical pie) when planning.",
		position = 2
	)
	default boolean useBoostedLevel()
	{
		return false;
	}

	@ConfigItem(
		keyName = "buyIntermediates",
		name = "Buy intermediate potions",
		description = "Shopping list: buy potions like Super attack(4) for super combats instead of making them from herbs.",
		position = 3
	)
	default boolean buyIntermediates()
	{
		return false;
	}

	@ConfigItem(
		keyName = "buyUnfinished",
		name = "Buy unfinished potions",
		description = "Shopping list: buy unfinished potions instead of herbs + vials of water.",
		position = 4
	)
	default boolean buyUnfinished()
	{
		return false;
	}

	@ConfigItem(
		keyName = "keepPotions",
		name = "Keep finished potions in bank",
		description = "Never use finished potions already in your bank (e.g. your PvM super restores) as ingredients.",
		position = 5
	)
	default boolean keepPotions()
	{
		return false;
	}

	@ConfigItem(
		keyName = "showPrices",
		name = "Show GE prices",
		description = "Estimate the cost of the shopping list from Grand Exchange guide prices.",
		position = 6
	)
	default boolean showPrices()
	{
		return true;
	}

	@ConfigItem(
		keyName = "filterBank",
		name = "Filter bank in setup view",
		description = "When you open a potion's setup, show only that step's items in the bank (like Inventory Setups).",
		position = 7
	)
	default boolean filterBank()
	{
		return true;
	}

	@ConfigItem(
		keyName = "excluded",
		name = "Never recommend",
		description = "Comma-separated potions to skip, e.g. Anti-venom, Surge potion",
		position = 8
	)
	default String excluded()
	{
		return "";
	}

	@ConfigItem(
		keyName = "pinned",
		name = "Pinned potions",
		description = "Potions pinned to the top of the panel (managed from the panel).",
		hidden = true
	)
	default String pinned()
	{
		return "";
	}
}
