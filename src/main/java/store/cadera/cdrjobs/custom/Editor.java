package store.cadera.cdrjobs.custom;

import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.*;
import java.util.*;
import static store.cadera.cdrjobs.custom.Catalog.*;
import static org.bukkit.Material.*;

final class Editor implements Listener {
    private final CustomJobs service;
    private final Catalog catalog;
    private record Prompt(String key, Runnable resume, long expiry) {}
    private final Map<UUID,Draft> drafts = new HashMap<>();
    private final Map<UUID,Prompt> prompts = new HashMap<>();

    Editor(CustomJobs service) { this.service=service; catalog=service.catalog; }

    private static boolean access(Player p, boolean admin) {
        return p.isOnline() && p.hasPermission(admin ? "cdrjobs.admin" : "cdrjobs.use");
    }

    private static final class Page implements InventoryHolder {
        final Player owner;
        final boolean admin;
        final Inventory inv;
        boolean busy;
        final Map<Integer,Runnable> actions = new HashMap<>();

        Page(Player player, boolean admin, String title, Runnable back) {
            this.owner=player; this.admin=admin;
            inv=Bukkit.createInventory(this,54,"§8Jobs §3› §8"+title);
            for (int i=0;i<54;i++) if (i<9 || i>=45 || i%9==0 || i%9==8)
                put(i,GRAY_STAINED_GLASS_PANE," ",null);
            put(4,BOOK,"§b"+title,null,admin ? "§7Editor profesi" : "§7Profesi tambahan");
            put(45,ARROW,"§eKembali",back);
            put(53,BARRIER,"§cTutup",player::closeInventory);
        }
        @Override public Inventory getInventory(){ return inv; }
        void put(int slot, Material icon, String label, Runnable click, String... lines) {
            var stack=new ItemStack(icon);
            var meta=stack.getItemMeta();
            meta.setDisplayName(label);
            meta.setLore(Arrays.asList(lines));
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            stack.setItemMeta(meta);
            inv.setItem(slot,stack);
            if (click!=null) actions.put(slot,click);
        }
        void show() { if (access(owner,admin)) owner.openInventory(inv); }
    }

    @EventHandler public void click(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Page page)) return;
        e.setCancelled(true);
        var action=page.actions.get(e.getRawSlot());
        if (page.busy || action==null || e.getWhoClicked()!=page.owner || e.getClick()!=ClickType.LEFT) return;
        page.busy=true;
        Bukkit.getScheduler().runTask(service.plugin, () -> {
            Player p=page.owner;
            if (!access(p,page.admin) || p.getOpenInventory().getTopInventory().getHolder()!=page) return;
            try { action.run(); }
            finally { page.busy=false; }
        });
    }
    @EventHandler public void drag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Page) e.setCancelled(true);
    }
    @EventHandler public void quit(PlayerQuitEvent e) { clear(e.getPlayer()); }
    void clear(Player p) { drafts.remove(p.getUniqueId()); prompts.remove(p.getUniqueId()); }
    void close() {
        for (Player p : Bukkit.getOnlinePlayers())
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof Page) p.closeInventory();
        prompts.clear(); drafts.clear();
    }

    void list(Player p,boolean admin,int index) {
        if (!access(p,admin)) return;
        var jobs=catalog.list().stream().filter(j -> admin || j.enabled()).toList();
        int last=Math.max(0,(jobs.size()-1)/28);
        int current=Math.min(index,last);
        var page=new Page(p,admin,"Profesi "+(current+1)+"/"+(last+1),() -> service.plugin.home(p,admin));
        if (jobs.isEmpty()) page.put(22,PAPER,"§7Belum ada profesi tambahan",null);
        for(int i=0;i<28 && current*28+i<jobs.size();i++){
            Job job=jobs.get(current*28+i);
            int slot=10+i+2*(i/7);
            if (admin) {
                page.put(slot,job.icon(),"§b"+job.name(),() -> begin(p,job),
                        job.enabled()?"§aAktif":"§7Nonaktif","§7Klik untuk mengedit.");
            } else {
                try {
                    var state=service.ledger.read(p.getUniqueId(),job.id(),System.currentTimeMillis());
                    page.put(slot,job.icon(),"§b"+job.name(),() -> details(p,job,false,() -> list(p,false,current)),
                            "§7"+job.data().getString("description",""),"§fLevel "+state.level()+" §8• §b"+state.xp()+" XP",
                            "§7Aksi hari ini "+state.actions()+"/"+job.data().getInt("daily-actions"),
                            job.accepts(p)?"§aAktif otomatis":"§eSyarat belum terpenuhi","§eKlik untuk melihat aturan.");
                } catch (Exception ex) { service.plugin.getLogger().warning(ex.getMessage()); }
            }
        }
        if (admin) {
            page.put(49,WRITABLE_BOOK,"§aBuat profesi",() -> begin(p,null),"§7Mulai draf baru.");
            Draft draft=drafts.get(p.getUniqueId());
            if(draft!=null) page.put(50,FEATHER,"§eLanjutkan draf",draft::main,"§f"+draft.y.getString("name"));
        }
        if(current>0)page.put(47,ARROW,"§eSebelumnya",()->list(p,admin,current-1));
        if(current<last)page.put(51,ARROW,"§eBerikutnya",()->list(p,admin,current+1));
        page.show();
    }
    private void begin(Player p,Job job) {
        Draft draft=new Draft(p,job);
        if (drafts.containsKey(p.getUniqueId())) {
            var confirm=new Page(p,true,"Ganti draf?",()->list(p,true,0));
            confirm.put(22,RED_CONCRETE,"§cBuang draf lama dan lanjut",()->start(p,draft));
            confirm.show();
        } else start(p,draft);
    }
    private void start(Player p,Draft draft) {
        clear(p); drafts.put(p.getUniqueId(),draft); draft.main();
    }
    private void details(Player p, Job job, boolean admin, Runnable back) {
        var page=new Page(p,admin,"Detail profesi",back);
        var y=job.data();
        page.put(4,job.icon(),"§b"+job.name(),null,"§7"+y.getString("description",""),
                "§7XP per level "+y.getInt("xp-per-level"),"§7Level maks. "+y.getInt("max-level"),
                "§7Permission "+y.getString("permission","–"),"§7Mode "+job.modes(),
                "§7Dunia diizinkan "+(job.allow().isEmpty()?"semua":job.allow()),"§7Diblokir "+job.deny());
        int i=0;
        for(Activity type:Activity.values()){
            Rule rule=job.rules().get(type);
            if(rule==null)continue;
            page.put(10+i+2*(i/7),type.icon,"§b"+type,null,"§a+"+rule.xp()+" XP §7• "+rule.seconds()+" detik",
                    "§7Target "+(rule.targets().isEmpty()?"semua":rule.targets()));
            i++;
        }
        int level=y.getInt("reward.level");
        page.put(40,CHEST,"§6Hadiah",null,level==0?"§7Per aksi":"§7Saat mencapai level "+level,
                "§7Peluang "+y.getInt("reward.chance")+"%","§7Uang "+y.getInt("reward.money"),
                "§7Item "+(y.getString("reward.item").equals("AIR")?"–":y.getString("reward.item")+" × "+y.getInt("reward.count")),
                "§7Essence "+y.getInt("reward.essence"),"§7Bonus "+y.getString("reward.template","–"),
                "§7Batas harian "+y.getInt("daily-actions")+" aksi / "+y.getInt("daily-money")+" uang");
        page.show();
    }

    void input(Player p,String value) {
        if(!access(p,true))return;
        UUID id=p.getUniqueId();
        Draft d=drafts.get(id);
        Prompt prompt=prompts.get(id);
        if (d==null || prompt==null || System.currentTimeMillis()>prompt.expiry()) {
            p.sendMessage("§ePilih kolom editor dahulu. /cjobsadmin custom");return;
        }
        String key=prompt.key();
        String v=value.trim();
        if (!v.equalsIgnoreCase("batal")) {
            try {
                if(v.isBlank() || v.length()>150 || v.contains("§") || v.chars().anyMatch(Character::isISOControl))
                    throw new IllegalArgumentException("Input 1–150 karakter.");
                Object updated;
                if(d.y.isInt(key)) {
                    updated=Integer.valueOf(v);
                    if ((int)updated<0) throw new IllegalArgumentException("Gunakan angka positif atau nol.");
                } else if (key.equals("icon") || key.equals("reward.item")) {
                    Material material=v.equals("-") ? AIR : Material.valueOf(v.toUpperCase(Locale.ROOT));
                    if(material.isAir() ? key.equals("icon") : !material.isItem()) throw new IllegalArgumentException("Item tidak valid.");
                    updated=material.name();
                } else updated=v.equals("-") ? null : v;
                if (updated==null && (key.equals("name") || key.equals("modes"))) throw new IllegalArgumentException("Kolom wajib.");
                d.y.set(key,updated);
            } catch (IllegalArgumentException ex) { p.sendMessage("§c"+ex.getMessage()+" §7Coba lagi atau /cjobsadmin input batal");return; }
        }
        prompts.remove(id); prompt.resume().run();
    }

    private final class Draft {
        final Player p;
        final UUID id;
        final int version=catalog.revision;
        final YamlConfiguration y;
        final boolean existing;
        Draft(Player p, Job job){
            this.p=p; existing=job!=null;
            id=existing?job.id():UUID.randomUUID();
            y=existing?copy(job.data()):fresh();
        }
        void field(Page page,int slot,Material icon,String title,String key,String hint,Runnable resume){
            page.put(slot,icon,"§b"+title,()->{
                p.closeInventory();
                prompts.put(p.getUniqueId(),new Prompt(key,resume,System.currentTimeMillis()+180000));
                p.sendMessage("§b"+title+" §7• "+hint);
                p.sendMessage(net.kyori.adventure.text.Component.text("Klik untuk mengisi /cjobsadmin input <nilai>")
                    .clickEvent(net.kyori.adventure.text.event.ClickEvent.suggestCommand("/cjobsadmin input ")));
                p.sendMessage("§7Ketik /cjobsadmin input batal untuk kembali.");
            },"§f"+y.getString(key,"–"),"§7"+hint,"§eKlik untuk mengisi.");
        }
        void main(){
            prompts.remove(p.getUniqueId());
            var page=new Page(p,true,"Draf profesi",()->list(p,true,0));
            field(page,10,NAME_TAG,"Nama","name","1–32 karakter",this::main);
            field(page,11,Material.valueOf(y.getString("icon")),"Ikon","icon","Contoh IRON_INGOT",this::main);
            field(page,12,PAPER,"Deskripsi","description","Maks. 100 karakter",this::main);
            field(page,13,EXPERIENCE_BOTTLE,"XP per level","xp-per-level","1–10000000",this::main);
            field(page,14,BEACON,"Level maksimum","max-level","2–1000",this::main);
            field(page,15,TRIPWIRE_HOOK,"Permission","permission","Misalnya jobs.smith atau -",this::main);
            page.put(16,y.getBoolean("enabled")?LIME_DYE:GRAY_DYE,y.getBoolean("enabled")?"§aAktif":"§7Nonaktif",
                    ()->{y.set("enabled",!y.getBoolean("enabled"));main();},"§7Klik untuk mengubah.");
            page.put(20,IRON_PICKAXE,"§bAktivitas",this::activities);
            page.put(22,CHEST,"§6Hadiah",this::rewards);
            page.put(24,SHIELD,"§bBatas dan dunia",this::limits);
            page.put(30,SPYGLASS,"§ePratinjau",()->{
                try { details(p,parse(id,y),true,this::main); }
                catch(IllegalArgumentException e){p.sendMessage("§c"+e.getMessage());p.closeInventory();}
            });
            page.put(32,EMERALD,"§aSimpan",()->confirm(false));
            if(existing)page.put(38,TNT,"§cHapus profesi",()->confirm(true));
            page.put(42,RED_DYE,"§cBuang draf",()->{clear(p);list(p,true,0);});
            page.show();
        }
        void activities(){
            var page=new Page(p,true,"Aktivitas",this::main);
            int i=0;
            for(Activity type:Activity.values()){
                boolean selected=y.contains("activities."+type);
                page.put(10+i+2*(i/7),type.icon,(selected?"§a✓ ":"§7")+type,()->activity(type),
                        selected?"§7Klik untuk mengedit.":"§7Klik untuk menambahkan.");
                i++;
            }
            page.show();
        }
        void activity(Activity type){
            String key="activities."+type;
            Runnable back=()->activity(type);
            var page=new Page(p,true,type.name(),this::activities);
            if(!y.contains(key)) {
                page.put(22,LIME_DYE,"§aAktifkan",()->{y.set(key+".xp",5);y.set(key+".cooldown",5);back.run();});
            } else {
                field(page,20,EXPERIENCE_BOTTLE,"XP",key+".xp","1–100000",back);
                field(page,22,CLOCK,"Cooldown",key+".cooldown","1–86400 detik",back);
                field(page,24,TARGET,"Target",key+".targets",type==Activity.KILL||type==Activity.BREED?"ZOMBIE,COW atau -":"Material, pisahkan koma atau -",back);
                page.put(40,RED_DYE,"§cNonaktifkan",()->{y.set(key,null);activities();});
            }
            page.show();
        }
        void rewards(){
            var page=new Page(p,true,"Paket hadiah",this::main);
            field(page,10,BEACON,"Pemicu","reward.level","0 per aksi, 2+ saat naik ke level itu",this::rewards);
            field(page,11,ENDER_PEARL,"Peluang","reward.chance","0–100 persen",this::rewards);
            field(page,12,GOLD_INGOT,"Uang Vault","reward.money","0–1000000",this::rewards);
            field(page,13,CHEST,"Item","reward.item","Contoh DIAMOND atau -",this::rewards);
            field(page,14,BUNDLE,"Jumlah","reward.count","1 hingga ukuran stack",this::rewards);
            field(page,15,AMETHYST_SHARD,"Fate Essence","reward.essence","0–100",this::rewards);
            page.put(16,COMMAND_BLOCK,"§bPerintah / izin",()->templates(0),
                    "§7Templat "+y.getString("reward.template","–"),"§ePilih dari config.yml.");

            page.show();
        }
        void templates(int requested){
            var section=service.plugin.getConfig().getConfigurationSection("custom-reward-commands");
            List<String> keys=section==null ? List.of() : section.getKeys(false).stream()
                    .filter(k -> !service.template(k).isBlank()).sorted().toList();
            int last=Math.max(0,(keys.size()-1)/28);
            int index=Math.min(requested,last);
            var page=new Page(p,true,"Templat "+(index+1)+"/"+(last+1),this::rewards);
            for (int i=0;i<28 && i+index*28<keys.size();i++) {
                String key=keys.get(index*28+i);
                page.put(10+i+2*(i/7),PAPER,"§b"+key,()->{y.set("reward.template",key);rewards();});
            }
            if(keys.isEmpty())page.put(22,BOOK,"§eBelum ada templat",null,"§7Atur custom-reward-commands di config.yml.");
            page.put(49,RED_DYE,"§cTanpa perintah",()->{y.set("reward.template",null);rewards();});
            if(index>0)page.put(47,ARROW,"§eSebelumnya",()->templates(index-1));
            if(index<last)page.put(51,ARROW,"§eBerikutnya",()->templates(index+1));
            page.show();
        }
        void limits(){
            var page=new Page(p,true,"Batas dan dunia",this::main);
            field(page,11,CLOCK,"Aksi harian","daily-actions","1–1000000 per pemain",this::limits);
            field(page,12,GOLD_NUGGET,"Uang harian","daily-money","0–100000000 per pemain",this::limits);
            field(page,13,GRASS_BLOCK,"Whitelist dunia","allow","Pisahkan koma atau -",this::limits);
            field(page,14,NETHERRACK,"Blacklist dunia","deny","Pisahkan koma atau -",this::limits);
            field(page,15,IRON_BOOTS,"Mode","modes","SURVIVAL,ADVENTURE",this::limits);
            page.show();
        }
        void confirm(boolean delete){
            var page=new Page(p,true,"Konfirmasi",this::main);
            page.put(22,BOOK,"§e"+y.getString("name"),null, "§7ID "+id,
                    delete?"§cProgres tetap tersimpan.":"§7Versi sebelumnya dicadangkan.");
            page.put(29,RED_CONCRETE,"§cBatal",this::main);
            page.put(33,delete?TNT:LIME_CONCRETE,delete?"§cYa, hapus":"§aYa, simpan",()->{
                try {
                    String key=y.getString("reward.template","");
                    if (!delete && !key.isEmpty() && service.template(key).isBlank())
                        throw new IllegalArgumentException("Templat tidak tersedia di config.yml.");
                    catalog.save(id,y,version,delete);
                    service.plugin.getLogger().info("Custom job "+id+" actor="+p.getUniqueId()+" delete="+delete);
                    clear(p); p.closeInventory();
                    p.sendMessage(delete?"§aProfesi dihapus.":"§aProfesi tersimpan.");
                    if(!delete && y.getInt("reward.money")>0 && !service.vault.available())
                        p.sendMessage("§eVault tidak tersedia. Hadiah uang dilewati.");
                } catch(Exception ex) {
                    p.closeInventory();
                    p.sendMessage("§c"+ex.getMessage()+" §7/cjobsadmin custom untuk melanjutkan.");
                }
            });
            page.show();
        }
    }
}
