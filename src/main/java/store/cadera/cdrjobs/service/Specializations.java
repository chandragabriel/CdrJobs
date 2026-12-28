package store.cadera.cdrjobs.service;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import store.cadera.cdrjobs.CdrJobsPlugin;
import store.cadera.cdrjobs.data.Database;
import store.cadera.cdrjobs.data.PathStore;
import store.cadera.cdrjobs.gui.JobsMenu;
import store.cadera.cdrjobs.model.JobType;
import java.util.*;

public final class Specializations implements Listener {
    private enum Path {
        HIGHLAND(JobType.MINER,"Highland Prospector",Material.IRON_PICKAXE,"Ore pada Y 0 atau lebih",12),
        ABYSS(JobType.MINER,"Abyss Delver",Material.DEEPSLATE_DIAMOND_ORE,"Ore di bawah Y 0",15),
        FIELD(JobType.FARMER,"Field Keeper",Material.WHEAT,"Panen tanaman biasa",12),
        EXOTIC(JobType.FARMER,"Exotic Cultivator",Material.COCOA_BEANS,"Melon, labu, kakao atau nether wart",20),
        RANGER(JobType.HUNTER,"Wild Ranger",Material.BOW,"Mob kategori biasa",12),
        SLAYER(JobType.HUNTER,"Beast Slayer",Material.DIAMOND_SWORD,"Mob kategori berbahaya",20),
        FORESTER(JobType.LUMBERJACK,"Forester",Material.OAK_LOG,"Kayu biasa",12),
        ELDER(JobType.LUMBERJACK,"Elder Warden",Material.CHERRY_LOG,"Dark oak, mangrove atau cherry log",18),
        RIVER(JobType.FISHER,"River Angler",Material.SALMON,"Memancing di luar bioma laut",12),
        OCEAN(JobType.FISHER,"Ocean Voyager",Material.HEART_OF_THE_SEA,"Memancing di bioma laut",15);

        final JobType job;
        final String label, condition;
        final Material icon;
        final int rate;
        Path(JobType job, String label, Material icon, String condition, int rate) {
            this.job=job; this.label=label; this.icon=icon; this.condition=condition; this.rate=rate;
        }
    }

    private final CdrJobsPlugin plugin;
    private final Database db;
    private final JobsMenu menu;
    private final PathStore store;
    private final Map<JobType,List<Path>> choices = new EnumMap<>(JobType.class);
    private final Map<Path,Integer> rates = new EnumMap<>(Path.class);
    private int required, interval;
    private long waitMillis;
    private boolean enabled;

    public Specializations(CdrJobsPlugin plugin, Database db, JobsMenu menu) {
        this.plugin=plugin; this.db=db; this.menu=menu; store=db.paths();
        for (Path path:Path.values()) choices.computeIfAbsent(path.job,k->new ArrayList<>()).add(path);
        reload();
    }

    public void reload() {
        close();
        var config=plugin.getConfig();
        enabled=config.getBoolean("specialization.enabled",true);
        required=Math.clamp(config.getInt("specialization.level",25),1,Math.max(1,config.getInt("settings.max-level",100)));
        waitMillis=Math.clamp(config.getLong("specialization.switch-seconds",604800),0L,31536000L)*1000;
        interval=Math.clamp(config.getInt("specialization.burst-every",10),0,10000);
        for (Path path:Path.values()) rates.put(path,Math.clamp(config.getInt("specialization.bonus."+path.name(),path.rate),0,100));
    }

    public String label(UUID id, JobType job) {
        String selected=store.read(id,job.name()).path();
        for (Path path:choices.get(job)) if (selected.equals(path.name())) return path.label;
        return "Belum dipilih";
    }

    public long apply(Player player, JobType job, boolean second, long xp) {
        if (!enabled || !player.hasPermission("cdrjobs.use")) return xp;
        Path path=choices.get(job).get(second?1:0);
        try {
            var gain=store.reward(player.getUniqueId(),job.name(),path.name(),xp,required,rates.get(path),interval);
            if (gain.burst()) player.playSound(player.getLocation(),Sound.BLOCK_AMETHYST_BLOCK_CHIME,0.4f,1.35f);
            return gain.amount();
        } catch (IllegalStateException failure) {
            plugin.getLogger().warning("Specialization bonus skipped: "+failure.getMessage());
            return xp;
        }
    }

    private static final class View implements InventoryHolder {
        final Player viewer;
        final Inventory inventory;
        final Map<Integer,Runnable> actions=new HashMap<>();
        boolean busy;
        View(Player player,String title,Runnable back) {
            viewer=player;
            inventory=Bukkit.createInventory(this,27,"§8Jobs §3› §8"+title);
            for(int i=0;i<27;i++) if(i<9 || i>=18 || i==9 || i==17)
                button(i,Material.GRAY_STAINED_GLASS_PANE," ",null);
            button(18,Material.ARROW,"§eKembali",back);
            button(26,Material.BARRIER,"§cTutup",player::closeInventory);
        }
        @Override public Inventory getInventory(){return inventory;}
        void button(int slot,Material icon,String name,Runnable action,String... lore) {
            ItemStack stack=new ItemStack(icon);
            var meta=stack.getItemMeta();
            meta.setDisplayName(name); meta.setLore(List.of(lore)); meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            stack.setItemMeta(meta); inventory.setItem(slot,stack);
            if(action!=null) actions.put(slot,action);
        }
        void show(){ viewer.openInventory(inventory); }
    }

    @EventHandler public void click(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof View view)) return;
        event.setCancelled(true);
        Runnable action=view.actions.get(event.getRawSlot());
        if (action==null || view.busy || event.getWhoClicked()!=view.viewer || event.getClick()!=ClickType.LEFT) return;
        view.busy=true;
        Bukkit.getScheduler().runTask(plugin,()->{
            Player p=view.viewer;
            if (!p.isOnline() || p.getOpenInventory().getTopInventory().getHolder()!=view) return;
            try {
                if (!p.hasPermission("cdrjobs.use") || !enabled) p.closeInventory();
                else action.run();
            } finally { view.busy=false; }
        });
    }
    @EventHandler public void drag(InventoryDragEvent event) {
        if(event.getView().getTopInventory().getHolder() instanceof View) event.setCancelled(true);
    }
    public void close() {
        for(Player p:Bukkit.getOnlinePlayers()) if(p.getOpenInventory().getTopInventory().getHolder() instanceof View) p.closeInventory();
    }

    public void open(Player p, JobType job) {
        if (!p.isOnline() || !p.hasPermission("cdrjobs.use")) return;
        if (!enabled) { p.sendMessage("§eSpesialisasi dinonaktifkan."); return; }
        if (job==null) {
            var page=new View(p,"Spesialisasi",()->menu.openMain(p));
            int slot=11;
            for(JobType type:JobType.values()) {
                int level=db.getProgress(p.getUniqueId(),type).level();
                page.button(slot++,type.icon(),"§b"+type.displayName(),()->open(p,type),
                        "§7Level "+level+" / syarat "+required,"§f"+label(p.getUniqueId(),type),"§eLihat dua jalur");
            }
            page.show();
            return;
        }
        var state=store.read(p.getUniqueId(),job.name());
        long left=state.remaining(System.currentTimeMillis(),waitMillis);
        int level=db.getProgress(p.getUniqueId(),job).level();
        var page=new View(p,job.name(),()->open(p,null));
        page.button(4,job.icon(),"§b"+job.displayName(),null,"§7Level "+level+" / syarat "+required,
                "§f"+label(p.getUniqueId(),job), "§7Satu jalur per profesi. Gratis.");
        int slot=11;
        for(Path path:choices.get(job)) {
            boolean selected=state.path().equals(path.name());
            boolean eligible=level>=required && !selected && left==0;
            String status=level<required ? "§cButuh level "+required : selected ? "§aAktif" :
                    left>0 ? "§eGanti dalam "+duration(left) : "§eKlik untuk memilih";
            page.button(slot,path.icon(),(selected?"§a✓ ":"§b")+path.label,
                    eligible ? ()->confirm(p,path,state) : null,"§f"+path.condition,
                    "§a+"+rates.get(path)+"% XP profesi",
                    interval==0 ? "§7Bonus berkala nonaktif" : "§7Bonus dua kali lipat tiap "+interval+" aksi cocok",
                    selected && interval>0 ? "§7Progres "+state.chain()+"/"+interval : "§7Pasif",status);
            slot+=4;
        }
        page.button(13,Material.CLOCK,"§eAturan ganti",null,"§7Jeda "+duration(waitMillis),
                "§7Level dan skill tetap tersimpan.", "§7Hitungan bonus diulang saat ganti.");
        page.show();
    }

    private static String duration(long ms) {
        long minutes=(ms+59999)/60000;
        return (minutes/1440)+"h "+(minutes/60%24)+"j "+(minutes%60)+"m";
    }

    private void confirm(Player p, Path path, PathStore.Choice expected) {
        var page=new View(p,"Konfirmasi",()->open(p,path.job));
        page.button(13,path.icon(),"§b"+path.label,null,"§f"+path.condition,"§7Jeda ganti "+duration(waitMillis),
                "§ePilihan hanya untuk "+path.job.name());
        page.button(11,Material.RED_CONCRETE,"§cBatal",()->open(p,path.job));
        page.button(15,Material.LIME_CONCRETE,"§aPilih "+path.label,()->{
            var result=store.choose(p.getUniqueId(),path.job.name(),expected,path.name(),required,
                    System.currentTimeMillis(),waitMillis);
            p.sendMessage(switch(result) {
                case SAVED -> "§aSpesialisasi dipilih: "+path.label;
                case LOCKED -> "§cLevel belum cukup.";
                case SAME -> "§eJalur sudah aktif.";
                case COOLDOWN -> "§eMasih dalam masa tunggu.";
                case STALE -> "§ePilihan telah berubah. Periksa kembali.";
            });
            open(p,path.job);
        });
        page.show();
    }
}
