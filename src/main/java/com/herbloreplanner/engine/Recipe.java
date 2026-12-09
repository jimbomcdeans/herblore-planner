package com.herbloreplanner.engine;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One crafting step. Quantities for potions are counted in doses, so "4 doses of super attack"
 * can come from any mix of (1)-(4) potions (they decant freely).
 */
public final class Recipe
{
	public enum Kind
	{
		/** Grimy herb -> clean herb. */
		CLEAN,
		/** Clean herb (or coconut milk / vial of blood) -> unfinished potion. */
		UNFINISHED,
		/** Anything that produces a finished potion (single or multi-step). */
		POTION
	}

	private final String name;
	private final Kind kind;
	private final int level;
	private final double xp;
	private final String output;
	private final int outputQty;
	private final Map<String, Integer> inputs;
	private final boolean perDose;

	Recipe(String name, Kind kind, int level, double xp, String output, int outputQty,
		Map<String, Integer> inputs, boolean perDose)
	{
		this.name = name;
		this.kind = kind;
		this.level = level;
		this.xp = xp;
		this.output = output;
		this.outputQty = outputQty;
		this.inputs = Collections.unmodifiableMap(new LinkedHashMap<>(inputs));
		this.perDose = perDose;
	}

	/** Display name, e.g. "Prayer potion(3)" or "Stamina potion". */
	public String getName()
	{
		return name;
	}

	public Kind getKind()
	{
		return kind;
	}

	public int getLevel()
	{
		return level;
	}

	/** XP for one craft of this recipe. */
	public double getXp()
	{
		return xp;
	}

	/** Inventory key of what this makes. */
	public String getOutput()
	{
		return output;
	}

	/** Units (doses for potions) made per craft. */
	public int getOutputQty()
	{
		return outputQty;
	}

	public Map<String, Integer> getInputs()
	{
		return inputs;
	}

	/** True for recipes applied one dose at a time (stamina, extended antifire, anti-venom...). */
	public boolean isPerDose()
	{
		return perDose;
	}

	@Override
	public String toString()
	{
		return name;
	}
}
