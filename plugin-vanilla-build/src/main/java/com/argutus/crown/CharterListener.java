package com.argutus.crown;

import com.argutus.crown.model.DiscoveryRec;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.ChunkLoadEvent;

import java.util.Set;

/**
 * §C12.4 right 2 exploitation gating + §C12.5 prospect intake.
 * All gating rides ordinary cancellable Bukkit events (the feasible
 * core of the system): loot containers and trial VAULTS, villager
 * trades, END PORTAL frames, and TREASURE blocks inside a discovered
 * structure's vicinity bounds. Bounds are vicinity geometry (QC3:
 * query-first detection, vicinity law at the edges — the spec says so
 * rather than pretending otherwise). Refusal is ONE quiet line naming
 * the rights holder — a fact, not an alarm (§C12.4). Guests are
 * holder-named, per structure (R19); alliances auto-extend NOTHING.
 */
public final class CharterListener implements Listener {
    private final CrownManager manager;

    public CharterListener(CrownManager manager) { this.manager = manager; }

    private CharterEngine engine() { return manager.charters(); }

    private boolean refuse(Player p, DiscoveryRec d) {
        if (engine().canUse(p, d)) return false;
        var charter = manager.data().charterById(d.charterId);
        p.sendMessage("§7[Crown] These rights belong to "
                + (charter == null ? "another charter" : engine().holderDisplay(charter))
                + " (charter " + d.charterId + ").");
        return true;
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        Block b = e.getClickedBlock();
        if (b == null) return;
        Player p = e.getPlayer();
        DiscoveryRec d = engine().gatingAt(b.getWorld().getName(), b.getX(), b.getZ());
        if (d == null) return;
        Material mat = b.getType();
        boolean container = b.getState() instanceof Container;
        boolean vault = mat == Material.VAULT;
        boolean portal = mat == Material.END_PORTAL_FRAME && "stronghold".equals(d.typeId);
        if (!d.major && !container) return; // MINOR: container line only, loot window only (gatingAt enforces the window)
        if ((container || vault || portal) && refuse(p, d)) e.setCancelled(true);
    }

    @EventHandler
    public void onTrade(InventoryOpenEvent e) {
        if (e.getInventory().getType() != InventoryType.MERCHANT) return;
        if (!(e.getPlayer() instanceof Player p)) return;
        DiscoveryRec d = engine().gatingAt(p.getWorld().getName(),
                p.getLocation().getX(), p.getLocation().getZ());
        if (d == null || !"village".equals(d.typeId) || !d.major) return;
        if (refuse(p, d)) e.setCancelled(true);
    }

    private static final Set<Material> TREASURE = Set.of(
            Material.GOLD_BLOCK, Material.SCULK_CATALYST, Material.SCULK_SHRIEKER);

    @EventHandler
    public void onBreak(BlockBreakEvent e) {
        Block b = e.getBlock();
        Player p = e.getPlayer();
        DiscoveryRec d = engine().gatingAt(b.getWorld().getName(), b.getX(), b.getZ());
        if (d == null) return;
        if (b.getType() == Material.SPAWNER) {
            // Pacification evidence (§C12.2 threat bounty): the poll
            // confirms no spawner remains in the anchor chunk.
            if (engine().canUse(p, d)) engine().noteSpawnerBroken(d);
            return;
        }
        if (!d.major || !TREASURE.contains(b.getType())) return;
        boolean treasureType = ("ocean_monument".equals(d.typeId) && b.getType() == Material.GOLD_BLOCK)
                || ("ancient_city".equals(d.typeId) && b.getType() != Material.GOLD_BLOCK);
        if (treasureType && refuse(p, d)) e.setCancelled(true);
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent e) {
        if (e.isNewChunk()) engine().onNewChunk(e.getChunk());
    }
}
