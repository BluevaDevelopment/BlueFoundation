package net.blueva.foundation.players;

import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import net.blueva.foundation.scheduler.Scheduler;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;

/**
 * Makes one player see something different from everybody else: other blocks, or a hidden player who
 * is still in the tab list. Nothing changes on the server. Everything is forgotten when the viewer
 * leaves.
 *
 * <p>Needs 1.18 or newer. Create one per plugin and {@link #close()} it on disable.</p>
 */
public final class PlayerView implements Listener {

    /** Time spent per tick on updating what a viewer already has. */
    private static final long NANOS_PER_TICK = 2_000_000L;

    private final Plugin plugin;
    private final ViewPackets packets;
    private final String handlerName;
    private final Map<UUID, View> views = new ConcurrentHashMap<UUID, View>();
    private final AtomicBoolean errorLogged = new AtomicBoolean();

    private PlayerView(Plugin plugin, ViewPackets packets) {
        this.plugin = plugin;
        this.packets = packets;
        this.handlerName = "bluefoundation_view_" + Integer.toHexString(System.identityHashCode(this));
    }

    /**
     * @throws UnsupportedOperationException if this server version is not supported
     */
    public static PlayerView create(Plugin plugin) {
        Objects.requireNonNull(plugin, "plugin");
        PlayerView view;
        try {
            view = new PlayerView(plugin, new ViewPackets());
        } catch (ReflectiveOperationException exception) {
            throw new UnsupportedOperationException("Per-player views are not supported on this server", exception);
        }
        Bukkit.getPluginManager().registerEvents(view, plugin);
        return view;
    }

    /**
     * Shows other blocks in place of some, keeping their facing and similar properties when both have
     * them. Replaces what was set before. What the viewer already sees is updated over the next ticks.
     *
     * @param replacements what to show by real block; an empty map shows the real world
     * @throws IllegalArgumentException if a material is not a block, or replaces air
     */
    public void replaceBlocks(Player viewer, Map<Material, Material> replacements) {
        for (Map.Entry<Material, Material> entry : replacements.entrySet()) {
            requireBlock(entry.getKey());
            requireBlock(entry.getValue());
            // The client skips sections it was told are empty.
            if (isAir(entry.getKey())) {
                throw new IllegalArgumentException("Air cannot be replaced");
            }
        }
        int[] table = null;
        if (!replacements.isEmpty()) {
            try {
                table = packets.states.table(replacements);
            } catch (ReflectiveOperationException exception) {
                throw new IllegalStateException("Unable to resolve block states", exception);
            }
        } else if (!views.containsKey(viewer.getUniqueId())) {
            return;
        }
        View view = view(viewer);
        if (table == null && view.blocks == null) {
            return;
        }
        view.use(table);
        resend(viewer, view);
    }

    /** Whether {@link #hideListed} works here. Needs 1.19.3 or newer. */
    public boolean canHideListed() {
        return packets.canFilterTab();
    }

    /** Hides a player from the viewer, leaving them in the viewer's tab list. Undo it with {@link #show}. */
    public void hideListed(Player viewer, Player hidden) {
        if (!canHideListed()) {
            throw new UnsupportedOperationException("Hidden players cannot stay listed on this server");
        }
        view(viewer).listed.add(hidden.getUniqueId());
        Players.hidePlayer(viewer, plugin, hidden);
    }

    /** Shows a player hidden with {@link #hideListed}. */
    public void show(Player viewer, Player hidden) {
        View view = views.get(viewer.getUniqueId());
        if (view != null && view.listed.remove(hidden.getUniqueId())) {
            Players.showPlayer(viewer, plugin, hidden);
        }
    }

    /** Gives every viewer the real world back. */
    public void close() {
        HandlerList.unregisterAll(this);
        for (View view : new ArrayList<View>(views.values())) {
            if (!view.viewer.isOnline()) {
                continue;
            }
            for (UUID id : view.listed) {
                Player hidden = Bukkit.getPlayer(id);
                if (hidden != null) {
                    Players.showPlayer(view.viewer, plugin, hidden);
                }
            }
            if (view.blocks != null) {
                view.use(null);
                resend(view.viewer, view);
            }
            view.uninstall();
        }
        views.clear();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        UUID leaving = event.getPlayer().getUniqueId();
        View own = views.remove(leaving);
        if (own != null) {
            own.uninstall();
        }
        for (View view : views.values()) {
            // The server does not tell viewers about somebody they cannot see.
            if (view.listed.remove(leaving)) {
                try {
                    packets.removeFromTab(view.viewer, leaving);
                } catch (ReflectiveOperationException exception) {
                    logError(exception);
                }
            }
        }
    }

    private View view(Player viewer) {
        View existing = views.get(viewer.getUniqueId());
        if (existing != null) {
            return existing;
        }
        try {
            View created = new View(viewer, packets.channel(viewer));
            created.install();
            views.put(viewer.getUniqueId(), created);
            return created;
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Unable to reach the connection of " + viewer.getName(), exception);
        }
    }

    private static void requireBlock(Material material) {
        if (material == null || !material.isBlock()) {
            throw new IllegalArgumentException(material + " is not a block");
        }
    }

    private static boolean isAir(Material material) {
        return material.name().equals("AIR") || material.name().endsWith("_AIR");
    }

    /** Updates the chunks around the viewer, nearest first. */
    private void resend(final Player viewer, final View view) {
        final int version = ++view.resends;
        final World world = viewer.getWorld();
        final List<int[]> chunks = around(viewer.getLocation(), viewDistance(viewer));
        if (!plugin.isEnabled()) {
            // Nothing can be scheduled any more.
            send(viewer, view, world, chunks, Long.MAX_VALUE);
            return;
        }
        final Scheduler.Task[] task = new Scheduler.Task[1];
        task[0] = Scheduler.runAtEntityTimer(plugin, viewer, new Runnable() {
            @Override
            public void run() {
                boolean current = view.resends == version && viewer.isOnline() && viewer.getWorld().equals(world);
                if (!current || !send(viewer, view, world, chunks, NANOS_PER_TICK)) {
                    task[0].cancel();
                }
            }
        }, 1L, 1L);
    }

    /** False when there is nothing left to send. */
    private boolean send(Player viewer, View view, World world, List<int[]> chunks, long nanos) {
        long start = System.nanoTime();
        while (!chunks.isEmpty() && System.nanoTime() - start < nanos) {
            int[] chunk = chunks.remove(chunks.size() - 1);
            if (!world.isChunkLoaded(chunk[0], chunk[1])) {
                continue;
            }
            try {
                packets.resend(viewer, world, chunk[0], chunk[1], view.changed);
            } catch (ReflectiveOperationException exception) {
                logError(exception);
                return false;
            }
        }
        if (chunks.isEmpty()) {
            view.changed.clear();
        }
        return !chunks.isEmpty();
    }

    /** Some servers let each player have their own. */
    private static int viewDistance(Player viewer) {
        try {
            Object own = Player.class.getMethod("getViewDistance").invoke(viewer);
            return Math.max((Integer) own, Bukkit.getViewDistance());
        } catch (ReflectiveOperationException | RuntimeException exception) {
            return Bukkit.getViewDistance();
        }
    }

    /** Farthest first, to take them from the end. */
    private static List<int[]> around(Location center, int distance) {
        final int x = center.getBlockX() >> 4;
        final int z = center.getBlockZ() >> 4;
        List<int[]> chunks = new ArrayList<int[]>();
        for (int dx = -distance; dx <= distance; dx++) {
            for (int dz = -distance; dz <= distance; dz++) {
                chunks.add(new int[]{x + dx, z + dz});
            }
        }
        Collections.sort(chunks, (a, b) -> Integer.compare(
                Math.max(Math.abs(b[0] - x), Math.abs(b[1] - z)),
                Math.max(Math.abs(a[0] - x), Math.abs(a[1] - z))));
        return chunks;
    }

    private void logError(Throwable error) {
        if (errorLogged.compareAndSet(false, true)) {
            plugin.getLogger().log(Level.WARNING, "Unable to change what a player sees", error);
        }
    }

    private final class View extends ChannelOutboundHandlerAdapter {
        private final Player viewer;
        private final Channel channel;
        private final Set<UUID> listed = Collections.newSetFromMap(new ConcurrentHashMap<UUID, Boolean>());
        private volatile int[] blocks;
        /** State ids that may look outdated to the viewer. */
        private final BitSet changed = new BitSet();
        private int resends;

        private View(Player viewer, Channel channel) {
            this.viewer = viewer;
            this.channel = channel;
        }

        private void use(int[] table) {
            markReplaced(blocks);
            markReplaced(table);
            blocks = table;
        }

        private void markReplaced(int[] table) {
            for (int id = 0; table != null && id < table.length; id++) {
                if (table[id] != id) {
                    changed.set(id);
                }
            }
        }

        private void install() {
            if (channel.pipeline().get("packet_handler") != null) {
                channel.pipeline().addBefore("packet_handler", handlerName, this);
            } else {
                channel.pipeline().addLast(handlerName, this);
            }
        }

        private void uninstall() {
            if (channel.pipeline().context(this) != null) {
                channel.pipeline().remove(this);
            }
        }

        @Override
        public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) throws Exception {
            Object packet = message;
            try {
                int[] table = blocks;
                if (table != null) {
                    packet = packets.replaceBlocks(packet, table);
                }
                if (!listed.isEmpty()) {
                    packet = packets.keepInTab(packet, listed);
                }
            } catch (ReflectiveOperationException | RuntimeException exception) {
                logError(exception);
                packet = message;
            }
            if (packet == null) {
                promise.setSuccess();
                return;
            }
            super.write(context, packet, promise);
        }
    }
}
