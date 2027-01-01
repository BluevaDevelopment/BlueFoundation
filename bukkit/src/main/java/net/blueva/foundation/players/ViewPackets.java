package net.blueva.foundation.players;

import io.netty.channel.Channel;
import net.blueva.foundation.reflection.Reflection;
import net.blueva.foundation.version.Version;
import net.blueva.foundation.worlds.Worlds;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/** Reads, rewrites and builds the packets behind {@link PlayerView}. */
final class ViewPackets {

    private static final String GAME = "net.minecraft.network.protocol.game.";

    private final Field playerConnection;
    private final Field networkConnection;
    private final Field channel;

    final BlockStates states;
    private final ChunkBlocks chunkBlocks;
    private final Class<?> chunkPacket;
    private final Field chunkData;
    private final Field chunkBytes;
    private final PacketReflection.Copier chunkPacketCopier;
    private final PacketReflection.Copier chunkDataCopier;
    private final Method levelChunk;
    private final Method chunkSections;
    private final Method sectionMayHave;
    private final Method sectionState;
    private final Method newSectionPosition;
    private final Constructor<?> newShortSet;
    private final Constructor<?> newSectionPacket;

    private final Class<?> blockPacket;
    private final Field blockPosition;
    private final Field blockState;
    private final Constructor<?> newBlockPacket;

    private final Class<?> sectionPacket;
    private final Field sectionStates;
    private final PacketReflection.Copier sectionCopier;

    /** Null before 1.19.3. */
    private final Class<?> tabRemovePacket;
    private final Field tabRemoved;
    private final Constructor<?> newTabRemovePacket;

    ViewPackets() throws ReflectiveOperationException {
        Class<?> player = PacketReflection.type(
                "net.minecraft.server.level.ServerPlayer", "net.minecraft.server.level.EntityPlayer");
        Class<?> listener = Version.isAtLeast(1, 20, 2)
                ? PacketReflection.type("net.minecraft.server.network.ServerCommonPacketListenerImpl")
                : PacketReflection.type("net.minecraft.server.network.ServerGamePacketListenerImpl",
                        "net.minecraft.server.network.PlayerConnection");
        Class<?> connection = PacketReflection.type(
                "net.minecraft.network.Connection", "net.minecraft.network.NetworkManager");
        playerConnection = PacketReflection.field(player, listener);
        networkConnection = PacketReflection.field(listener, connection);
        channel = PacketReflection.field(connection, Channel.class);

        Class<?> block = PacketReflection.type("net.minecraft.world.level.block.Block");
        Class<?> state = PacketReflection.type("net.minecraft.world.level.block.state.BlockState",
                "net.minecraft.world.level.block.state.IBlockData");
        states = new BlockStates(block, state);

        // 26.1 added a fluid counter, 1.21.5 dropped the length of packed data.
        chunkBlocks = new ChunkBlocks(Version.isAtLeast(26, 1) ? 4 : 2, !Version.isAtLeast(1, 21, 5));
        chunkPacket = PacketReflection.type(GAME + "ClientboundLevelChunkWithLightPacket");
        Class<?> data = PacketReflection.type(GAME + "ClientboundLevelChunkPacketData");
        chunkData = PacketReflection.field(chunkPacket, data);
        chunkBytes = PacketReflection.field(data, byte[].class);
        chunkPacketCopier = new PacketReflection.Copier(chunkPacket);
        chunkDataCopier = new PacketReflection.Copier(data);

        Class<?> level = PacketReflection.type(
                "net.minecraft.server.level.ServerLevel", "net.minecraft.server.level.WorldServer");
        Class<?> chunk = PacketReflection.type(
                "net.minecraft.world.level.chunk.LevelChunk", "net.minecraft.world.level.chunk.Chunk");
        Class<?> section = PacketReflection.type("net.minecraft.world.level.chunk.LevelChunkSection",
                "net.minecraft.world.level.chunk.ChunkSection");
        Class<?> sectionPosition = PacketReflection.type("net.minecraft.core.SectionPos",
                "net.minecraft.core.SectionPosition");
        levelChunk = PacketReflection.method(level, chunk, int.class, int.class);
        chunkSections = PacketReflection.method(chunk, Array.newInstance(section, 0).getClass());
        sectionMayHave = PacketReflection.method(section, boolean.class, Predicate.class);
        sectionState = PacketReflection.method(section, state, int.class, int.class, int.class);
        newSectionPosition = PacketReflection.staticMethod(
                sectionPosition, sectionPosition, int.class, int.class, int.class);
        newShortSet = Class.forName("it.unimi.dsi.fastutil.shorts.ShortOpenHashSet").getConstructor(short[].class);

        Class<?> position = PacketReflection.type("net.minecraft.core.BlockPos", "net.minecraft.core.BlockPosition");
        blockPacket = PacketReflection.type(
                GAME + "ClientboundBlockUpdatePacket", GAME + "PacketPlayOutBlockChange");
        blockPosition = PacketReflection.field(blockPacket, position);
        blockState = PacketReflection.field(blockPacket, state);
        newBlockPacket = PacketReflection.constructor(blockPacket, position, state);

        sectionPacket = PacketReflection.type(
                GAME + "ClientboundSectionBlocksUpdatePacket", GAME + "PacketPlayOutMultiBlockChange");
        sectionStates = PacketReflection.field(sectionPacket, Array.newInstance(state, 0).getClass());
        newSectionPacket = PacketReflection.constructor(sectionPacket, sectionPosition,
                Class.forName("it.unimi.dsi.fastutil.shorts.ShortSet"), section);
        sectionCopier = new PacketReflection.Copier(sectionPacket);

        if (Version.isAtLeast(1, 19, 3)) {
            tabRemovePacket = PacketReflection.type(GAME + "ClientboundPlayerInfoRemovePacket");
            tabRemoved = PacketReflection.field(tabRemovePacket, List.class);
            newTabRemovePacket = PacketReflection.constructor(tabRemovePacket, List.class);
        } else {
            tabRemovePacket = null;
            tabRemoved = null;
            newTabRemovePacket = null;
        }
    }

    boolean canFilterTab() {
        return tabRemovePacket != null;
    }

    Channel channel(Player player) throws ReflectiveOperationException {
        Object listener = playerConnection.get(Reflection.getHandle(player));
        return (Channel) channel.get(networkConnection.get(listener));
    }

    /** The packet with other blocks, or the same one when none of them is replaced. */
    Object replaceBlocks(Object packet, int[] table) throws ReflectiveOperationException {
        if (blockPacket.isInstance(packet)) {
            Object current = blockState.get(packet);
            Object replacement = replace(current, table);
            return replacement == current ? packet
                    : PacketReflection.create(newBlockPacket, blockPosition.get(packet), replacement);
        }
        if (sectionPacket.isInstance(packet)) {
            Object[] current = (Object[]) sectionStates.get(packet);
            Object[] updated = null;
            for (int i = 0; i < current.length; i++) {
                Object replacement = replace(current[i], table);
                if (replacement != current[i]) {
                    updated = updated == null ? current.clone() : updated;
                    updated[i] = replacement;
                }
            }
            return updated == null ? packet : sectionCopier.copy(packet, sectionStates, updated);
        }
        if (chunkPacket.isInstance(packet)) {
            Object data = chunkData.get(packet);
            byte[] current = (byte[]) chunkBytes.get(data);
            byte[] updated = chunkBlocks.replace(current, table);
            return updated == current ? packet
                    : chunkPacketCopier.copy(packet, chunkData, chunkDataCopier.copy(data, chunkBytes, updated));
        }
        return packet;
    }

    private Object replace(Object state, int[] table) throws ReflectiveOperationException {
        int id = states.id(state);
        return id < 0 || id >= table.length || table[id] == id ? state : states.state(table[id]);
    }

    /** The packet without the kept players, or null when nobody is left in it. */
    Object keepInTab(Object packet, Set<UUID> kept) throws ReflectiveOperationException {
        if (tabRemovePacket == null || !tabRemovePacket.isInstance(packet)) {
            return packet;
        }
        List<?> removed = (List<?>) tabRemoved.get(packet);
        List<Object> left = new ArrayList<Object>(removed);
        left.removeAll(kept);
        if (left.size() == removed.size()) {
            return packet;
        }
        return left.isEmpty() ? null : newTabRemovePacket.newInstance(left);
    }

    void removeFromTab(Player viewer, UUID player) throws ReflectiveOperationException {
        Reflection.sendPacket(viewer, newTabRemovePacket.newInstance(Collections.singletonList(player)));
    }

    /**
     * Sends again every block of a loaded chunk whose state id is in {@code changed}. Sent as block
     * changes because some clients do not redraw a chunk they already have.
     */
    void resend(Player viewer, World world, int x, int z, final BitSet changed) throws ReflectiveOperationException {
        Object chunk = levelChunk.invoke(Reflection.getHandle(world), x, z);
        if (chunk == null) {
            return;
        }
        Predicate<Object> affected = new Predicate<Object>() {
            @Override
            public boolean test(Object state) {
                try {
                    return changed.get(states.id(state));
                } catch (ReflectiveOperationException exception) {
                    throw new IllegalStateException(exception);
                }
            }
        };
        Object[] sections = (Object[]) chunkSections.invoke(chunk);
        int bottom = Worlds.getMinHeight(world) >> 4;
        for (int i = 0; i < sections.length; i++) {
            if (sections[i] == null || !(Boolean) sectionMayHave.invoke(sections[i], affected)) {
                continue;
            }
            short[] positions = positions(sections[i], affected);
            if (positions.length > 0) {
                Reflection.sendPacket(viewer, PacketReflection.create(newSectionPacket,
                        newSectionPosition.invoke(null, x, bottom + i, z), newShortSet.newInstance((Object) positions),
                        sections[i]));
            }
        }
    }

    private short[] positions(Object section, Predicate<Object> affected) throws ReflectiveOperationException {
        short[] found = new short[4096];
        int count = 0;
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                for (int y = 0; y < 16; y++) {
                    if (affected.test(sectionState.invoke(section, x, y, z))) {
                        found[count++] = (short) (x << 8 | z << 4 | y);
                    }
                }
            }
        }
        return Arrays.copyOf(found, count);
    }
}
