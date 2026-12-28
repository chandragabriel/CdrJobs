package store.cadera.cdrjobs.gui;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import store.cadera.cdrjobs.CdrJobsPlugin;
import store.cadera.cdrjobs.command.AdminCommand;
import store.cadera.cdrjobs.data.Database;
import store.cadera.cdrjobs.model.JobType;
import store.cadera.cdrjobs.service.MasteryService;
import java.util.*;
import java.util.logging.Level;

public final class AdminMenu implements Listener {
    private final CdrJobsPlugin plugin;
    private final AdminCommand admin;
    private final Database db;
    private final MasteryService mastery;

    public AdminMenu(CdrJobsPlugin plugin, AdminCommand admin, Database db, MasteryService mastery) {
        this.plugin = plugin;
        this.admin = admin;
        this.db = db;
        this.mastery = mastery;
    }

    private static final class Page implements InventoryHolder {
        final Player owner;
        final Inventory inventory;
        final Map<Integer, Runnable> buttons = new HashMap<>();
        boolean pending;

        Page(Player owner, String title, Runnable back) {
            this(owner, title, back, 54);
        }

        Page(Player owner, String title, Runnable back, int size) {
            this.owner = owner;
            inventory = Bukkit.createInventory(this, size, "§8Jobs §3› §8" + title);
            for (int slot = 0; slot < size; slot++) {
                if (slot < 9 || slot >= size - 9 || slot % 9 == 0 || slot % 9 == 8)
                    put(slot, Material.GRAY_STAINED_GLASS_PANE, " ", null);
            }
            put(4, Material.NETHER_STAR, "§b" + title, null, "§7CdrJobs §8• §fAdministrasi");
            if (back != null) put(size - 9, Material.ARROW, "§eKembali", back);
            put(size - 1, Material.BARRIER, "§cTutup", owner::closeInventory);
        }

        public Inventory getInventory() { return inventory; }

        void put(int slot, Material icon, String title, Runnable action, String... lore) {
            ItemStack item = new ItemStack(icon);
            ItemMeta meta = item.getItemMeta();
            meta.setDisplayName(title);
            meta.setLore(List.of(lore));
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            item.setItemMeta(meta);
            inventory.setItem(slot, item);
            if (action != null) buttons.put(slot, action);
        }

        void show() { owner.openInventory(inventory); }
    }

    @EventHandler
    public void click(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Page page)) return;
        event.setCancelled(true);
        Runnable action = page.buttons.get(event.getRawSlot());
        if (action == null || page.pending || event.getWhoClicked() != page.owner
                || event.getClick() != ClickType.LEFT) return;
        page.pending = true;
        Bukkit.getScheduler().runTask(plugin, () -> {
            Player p = page.owner;
            if (!p.isOnline() || p.getOpenInventory().getTopInventory().getHolder() != page) return;
            if (!p.hasPermission("cdrjobs.admin")) { p.closeInventory(); return; }
            try { action.run(); }
            catch (RuntimeException ex) {
                p.closeInventory();
                p.sendMessage("§cAksi gagal. Periksa log server.");
                plugin.getLogger().log(Level.SEVERE, "Admin GUI " + p.getUniqueId(), ex);
            } finally { page.pending = false; }
        });
    }

    @EventHandler
    public void drag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Page) event.setCancelled(true);
    }

    public void closeAll() {
        for (Player p : Bukkit.getOnlinePlayers())
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof Page) p.closeInventory();
    }

    public void open(Player p) {
        if (!p.hasPermission("cdrjobs.admin")) return;
        Page page = new Page(p, "Panel admin", null, 27);
        page.put(10, Material.PLAYER_HEAD, "§bKelola pemain", () -> players(p, 0),
                "§7Pilih pemain online atau gunakan", "§f/cjobsadmin gui <nama>");
        page.put(12, Material.COMPARATOR, "§bDiagnosis server", () -> execute(p, null, "diagnose"),
                "§7Lihat hasil di chat.");
        page.put(14, Material.REPEATER, "§eMuat ulang konfigurasi", () ->
                confirm(p, null, "Muat ulang", "§7Baca ulang konfigurasi dari disk.", () -> open(p), "reload"));
        page.put(16, Material.EMERALD, "§aCadera Connect aktif", null,
                "§7Versi §f" + plugin.getPluginMeta().getVersion(), "§7Penyimpanan §fSQLite");
        page.put(20, Material.WRITABLE_BOOK, "§bEditor profesi", () -> plugin.openCustom(p,true),
                "§7Buat profesi, atur aktivitas dan hadiah.");
        page.put(22, Material.BOOK, "§bPanduan admin", null,
                "§7Klik kepala untuk memilih pemain.",
                "§7Buka profesi untuk mengatur progres.",
                "§7Periksa target sebelum konfirmasi.");
        page.show();
    }

    private void players(Player p, int requested) {
        var all = Bukkit.getOnlinePlayers().stream().filter(p::canSee)
                .sorted(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER)).toList();
        int last = Math.max(0, (all.size() - 1) / 28);
        int index = Math.min(last, Math.max(0, requested));
        Page page = new Page(p, "Pemain " + (index + 1) + "/" + (last + 1), () -> open(p));
        for (int i = 0; i < 28 && index * 28 + i < all.size(); i++) {
            Player t = all.get(index * 28 + i);
            page.put(10 + i + 2 * (i / 7), Material.PLAYER_HEAD, "§b" + t.getName(),
                    () -> profile(p, t, index), "§7Klik untuk membuka profil.");
        }
        if (index > 0) page.put(48, Material.ARROW, "§eSebelumnya", () -> players(p, index - 1));
        page.put(49, Material.CLOCK, "§bSegarkan", () -> players(p, index));
        if (index < last) page.put(50, Material.ARROW, "§eBerikutnya", () -> players(p, index + 1));
        page.show();
    }

    private boolean available(Player p, Player t) {
        if (!p.hasPermission("cdrjobs.admin")) return false;
        if (t != null && t.isOnline() && Bukkit.getPlayerExact(t.getName()) == t && p.canSee(t)) return true;
        p.sendMessage("§cPemain tidak tersedia. Pilih ulang dari daftar.");
        players(p, 0);
        return false;
    }

    private String progress(Player t, JobType j) {
        var data = db.getProgress(t.getUniqueId(), j);
        return "§7Lv. §f" + data.level() + " §8• §7XP §f" + data.xp()
                + " §8• §7Mastery §f" + mastery.state(t.getUniqueId(), j).tier();
    }

    public void profile(Player p, Player t, int index) {
        if (!available(p, t)) return;
        Runnable back = () -> profile(p, t, index);
        Page page = new Page(p, t.getName(), () -> players(p, index));
        int slot = 11;
        for (JobType j : JobType.values())
            page.put(slot++, j.icon(), "§b" + j.displayName(), () -> job(p, t, j, back),
                    progress(t, j), "§7Klik untuk mengelola profesi.");
        int essence = db.getFateEssence(t.getUniqueId());
        page.put(20, Material.AMETHYST_SHARD, "§dTambah Essence", () ->
                amount(p,t,null,"addessence","Tambah Essence",1,100000,1,back), "§7Saldo §f" + essence);
        page.put(21, Material.AMETHYST_CLUSTER, "§dAtur Essence", () ->
                amount(p,t,null,"setessence","Atur Essence",0,100000,essence,back), "§7Saldo §f" + essence);
        page.put(23, Material.BOOK, "§bStatistik di chat", () -> execute(p,t,"inspect",t.getName()));
        page.put(24, Material.WRITABLE_BOOK, "§bEkspor laporan", () -> execute(p,t,"export",t.getName(),"file"),
                "§7Simpan laporan di folder plugin.");
        page.put(30, Material.BOW, "§bDebug Hunter", () -> execute(p,t,"hunterdebug",t.getName()));
        page.put(32, Material.ECHO_SHARD, "§bDebug Resonance", () -> execute(p,t,"resonancedebug",t.getName()));
        page.put(40, Material.TNT, "§cReset semua profesi", () ->
                confirm(p,t,"Reset semua","§cMenghapus progres semua profesi.",back,"reset",t.getName()),
                "§cTidak dapat dibatalkan.");
        page.show();
    }

    private void job(Player p, Player t, JobType j, Runnable back) {
        if (!available(p,t)) return;
        Page page = new Page(p, t.getName() + " · " + j.name(), back);
        Runnable here = () -> job(p,t,j,back);
        var data = db.getProgress(t.getUniqueId(), j);
        page.put(4,j.icon(),"§b" + j.displayName(),null,progress(t,j));
        page.put(11,Material.EXPERIENCE_BOTTLE,"§aTambah XP",() ->
                amount(p,t,j,"addxp","Tambah XP",1,1000000,100,here));
        page.put(12,Material.ENCHANTING_TABLE,"§bAtur level",() ->
                amount(p,t,j,"setlevel","Atur level",1,Math.max(1,plugin.getConfig().getInt("settings.max-level",100)),data.level(),here),
                "§eXP level berjalan akan direset.");
        page.put(14,Material.NETHER_STAR,"§6Tambah XP Mastery",() ->
                amount(p,t,j,"addmasteryxp","Tambah XP Mastery",1,1000000,100,here));
        page.put(15,Material.BEACON,"§6Atur tier Mastery",() ->
                amount(p,t,j,"setmastery","Atur tier Mastery",0,mastery.maxTier(),mastery.state(t.getUniqueId(),j).tier(),here));
        page.put(22,Material.NETHERITE_UPGRADE_SMITHING_TEMPLATE,"§6Reset spesialisasi",() ->
                confirm(p,t,"Reset spesialisasi","§cHapus jalur, hitungan bonus dan jeda.",here,"resetspec",t.getName(),j.name()),
                "§f"+plugin.specializations().label(t.getUniqueId(),j),"§7Level dan skill tetap tersimpan.");
        page.put(29,Material.CLOCK,"§eReset cooldown",() ->
                confirm(p,t,"Reset cooldown","§7Hapus cooldown kemampuan.",here,"resetcooldown",t.getName(),j.name()));
        page.put(30,Material.TARGET,"§eReset trial",() ->
                confirm(p,t,"Reset trial","§cHapus progres trial.",here,"resettrial",t.getName(),j.name()));
        page.put(32,Material.TOTEM_OF_UNDYING,"§ePaksa Rebirth",() ->
                confirm(p,t,"Paksa Rebirth","§cReset skill profesi.",here,"forcerespec",t.getName(),j.name()));
        page.put(33,Material.TNT,"§cReset profesi",() ->
                confirm(p,t,"Reset profesi","§cHapus progres profesi ini.",here,"resetjob",t.getName(),j.name()));
        page.show();
    }

    private void amount(Player p, Player t, JobType j, String action, String label,
                        int min, int max, int input, Runnable back) {
        if (!available(p,t)) return;
        int value = Math.clamp(input, min, max);
        Page page = new Page(p, label, back);
        int[] steps = max > 100 ? new int[]{1,10,100,1000,10000,100000} : new int[]{1,5,10,25,50};
        for (int i = 0; i < steps.length; i++) {
            int step = steps[i];
            if (step > max) break;
            page.put(10+i,Material.LIME_DYE,"§a+"+step,() ->
                    amount(p,t,j,action,label,min,max,Math.clamp((long)value+step,min,max),back));
            page.put(28+i,Material.RED_DYE,"§c-"+step,() ->
                    amount(p,t,j,action,label,min,max,value-step,back));
        }
        String scope = j == null ? "Global" : j.name();
        String[] args = j == null ? new String[]{action,t.getName(),String.valueOf(value)}
                : new String[]{action,t.getName(),j.name(),String.valueOf(value)};
        page.put(22,Material.PAPER,"§f" + label + " §b" + value,null,
                "§7" + t.getName() + " §8• §7" + scope, "§7Rentang GUI §f" + min + " – " + max);
        page.put(47,Material.BUCKET,"§eMinimum",() -> amount(p,t,j,action,label,min,max,min,back));
        page.put(49,Material.LIME_CONCRETE,"§aTinjau perubahan",() ->
                confirm(p,t,label,"§fNilai §b" + value,() -> amount(p,t,j,action,label,min,max,value,back),args));
        page.put(51,Material.LAVA_BUCKET,"§eMaksimum",() -> amount(p,t,j,action,label,min,max,max,back));
        page.show();
    }

    private void confirm(Player p, Player t, String label, String detail, Runnable back, String... args) {
        if (t != null && !available(p,t)) return;
        Page page = new Page(p,"Konfirmasi",back);
        String scope = t == null ? "Server" : t.getName() + (args.length >= 3 && !args[0].endsWith("essence")
                ? " / " + args[2] : " / Global");
        String warning = switch (args[0]) {
            case "setlevel" -> "§cXP level berjalan menjadi 0.";
            case "reset", "resetspec", "resetjob", "resettrial", "forcerespec" -> "§cTidak dapat dibatalkan.";
            default -> "§7Periksa tujuan sebelum lanjut.";
        };
        page.put(22,Material.WRITTEN_BOOK,"§f" + label,null,"§e" + scope,detail,warning);
        page.put(29,Material.RED_CONCRETE,"§cBatal",back);
        page.put(33,Material.LIME_CONCRETE,"§aTerapkan",() -> execute(p,t,args),"§7"+label,"§e"+scope,detail);
        page.show();
    }

    private void execute(Player p, Player t, String... args) {
        if (!p.hasPermission("cdrjobs.admin") || (t != null && !available(p,t))) return;
        p.closeInventory();
        if (!p.isOnline() || !p.hasPermission("cdrjobs.admin") || (t != null && !available(p,t))) return;
        plugin.getLogger().info("Admin GUI request actor=" + p.getUniqueId() + " target="
                + (t == null ? "server" : t.getUniqueId()) + " action=" + String.join(" ", args));
        admin.onCommand(p, Objects.requireNonNull(plugin.getCommand("cdrjobsadmin")), "cdrjobsadmin", args);
    }
}
