package dev.travis.skygraph;

import net.minecraft.world.item.ItemStack;

/** The item whose tooltip was most recently built, whether by vanilla or by an overlay mod. */
public final class Hovered {
	private static ItemStack stack;
	private static long at;

	public static void set(ItemStack s) {
		stack = s;
		at = System.currentTimeMillis();
	}

	/** @return the item for the tooltip being drawn now, or null if it is not an item tooltip. */
	public static ItemStack take() {
		ItemStack s = System.currentTimeMillis() - at < 100 ? stack : null;
		stack = null;
		return s;
	}
}
