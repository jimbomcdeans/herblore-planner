package com.herbloreplanner.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * All Herblore data in one place. Plans follow the FIRST input of each recipe back to a herb, so
 * always list the herb (or the potion made from it) first.
 *
 * To add or fix a potion, edit {@link #standard()}.
 *
 * Levels and XP follow the OSRS Wiki Herblore page. Potions that are deliberately left out:
 * divine potions (about 2 XP each, and making them would use up your super combats), Guthix rest,
 * weapon poison+/++, extended stamina, Armadyl brew and the coral potions, plus quest-only
 * potions.
 */
public final class RecipeBook
{
	/** One herb and the keys of each form it comes in. */
	public static final class Herb
	{
		private final String name;
		private final String clean;
		private final String grimy;
		private final String unf;

		Herb(String name, String clean, String grimy, String unf)
		{
			this.name = name;
			this.clean = clean;
			this.grimy = grimy;
			this.unf = unf;
		}

		public String getName()
		{
			return name;
		}

		public String getClean()
		{
			return clean;
		}

		public String getGrimy()
		{
			return grimy;
		}

		public String getUnf()
		{
			return unf;
		}
	}

	private final List<Recipe> recipes = new ArrayList<>();
	private final Map<String, Recipe> producers = new HashMap<>();
	private final List<Herb> herbs = new ArrayList<>();
	private final Set<String> dosed = new HashSet<>();
	private final Map<String, String> displayNames = new HashMap<>();

	public List<Recipe> getRecipes()
	{
		return Collections.unmodifiableList(recipes);
	}

	public List<Herb> getHerbs()
	{
		return Collections.unmodifiableList(herbs);
	}

	public Recipe producerOf(String key)
	{
		return producers.get(key);
	}

	public boolean isDosed(String key)
	{
		return dosed.contains(key);
	}

	/** Proper-case name for a key (falls back to the key itself). */
	public String displayName(String key)
	{
		return displayNames.getOrDefault(key, key);
	}

	/** Every item key the book knows about. */
	public Set<String> allKeys()
	{
		return new HashSet<>(displayNames.keySet());
	}

	/** What you'd actually buy: dosed potions are bought as 4-dose potions, e.g. "Super attack(4)". */
	public String purchaseName(String key)
	{
		return isDosed(key) ? displayName(key) + "(4)" : displayName(key);
	}

	/** How many of {@link #purchaseName} to buy for this many units (doses for potions). */
	public long purchaseUnits(String key, long qty)
	{
		return isDosed(key) ? (qty + 3) / 4 : qty;
	}

	/** Every key that is some form of a herb (grimy, clean or unfinished). */
	public Set<String> allHerbFormKeys()
	{
		Set<String> s = new HashSet<>();
		for (Herb h : herbs)
		{
			s.add(h.clean);
			s.add(h.grimy);
			s.add(h.unf);
		}
		return s;
	}

	// ---------------------------------------------------------------- builders

	private String name(String display)
	{
		String k = Inventory.key(display);
		displayNames.putIfAbsent(k, display);
		return k;
	}

	private void add(Recipe r)
	{
		if (producers.containsKey(r.getOutput()))
		{
			throw new IllegalStateException("Two recipes make " + r.getOutput());
		}
		recipes.add(r);
		producers.put(r.getOutput(), r);
	}

	private void herb(String clean, int cleanLevel, double cleanXp, String unfPrefix, int unfLevel)
	{
		String grimy = "Grimy " + Character.toLowerCase(clean.charAt(0)) + clean.substring(1);
		String unf = unfPrefix + " potion (unf)";
		String cleanKey = name(clean);
		String grimyKey = name(grimy);
		String unfKey = name(unf);
		herbs.add(new Herb(clean, cleanKey, grimyKey, unfKey));

		Map<String, Integer> in = new LinkedHashMap<>();
		in.put(grimyKey, 1);
		add(new Recipe("Clean " + grimy.toLowerCase(), Recipe.Kind.CLEAN, cleanLevel, cleanXp, cleanKey, 1, in, false));

		in = new LinkedHashMap<>();
		in.put(cleanKey, 1);
		in.put(name("Vial of water"), 1);
		add(new Recipe(unf, Recipe.Kind.UNFINISHED, unfLevel, 0, unfKey, 1, in, false));
	}

	/** An unfinished potion not made from herb + vial of water (coconut milk / vial of blood). */
	private void specialUnf(String unf, int level, String... inputs)
	{
		Map<String, Integer> in = new LinkedHashMap<>();
		for (String i : inputs)
		{
			in.put(name(i), 1);
		}
		add(new Recipe(unf, Recipe.Kind.UNFINISHED, level, 0, name(unf), 1, in, false));
	}

	/** Standard potion: inputs (1 each) -> one 3-dose potion. */
	private void potion3(String potion, int level, double xp, String... inputs)
	{
		Map<String, Integer> in = new LinkedHashMap<>();
		for (String i : inputs)
		{
			in.put(name(i), 1);
		}
		String out = name(potion);
		dosed.add(out);
		add(new Recipe(potion + "(3)", Recipe.Kind.POTION, level, xp, out, 3, in, false));
	}

	/** Potion that is upgraded one dose at a time: 1 dose of base + secondaries -> 1 dose. */
	private void perDose(String potion, int level, double xpPerDose, String baseDosed, String secondary, int secondaryPerDose)
	{
		Map<String, Integer> in = new LinkedHashMap<>();
		in.put(name(baseDosed), 1);
		in.put(name(secondary), secondaryPerDose);
		String out = name(potion);
		dosed.add(out);
		add(new Recipe(potion, Recipe.Kind.POTION, level, xpPerDose, out, 1, in, true));
	}

	/** Any recipe with explicit quantities that makes a 4-dose potion. Use name:qty pairs. */
	private void potion4(String potion, int level, double xp, Object... nameQty)
	{
		Map<String, Integer> in = new LinkedHashMap<>();
		for (int i = 0; i < nameQty.length; i += 2)
		{
			in.put(name((String) nameQty[i]), (Integer) nameQty[i + 1]);
		}
		String out = name(potion);
		dosed.add(out);
		add(new Recipe(potion + "(4)", Recipe.Kind.POTION, level, xp, out, 4, in, false));
	}

	// ---------------------------------------------------------------- data

	public static RecipeBook standard()
	{
		RecipeBook b = new RecipeBook();

		// herb, cleaning level, cleaning xp, unf name prefix, unf level
		b.herb("Guam leaf", 3, 2.5, "Guam", 3);
		b.herb("Marrentill", 5, 3.8, "Marrentill", 5);
		b.herb("Tarromin", 11, 5, "Tarromin", 12);
		b.herb("Harralander", 20, 6.3, "Harralander", 22);
		b.herb("Ranarr weed", 25, 7.5, "Ranarr", 30);
		b.herb("Toadflax", 30, 8, "Toadflax", 34);
		b.herb("Irit leaf", 40, 8.8, "Irit", 45);
		b.herb("Avantoe", 48, 10, "Avantoe", 50);
		b.herb("Kwuarm", 54, 11.3, "Kwuarm", 55);
		b.herb("Huasca", 58, 0, "Huasca", 58); // cleaning XP not confirmed, left at 0
		b.herb("Snapdragon", 59, 11.8, "Snapdragon", 63);
		b.herb("Cadantine", 65, 12.5, "Cadantine", 66);
		b.herb("Lantadyme", 67, 13.1, "Lantadyme", 69);
		b.herb("Dwarf weed", 70, 13.8, "Dwarf weed", 72);
		b.herb("Torstol", 75, 15, "Torstol", 78);

		b.specialUnf("Antidote+ (unf)", 68, "Toadflax", "Coconut milk");
		b.specialUnf("Antidote++ (unf)", 79, "Irit leaf", "Coconut milk");
		b.specialUnf("Cadantine blood potion (unf)", 80, "Cadantine", "Vial of blood");

		b.potion3("Attack potion", 3, 25, "Guam potion (unf)", "Eye of newt");
		b.potion3("Antipoison", 5, 37.5, "Marrentill potion (unf)", "Unicorn horn dust");
		b.potion3("Strength potion", 12, 50, "Tarromin potion (unf)", "Limpwurt root");
		b.potion3("Restore potion", 22, 62.5, "Harralander potion (unf)", "Red spiders' eggs");
		b.potion3("Energy potion", 26, 67.5, "Harralander potion (unf)", "Chocolate dust");
		b.potion3("Defence potion", 30, 75, "Ranarr potion (unf)", "White berries");
		b.potion3("Agility potion", 34, 80, "Toadflax potion (unf)", "Toad's legs");
		b.potion3("Combat potion", 36, 84, "Harralander potion (unf)", "Goat horn dust");
		b.potion3("Prayer potion", 38, 87.5, "Ranarr potion (unf)", "Snape grass");
		b.potion3("Super attack", 45, 100, "Irit potion (unf)", "Eye of newt");
		b.potion3("Superantipoison", 48, 106.3, "Irit potion (unf)", "Unicorn horn dust");
		b.potion3("Fishing potion", 50, 112.5, "Avantoe potion (unf)", "Snape grass");
		b.potion3("Super energy", 52, 117.5, "Avantoe potion (unf)", "Mort myre fungus");
		b.potion3("Hunter potion", 53, 120, "Avantoe potion (unf)", "Kebbit teeth dust");
		b.potion3("Goading potion", 54, 132, "Harralander potion (unf)", "Aldarium");
		b.potion3("Super strength", 55, 125, "Kwuarm potion (unf)", "Limpwurt root");
		b.potion3("Prayer regeneration potion", 58, 132, "Huasca potion (unf)", "Aldarium");
		b.potion3("Super restore", 63, 142.5, "Snapdragon potion (unf)", "Red spiders' eggs");
		b.potion3("Super defence", 66, 150, "Cadantine potion (unf)", "White berries");
		b.potion3("Antidote+", 68, 155, "Antidote+ (unf)", "Yew roots");
		b.potion3("Antifire potion", 69, 157.5, "Lantadyme potion (unf)", "Dragon scale dust");
		b.potion3("Ranging potion", 72, 162.5, "Dwarf weed potion (unf)", "Wine of zamorak");
		b.potion3("Magic potion", 76, 172.5, "Lantadyme potion (unf)", "Potato cactus");
		b.potion3("Zamorak brew", 78, 175, "Torstol potion (unf)", "Jangerberries");
		b.potion3("Antidote++", 79, 177.5, "Antidote++ (unf)", "Magic roots");
		b.potion3("Bastion potion", 80, 155, "Cadantine blood potion (unf)", "Wine of zamorak");
		b.potion3("Battlemage potion", 80, 155, "Cadantine blood potion (unf)", "Potato cactus");
		b.potion3("Saradomin brew", 81, 180, "Toadflax potion (unf)", "Crushed nest");
		b.potion3("Surge potion", 81, 185, "Torstol potion (unf)", "Demonic tallow");
		b.potion3("Ancient brew", 85, 190, "Dwarf weed potion (unf)", "Nihil dust");
		b.potion3("Menaphite remedy", 88, 200, "Dwarf weed potion (unf)", "Lily of the sands");

		// Weapon poison is not a dosed potion.
		Map<String, Integer> wp = new LinkedHashMap<>();
		wp.put(b.name("Kwuarm potion (unf)"), 1);
		wp.put(b.name("Dragon scale dust"), 1);
		b.add(new Recipe("Weapon poison", Recipe.Kind.POTION, 60, 137.5, b.name("Weapon poison"), 1, wp, false));

		// Multi-step potions.
		b.potion4("Sanfew serum", 65, 160,
			"Super restore", 4, "Unicorn horn dust", 1, "Snake weed", 1, "Nail beast nails", 1);
		b.perDose("Stamina potion", 77, 25.5, "Super energy", "Amylase crystal", 1);
		b.perDose("Extended antifire", 84, 27.5, "Antifire potion", "Lava scale shard", 1);
		b.perDose("Anti-venom", 87, 30, "Antidote++", "Zulrah's scales", 5);
		b.potion4("Super combat potion", 90, 150,
			"Torstol", 1, "Super attack", 4, "Super strength", 4, "Super defence", 4);
		b.potion4("Super antifire potion", 92, 130,
			"Antifire potion", 4, "Crushed superior dragon bones", 1);
		b.potion4("Anti-venom+", 94, 125, "Torstol", 1, "Anti-venom", 4);
		b.perDose("Extended super antifire", 98, 30, "Super antifire potion", "Lava scale shard", 1);

		return b;
	}
}
