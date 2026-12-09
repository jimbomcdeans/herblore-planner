package com.herbloreplanner.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import org.junit.Test;

public class PlannerTest
{
	private final RecipeBook book = RecipeBook.standard();

	@Test
	public void herbPlanPicksBestPotionAndListsMissingSecondaries()
	{
		Map<String, Long> bank = new LinkedHashMap<>();
		bank.put("Ranarr weed", 200L);
		bank.put("Snape grass", 150L);
		bank.put("Vial of water", 500L);

		PlanResult r = Planner.herbPlan(book, bank, new Settings(40, false, false, false, ""));
		assertEquals(1, r.getEntries().size());
		PlanResult.Entry e = r.getEntries().get(0);
		assertEquals("Prayer potion(3)", e.getRecipe().getName());
		assertEquals(200, e.getCrafts());
		assertEquals(17500, e.getXp(), 0.01);
		assertEquals(Long.valueOf(50), e.getShopping().get("snape grass"));
	}

	@Test
	public void antiVenomChainGoesBackToIrit()
	{
		Map<String, Long> bank = new LinkedHashMap<>();
		bank.put("Grimy irit leaf", 10L);

		PlanResult r = Planner.herbPlan(book, bank, new Settings(90, false, false, false, ""));
		PlanResult.Entry e = r.getEntries().get(0);
		assertEquals("Anti-venom", e.getRecipe().getName());
		assertEquals(30, e.getCrafts()); // 10 antidote++(3) = 30 doses
		assertEquals(Long.valueOf(150), e.getShopping().get("zulrah's scales"));
		assertEquals(Long.valueOf(10), e.getShopping().get("coconut milk"));
	}

	@Test
	public void superCombatUsesBankDosesAndBuysTheRest()
	{
		Map<String, Long> bank = new LinkedHashMap<>();
		bank.put("Torstol", 10L);
		bank.put("Super strength(2)", 6L); // 12 doses

		PlanResult r = Planner.herbPlan(book, bank,
			new Settings(90, true, false, false, "surge potion, zamorak brew"));
		PlanResult.Entry e = r.getEntries().get(0);
		assertEquals("Super combat potion(4)", e.getRecipe().getName());
		assertEquals(Long.valueOf(28), e.getShopping().get("super strength"));
		assertEquals(Long.valueOf(40), e.getShopping().get("super attack"));
	}

	@Test
	public void bankOnlyNeverBuys()
	{
		Map<String, Long> bank = new LinkedHashMap<>();
		bank.put("Avantoe potion (unf)", 30L);
		bank.put("Mort myre fungus", 30L);
		bank.put("Amylase crystal", 60L);

		PlanResult r = Planner.bankOnly(book, bank, new Settings(90, false, false, false, ""));
		assertTrue(r.getTotalShopping().isEmpty());
		assertEquals("Stamina potion", r.getEntries().get(0).getRecipe().getName());
		assertEquals(60, r.getEntries().get(0).getCrafts());
	}

	@Test
	public void leftoverHerbRoundsUpInsteadOfSplitting()
	{
		Map<String, Long> bank = new LinkedHashMap<>();
		bank.put("Snapdragon", 49L);
		bank.put("Super restore(4)", 32L); // 128 doses

		PlanResult r = Planner.herbPlan(book, bank, new Settings(76, false, false, false, ""));
		assertEquals(1, r.getEntries().size());
		assertEquals("Sanfew serum(4)", r.getEntries().get(0).getRecipe().getName());
		assertEquals(49, r.getEntries().get(0).getHerbsUsed());
	}

	@Test
	public void keepPotionsLeavesBankPotionsAlone()
	{
		Map<String, Long> bank = new LinkedHashMap<>();
		bank.put("Snapdragon", 48L);
		bank.put("Super restore(4)", 32L);

		PlanResult r = Planner.herbPlan(book, bank, new Settings(76, false, false, true, ""));
		PlanResult.Entry e = r.getEntries().get(0);
		assertEquals("Sanfew serum(4)", e.getRecipe().getName());
		assertEquals(36, e.getCrafts()); // 48 x 3 doses = 144 doses = 36 sanfews
		assertEquals(Long.valueOf(48), e.getSteps().get(book.producerOf("super restore")));
	}

	@Test
	public void haveListShowsWhatComesFromTheBank()
	{
		Map<String, Long> bank = new LinkedHashMap<>();
		bank.put("Harralander", 424L);
		bank.put("Harralander potion (unf)", 102L);
		bank.put("Vial of water", 1000L);

		PlanResult r = Planner.herbPlan(book, bank, new Settings(76, false, false, false, ""));
		PlanResult.Entry e = r.getEntries().get(0);
		assertEquals("Goading potion(3)", e.getRecipe().getName());
		assertEquals(526, e.getCrafts());
		assertEquals(Long.valueOf(102), e.getFromBank().get("harralander potion (unf)"));
		assertEquals(Long.valueOf(424), e.getFromBank().get("harralander"));
		assertEquals(Long.valueOf(424), e.getFromBank().get("vial of water"));
		assertEquals(Long.valueOf(526), e.getShopping().get("aldarium"));
	}

	@Test
	public void ownSpareDosesAreNotCountedAsBank()
	{
		Map<String, Long> bank = new LinkedHashMap<>();
		bank.put("Snapdragon", 4L); // 12 doses -> 3 sanfews, no spare super restore in the bank

		PlanResult r = Planner.herbPlan(book, bank, new Settings(76, false, false, false, ""));
		PlanResult.Entry e = r.getEntries().get(0);
		assertEquals(null, e.getFromBank().get("super restore"));
	}

	@Test
	public void cheapestRankingAvoidsExpensiveSecondary()
	{
		Map<String, Long> bank = new LinkedHashMap<>();
		bank.put("Harralander", 100L);

		Map<String, Double> prices = new HashMap<>();
		prices.put("aldarium", 35_000.0);         // goading: very expensive secondary
		prices.put("goading potion", 200.0);      // per dose
		prices.put("goat horn dust", 100.0);
		prices.put("combat potion", 50.0);
		prices.put("chocolate dust", 50.0);
		prices.put("energy potion", 30.0);
		prices.put("red spiders' eggs", 150.0);
		prices.put("restore potion", 40.0);
		prices.put("vial of water", 4.0);

		Settings xp = new Settings(76, false, false, false, "");
		assertEquals("Goading potion(3)", Planner.herbPlan(book, bank, xp).getEntries().get(0).getRecipe().getName());

		Settings cheap = new Settings(76, false, false, false, "").withRankBy(Settings.RankBy.COST).withPrices(prices);
		PlanResult.Entry e = Planner.herbPlan(book, bank, cheap).getEntries().get(0);
		assertTrue(!"Goading potion(3)".equals(e.getRecipe().getName()));
		assertTrue(e.getGpPerXp() < 5);
	}

	private static final Predicate<String> STACKS =
		k -> k.equals("zulrah's scales") || k.equals("amylase crystal") || k.equals("lava scale shard");

	@Test
	public void layoutTwoIngredientPotionIs14And14()
	{
		InventoryLayout l = InventoryLayout.of(book, book.producerOf("goading potion"), 526, STACKS);
		assertEquals(14, l.getCraftsPerTrip());
		assertEquals(38, l.getTrips());
		assertEquals(28, l.getSlots().size());
		assertEquals(Long.valueOf(14), l.getPerTrip().get("aldarium"));
	}

	@Test
	public void layoutSuperCombatIsSevenOfEach()
	{
		InventoryLayout l = InventoryLayout.of(book, book.producerOf("super combat potion"), 100, STACKS);
		assertEquals(7, l.getCraftsPerTrip());
		assertEquals("Super attack(4)", l.getItemNames().get("super attack"));
		assertEquals(28, l.getSlots().size());
	}

	@Test
	public void layoutStackableSecondaryTakesOneSlot()
	{
		InventoryLayout l = InventoryLayout.of(book, book.producerOf("anti-venom"), 300, STACKS);
		assertEquals(81, l.getCraftsPerTrip()); // 27 antidote++(3) = 81 doses
		assertEquals(28, l.getSlots().size());
		assertEquals(Long.valueOf(405), l.getPerTrip().get("zulrah's scales"));
		assertEquals("Antidote++(3)", l.getItemNames().get("antidote++"));
	}

	@Test
	public void layoutSmallRemainderFitsOneTrip()
	{
		InventoryLayout l = InventoryLayout.of(book, book.producerOf("super strength"), 2, STACKS);
		assertEquals(2, l.getCraftsPerTrip());
		assertEquals(1, l.getTrips());
		assertEquals(4, l.getSlots().size());
	}

	@Test
	public void boostShowsWhatItUnlocks()
	{
		Map<String, Long> bank = new LinkedHashMap<>();
		bank.put("Torstol", 50L);
		bank.put("Jangerberries", 50L);
		bank.put("Vial of water", 50L);

		Settings at76 = new Settings(76, false, false, false, "");
		double baseXp = Planner.bankOnly(book, bank, at76).getTotalXp();
		List<Planner.BoostOption> opts = Planner.boostOptions(book, bank, at76, true, baseXp, 6);
		assertEquals(1, opts.size());
		assertEquals(2, opts.get(0).getBoost()); // zamorak brew is level 78
		assertTrue(opts.get(0).getUnlocks().get(0).startsWith("Zamorak brew(3)"));
		assertEquals(8750, opts.get(0).getExtraXp(), 0.01);
	}

	@Test
	public void neverRecommendAcceptsPastedLists()
	{
		assertEquals(Arrays.asList("goading potion", "anti-venom", "prayer potion", "super combat potion"),
			Settings.splitList("Goading potion,  Anti-venom\nPrayer potion(4);\tSuper combat potion(4)\n\n"));

		Map<String, Long> bank = new LinkedHashMap<>();
		bank.put("Ranarr weed", 10L);
		PlanResult r = Planner.herbPlan(book, bank, new Settings(40, false, false, false, "Prayer potion(3)\n"));
		assertEquals("Defence potion(3)", r.getEntries().get(0).getRecipe().getName());
	}

	@Test
	public void xpTable()
	{
		assertEquals(13_034_431, Planner.xpForLevel(99));
		assertEquals(99, Planner.levelForXp(13_034_431));
	}
}
