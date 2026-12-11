package mbs;

import java.lang.reflect.Method;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.gui.inventory.GuiContainerCreative;
import net.minecraft.inventory.ClickType;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.Slot;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.config.Configuration;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import org.apache.logging.log4j.Logger;
import org.lwjgl.input.Mouse;

@Mod(modid="mousebuttonswap", name="Mouse Button Swap", version="1.0.1", clientSideOnly=true, acceptedMinecraftVersions="[1.12.2]")
public class MouseButtonSwap {
    Logger logger;
    boolean enabled = true;
    boolean skipIfHolding = true;
    String[] blacklist = new String[0];
    String[] badSlots = new String[]{"fake", "ghost", "phantom"};
    boolean warned;

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        this.logger = event.getModLog();
        Configuration config = new Configuration(event.getSuggestedConfigurationFile());
        try {
            config.load();
            this.enabled = config.getBoolean("enabled", "general", true, "Turn the mod on or off");
            this.skipIfHolding = config.getBoolean("skipWhenHoldingItem", "general", true, "Do nothing while holding an item on the cursor");
            this.blacklist = config.getStringList("guiBlacklist", "general", new String[0], "GUI class names to ignore");
            this.badSlots = config.getStringList("slotClassKeywords", "general", new String[]{"fake", "ghost", "phantom"}, "Slot classes containing these words are ignored");
        } catch (Exception e) {
            this.logger.error("config failed to load, using defaults", e);
        } finally {
            if (config.hasChanged()) {
                config.save();
            }
        }
        MinecraftForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent
    public void onMouse(GuiScreenEvent.MouseInputEvent.Pre event) {
        try {
            this.doSwap(event);
        } catch (Exception | LinkageError e) {
            if (!this.warned) {
                this.warned = true;
                this.logger.error("mouse button swap broke", e);
            }
        }
    }

    private void doSwap(GuiScreenEvent.MouseInputEvent.Pre event) {
        if (!this.enabled || event.isCanceled()) return;
        if (!(event.getGui() instanceof GuiContainer)) return;
        if (!Mouse.getEventButtonState()) return;

        int button = Mouse.getEventButton();
        if (button < 2) return;

        Minecraft mc = Minecraft.getMinecraft();
        if (mc.player == null || mc.playerController == null) return;
        if (this.skipIfHolding && !mc.player.inventory.getItemStack().isEmpty()) return;

        GuiContainer gui = GuiContainer.class.cast(event.getGui());
        boolean creative = gui instanceof GuiContainerCreative;
        String guiName = gui.getClass().getName();
        for (String s : this.blacklist) {
            if ((s = s.trim()).isEmpty() || !guiName.startsWith(s)) continue;
            return;
        }

        int hotbar = -1;
        for (int i = 0; i < 9 && i < mc.gameSettings.keyBindsHotbar.length; ++i) {
            if (!mc.gameSettings.keyBindsHotbar[i].isActiveAndMatches(button - 100)) continue;
            hotbar = i;
            break;
        }
        if (hotbar == -1) return;

        Container container = gui.inventorySlots;
        if (container == null || (!creative && container != mc.player.openContainer)) return;
        Slot slot = gui.getSlotUnderMouse();
        if (slot == null || !slot.isEnabled()) return;

        int id = creative ? container.inventorySlots.indexOf(slot) : slot.slotNumber;
        if (id < 0 || id >= container.inventorySlots.size() || container.inventorySlots.get(id) != slot) return;

        String name = slot.getClass().getSimpleName().toLowerCase();
        for (String k : this.badSlots) {
            if ((k = k.trim().toLowerCase()).isEmpty() || !name.contains(k)) continue;
            return;
        }

        if (creative) {
            if (!mc.player.inventory.getItemStack().isEmpty()) return;
            try {
                Method method;
                try {
                    method = GuiContainerCreative.class.getDeclaredMethod(
                        "func_184098_a", Slot.class, int.class, int.class, ClickType.class);
                } catch (NoSuchMethodException e) {
                    method = GuiContainerCreative.class.getDeclaredMethod(
                        "handleMouseClick", Slot.class, int.class, int.class, ClickType.class);
                }
                method.setAccessible(true);
                method.invoke(gui, slot, id, hotbar, ClickType.SWAP);
                event.setCanceled(true);
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException(e);
            }
            return;
        }

        event.setCanceled(true);
        if (slot.inventory == mc.player.inventory && slot.getSlotIndex() == hotbar) return;
        mc.playerController.windowClick(container.windowId, id, hotbar, ClickType.SWAP, mc.player);
    }
}
