package me.napim.gomod.mixins;

import me.napim.gomod.Main;
import me.napim.gomod.features.PauseMenuButtonFallback;
import me.napim.gomod.util.GuiOpener;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.util.EnumChatFormatting;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Mixin for GuiIngameMenu (Pause Menu) to add a /gomod button.
 * This allows players to quickly access the gomod123 settings GUI from the pause menu.
 */
@Mixin(GuiIngameMenu.class)
public class GuiIngameMenuMixin extends GuiScreen {
    
    private GuiButton gomodButton;
    
    @Inject(method = "initGui", at = @At("RETURN"))
    public void initGuiHook(CallbackInfo ci) {
        me.napim.gomod.features.MixinStatus.pauseMenuActive = true;
        GuiButton existing = PauseMenuButtonFallback.findGomodButton(this.buttonList);
        if (existing != null) {
            this.gomodButton = existing;
            PauseMenuButtonFallback.positionGomodButton(existing, this.buttonList, this.width, this.height);
            return;
        }
        this.gomodButton = PauseMenuButtonFallback.createGomodButton(this.buttonList, this.width, this.height);
        this.buttonList.add(this.gomodButton);
    }

    @Inject(method = {"drawScreen", "func_73863_a"}, at = @At("HEAD"), require = 0)
    private void gomod$beginCompatiblePauseDraw(int mouseX, int mouseY, float partialTicks, CallbackInfo ci) {
        PauseMenuButtonFallback.beginPauseMenuDraw((GuiScreen) (Object) this);
    }

    @Inject(method = {"drawScreen", "func_73863_a"}, at = @At("RETURN"), require = 0)
    private void gomod$drawCompatiblePauseFallback(int mouseX, int mouseY, float partialTicks, CallbackInfo ci) {
        GuiScreen screen = (GuiScreen) (Object) this;
        try {
            if (!PauseMenuButtonFallback.wasPauseMenuOverlayDrawn(screen)) {
                GuiButton button = PauseMenuButtonFallback.findGomodButton(this.buttonList);
                if (button == null) {
                    button = PauseMenuButtonFallback.createGomodButton(this.buttonList, this.width, this.height);
                }
                PauseMenuButtonFallback.positionGomodButton(button, this.buttonList, this.width, this.height);
                button.drawButton(Minecraft.getMinecraft(), mouseX, mouseY);
                PauseMenuButtonFallback.markPauseMenuOverlayDrawn(screen);
            }
        } catch (Throwable ignored) {
        } finally {
            PauseMenuButtonFallback.endPauseMenuDraw(screen);
        }
    }
    
    @Inject(method = "actionPerformed", at = @At("HEAD"), cancellable = true)
    public void actionPerformedHook(GuiButton button, CallbackInfo ci) {
        if (button == this.gomodButton) {
            // Open the gomod123 settings GUI
            try {
                GuiOpener.open("me.napim.gomod.gui.GomodGUI");
            } catch (Exception e) {
                Main.sendMessage(EnumChatFormatting.GOLD + "[gomod] " + EnumChatFormatting.RESET + 
                               EnumChatFormatting.RED + "Error opening settings: " + e.getMessage());
                System.err.println("Error opening gomod123 settings GUI: " + e.getMessage());
                e.printStackTrace();
            }
            ci.cancel(); // Prevent the default action
        }
    }
}
