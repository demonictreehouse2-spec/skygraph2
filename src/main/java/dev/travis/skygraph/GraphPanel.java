package dev.travis.skygraph;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

/** Draws the SkyCofl-style panel next to the cursor. */
public final class GraphPanel {
	private static final int BG = 0xF8222222, BORDER = 0xFF375A7F, GRID = 0xFF555555;
	private static final int BLUE = 0xFF22A7F0, GREEN = 0xFF1E8C1E, ORANGE = 0xFFFFAA00, TEXT = 0xFFFFFFFF, DIM = 0xFF999999;
	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)
			.withZone(ZoneId.systemDefault());

	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
			.withZone(ZoneId.systemDefault());

	private static Prices.Range range = Prices.Range.M3;
	private static long lastScroll;
	private static ItemKey hovered;
	private static long hoveredSince, lastSeen;

	/** Ctrl + scroll while the graph is open. @return true if the scroll was used up. */
	public static boolean scroll(double amount) {
		long now = System.currentTimeMillis();
		if (!Minecraft.getInstance().hasControlDown() || now - lastSeen > 150 || amount == 0) return false;
		if (now - lastScroll > 120) { // trackpads send many tiny events
			lastScroll = now;
			int longest = hovered.rarity() != null ? Prices.Range.M1.ordinal() : Prices.Range.M3.ordinal();
			int next = Math.min(range.ordinal(), longest) + (amount < 0 ? 1 : -1);
			range = Prices.Range.values()[Math.max(0, Math.min(longest, next))];
			hoveredSince = 0;
		}
		return true;
	}

	/** @return true if the panel was drawn and should replace the tooltip. */
	public static boolean draw(GuiGraphicsExtractor g, ItemStack stack, int mouseX, int mouseY) {
		Minecraft mc = Minecraft.getInstance();
		if (!mc.hasControlDown()) return false;
		var ids = Prices.bazaarIds();
		if (ids == null) return false;
		ItemKey key = ItemKey.of(stack, ids);
		if (key == null) return false;

		long now = System.currentTimeMillis();
		if (!key.equals(hovered) || now - lastSeen > 100) {
			hovered = key;
			hoveredSince = now;
		}
		lastSeen = now;

		int w = Math.min(320, g.guiWidth() - 8), h = Math.min(180, g.guiHeight() - 8);
		int x = mouseX + 14;
		if (x + w > g.guiWidth() - 4) x = mouseX - 14 - w;
		x = Math.max(4, x);
		int y = Math.max(4, Math.min(mouseY - h / 2, g.guiHeight() - h - 4));

		g.nextStratum();
		g.fill(x, y, x + w, y + h, BG);
		g.outline(x, y, w, h, BORDER);
		Font font = mc.font;
		g.text(font, font.plainSubstrByWidth(stack.getHoverName().getString(), w - 12), x + 6, y + 6, TEXT);

		// Pets have no 3M data.
		Prices.Range shown = key.rarity() != null && range == Prices.Range.M3 ? Prices.Range.M1 : range;
		int bx = x + w - 6;
		for (int i = Prices.Range.values().length - 1; i >= 0; i--) {
			Prices.Range r = Prices.Range.values()[i];
			if (key.rarity() != null && r == Prices.Range.M3) continue;
			bx -= font.width(r.label) + 6;
			if (r == shown) g.fill(bx - 2, y + 16, bx + font.width(r.label) + 2, y + 27, BORDER);
			g.text(font, r.label, bx, y + 18, r == shown ? TEXT : DIM);
		}

		// A short dwell stops a sweep across the inventory from firing a request per slot.
		CompletableFuture<Prices.Series> f = now - hoveredSince < 200 ? null : Prices.series(key, shown);
		if (f == null || !f.isDone()) {
			message(g, font, "Loading prices...", x, y, w, h);
		} else if (f.isCompletedExceptionally()) {
			message(g, font, "Couldn't load prices (retrying in 30s)", x, y, w, h);
		} else {
			chart(g, font, f.join(), key.bazaar(), shown, x, y, w, h);
		}
		return true;
	}

	private static void message(GuiGraphicsExtractor g, Font font, String s, int x, int y, int w, int h) {
		g.text(font, s, x + (w - font.width(s)) / 2, y + h / 2, DIM);
	}

	private static void chart(GuiGraphicsExtractor g, Font font, Prices.Series s, boolean bazaar,
			Prices.Range shown, int x, int y, int w, int h) {
		double max = 0;
		for (double v : s.main()) if (v > max) max = v;
		for (double v : s.other()) if (v > max) max = v;
		double mainAvg = mean(s.main()), otherAvg = mean(s.other());
		if (s.time().length < 2 || max <= 0) {
			message(g, font, "Not enough price history", x, y, w, h);
			return;
		}
		max = niceCeiling(max);

		String first = bazaar ? "■ Insta-buy" : "■ Avg sale";
		g.text(font, first, x + 6, y + 18, BLUE);
		g.text(font, bazaar ? "■ Insta-sell" : "■ Lowest", x + 14 + font.width(first), y + 18, bazaar ? ORANGE : GREEN);

		int left = x + 40, right = x + w - 8, top = y + 34, bottom = y + h - 38;
		for (int i = 0; i <= 4; i++) {
			int gy = bottom - (bottom - top) * i / 4;
			g.fill(left, gy, right, gy + 1, GRID);
			String label = coins(max * i / 4);
			g.text(font, label, left - 4 - font.width(label), gy - 4, DIM);
		}
		long t0 = s.time()[0], t1 = s.time()[s.time().length - 1];
		for (int i = 0; i <= 3; i++) {
			String label = (shown == Prices.Range.D1 ? TIME : DATE).format(Instant.ofEpochMilli(t0 + (t1 - t0) * i / 3));
			int lx = left + (right - left) * i / 3 - font.width(label) * i / 3;
			g.text(font, label, lx, bottom + 4, DIM);
		}

		double[] blue = bazaar ? s.main() : s.other();
		double[] second = bazaar ? s.other() : s.main();
		line(g, s.time(), second, bazaar ? ORANGE : GREEN, left, right, top, bottom, max);
		line(g, s.time(), blue, BLUE, left, right, top, bottom, max);

		String stats = bazaar
				? "Buy: " + coins(s.current()) + "  Sell: " + coins(s.currentSell())
						+ "  Avg: " + coins(mainAvg) + " / " + coins(otherAvg)
				: "Lowest BIN now: " + coins(s.current()) + "   Avg: " + coins(otherAvg);
		g.text(font, stats, x + 6, y + h - 24, TEXT);
		g.text(font, "Prices by SkyCofl (sky.coflnet.com)", x + 6, y + h - 12, DIM);
	}

	private static double mean(double[] values) {
		double sum = 0;
		int count = 0;
		for (double v : values) if (!Double.isNaN(v)) { sum += v; count++; }
		return count == 0 ? Double.NaN : sum / count;
	}

	/** Connects points column by column; filtered (NaN) points are bridged. */
	private static void line(GuiGraphicsExtractor g, long[] time, double[] value, int color,
			int left, int right, int top, int bottom, double max) {
		long t0 = time[0], range = Math.max(1, time[time.length - 1] - t0);
		int px = -1, py = 0;
		for (int i = 0; i < time.length; i++) {
			if (Double.isNaN(value[i])) continue;
			int x = left + (int) ((right - left - 1) * (time[i] - t0) / range);
			int y = bottom - (int) Math.round((bottom - top) * value[i] / max);
			if (px >= 0) {
				int last = py;
				for (int cx = px; cx <= x; cx++) {
					int cy = x == px ? y : py + (y - py) * (cx - px) / (x - px);
					g.fill(cx, Math.min(last, cy), cx + 1, Math.max(last, cy) + 1, color);
					last = cy;
				}
			}
			px = x;
			py = y;
		}
	}

	private static double niceCeiling(double v) {
		double step = Math.pow(10, Math.floor(Math.log10(v))) / 2;
		return Math.ceil(v * 1.05 / step) * step;
	}

	private static String coins(double v) {
		if (Double.isNaN(v)) return "n/a";
		if (v >= 1e9) return String.format(Locale.ROOT, "%.2fB", v / 1e9);
		if (v >= 1e6) return String.format(Locale.ROOT, "%.1fM", v / 1e6);
		if (v >= 1e3) return String.format(Locale.ROOT, "%.1fk", v / 1e3);
		return String.format(Locale.ROOT, "%.1f", v);
	}
}
