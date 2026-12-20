package net.blueva.foundation.schematic;

import net.blueva.foundation.menus.bedrock.Json;

import java.util.Locale;
import java.util.Map;

/** Flattens a sign line, stored as plain text, JSON or an NBT component, to legacy text. */
final class SignText {

    private static final String[] COLORS = {
            "black", "dark_blue", "dark_green", "dark_aqua", "dark_red", "dark_purple", "gold", "gray",
            "dark_gray", "blue", "green", "aqua", "red", "light_purple", "yellow", "white"};
    private static final String[] FORMATS = {"obfuscated", "bold", "strikethrough", "underlined", "italic"};
    private static final char SECTION = '\u00a7';
    private static final int FIRST_NBT_TEXT = 4290; // 1.21.5

    private SignText() {
    }

    static String legacy(Object line, int dataVersion, boolean hexColors) {
        Object component = line;
        if (line instanceof String && dataVersion < FIRST_NBT_TEXT) {
            String text = (String) line;
            if (text.startsWith("{") || text.startsWith("[") || text.startsWith("\"")) {
                try {
                    component = Json.parse(text);
                } catch (IllegalArgumentException notJson) {
                    component = text;
                }
            } else if (text.equals("null")) {
                component = "";
            }
        }
        StringBuilder out = new StringBuilder();
        append(out, component, "", hexColors);
        return out.toString();
    }

    private static void append(StringBuilder out, Object component, String inherited, boolean hexColors) {
        if (component instanceof Iterable) {
            for (Object child : (Iterable<?>) component) {
                append(out, child, inherited, hexColors);
            }
            return;
        }
        if (!(component instanceof Map)) {
            if (component != null) {
                out.append(inherited).append(component);
            }
            return;
        }
        Map<?, ?> map = (Map<?, ?>) component;
        String codes = codes(map, inherited, hexColors);
        Object text = map.get("text") != null ? map.get("text")
                : map.get("") != null ? map.get("") : map.get("translate");
        if (text != null && !text.toString().isEmpty()) {
            if (codes.isEmpty() && out.indexOf(String.valueOf(SECTION)) >= 0) {
                out.append(SECTION).append('r');
            }
            out.append(codes).append(text);
        }
        append(out, map.get("extra"), codes, hexColors);
    }

    private static String codes(Map<?, ?> map, String inherited, boolean hexColors) {
        StringBuilder codes = new StringBuilder();
        Object color = map.get("color");
        if (color != null) {
            color(codes, color.toString().toLowerCase(Locale.ROOT), hexColors);
        } else {
            codes.append(inherited);
        }
        for (int i = 0; i < FORMATS.length; i++) {
            Object flag = map.get(FORMATS[i]);
            boolean on = Boolean.TRUE.equals(flag)
                    || (flag instanceof Number && ((Number) flag).intValue() != 0);
            if (on) {
                codes.append(SECTION).append("klmno".charAt(i));
            }
        }
        return codes.toString();
    }

    private static void color(StringBuilder codes, String color, boolean hexColors) {
        if (color.startsWith("#") && color.length() == 7 && hexColors) {
            codes.append(SECTION).append('x');
            for (int i = 1; i < 7; i++) {
                codes.append(SECTION).append(color.charAt(i));
            }
            return;
        }
        for (int i = 0; i < COLORS.length; i++) {
            if (COLORS[i].equals(color)) {
                codes.append(SECTION).append(Integer.toHexString(i));
            }
        }
    }
}
