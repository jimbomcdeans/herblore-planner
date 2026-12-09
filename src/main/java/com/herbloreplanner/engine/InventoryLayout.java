package com.herbloreplanner.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * A 28-slot inventory for one crafting step, like a predefined Inventory Setup: how much of each
 * ingredient to take per trip, and how many trips the step needs.
 */
public final class InventoryLayout
{
	public static final int INVENTORY_SIZE = 28;

	public static final class Slot
	{
		private final String itemName;
		private final long quantity;
		private final boolean stackable;

		Slot(String itemName, long quantity, boolean stackable)
		{
			this.itemName = itemName;
			this.quantity = quantity;
			this.stackable = stackable;
		}

		/** The exact in-game item, e.g. "Super restore(4)". */
		public String getItemName()
		{
			return itemName;
		}

		/** 1 for normal items; the stack size for stackables. */
		public long getQuantity()
		{
			return quantity;
		}

		public boolean isStackable()
		{
			return stackable;
		}
	}

	private final long craftsPerTrip;
	private final long trips;
	private final List<Slot> slots;
	private final Map<String, Long> perTrip;
	private final Map<String, String> itemNames;

	private InventoryLayout(long craftsPerTrip, long trips, List<Slot> slots, Map<String, Long> perTrip,
		Map<String, String> itemNames)
	{
		this.craftsPerTrip = craftsPerTrip;
		this.trips = trips;
		this.slots = Collections.unmodifiableList(slots);
		this.perTrip = Collections.unmodifiableMap(perTrip);
		this.itemNames = Collections.unmodifiableMap(itemNames);
	}

	public long getCraftsPerTrip()
	{
		return craftsPerTrip;
	}

	public long getTrips()
	{
		return trips;
	}

	/** Filled slots in order (at most 28). */
	public List<Slot> getSlots()
	{
		return slots;
	}

	/** Units per trip for each ingredient key (doses for potions). */
	public Map<String, Long> getPerTrip()
	{
		return perTrip;
	}

	/** Exact in-game item name used for each ingredient key in this layout. */
	public Map<String, String> getItemNames()
	{
		return itemNames;
	}

	/**
	 * Doses per potion to carry for a dosed ingredient. Recipes that take 4 doses at once use (4)
	 * potions; potions you make yourself as (3) are carried as (3).
	 */
	static int potionSize(RecipeBook book, String key, int qtyPerCraft)
	{
		if (qtyPerCraft % 4 == 0)
		{
			return 4;
		}
		Recipe producer = book.producerOf(key);
		return producer != null && producer.getOutputQty() == 3 ? 3 : 4;
	}

	/**
	 * @param remaining   crafts left for this step
	 * @param isStackable whether an ingredient key stacks in the inventory (e.g. zulrah's scales)
	 */
	public static InventoryLayout of(RecipeBook book, Recipe r, long remaining, Predicate<String> isStackable)
	{
		Map<String, Double> perCraftSlots = new LinkedHashMap<>();
		Map<String, Integer> sizes = new LinkedHashMap<>();
		List<String> stacks = new ArrayList<>();
		for (Map.Entry<String, Integer> in : r.getInputs().entrySet())
		{
			String k = in.getKey();
			if (isStackable.test(k))
			{
				stacks.add(k);
			}
			else if (book.isDosed(k))
			{
				int size = potionSize(book, k, in.getValue());
				sizes.put(k, size);
				perCraftSlots.put(k, in.getValue() / (double) size);
			}
			else
			{
				perCraftSlots.put(k, (double) in.getValue());
			}
		}

		// As many crafts as fit in the free slots (not more than are left to do), then shrink until the
		// rounded-up slot count fits. E.g. 2 ingredients per craft -> 28 / 2 = 14 crafts per trip.
		int free = INVENTORY_SIZE - stacks.size();
		double slotsPerCraft = perCraftSlots.values().stream().mapToDouble(Double::doubleValue).sum();
		long left = Math.max(1, remaining);
		long craftsPerTrip = slotsPerCraft <= 0 ? left : (long) Math.floor(free / slotsPerCraft + Planner.EPS);
		craftsPerTrip = Math.max(1, Math.min(craftsPerTrip, left));
		while (craftsPerTrip > 1 && slotsUsed(perCraftSlots, craftsPerTrip) > free)
		{
			craftsPerTrip--;
		}

		List<Slot> slots = new ArrayList<>();
		Map<String, Long> perTrip = new LinkedHashMap<>();
		Map<String, String> names = new LinkedHashMap<>();
		for (Map.Entry<String, Double> e : perCraftSlots.entrySet())
		{
			String k = e.getKey();
			String name = sizes.containsKey(k) ? book.displayName(k) + "(" + sizes.get(k) + ")" : book.displayName(k);
			names.put(k, name);
			long n = (long) Math.ceil(craftsPerTrip * e.getValue() - Planner.EPS);
			for (long i = 0; i < n && slots.size() < INVENTORY_SIZE; i++)
			{
				slots.add(new Slot(name, 1, false));
			}
			perTrip.put(k, craftsPerTrip * r.getInputs().get(k));
		}
		for (String k : stacks)
		{
			long q = craftsPerTrip * r.getInputs().get(k);
			names.put(k, book.displayName(k));
			slots.add(new Slot(book.displayName(k), q, true));
			perTrip.put(k, q);
		}
		long trips = (remaining + craftsPerTrip - 1) / craftsPerTrip;
		return new InventoryLayout(craftsPerTrip, trips, slots, perTrip, names);
	}

	private static long slotsUsed(Map<String, Double> perCraftSlots, long crafts)
	{
		long used = 0;
		for (double v : perCraftSlots.values())
		{
			used += (long) Math.ceil(crafts * v - Planner.EPS);
		}
		return used;
	}
}
