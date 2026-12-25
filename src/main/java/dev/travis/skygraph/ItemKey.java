package dev.travis.skygraph;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import java.util.Locale;
import java.util.Set;

/** What to look up: a SkyCofl item tag, whether it is a bazaar product, and the rarity for pets. */
public record ItemKey(String tag, boolean bazaar, String rarity) {

	/** @return null for anything that is not a recognisable SkyBlock item. */
	public static ItemKey of(ItemStack stack, Set<String> bazaarIds) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		CompoundTag tag = data == null ? new CompoundTag() : data.copyTag();
		if (!tag.contains("id")) tag = tag.getCompoundOrEmpty("ExtraAttributes");
		String id = tag.getString("id").orElse("");

		if (id.equals("PET")) {
			try {
				JsonObject pet = JsonParser.parseString(tag.getString("petInfo").orElse("")).getAsJsonObject();
				return new ItemKey("PET_" + pet.get("type").getAsString(), false, pet.get("tier").getAsString());
			} catch (RuntimeException e) {
				return null;
			}
		}
		if (id.equals("ENCHANTED_BOOK")) {
			CompoundTag ench = tag.getCompoundOrEmpty("enchantments");
			if (ench.keySet().size() == 1) {
				String name = ench.keySet().iterator().next();
				String product = "ENCHANTMENT_" + name.toUpperCase(Locale.ROOT) + "_" + ench.getIntOr(name, 1);
				if (bazaarIds.contains(product)) return new ItemKey(product, true, null);
			}
			return null; // multi-enchant books have no single meaningful price
		}
		if (id.equals("RUNE") || id.equals("UNIQUE_RUNE")) {
			CompoundTag runes = tag.getCompoundOrEmpty("runes");
			if (runes.keySet().isEmpty()) return null;
			return new ItemKey("RUNE_" + runes.keySet().iterator().next(), false, null);
		}
		if (!id.isEmpty()) return new ItemKey(id, bazaarIds.contains(id), null);

		// Bazaar menu icons carry no id, so match their name against the product list.
		String guess = stack.getHoverName().getString().replaceAll("§.", "").trim()
				.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9 ]", "").replace(' ', '_');
		return bazaarIds.contains(guess) ? new ItemKey(guess, true, null) : null;
	}
}
