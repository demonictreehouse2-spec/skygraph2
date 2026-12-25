package dev.travis.skygraph.mixin;

import dev.travis.skygraph.Hovered;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(Screen.class)
public abstract class ScreenMixin {
	@Inject(method = "getTooltipFromItem", at = @At("HEAD"))
	private static void skygraph$remember(Minecraft minecraft, ItemStack stack,
			CallbackInfoReturnable<List<Component>> cir) {
		Hovered.set(stack);
	}
}
