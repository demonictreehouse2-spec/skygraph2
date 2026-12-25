package dev.travis.skygraph.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.travis.skygraph.GraphPanel;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MouseHandler.class)
public abstract class ScrollMixin {
	/** order 3000 wraps outside NoammAddons (2000), so its overlay doesn't eat the scroll first. */
	@WrapOperation(method = "onScroll", order = 3000, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/gui/screens/Screen;mouseScrolled(DDDD)Z"))
	private boolean skygraph$period(Screen screen, double x, double y, double scrollX, double scrollY,
			Operation<Boolean> original) {
		// Some systems turn a modifier + wheel into horizontal scrolling.
		if (GraphPanel.scroll(scrollY != 0 ? scrollY : scrollX)) return true;
		return original.call(screen, x, y, scrollX, scrollY);
	}
}
