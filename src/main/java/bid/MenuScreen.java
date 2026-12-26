package bid;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.chat.Component;

public class MenuScreen extends Screen {
    MenuScreen() { super(Component.literal("DonutBid")); }

    @Override
    protected void init() {
        var c = DonutBid.cfg;
        button(0, "Change picture", () -> c.picture = (c.picture + 1) % DonutBid.PICTURES.length);
        button(1, "Color: " + DonutBid.COLOR_NAMES[c.theme], () -> c.theme = (c.theme + 1) % DonutBid.COLORS.length);
        button(2, "Position: " + DonutBid.CORNERS[c.corner], () -> c.corner = (c.corner + 1) % 4);
        button(3, "Reset today's profit", DonutBid::reset);
    }

    private void button(int row, String label, Runnable action) {
        addRenderableWidget(Button.builder(Component.literal(label), b -> {
            action.run();
            DonutBid.save();
            rebuildWidgets();
        }).bounds(width / 2 - 100, height / 2 - 40 + row * 24, 200, 20).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        super.extractRenderState(ctx, mouseX, mouseY, delta);
        ctx.item(new ItemStack(DonutBid.PICTURES[DonutBid.cfg.picture]), width / 2 - 8, height / 2 - 66);
        ctx.centeredText(font, "Profit today: "
                + DonutBid.money(DonutBid.cfg.earned - DonutBid.cfg.spent), width / 2, height / 2 + 62, 0xFF55FF55);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
