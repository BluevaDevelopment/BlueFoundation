package net.blueva.foundation.schematic;

import net.blueva.foundation.version.Version;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.inventory.InventoryHolder;

import java.util.List;
import java.util.Map;

/** Restores sign text and container items through the Bukkit API. */
final class BlockEntityRestorer {

    private final ContainerItems items;
    private final int dataVersion;
    private final boolean hexColors = Version.isAtLeast(1, 16);

    BlockEntityRestorer(int dataVersion, boolean flattened) {
        this.dataVersion = dataVersion;
        this.items = new ContainerItems(dataVersion, flattened);
    }

    void restore(Block block, Map<String, Object> data, PasteResult result) {
        org.bukkit.block.BlockState state = block.getState();
        if (state instanceof Sign) {
            sign((Sign) state, data);
        } else if (state instanceof InventoryHolder && data.get("Items") != null) {
            items.fill((InventoryHolder) state, Nbt.list(data.get("Items")), result);
        }
    }

    private void sign(Sign sign, Map<String, Object> data) {
        Map<String, Object> front = Nbt.compound(data.get("front_text"));
        for (int i = 0; i < 4; i++) {
            Object line = front != null ? element(front, i) : data.get("Text" + (i + 1));
            if (line != null) {
                sign.setLine(i, SignText.legacy(line, dataVersion, hexColors));
            }
        }
        back(sign, Nbt.compound(data.get("back_text")));
        sign.update(true, false);
    }

    private static Object element(Map<String, Object> side, int index) {
        List<?> messages = Nbt.list(side.get("messages"));
        return index < messages.size() ? messages.get(index) : null;
    }

    // Two sided signs are 1.20+.
    private void back(Sign sign, Map<String, Object> text) {
        if (text == null) {
            return;
        }
        try {
            Class<?> sideType = Class.forName("org.bukkit.block.sign.Side");
            Object side = sideType.getField("BACK").get(null);
            Object back = Sign.class.getMethod("getSide", sideType).invoke(sign, side);
            java.lang.reflect.Method setLine = Class.forName("org.bukkit.block.sign.SignSide")
                    .getMethod("setLine", int.class, String.class);
            for (int i = 0; i < 4; i++) {
                Object line = element(text, i);
                if (line != null) {
                    setLine.invoke(back, i, SignText.legacy(line, dataVersion, hexColors));
                }
            }
        } catch (ReflectiveOperationException singleSided) {
            // Older servers have no back side to fill.
        }
    }
}
