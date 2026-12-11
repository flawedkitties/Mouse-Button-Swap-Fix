package mbs;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.ReflectionHelper;
import cpw.mods.fml.relauncher.Side;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.gui.inventory.GuiContainerCreative;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.Slot;
import net.minecraftforge.common.config.Configuration;
import org.apache.logging.log4j.Logger;
import org.lwjgl.input.Mouse;
import java.lang.reflect.Method;

@Mod(modid="mousebuttonswap", name="Mouse Button Swap", version="1.0.1", acceptedMinecraftVersions="[1.7.10]")
public class MouseButtonSwap {
    static Logger log;
    static boolean enabled = true;
    static boolean skipIfHolding = true;
    static String[] guiBlacklist = new String[0];
    static String[] slotWords = {"fake", "ghost", "phantom"};
    static boolean warned = false;
    boolean[] was = new boolean[32];

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        log = event.getModLog();
        Configuration config = new Configuration(event.getSuggestedConfigurationFile());
        try {
            config.load();
            enabled = config.getBoolean("enabled", "general", true, "Turn the mod on or off");
            skipIfHolding = config.getBoolean("skipWhenHoldingItem", "general", true, "Do nothing while holding an item on the cursor");
            guiBlacklist = config.getStringList("guiBlacklist", "general", new String[0], "GUI class names to ignore");
            slotWords = config.getStringList("slotClassKeywords", "general", new String[]{"fake", "ghost", "phantom"}, "Slot classes containing these words are ignored");
        } catch (Exception e) {
            log.error("couldn't load config, using defaults", e);
        } finally {
            if (config.hasChanged()) config.save();
        }
        if (event.getSide() == Side.CLIENT) {
            FMLCommonHandler.instance().bus().register(this);
            log.info("[MBS] loaded");
        }
    }

    @SubscribeEvent
    public void onRender(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        try {
            poll();
        } catch (Exception e) {
            fail(e);
        } catch (LinkageError e) {
            fail(e);
        }
    }

    private void fail(Throwable e) {
        if (warned) return;
        warned = true;
        log.error("[MBS] swap failed", e);
    }

    private void poll() throws Exception {
        Minecraft mc = Minecraft.getMinecraft();
        int count = Math.min(Mouse.getButtonCount(), was.length);
        for (int button = 0; button < count; ++button) {
            boolean down = Mouse.isButtonDown(button);
            boolean pressed = down && !was[button];
            was[button] = down;
            if (pressed && button >= 2 && mc.currentScreen instanceof GuiContainer) {
                trySwap(mc, GuiContainer.class.cast(mc.currentScreen), button);
            }
        }
    }

    private static boolean badSlot(Slot slot) {
        Class<?> type = slot.getClass();
        while (type != null && Slot.class.isAssignableFrom(type)) {
            String name = type.getSimpleName().toLowerCase();
            for (String word : slotWords) {
                if (word == null) continue;
                word = word.trim().toLowerCase();
                if (word.length() > 0 && name.contains(word)) return true;
            }
            type = type.getSuperclass();
        }
        return false;
    }

    private static Slot slotUnder(Minecraft mc, GuiContainer gui) {
        int width = gui.width;
        int height = gui.height;
        int mouseX = Mouse.getX() * width / mc.displayWidth;
        int mouseY = height - Mouse.getY() * height / mc.displayHeight - 1;
        Integer guiLeft = (Integer) ReflectionHelper.getPrivateValue(GuiContainer.class, gui, new String[]{"guiLeft", "field_147003_i"});
        Integer guiTop = (Integer) ReflectionHelper.getPrivateValue(GuiContainer.class, gui, new String[]{"guiTop", "field_147009_r"});
        int x = mouseX - guiLeft.intValue();
        int y = mouseY - guiTop.intValue();
        for (Object object : gui.inventorySlots.inventorySlots) {
            Slot slot = Slot.class.cast(object);
            if (x >= slot.xDisplayPosition - 1 && x < slot.xDisplayPosition + 17
                && y >= slot.yDisplayPosition - 1 && y < slot.yDisplayPosition + 17) return slot;
        }
        return null;
    }

    private void trySwap(Minecraft mc, GuiContainer gui, int button) throws Exception {
        if (!enabled) return;
        boolean creative = gui instanceof GuiContainerCreative;
        if (mc.thePlayer == null || mc.playerController == null) return;
        if (skipIfHolding && mc.thePlayer.inventory.getItemStack() != null) return;
        String guiName = gui.getClass().getName();
        for (String s : guiBlacklist) {
            if (s == null) continue;
            s = s.trim();
            if (s.length() > 0 && guiName.startsWith(s)) return;
        }
        int hotbar = -1;
        for (int i = 0; i < 9 && i < mc.gameSettings.keyBindsHotbar.length; ++i) {
            if (mc.gameSettings.keyBindsHotbar[i].getKeyCode() == button - 100) {
                hotbar = i;
                break;
            }
        }
        if (hotbar == -1) return;
        Container container = gui.inventorySlots;
        if (container == null || (!creative && container != mc.thePlayer.openContainer)) return;
        Slot slot = slotUnder(mc, gui);
        if (slot == null || badSlot(slot)) return;
        if (creative) {
            if (mc.thePlayer.inventory.getItemStack() != null) return;
            int id = container.inventorySlots.indexOf(slot);
            if (id < 0) return;
            Method method;
            try {
                method = GuiContainerCreative.class.getDeclaredMethod("func_146984_a", new Class[]{Slot.class, Integer.TYPE, Integer.TYPE, Integer.TYPE});
            } catch (NoSuchMethodException e) {
                method = GuiContainerCreative.class.getDeclaredMethod("handleMouseClick", new Class[]{Slot.class, Integer.TYPE, Integer.TYPE, Integer.TYPE});
            }
            method.setAccessible(true);
            method.invoke(gui, new Object[]{slot, Integer.valueOf(id), Integer.valueOf(hotbar), Integer.valueOf(2)});
            return;
        }
        if ((Object) slot.inventory == mc.thePlayer.inventory && slot.getSlotIndex() == hotbar) return;
        log.info("[MBS] swap slot " + slot.slotNumber + " with hotbar " + hotbar);
        mc.playerController.windowClick(container.windowId, slot.slotNumber, hotbar, 2, mc.thePlayer);
    }
}
