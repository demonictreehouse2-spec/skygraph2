package dev.travis.skygraph.mixin;

import dev.travis.skygraph.GraphPanel;
import dev.travis.skygraph.Hovered;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/** Priority below the default so we cancel before other mods push tooltip scroll/scale transforms. */
@Mixin(value = GuiGraphicsExtractor.class, priority = 500)
public abstract class TooltipMixin {
	@Inject(method = "tooltip", at = @At("HEAD"), cancellable = true)
	private void skygraph$replace(Font font, List<ClientTooltipComponent> lines, int x, int y,
			ClientTooltipPositioner positioner, Identifier style, boolean extraSpace, CallbackInfo ci) {
		ItemStack stack = Hovered.take();
		if (stack != null && GraphPanel.draw((GuiGraphicsExtractor) (Object) this, stack, x, y)) {
			ci.cancel();
		}
	}
}
