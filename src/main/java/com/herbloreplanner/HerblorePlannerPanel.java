package com.herbloreplanner;

import com.herbloreplanner.engine.PlanResult;
import com.herbloreplanner.engine.Planner;
import com.herbloreplanner.engine.Recipe;
import com.herbloreplanner.engine.RecipeBook;
import com.herbloreplanner.engine.Settings;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JToggleButton;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.util.AsyncBufferedImage;

/**
 * The side panel. It only draws what the plugin gives it: the plan list (showResult), the setup
 * view for one potion (showDetail) or a message (showMessage). Text is built as simple HTML.
 */
class HerblorePlannerPanel extends PluginPanel
{
	/** Width of wrapped text, in pixels. */
	private static final int TEXT_WIDTH = 160;

	// Colours, as HTML hex codes for text and as a Color for borders.
	private static final String GREEN = "#7ec97e";
	private static final String GOLD = "#e6c35c";
	private static final String GREY = "#a5a5a5";
	private static final String RED = "#e07a6a";
	private static final Color GOLD_COLOR = Color.decode(GOLD);

	private static final NumberFormat FMT = NumberFormat.getIntegerInstance(Locale.US);

	private final HerblorePlannerPlugin plugin;
	private final RecipeBook book;

	private final JToggleButton herbButton = new JToggleButton("Best + buy");
	private final JToggleButton bankButton = new JToggleButton("Bank only");
	private final JLabel status = new JLabel();
	private final JPanel results = new JPanel();

	// Options. They write to the plugin's config, so RuneLite's settings menu stays in sync.
	private final JButton optionsToggle = new JButton();
	private final JPanel options = new JPanel();
	private final JComboBox<HerblorePlannerConfig.RankBy> rankBy = new JComboBox<>(HerblorePlannerConfig.RankBy.values());
	private final JCheckBox boosted = new JCheckBox("Use boosted level");
	private final JCheckBox keepPotions = new JCheckBox("Keep finished potions in bank");
	private final JCheckBox buyIntermediates = new JCheckBox("Buy intermediate potions");
	private final JCheckBox buyUnfinished = new JCheckBox("Buy unfinished potions");
	private final JCheckBox showPrices = new JCheckBox("Show GE prices");
	private final JCheckBox filterBank = new JCheckBox("Filter bank in setup view");
	private final JTextArea excluded = new JTextArea(2, 1);
	/** Saves the "Never recommend" list a moment after you stop typing. */
	private final Timer excludedApply = new Timer(800, e -> set("excluded", String.join(", ", Settings.splitList(excluded.getText()))));

	/** True while we copy the config into the controls, so that doesn't count as you changing them. */
	private boolean syncing;
	/** Fingerprint of the setup view on screen, so it's only redrawn when something changed. */
	private String lastDetailSig;

	HerblorePlannerPanel(HerblorePlannerPlugin plugin, RecipeBook book)
	{
		this.plugin = plugin;
		this.book = book;

		setBorder(new EmptyBorder(8, 8, 8, 8));
		setBackground(ColorScheme.DARK_GRAY_COLOR);
		setLayout(new BorderLayout(0, 6));

		JPanel top = new JPanel();
		top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
		top.setOpaque(false);

		JLabel title = new JLabel("Herblore Planner");
		title.setFont(FontManager.getRunescapeBoldFont());
		title.setAlignmentX(Component.LEFT_ALIGNMENT);
		top.add(title);
		top.add(Box.createVerticalStrut(6));

		// The two mode buttons.
		JPanel modes = new JPanel(new GridLayout(1, 2, 4, 0));
		modes.setOpaque(false);
		modes.setAlignmentX(Component.LEFT_ALIGNMENT);
		modes.setMaximumSize(new Dimension(Integer.MAX_VALUE, 28));
		ButtonGroup group = new ButtonGroup();
		group.add(herbButton);
		group.add(bankButton);
		herbButton.setFocusable(false);
		bankButton.setFocusable(false);
		herbButton.setToolTipText(tip("Best XP potion for each herb you have, plus everything you need to buy"));
		bankButton.setToolTipText(tip("Only what you can make right now from your bank and inventory"));
		herbButton.addActionListener(e -> set("mode", HerblorePlannerConfig.Mode.HERB_PLAN));
		bankButton.addActionListener(e -> set("mode", HerblorePlannerConfig.Mode.BANK_ONLY));
		modes.add(herbButton);
		modes.add(bankButton);
		top.add(modes);
		top.add(Box.createVerticalStrut(4));

		buildOptions(top);
		top.add(Box.createVerticalStrut(6));

		status.setFont(FontManager.getRunescapeSmallFont());
		status.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		status.setAlignmentX(Component.LEFT_ALIGNMENT);
		top.add(status);

		results.setLayout(new BoxLayout(results, BoxLayout.Y_AXIS));
		results.setOpaque(false);

		add(top, BorderLayout.NORTH);
		add(results, BorderLayout.CENTER);

		showMessage("Open your bank to get recommendations.");
	}

	// ---------------------------------------------------------------- options

	private void buildOptions(JPanel top)
	{
		optionsToggle.setFont(FontManager.getRunescapeSmallFont());
		optionsToggle.setFocusable(false);
		optionsToggle.setBorderPainted(false);
		optionsToggle.setContentAreaFilled(false);
		optionsToggle.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		optionsToggle.setHorizontalAlignment(JButton.LEFT);
		optionsToggle.setBorder(new EmptyBorder(2, 0, 2, 0));
		optionsToggle.setAlignmentX(Component.LEFT_ALIGNMENT);
		optionsToggle.addActionListener(e -> setOptionsVisible(!options.isVisible()));
		top.add(optionsToggle);

		options.setLayout(new BoxLayout(options, BoxLayout.Y_AXIS));
		options.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		options.setBorder(new EmptyBorder(6, 6, 6, 6));
		options.setAlignmentX(Component.LEFT_ALIGNMENT);

		// Rank by: a label and a drop-down on one row.
		rankBy.setFocusable(false);
		rankBy.setToolTipText(tip("Most XP per herb, or cheapest GP per XP (GE cost of what you'd buy minus what the potions sell for)"));
		rankBy.addActionListener(e -> set("rankBy", rankBy.getSelectedItem()));
		JPanel rankRow = new JPanel(new BorderLayout(6, 0));
		rankRow.setOpaque(false);
		rankRow.setAlignmentX(Component.LEFT_ALIGNMENT);
		rankRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 24));
		rankRow.add(small("Rank by"), BorderLayout.WEST);
		rankRow.add(rankBy, BorderLayout.CENTER);
		options.add(rankRow);
		options.add(Box.createVerticalStrut(4));

		addCheckBox(boosted, "useBoostedLevel", "Count temporary boosts such as botanical pie");
		addCheckBox(keepPotions, "keepPotions", "Never use finished potions already in your bank, e.g. your PvM restores");
		addCheckBox(buyIntermediates, "buyIntermediates", "Buy potions like Super attack(4) instead of making them");
		addCheckBox(buyUnfinished, "buyUnfinished", "Buy unfinished potions instead of herb + vial of water");
		addCheckBox(showPrices, "showPrices", "Show GE prices on the shopping lists, and gp/xp on each card");
		addCheckBox(filterBank, "filterBank", "When you open a potion's setup, the bank shows only that step's items");

		// "Never recommend": a small outlined text box. Takes commas or new lines, so lists can be pasted.
		options.add(Box.createVerticalStrut(4));
		JLabel exLabel = small("Never recommend (type or paste)");
		exLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
		options.add(exLabel);
		options.add(Box.createVerticalStrut(4));
		excluded.setLineWrap(true);
		excluded.setWrapStyleWord(true);
		excluded.setFont(FontManager.getRunescapeSmallFont());
		excluded.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		excluded.setBackground(ColorScheme.DARK_GRAY_COLOR);
		excluded.setCaretColor(ColorScheme.LIGHT_GRAY_COLOR);
		excluded.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createLineBorder(ColorScheme.MEDIUM_GRAY_COLOR, 1),
			new EmptyBorder(3, 4, 3, 4)));
		excluded.setToolTipText(tip("Potions to skip. Separate with commas or new lines, or paste a list. "
			+ "Applies a moment after you stop typing."));
		excludedApply.setRepeats(false);
		excluded.getDocument().addDocumentListener(new DocumentListener()
		{
			@Override
			public void insertUpdate(DocumentEvent e)
			{
				changed();
			}

			@Override
			public void removeUpdate(DocumentEvent e)
			{
				changed();
			}

			@Override
			public void changedUpdate(DocumentEvent e)
			{
				changed();
			}

			private void changed()
			{
				if (!syncing)
				{
					excludedApply.restart();
				}
			}
		});
		JPanel exWrap = new JPanel(new BorderLayout());
		exWrap.setOpaque(false);
		exWrap.setAlignmentX(Component.LEFT_ALIGNMENT);
		exWrap.add(excluded, BorderLayout.CENTER);
		exWrap.setMaximumSize(new Dimension(Integer.MAX_VALUE, exWrap.getPreferredSize().height));
		options.add(exWrap);

		options.setMaximumSize(new Dimension(Integer.MAX_VALUE, options.getPreferredSize().height));
		top.add(options);
		setOptionsVisible(true);
	}

	private void setOptionsVisible(boolean visible)
	{
		options.setVisible(visible);
		optionsToggle.setText((visible ? "▾" : "▸") + " Options");
		revalidate();
	}

	private void addCheckBox(JCheckBox box, String configKey, String tooltip)
	{
		box.setOpaque(false);
		box.setFocusable(false);
		box.setFont(FontManager.getRunescapeSmallFont());
		box.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		box.setToolTipText(tip(tooltip));
		box.setAlignmentX(Component.LEFT_ALIGNMENT);
		box.addActionListener(e -> set(configKey, box.isSelected()));
		options.add(box);
	}

	/** Saves a setting, unless we're only copying the config into the controls. */
	private void set(String configKey, Object value)
	{
		if (!syncing && value != null)
		{
			plugin.setConfig(configKey, value);
		}
	}

	/** Copies the current config into the buttons and controls (e.g. after a change in the settings menu). */
	private void syncControls()
	{
		HerblorePlannerConfig c = plugin.getConfig();
		if (c == null)
		{
			return;
		}
		syncing = true;
		try
		{
			herbButton.setSelected(c.mode() == HerblorePlannerConfig.Mode.HERB_PLAN);
			bankButton.setSelected(c.mode() == HerblorePlannerConfig.Mode.BANK_ONLY);
			rankBy.setSelectedItem(c.rankBy());
			boosted.setSelected(c.useBoostedLevel());
			keepPotions.setSelected(c.keepPotions());
			buyIntermediates.setSelected(c.buyIntermediates());
			buyUnfinished.setSelected(c.buyUnfinished());
			showPrices.setSelected(c.showPrices());
			filterBank.setSelected(c.filterBank());
			// Don't overwrite the box while you're typing in it.
			if (!excluded.isFocusOwner() && !excludedApply.isRunning())
			{
				excluded.setText(c.excluded());
			}
		}
		finally
		{
			syncing = false;
		}
	}

	// ---------------------------------------------------------------- what the plugin calls

	void showMessage(String message)
	{
		lastDetailSig = null;
		syncControls();
		status.setText("");
		results.removeAll();
		addCard(card(html(color(GREY, esc(message)))));
		revalidate();
		repaint();
	}

	/**
	 * Shows the plan list.
	 *
	 * @param prices      GE price per item you'd buy (empty when prices are off)
	 * @param showGpPerXp whether to show gp/xp on the cards
	 * @param spend       total cost of the shopping list, or -1 to leave it out
	 * @param boosts      what a temporary boost would unlock
	 */
	void showResult(HerblorePlannerConfig.Mode mode, PlanResult result, String levelNote, int currentXp,
		Map<String, Long> prices, boolean showGpPerXp, long spend, List<Planner.BoostOption> boosts)
	{
		lastDetailSig = null;
		syncControls();
		results.removeAll();
		boolean herbMode = mode == HerblorePlannerConfig.Mode.HERB_PLAN;

		// Summary line at the top.
		double total = result.getTotalXp();
		String summary = esc(levelNote) + " &middot; " + color(GREEN, "+" + FMT.format(Math.round(total)) + " xp")
			+ " &rarr; level " + Planner.levelForXp(currentXp + total);
		if (spend >= 0 && total > 0)
		{
			summary += "<br>To buy: " + color(GOLD, gp(spend)) + " " + color(GREY, "(to use all the herbs in your bank)");
		}
		status.setText(html(summary));

		if (!boosts.isEmpty())
		{
			StringBuilder b = new StringBuilder("<b>With a boost</b> " + color(GREY, "(botanical pie: +4)") + "<br>");
			for (Planner.BoostOption o : boosts)
			{
				b.append(color(GOLD, "+" + o.getBoost())).append(" &rarr; ").append(esc(String.join(", ", o.getUnlocks())))
					.append(" &middot; ").append(color(GREEN, "+" + FMT.format(Math.round(o.getExtraXp())) + " xp")).append("<br>");
			}
			addCard(card(html(b.toString())));
		}

		if (result.getEntries().isEmpty())
		{
			addCard(card(html(color(GREY, herbMode
				? "No herbs in your bank that you can use at this level."
				: "Nothing you can fully make from your bank and inventory right now. Try \"Best + buy\" to see what to buy."))));
		}

		// Pinned potions first (still biggest XP first among themselves), then the rest.
		Set<String> pinned = plugin.getPinned();
		List<PlanResult.Entry> ordered = new ArrayList<>();
		for (PlanResult.Entry e : result.getEntries())
		{
			if (pinned.contains(e.getRecipe().getOutput()))
			{
				ordered.add(e);
			}
		}
		for (PlanResult.Entry e : result.getEntries())
		{
			if (!pinned.contains(e.getRecipe().getOutput()))
			{
				ordered.add(e);
			}
		}
		for (PlanResult.Entry e : ordered)
		{
			String key = e.getRecipe().getOutput();
			JPanel c = card(entryHtml(e, herbMode, prices, showGpPerXp));
			addCardHeader(c, key, pinned.contains(key));
			addCard(c);
		}

		if (herbMode && !result.getTotalShopping().isEmpty())
		{
			addCard(card(html(shoppingHtml("Total shopping list", result.getTotalShopping(), prices, true))));
		}

		if (!result.getNotes().isEmpty())
		{
			StringBuilder sb = new StringBuilder("<b>Can't use yet</b><br>");
			for (String n : result.getNotes())
			{
				sb.append(color(GREY, esc(n))).append("<br>");
			}
			addCard(card(html(sb.toString())));
		}

		revalidate();
		repaint();
	}

	/** Shows the setup view for one potion: an inventory layout for each step. */
	void showDetail(DetailModel d)
	{
		String sig = d.signature();
		if (sig.equals(lastDetailSig))
		{
			return;
		}
		lastDetailSig = sig;
		syncControls();
		status.setText("");
		results.removeAll();

		JButton back = linkButton("◂ Back to list", ColorScheme.LIGHT_GRAY_COLOR);
		back.setAlignmentX(Component.LEFT_ALIGNMENT);
		back.addActionListener(ev -> plugin.closeDetail());
		results.add(back);
		results.add(Box.createVerticalStrut(4));

		String title = "<b>" + color(GOLD, esc(d.potionName)) + "</b>";
		if (d.done)
		{
			title += "<br>" + color(GREEN, "All done! Nothing left to make with what you have.");
		}
		else
		{
			title += " &times;" + FMT.format(d.remaining) + "<br>" + color(GREEN, FMT.format(Math.round(d.xp)) + " xp")
				+ "<br>" + color(GREY, esc(d.filterNote));
		}
		addCard(card(html(title)));

		for (DetailModel.StepModel st : d.steps)
		{
			addCard(stepCard(st));
		}
		revalidate();
		repaint();
	}

	// ---------------------------------------------------------------- cards

	private String entryHtml(PlanResult.Entry e, boolean herbMode, Map<String, Long> prices, boolean showGpPerXp)
	{
		Recipe r = e.getRecipe();
		StringBuilder sb = new StringBuilder();
		sb.append("<b>").append(color(GOLD, esc(r.getName()))).append("</b> &times;")
			.append(FMT.format(e.getCrafts())).append(r.isPerDose() ? " doses" : "").append("<br>");
		if (herbMode && e.getHerbName() != null)
		{
			sb.append("from ").append(FMT.format(e.getHerbsUsed())).append(' ').append(esc(e.getHerbName()))
				.append(" &middot; ").append(Math.round(e.getXpPerHerb())).append(" xp/herb<br>");
		}

		sb.append(color(GREEN, FMT.format(Math.round(e.getXp())) + " xp"));
		boolean gpShown = showGpPerXp && !Double.isNaN(e.getGpPerXp());
		if (gpShown)
		{
			sb.append(" &middot; ").append(Planner.gpPerXpLabel(e.getGpPerXp()));
		}
		sb.append("<br>");
		if (gpShown && !e.isPricesComplete())
		{
			sb.append(color(GREY, "(some items have no GE price)")).append("<br>");
		}

		// Every step with its ingredients, e.g. "136 Dwarf weed potion (unf) + 136 Wine of zamorak".
		sb.append("<br><b>Steps</b><br>");
		int i = 1;
		for (Map.Entry<Recipe, Long> s : e.getSteps().entrySet())
		{
			Recipe step = s.getKey();
			long crafts = s.getValue();
			sb.append(i++).append(". ").append(esc(step.getName())).append(" &times;")
				.append(FMT.format(crafts)).append(step.isPerDose() ? " doses" : "").append("<br>");
			List<String> parts = new ArrayList<>();
			for (Map.Entry<String, Integer> in : step.getInputs().entrySet())
			{
				parts.add(FMT.format(crafts * in.getValue()) + " " + book.displayName(in.getKey())
					+ (book.isDosed(in.getKey()) ? " doses" : ""));
			}
			sb.append("<div style='margin-left:10px;color:").append(GREY).append("'>")
				.append(esc(String.join(" + ", parts))).append("</div>");
		}

		if (herbMode)
		{
			sb.append("<br>");
			if (e.getShopping().isEmpty())
			{
				sb.append(color(GREEN, "You have everything already.")).append("<br>");
			}
			else
			{
				sb.append(shoppingHtml("Buy", e.getShopping(), prices, false));
			}
			if (!e.getFromBank().isEmpty())
			{
				sb.append("<br><b>Have</b> ").append(color(GREY, "(bank + inventory)")).append("<br>");
				for (Map.Entry<String, Long> it : e.getFromBank().entrySet())
				{
					sb.append(FMT.format(it.getValue())).append(" &times; ").append(esc(book.displayName(it.getKey())))
						.append(book.isDosed(it.getKey()) ? " doses" : "").append("<br>");
				}
			}
			if (!e.getAlternatives().isEmpty())
			{
				sb.append("<br>").append(color(GREY, "Other options: " + esc(String.join(", ", e.getAlternatives()))));
			}
		}
		return html(sb.toString());
	}

	/** A shopping list: one line per item, with its GE cost if known. */
	private String shoppingHtml(String heading, Map<String, Long> items, Map<String, Long> prices, boolean showTotal)
	{
		StringBuilder sb = new StringBuilder("<b>").append(esc(heading)).append("</b><br>");
		long totalCost = 0;
		boolean allPriced = true;
		for (Map.Entry<String, Long> it : items.entrySet())
		{
			String key = it.getKey();
			long units = book.purchaseUnits(key, it.getValue());
			sb.append(FMT.format(units)).append(" &times; ").append(esc(book.purchaseName(key)));
			Long price = prices.get(key);
			if (price != null && price > 0)
			{
				totalCost += price * units;
				sb.append(" ").append(color(GREY, "(" + gp(price * units) + ")"));
			}
			else
			{
				allPriced = false;
			}
			sb.append("<br>");
		}
		if (showTotal && totalCost > 0)
		{
			sb.append("<br><b>").append(allPriced ? "Total: " : "Total (priced items): ")
				.append(color(GOLD, gp(totalCost))).append("</b>");
		}
		return sb.toString();
	}

	/**
	 * Adds a header to a plan card: "Setup" (opens the setup view) and "Pin to top" / "Unpin".
	 * Pinned cards get a gold outline. Clicking the card's text opens the setup too.
	 */
	private void addCardHeader(JPanel card, String outputKey, boolean pinned)
	{
		JButton setup = linkButton("Setup ▸", GOLD_COLOR);
		setup.setToolTipText(tip("Inventory layout for each step, and filter the bank to those items"));
		setup.addActionListener(ev -> plugin.openDetail(outputKey));

		JButton pin = linkButton(pinned ? "Unpin" : "Pin to top", pinned ? GOLD_COLOR : ColorScheme.LIGHT_GRAY_COLOR);
		pin.setToolTipText(tip(pinned ? "Let this potion move with the XP order again" : "Keep this potion at the top while you work on it"));
		pin.addActionListener(ev -> plugin.togglePin(outputKey));

		JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
		left.setOpaque(false);
		left.add(setup);
		if (pinned)
		{
			JLabel tag = small("  PINNED");
			tag.setForeground(GOLD_COLOR);
			left.add(tag);
			goldOutline(card);
		}

		JPanel header = new JPanel(new BorderLayout());
		header.setOpaque(false);
		header.add(left, BorderLayout.WEST);
		header.add(pin, BorderLayout.EAST);
		card.add(header, BorderLayout.NORTH);

		for (Component child : card.getComponents())
		{
			if (child != header)
			{
				onClick(child, () -> plugin.openDetail(outputKey));
			}
		}
	}

	private JPanel stepCard(DetailModel.StepModel st)
	{
		String h = "<b>Step " + st.number + ":</b> " + esc(st.recipeName) + " &times;" + FMT.format(st.remaining)
			+ (st.perDose ? " doses" : "") + "<br>"
			+ color(GREY, FMT.format(st.trips) + (st.trips == 1 ? " trip" : " trips") + " &middot; per trip: "
			+ esc(String.join(", ", st.perTripLines)));

		// Other steps are shown short; click one to make it the active step.
		if (!st.active)
		{
			JPanel c = card(html(h + "<br>" + color(GOLD, "Click to show this step")));
			onClick(c, () -> plugin.selectStep(st.recipeName));
			for (Component child : c.getComponents())
			{
				onClick(child, () -> plugin.selectStep(st.recipeName));
			}
			return c;
		}

		// The active step: whether your inventory is ready, and the 28-slot inventory grid.
		h += "<br>" + (st.missing.isEmpty()
			? color(GREEN, "✔ Inventory is ready")
			: color(RED, "Still need: " + esc(String.join(", ", st.missing))));
		JPanel c = card(html(h));
		goldOutline(c);

		JPanel grid = new JPanel(new GridLayout(7, 4, 2, 2));
		grid.setOpaque(false);
		grid.setBorder(new EmptyBorder(6, 0, 0, 0));
		for (int i = 0; i < 28; i++)
		{
			JLabel slot = new JLabel();
			slot.setOpaque(true);
			slot.setBackground(ColorScheme.DARK_GRAY_COLOR);
			slot.setHorizontalAlignment(JLabel.CENTER);
			slot.setPreferredSize(new Dimension(36, 32));
			if (i < st.slots.size())
			{
				DetailModel.SlotModel sm = st.slots.get(i);
				slot.setToolTipText(tip(sm.stackable ? sm.quantity + " × " + sm.name : sm.name));
				AsyncBufferedImage img = sm.itemId > 0 ? plugin.itemImage(sm.itemId, sm.quantity, sm.stackable) : null;
				if (img != null)
				{
					img.addTo(slot);
				}
				else
				{
					// No item id known (e.g. untradeable and not in your bank): show the start of the name.
					slot.setFont(FontManager.getRunescapeSmallFont());
					slot.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
					slot.setText(sm.name.length() > 5 ? sm.name.substring(0, 5) : sm.name);
				}
			}
			grid.add(slot);
		}
		JPanel gridRow = new JPanel(new BorderLayout());
		gridRow.setOpaque(false);
		gridRow.add(grid, BorderLayout.WEST);
		c.add(gridRow, BorderLayout.SOUTH);
		return c;
	}

	// ---------------------------------------------------------------- small helpers

	/** A dark box with wrapped text. Its height follows its text, so nothing gets cut off. */
	private static JPanel card(String htmlText)
	{
		JPanel p = new JPanel(new BorderLayout())
		{
			@Override
			public Dimension getMaximumSize()
			{
				return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
			}
		};
		p.setBackground(ColorScheme.DARKER_GRAY_COLOR);
		p.setBorder(new EmptyBorder(8, 8, 8, 8));
		p.setAlignmentX(Component.LEFT_ALIGNMENT);
		JLabel l = small(htmlText);
		l.setVerticalAlignment(JLabel.TOP);
		p.add(l, BorderLayout.CENTER);
		return p;
	}

	/** Adds a card to the list, with a gap below it. */
	private void addCard(JPanel card)
	{
		results.add(card);
		results.add(Box.createVerticalStrut(6));
	}

	private static void goldOutline(JPanel card)
	{
		card.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createLineBorder(GOLD_COLOR, 1),
			new EmptyBorder(7, 7, 7, 7)));
	}

	/** A button that looks like a text link. */
	private static JButton linkButton(String text, Color color)
	{
		JButton b = new JButton(text);
		b.setFont(FontManager.getRunescapeSmallFont());
		b.setFocusable(false);
		b.setBorderPainted(false);
		b.setContentAreaFilled(false);
		b.setForeground(color);
		b.setBorder(new EmptyBorder(0, 0, 2, 0));
		b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		return b;
	}

	private static void onClick(Component c, Runnable action)
	{
		c.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		c.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseClicked(MouseEvent e)
			{
				action.run();
			}
		});
	}

	private static JLabel small(String text)
	{
		JLabel l = new JLabel(text);
		l.setFont(FontManager.getRunescapeSmallFont());
		l.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		return l;
	}

	/** Wraps HTML so it wraps at the panel's text width. */
	private static String html(String body)
	{
		return "<html><body style='width:" + TEXT_WIDTH + "px'>" + body + "</body></html>";
	}

	/** Coloured text. The text must already be escaped with esc(). */
	private static String color(String hex, String text)
	{
		return "<span style='color:" + hex + "'>" + text + "</span>";
	}

	/** Makes text safe to put inside HTML. */
	private static String esc(String s)
	{
		return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}

	/** Tooltips wrap onto narrow lines so they don't run off the edge of the screen. */
	private static String tip(String text)
	{
		return html(esc(text));
	}

	/** 19400000 -> "19.4m", 250000 -> "250k", 6300 -> "6,300 gp". */
	private static String gp(long v)
	{
		if (v >= 10_000_000)
		{
			return String.format(Locale.US, "%.1fm", v / 1_000_000.0);
		}
		if (v >= 100_000)
		{
			return String.format(Locale.US, "%dk", v / 1000);
		}
		return FMT.format(v) + " gp";
	}
}
