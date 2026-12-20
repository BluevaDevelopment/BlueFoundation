package net.blueva.foundation.schematic;

import net.blueva.foundation.version.Version;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Chest;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFactory;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.Map;

/** Rebuilds the items of a container from their NBT. */
final class ContainerItems {

    private static final int FIRST_FLATTENED = 1451; // 17w47a

    private final boolean flattened;
    private final boolean sameEra;
    private final boolean components = Version.isAtLeast(1, 20, 5);

    ContainerItems(int dataVersion, boolean flattened) {
        this.flattened = flattened;
        this.sameEra = flattened == (dataVersion >= FIRST_FLATTENED);
    }

    void fill(InventoryHolder holder, List<?> items, PasteResult result) {
        Inventory inventory = inventory(holder);
        for (Object element : items) {
            Map<String, Object> tag = Nbt.compound(element);
            if (tag == null) {
                continue;
            }
            int slot = Nbt.number(tag.get("Slot"), -1);
            if (slot < 0 || slot >= inventory.getSize()) {
                continue;
            }
            ItemStack stack = stack(tag);
            if (stack == null) {
                result.skippedItems++;
            } else {
                inventory.setItem(slot, stack);
            }
        }
    }

    // A double chest exposes both halves; each half only owns its own 27 slots.
    private static Inventory inventory(InventoryHolder holder) {
        if (holder instanceof Chest) {
            try {
                return (Inventory) Chest.class.getMethod("getBlockInventory").invoke(holder);
            } catch (ReflectiveOperationException ignored) {
                // fall back to the holder's inventory
            }
        }
        return holder.getInventory();
    }

    @SuppressWarnings("deprecation")
    private ItemStack stack(Map<String, Object> tag) {
        String id = id(tag);
        Material material = id == null ? null : material(id);
        if (material == null) {
            return null;
        }
        int count = Nbt.number(tag.get("Count"), Nbt.number(tag.get("count"), 1));
        short damage = (short) Nbt.number(tag.get("Damage"), 0);
        // On 1.13+ a numeric data value only survives as tool damage; otherwise it named another item.
        if (flattened && damage != 0 && material.getMaxDurability() == 0) {
            return null;
        }
        ItemStack stack = new ItemStack(material, count);
        if (damage != 0) {
            stack.setDurability(damage);
        }

        String extra = sameEra ? extra(tag) : null;
        if (extra == null) {
            return stack;
        }
        try {
            if (!components) {
                return Bukkit.getUnsafe().modifyItemStack(stack, extra);
            }
            // 1.20.5+: the item factory parses the whole "id[components]" form on every release.
            ItemStack built = (ItemStack) ItemFactory.class.getMethod("createItemStack", String.class)
                    .invoke(Bukkit.getItemFactory(), id(tag) + extra);
            built.setAmount(stack.getAmount());
            return built;
        } catch (Throwable unreadable) {
            return stack;
        }
    }

    private static String id(Map<String, Object> tag) {
        return Nbt.string(tag.get("id"));
    }

    private String extra(Map<String, Object> tag) {
        if (!components) {
            Map<String, Object> legacy = Nbt.compound(tag.get("tag"));
            return legacy == null || legacy.isEmpty() ? null : Snbt.write(legacy);
        }
        Map<String, Object> map = Nbt.compound(tag.get("components"));
        if (map == null || map.isEmpty()) {
            return null;
        }
        StringBuilder out = new StringBuilder("[");
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            out.append(out.length() == 1 ? "" : ",")
                    .append(entry.getKey()).append('=').append(Snbt.write(entry.getValue()));
        }
        return out.append(']').toString();
    }

    private Material material(String id) {
        if (id.equals("minecraft:air")) {
            return null;
        }
        if (flattened) {
            // Reflective, so plugins without an api-version are not handed legacy materials.
            try {
                return (Material) Material.class.getMethod("matchMaterial", String.class).invoke(null, id);
            } catch (ReflectiveOperationException exception) {
                return null;
            }
        }
        try {
            Object unsafe = Bukkit.class.getMethod("getUnsafe").invoke(null);
            Object material = Class.forName("org.bukkit.UnsafeValues")
                    .getMethod("getMaterialFromInternalName", String.class).invoke(unsafe, id);
            return (Material) material;
        } catch (ReflectiveOperationException exception) {
            return null;
        }
    }
}
