package net.blueva.foundation.schematic;

/** Numeric ids and short codes that data used before names took over. */
final class LegacyNames {

    static final String[] DYES = {
            "white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
            "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"};

    // Banner pattern name, then its code before 1.20.5.
    private static final String[] PATTERNS = {
            "base", "b", "square_bottom_left", "bl", "square_bottom_right", "br", "square_top_left", "tl",
            "square_top_right", "tr", "stripe_bottom", "bs", "stripe_top", "ts", "stripe_left", "ls",
            "stripe_right", "rs", "stripe_center", "cs", "stripe_middle", "ms", "stripe_downright", "drs",
            "stripe_downleft", "dls", "small_stripes", "ss", "cross", "cr", "straight_cross", "sc",
            "triangle_bottom", "bt", "triangle_top", "tt", "triangles_bottom", "bts", "triangles_top", "tts",
            "diagonal_left", "ld", "diagonal_up_right", "rd", "diagonal_up_left", "lud", "diagonal_right", "rud",
            "circle", "mc", "rhombus", "mr", "half_vertical", "vh", "half_horizontal", "hh",
            "half_vertical_right", "vhr", "half_horizontal_bottom", "hhb", "border", "bo", "curly_border", "cbo",
            "gradient", "gra", "gradient_up", "gru", "bricks", "bri", "globe", "glb", "creeper", "cre",
            "skull", "sku", "flower", "flo", "mojang", "moj", "piglin", "pig"};

    // Enchantment name, numeric id before 1.13.
    private static final String[] ENCHANTMENTS = {
            "protection", "0", "fire_protection", "1", "feather_falling", "2", "blast_protection", "3",
            "projectile_protection", "4", "respiration", "5", "aqua_affinity", "6", "thorns", "7",
            "depth_strider", "8", "frost_walker", "9", "binding_curse", "10", "sharpness", "16", "smite", "17",
            "bane_of_arthropods", "18", "knockback", "19", "fire_aspect", "20", "looting", "21", "sweeping", "22",
            "efficiency", "32", "silk_touch", "33", "unbreaking", "34", "fortune", "35", "power", "48",
            "punch", "49", "flame", "50", "infinity", "51", "luck_of_the_sea", "61", "lure", "62",
            "mending", "70", "vanishing_curse", "71"};

    // Current entity id, id before 1.11.
    private static final String[] ENTITIES = {
            "area_effect_cloud", "AreaEffectCloud", "armor_stand", "ArmorStand", "cave_spider", "CaveSpider",
            "chest_minecart", "MinecartChest", "egg", "ThrownEgg", "ender_dragon", "EnderDragon",
            "ender_pearl", "ThrownEnderpearl", "falling_block", "FallingSand", "furnace_minecart", "MinecartFurnace",
            "hopper_minecart", "MinecartHopper", "horse", "EntityHorse", "item_frame", "ItemFrame",
            "leash_knot", "LeashKnot", "magma_cube", "LavaSlime", "minecart", "MinecartRideable",
            "mooshroom", "MushroomCow", "ocelot", "Ozelot", "polar_bear", "PolarBear",
            "spawner_minecart", "MinecartSpawner", "tnt", "PrimedTnt", "tnt_minecart", "MinecartTNT",
            "villager_golem", "VillagerGolem", "wither", "WitherBoss", "zombie_pigman", "PigZombie",
            "experience_orb", "XPOrb", "item", "Item", "painting", "Painting", "arrow", "Arrow",
            "bat", "Bat", "blaze", "Blaze", "boat", "Boat", "chicken", "Chicken", "cow", "Cow",
            "creeper", "Creeper", "enderman", "Enderman", "endermite", "Endermite", "ghast", "Ghast",
            "giant", "Giant", "guardian", "Guardian", "pig", "Pig", "rabbit", "Rabbit", "sheep", "Sheep",
            "silverfish", "Silverfish", "skeleton", "Skeleton", "slime", "Slime", "snowman", "SnowMan",
            "spider", "Spider", "squid", "Squid", "villager", "Villager", "witch", "Witch", "wolf", "Wolf",
            "zombie", "Zombie", "ender_crystal", "EnderCrystal"};

    // Block entity id before 1.11, current id.
    private static final String[] BLOCK_ENTITIES = {
            "Cauldron", "brewing_stand", "Control", "command_block", "DLDetector", "daylight_detector",
            "Trap", "dispenser", "EnchantTable", "enchanting_table", "EndGateway", "end_gateway",
            "AirPortal", "end_portal", "EnderChest", "ender_chest", "FlowerPot", "flower_pot",
            "RecordPlayer", "jukebox", "MobSpawner", "mob_spawner", "Music", "noteblock",
            "Structure", "structure_block", "Chest", "chest", "Sign", "sign", "Banner", "banner",
            "Beacon", "beacon", "Comparator", "comparator", "Dropper", "dropper", "Furnace", "furnace",
            "Hopper", "hopper", "Skull", "skull"};

    private LegacyNames() {
    }

    static String patternCode(String name) {
        return lookup(PATTERNS, plain(name), 0, 1);
    }

    static int enchantment(String name) {
        String id = lookup(ENCHANTMENTS, plain(name), 0, 1);
        return id == null ? -1 : Integer.parseInt(id);
    }

    static String entityBefore111(String id) {
        String old = lookup(ENTITIES, plain(id), 0, 1);
        return old != null ? old : id;
    }

    static String entityFrom111(String id) {
        String current = lookup(ENTITIES, id, 1, 0);
        return current != null ? "minecraft:" + current : id;
    }

    static String blockEntityFrom111(String id) {
        String current = lookup(BLOCK_ENTITIES, id, 0, 1);
        return current != null ? "minecraft:" + current : id;
    }

    static int dye(String name) {
        for (int i = 0; i < DYES.length; i++) {
            if (DYES[i].equals(plain(name))) {
                return i;
            }
        }
        return -1;
    }

    static String plain(String name) {
        return name.startsWith("minecraft:") ? name.substring("minecraft:".length()) : name;
    }

    private static String lookup(String[] pairs, String key, int from, int to) {
        for (int i = 0; i < pairs.length; i += 2) {
            if (pairs[i + from].equals(key)) {
                return pairs[i + to];
            }
        }
        return null;
    }
}
