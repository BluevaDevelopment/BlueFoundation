package net.blueva.foundation.scoreboard;

import net.blueva.foundation.text.minimessage.MiniMessageParser;
import net.blueva.foundation.text.serializer.LegacySerializer;
import org.bukkit.Bukkit;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Array;
import java.lang.reflect.Method;

/**
 * Converts a MiniMessage/legacy string to an NMS chat component for scoreboards.
 *
 * <p>On Paper with native Adventure support it uses
 * {@code io.papermc.paper.adventure.PaperAdventure.asVanilla(Component)} so the
 * full Adventure feature set (gradients, hover events, etc.) works.</p>
 *
 * <p>On Spigot it falls back to BlueFoundation's own parser and
 * {@code CraftChatMessage.fromString(legacy)}. This class never names an Adventure type, so
 * it loads on servers that do not have Adventure; everything that does is in
 * {@link AdventureText}, which is only touched on Paper.</p>
 */
final class ScoreboardComponentConverter {

    private static final boolean PAPER_ADVENTURE_SUPPORT;
    private static final MethodHandle COMPONENT_METHOD;
    private static final Object EMPTY_COMPONENT;

    static {
        boolean paperAdventure = false;
        MethodHandle componentMethod = null;
        Object emptyComponent = null;

        try {
            Class<?> paperAdventureClass = Class.forName("io.papermc.paper.adventure.PaperAdventure");
            Class<?> componentClass = Class.forName("net.kyori.adventure.text.Component");
            Method method = paperAdventureClass.getDeclaredMethod("asVanilla", componentClass);
            componentMethod = MethodHandles.lookup().unreflect(method);
            emptyComponent = componentMethod.invoke(AdventureText.empty());
            paperAdventure = true;
        } catch (Throwable ignored) {
            // Not Paper or Adventure not available; fall back to CraftChatMessage.
        }

        if (!paperAdventure) {
            try {
                Class<?> craftChatMessageClass = Class.forName(Bukkit.getServer().getClass().getPackage().getName() + ".util.CraftChatMessage");
                Method method = craftChatMessageClass.getMethod("fromString", String.class);
                componentMethod = MethodHandles.lookup().unreflect(method);
                emptyComponent = Array.get(componentMethod.invoke(""), 0);
            } catch (Throwable t) {
                throw new ExceptionInInitializerError(t);
            }
        }

        PAPER_ADVENTURE_SUPPORT = paperAdventure;
        COMPONENT_METHOD = componentMethod;
        EMPTY_COMPONENT = emptyComponent;
    }

    private ScoreboardComponentConverter() {
    }

    static Object emptyComponent() {
        return EMPTY_COMPONENT;
    }

    static Object toComponent(String text) {
        if (text == null || text.isEmpty()) {
            return EMPTY_COMPONENT;
        }
        try {
            if (PAPER_ADVENTURE_SUPPORT) {
                return COMPONENT_METHOD.invoke(AdventureText.parse(text));
            }
            String legacy = LegacySerializer.serialize(MiniMessageParser.parse(text));
            return Array.get(COMPONENT_METHOD.invoke(legacy), 0);
        } catch (Throwable t) {
            throw new RuntimeException("Failed to convert scoreboard text to component: " + text, t);
        }
    }

    /** The only place that names Adventure types; loaded lazily, and only on Paper. */
    private static final class AdventureText {
        private AdventureText() {
        }

        static Object empty() {
            return net.kyori.adventure.text.Component.empty();
        }

        static Object parse(String text) {
            if (text.indexOf('\u00A7') >= 0) {
                // Scoreboard empty-line entries and other pre-colored strings use section codes.
                return net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection().deserialize(text);
            }
            if (text.indexOf('&') >= 0) {
                return net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacyAmpersand().deserialize(text);
            }
            return net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().deserialize(text);
        }
    }
}
