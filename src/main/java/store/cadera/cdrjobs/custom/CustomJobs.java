package store.cadera.cdrjobs.custom;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.inventory.*;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import store.cadera.cdrjobs.CdrJobsPlugin;
import store.cadera.cdrjobs.data.Database;
import store.cadera.cdrjobs.integration.VaultEconomyHook;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;
import static store.cadera.cdrjobs.custom.Catalog.*;

public final class CustomJobs implements Listener, AutoCloseable {
    final CdrJobsPlugin plugin;
    final Catalog catalog;
    final Ledger ledger;
    final VaultEconomyHook vault;
    final Editor editor;
    private final Database db;
    private final Map<String,Batch> batches = new HashMap<>();
    private record Batch(UUID player, Material ingredient, long until) {}

    public CustomJobs(CdrJobsPlugin plugin, Database db, VaultEconomyHook vault) throws Exception {
        this.plugin = plugin; this.db = db; this.vault = vault;
        catalog = new Catalog(plugin.getDataFolder().toPath().resolve("professions"));
        ledger = new Ledger("jdbc:sqlite:" + plugin.getDataFolder().toPath().resolve("custom-jobs.db").toAbsolutePath());
        editor = new Editor(this);
        Bukkit.getPluginManager().registerEvents(this,plugin);
        Bukkit.getPluginManager().registerEvents(editor,plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            long now = System.currentTimeMillis();
            batches.values().removeIf(batch -> batch.until < now);
            try { ledger.prune(now); } catch (java.sql.SQLException ex) { plugin.getLogger().warning(ex.getMessage()); }
        },1200L,1200L);
    }

    public void open(Player p, boolean admin) { editor.list(p,admin,0); }
    public void input(Player p,String value) { editor.input(p,value); }
    public void reload() {
        try { catalog.reload(); editor.close(); }
        catch (Exception ex) { plugin.getLogger().log(Level.SEVERE,"Reload profesi gagal. Konfigurasi lama dipertahankan.",ex); }
    }
    public void close() {
        editor.close();
        try { ledger.close(); } catch (Exception e) { plugin.getLogger().warning(e.getMessage()); }
    }

    String template(String key) {
        if (!key.matches("[a-zA-Z0-9_-]{1,48}")) return "";
        return plugin.getConfig().getString("custom-reward-commands."+key,"").trim();
    }

    private boolean tracks(Activity type) {
        for (Job job : catalog.all()) if (job.enabled() && job.rules().containsKey(type)) return true;
        return false;
    }

    private void fire(Player p, Activity type, String target) {
        if (catalog.all().isEmpty() || !p.isOnline() || !p.hasPermission("cdrjobs.use")) return;
        for (Job job : catalog.all()) {
            Rule rule = job.rules().get(type);
            if (rule == null || !job.accepts(p) || (!rule.targets().isEmpty() && !rule.targets().contains(target))) continue;
            try {
                var y = job.data();
                boolean won = ThreadLocalRandom.current().nextInt(100) < y.getInt("reward.chance");
                int gate = y.getInt("reward.level");
                int money = y.getInt("reward.money");
                var claim = ledger.claim(p.getUniqueId(),job.id(),type.name(),System.currentTimeMillis(),
                        rule.seconds(),rule.xp(),y.getInt("xp-per-level"),y.getInt("max-level"),
                        y.getInt("daily-actions"),y.getInt("daily-money"),gate,
                        money > 0 && vault.available() ? money : 0,won);
                if (claim == null) continue;
                int before = claim.before().level(), after = claim.after().level();
                if (after > before) p.sendMessage("§b"+job.name()+" §7• §aLevel "+after);
                if (before < y.getInt("max-level"))
                    p.sendActionBar(net.kyori.adventure.text.Component.text(job.name()+"  +"+rule.xp()+" XP  •  Lv. "+after));
                if (!won || (gate != 0 && !(before < gate && after >= gate))) continue;
                if (claim.money() > 0 && !vault.deposit(p,claim.money()))
                    plugin.getLogger().warning("Vault payout failed "+job.id()+" "+p.getUniqueId()+" "+claim.money());
                int essence = y.getInt("reward.essence");
                if (essence > 0 && db.getFateEssence(p.getUniqueId()) <= Integer.MAX_VALUE - essence)
                    db.addFateEssence(p.getUniqueId(),essence);
                Material material = Material.valueOf(y.getString("reward.item","AIR"));
                if (!material.isAir()) {
                    var leftovers = p.getInventory().addItem(new ItemStack(material,y.getInt("reward.count")));
                    for (var stack : leftovers.values())
                        p.getWorld().dropItem(p.getLocation(),stack).setOwner(p.getUniqueId());
                }
                String key = y.getString("reward.template","");
                if (!key.isBlank()) {
                    UUID id = p.getUniqueId();
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        String cmd = template(key);
                        if (p.isOnline() && p.getUniqueId().equals(id) && !cmd.isBlank() && p.getName().matches("[A-Za-z0-9_]{1,16}"))
                            Bukkit.dispatchCommand(Bukkit.getConsoleSender(),cmd.replace("{player}",p.getName()).replace("{uuid}",id.toString()));
                    });
                }
            } catch (Exception ex) {
                plugin.getLogger().log(Level.SEVERE,"Reward "+job.id()+" / "+p.getUniqueId(),ex);
            }
        }
    }

    private static String pos(Block b) {
        return b.getWorld().getUID()+":"+b.getX()+":"+b.getY()+":"+b.getZ();
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void place(BlockPlaceEvent e) throws java.sql.SQLException {
        if (!tracks(Activity.BREAK) && !tracks(Activity.PLACE)) return;
        String key = pos(e.getBlockPlaced());
        if (ledger.mark(key) && tracks(Activity.PLACE) && ledger.allowPlacement(key,System.currentTimeMillis()))
            fire(e.getPlayer(),Activity.PLACE,e.getBlockPlaced().getType().name());
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void broken(BlockBreakEvent e) throws java.sql.SQLException {
        Block block = e.getBlock();
        if (tracks(Activity.HARVEST) && block.getBlockData() instanceof Ageable crop && crop.getAge()==crop.getMaximumAge()
                && switch (block.getType()) {
                    case WHEAT, CARROTS, POTATOES, BEETROOTS, NETHER_WART, COCOA, SWEET_BERRY_BUSH -> true;
                    default -> false;
                })
            fire(e.getPlayer(),Activity.HARVEST,block.getType().name());
        if (!tracks(Activity.BREAK) && !tracks(Activity.PLACE)) return;
        if (!ledger.remove(pos(block))) fire(e.getPlayer(),Activity.BREAK,block.getType().name());
    }
    private void piston(List<Block> blocks, org.bukkit.block.BlockFace direction) throws java.sql.SQLException {
        if (!tracks(Activity.BREAK) && !tracks(Activity.PLACE)) return;
        List<String> moved = new ArrayList<>();
        for (Block b : blocks) if (ledger.remove(pos(b))) moved.add(pos(b.getRelative(direction)));
        for (String key : moved) ledger.mark(key);
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void extend(BlockPistonExtendEvent e) throws java.sql.SQLException { piston(e.getBlocks(),e.getDirection()); }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void retract(BlockPistonRetractEvent e) throws java.sql.SQLException { piston(e.getBlocks(),e.getDirection()); }

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void kill(EntityDeathEvent e) {
        if (!tracks(Activity.KILL) || e.getEntity() instanceof Player || e.getEntity().getKiller()==null) return;
        var reason = e.getEntity().getEntitySpawnReason();
        if (reason == SpawnReason.SPAWNER || reason == SpawnReason.SPAWNER_EGG || reason == SpawnReason.BREEDING) return;
        fire(e.getEntity().getKiller(),Activity.KILL,e.getEntityType().name());
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void catchFish(PlayerFishEvent e) {
        if (e.getState()==PlayerFishEvent.State.CAUGHT_FISH && e.getCaught() instanceof Item item)
            fire(e.getPlayer(),Activity.FISH,item.getItemStack().getType().name());
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void craft(CraftItemEvent e) {
        if (e.getAction()==InventoryAction.MOVE_TO_OTHER_INVENTORY && e.getWhoClicked().getInventory().firstEmpty()==-1) return;
        if (e.getWhoClicked() instanceof Player p && e.getAction()!=InventoryAction.NOTHING
                && e.getAction()!=InventoryAction.UNKNOWN && e.getAction()!=InventoryAction.CLONE_STACK
                && e.getCurrentItem()!=null && !e.getCurrentItem().getType().isAir())
            fire(p,Activity.CRAFT,e.getCurrentItem().getType().name());
    }
    @EventHandler(priority=EventPriority.MONITOR)
    public void furnace(FurnaceExtractEvent e) {
        if (e.getItemAmount()>0) fire(e.getPlayer(),Activity.SMELT,e.getItemType().name());
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void breed(EntityBreedEvent e) {
        if (e.getBreeder() instanceof Player p) fire(p,Activity.BREED,e.getEntityType().name());
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void enchant(EnchantItemEvent e) { fire(e.getEnchanter(),Activity.ENCHANT,e.getItem().getType().name()); }

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void ingredient(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory() instanceof BrewerInventory inv) || inv.getLocation()==null
                || !(e.getWhoClicked() instanceof Player p) || !tracks(Activity.BREW)) return;
        String key = pos(inv.getLocation().getBlock());
        if (e.getRawSlot()!=3) return;
        batches.remove(key);
        if (e.getAction()==InventoryAction.PLACE_ALL || e.getAction()==InventoryAction.PLACE_ONE || e.getAction()==InventoryAction.PLACE_SOME)
            batches.put(key,new Batch(p.getUniqueId(),e.getCursor().getType(),System.currentTimeMillis()+60000));
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void automate(InventoryMoveItemEvent e) {
        for (Inventory inv : List.of(e.getSource(),e.getDestination()))
            if (inv instanceof BrewerInventory && inv.getLocation()!=null) batches.remove(pos(inv.getLocation().getBlock()));
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void brew(BrewEvent e) {
        Batch batch = batches.remove(pos(e.getBlock()));
        if (batch==null || batch.until<System.currentTimeMillis() || e.getContents().getIngredient()==null
                || batch.ingredient!=e.getContents().getIngredient().getType()) return;
        Player p = Bukkit.getPlayer(batch.player);
        if (p!=null && p.getWorld().equals(e.getBlock().getWorld())
                && p.getLocation().distanceSquared(e.getBlock().getLocation())<=256)
            fire(p,Activity.BREW,batch.ingredient.name());
    }
}
