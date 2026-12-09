package com.herbloreplanner.engine;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Item counts keyed by lower-case item name. Potions are pooled by base name and counted in doses.
 */
public final class Inventory
{
	/** Matches a dosed item name like "Prayer potion(3)": group 1 is the name, group 2 the doses. */
	public static final Pattern DOSED = Pattern.compile("^(.+?)\\s*\\((\\d)\\)$");

	private final Map<String, Long> counts = new HashMap<>();

	public static String key(String name)
	{
		return name.toLowerCase(Locale.ROOT).trim();
	}

	/**
	 * Builds an inventory from in-game item names and quantities, e.g. {"Prayer potion(3)": 10}
	 * becomes 30 doses of "prayer potion".
	 */
	public static Inventory fromItemNames(Map<String, Long> items, RecipeBook book)
	{
		Inventory inv = new Inventory();
		for (Map.Entry<String, Long> e : items.entrySet())
		{
			if (e.getValue() == null || e.getValue() <= 0)
			{
				continue;
			}
			String k = key(e.getKey());
			Matcher m = DOSED.matcher(k);
			if (m.matches() && book.isDosed(m.group(1)))
			{
				inv.add(m.group(1), e.getValue() * Integer.parseInt(m.group(2)));
			}
			else
			{
				inv.add(k, e.getValue());
			}
		}
		return inv;
	}

	public long get(String key)
	{
		return counts.getOrDefault(key, 0L);
	}

	public void add(String key, long qty)
	{
		if (qty == 0)
		{
			return;
		}
		long v = get(key) + qty;
		if (v <= 0)
		{
			counts.remove(key);
		}
		else
		{
			counts.put(key, v);
		}
	}

	public Inventory copy()
	{
		Inventory c = new Inventory();
		c.counts.putAll(counts);
		return c;
	}

	public Map<String, Long> asMap()
	{
		return new HashMap<>(counts);
	}
}
