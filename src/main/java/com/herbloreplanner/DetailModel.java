package com.herbloreplanner;

import java.util.ArrayList;
import java.util.List;

/** Everything the panel needs to draw the setup view for one potion. Built on the client thread. */
final class DetailModel
{
	static final class SlotModel
	{
		final int itemId;
		final String name;
		final long quantity;
		final boolean stackable;

		SlotModel(int itemId, String name, long quantity, boolean stackable)
		{
			this.itemId = itemId;
			this.name = name;
			this.quantity = quantity;
			this.stackable = stackable;
		}
	}

	static final class StepModel
	{
		final int number;
		final String recipeName;
		final long remaining;
		final boolean perDose;
		final long trips;
		final boolean active;
		final List<String> perTripLines = new ArrayList<>();
		final List<SlotModel> slots = new ArrayList<>();
		final List<String> missing = new ArrayList<>();

		StepModel(int number, String recipeName, long remaining, boolean perDose, long trips, boolean active)
		{
			this.number = number;
			this.recipeName = recipeName;
			this.remaining = remaining;
			this.perDose = perDose;
			this.trips = trips;
			this.active = active;
		}
	}

	final String outputKey;
	final String potionName;
	final boolean done;
	final long remaining;
	final double xp;
	final List<StepModel> steps = new ArrayList<>();
	String filterNote = "";

	DetailModel(String outputKey, String potionName, boolean done, long remaining, double xp)
	{
		this.outputKey = outputKey;
		this.potionName = potionName;
		this.done = done;
		this.remaining = remaining;
		this.xp = xp;
	}

	/** Short text fingerprint, so the panel only redraws when something actually changed. */
	String signature()
	{
		StringBuilder sb = new StringBuilder(outputKey).append(done).append(remaining).append(filterNote);
		for (StepModel s : steps)
		{
			sb.append('|').append(s.recipeName).append(s.remaining).append(s.active).append(s.trips)
				.append(s.missing).append(s.slots.size());
			for (SlotModel sl : s.slots)
			{
				sb.append(sl.itemId).append(',');
			}
		}
		return sb.toString();
	}
}
