package store.cadera.cdrjobs.gui;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import store.cadera.cdrjobs.CdrJobsPlugin;
import store.cadera.cdrjobs.data.Database;
import store.cadera.cdrjobs.data.ProfessionStore;
import store.cadera.cdrjobs.model.*;
import store.cadera.cdrjobs.service.*;
import store.cadera.cdrjobs.util.JobRanks;

import java.util.ArrayList;
import java.util.List;

public final class JobsMenu {
    public static final String MAIN_TITLE = ChatColor.DARK_AQUA + "CdrJobs • Path of Destiny";
    public static final String PROFILE_TITLE_PREFIX = ChatColor.DARK_AQUA + "CdrJobs • Profile • ";
    public static final String MINER_TITLE = ChatColor.DARK_GRAY + "Path • Miner";
    public static final String TRIALS_TITLE = ChatColor.DARK_PURPLE + "Runebound • Trials";
    public static final String FARMER_TITLE = ChatColor.DARK_GREEN + "Path • Farmer";
    public static final String FARMER_TRIALS_TITLE = ChatColor.GREEN + "Verdant • Trials";
    public static final String HUNTER_TITLE = ChatColor.DARK_RED + "Path • Hunter";
    public static final String HUNTER_TRIALS_TITLE = ChatColor.RED + "Bloodfang • Trials";
    public static final String LUMBER_TITLE = ChatColor.GOLD + "Path • Lumberjack";
    public static final String LUMBER_TRIALS_TITLE = ChatColor.DARK_GREEN + "Ironbark • Trials";
    public static final String FISHER_TITLE = ChatColor.BLUE + "Path • Fisher";
    public static final String FISHER_TRIALS_TITLE = ChatColor.DARK_AQUA + "Tidebound • Trials";

    private final CdrJobsPlugin plugin;
    private final Database db;
    private final ProfessionStore store;
    private final LevelService levels;
    private final MinerTrialService mt;
    private final FarmerService farmer;
    private final HunterService hunter;
    private final LumberjackService lumber;
    private final FisherService fisher;
    private final ProfileService profiles;
    private final NamespacedKey actionKey;
    private final NamespacedKey skillKey;

    public JobsMenu(CdrJobsPlugin plugin, Database db, ProfessionStore store, LevelService levels,
                    MinerTrialService mt, FarmerService farmer, HunterService hunter,
                    LumberjackService lumber, FisherService fisher, ProfileService profiles) {
        this.plugin = plugin;
        this.db = db;
        this.store = store;
        this.levels = levels;
        this.mt = mt;
        this.farmer = farmer;
        this.hunter = hunter;
        this.lumber = lumber;
        this.fisher = fisher;
        this.profiles = profiles;
        this.actionKey = new NamespacedKey(plugin, "menu_action");
        this.skillKey = new NamespacedKey(plugin, "skill_id");
    }

    public NamespacedKey actionKey() { return actionKey; }
    public NamespacedKey skillKey() { return skillKey; }

    public void openMain(Player player) {
        Inventory inv = Bukkit.createInventory(null, 27, MAIN_TITLE);
        inv.setItem(4, item(Material.NETHER_STAR, "§d✦ Fate Essence: " + db.getFateEssence(player.getUniqueId()),
                List.of("§7Global untuk seluruh profession."), null, null));
        int[] slots = {11, 12, 13, 14, 15};
        for (int i = 0; i < JobType.values().length; i++) {
            JobType job = JobType.values()[i];
            JobProgress progress = db.getProgress(player.getUniqueId(), job);
            String action = switch (job) {
                case MINER -> "open_miner";
                case FARMER -> "open_farmer";
                case HUNTER -> "open_hunter";
                case LUMBERJACK -> "open_lumber";
                case FISHER -> "open_fisher";
            };
            inv.setItem(slots[i], item(job.icon(), "§b✦ " + job.displayName(), List.of(
                    "§7" + JobRanks.title(job, progress.level()),
                    "§fLevel: §b" + progress.level(),
                    "§fXP: §b" + (progress.level() >= levels.maxLevel() ? "MAX" : progress.xp() + "/" + levels.xpRequiredForNextLevel(progress.level())),
                    xpBar(progress),
                    "§eKlik untuk Path of Ascension."
            ), action, null));
        }
        inv.setItem(20, item(Material.NETHERITE_UPGRADE_SMITHING_TEMPLATE,"§6Spesialisasi",
                List.of("§7Pilih satu jalur per profesi."), "open_specialization", null));
        inv.setItem(24, item(Material.WRITABLE_BOOK, "§bProfesi tambahan",
                List.of("§7Lihat aktivitas, progres dan hadiah."), "open_custom", null));
        inv.setItem(22, item(Material.RECOVERY_COMPASS, "§3✦ Adventurer Profile",
                List.of("§7Ringkasan seluruh Five Paths.", "§eKlik untuk membuka profile."), "open_profile", null));
        player.openInventory(inv);
    }

    public void openProfile(Player viewer, Player target) {
        ProfileService.ProfileSnapshot snapshot = profiles.snapshot(target.getUniqueId());
        Inventory inv = Bukkit.createInventory(null, 45, PROFILE_TITLE_PREFIX + trim(target.getName(), 16));
        inv.setItem(4, item(Material.BOOK, "§3✦ " + target.getName(), List.of(
                "§fTotal Profession Level: §b" + snapshot.totalLevel(),
                "§fHighest Path: §b" + snapshot.highestJob().displayName() + " §7(Lv." + snapshot.highestLevel() + ")",
                "§fFate Essence: §d" + snapshot.fateEssence(),
                "§fTrials Completed: §a" + snapshot.completedTrials() + "§7/10",
                "§fSkills Unlocked: §e" + snapshot.unlockedSkills(),
                "§fAwakened Paths: §6" + snapshot.awakenedJobs().size() + "§7/5"
        ), null, null));

        int[] slots = {11, 12, 13, 14, 15};
        for (int i = 0; i < JobType.values().length; i++) {
            JobType job = JobType.values()[i];
            JobProgress progress = snapshot.progress().get(job);
            long activity = snapshot.activities().getOrDefault(job, 0L);
            String activityName = switch (job) {
                case MINER -> "Natural ores";
                case FARMER -> "Harvests";
                case HUNTER -> "Rewarded kills";
                case LUMBERJACK -> "Natural logs";
                case FISHER -> "Catches";
            };
            List<String> lore = new ArrayList<>();
            lore.add("§7" + JobRanks.title(job, progress.level()));
            lore.add("§fLevel: §b" + progress.level());
            lore.add("§fXP: §b" + (progress.level() >= levels.maxLevel() ? "MAX" : progress.xp() + "/" + levels.xpRequiredForNextLevel(progress.level())));
            lore.add(xpBar(progress));
            lore.add("§7Spesialisasi: §6" + plugin.specializations().label(target.getUniqueId(),job));
            lore.add("§f" + activityName + ": §e" + activity);
            if (job == JobType.HUNTER) {
                lore.add("§7Mob: §f" + store.getCounter(target.getUniqueId(), JobType.HUNTER.name(), "mob_kills")
                        + " §8• §7PvP: §f" + store.getCounter(target.getUniqueId(), JobType.HUNTER.name(), "pvp_kills"));
            }
            if (snapshot.awakenedJobs().contains(job)) lore.add("§6✦ AWAKENED");
            inv.setItem(slots[i], item(job.icon(), "§b✦ " + job.displayName(), lore, null, null));
        }

        inv.setItem(28, item(Material.AMETHYST_SHARD, "§dFate Essence", List.of("§f" + snapshot.fateEssence()), null, null));
        inv.setItem(30, item(Material.ECHO_SHARD, "§aTrials", List.of("§fCompleted: §a" + snapshot.completedTrials() + "§7/10"), null, null));
        inv.setItem(32, item(Material.ENCHANTED_BOOK, "§eSkills", List.of("§fUnlocked nodes: §e" + snapshot.unlockedSkills()), null, null));
        inv.setItem(34, item(Material.NETHER_STAR, "§6Awakened Paths", List.of("§f" + snapshot.awakenedNames()), null, null));
        inv.setItem(40, back("back_main"));
        viewer.openInventory(inv);
    }

    private String trim(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }

    public void openMiner(Player p) {
        var nodes = new ArrayList<Node>();
        for (MinerSkill skill : MinerSkill.values()) {
            nodes.add(new Node(skill.name(), skill.displayName(), skill.icon(), skill.description(),
                    db.getSkillRank(p.getUniqueId(), skill), skill.maxRank(), skill.requiredLevel(),
                    skill.essenceCost(), skill.prerequisite() == null ? -1 : skill.prerequisite().ordinal(),
                    skill.prerequisiteRank()));
        }
        tree(p, JobType.MINER, MINER_TITLE, nodes, "upgrade_miner_skill",
                new Trial("Trial of Stone", mt.isStoneComplete(p)), new Trial("Trial of the Deep", mt.isDeepComplete(p)),
                item(Material.ECHO_SHARD,"§d✦ Trials",List.of("§eLihat progress"),"open_miner_trials",null));
    }

    public void openTrials(Player p){Inventory inv=Bukkit.createInventory(null,27,TRIALS_TITLE);MinerTrialProgress x=mt.progress(p);inv.setItem(11,item(Material.IRON_PICKAXE,"§b✦ Trial of Stone",List.of("§fOres: "+x.totalOres()+"/"+mt.stoneTarget(),x.stoneComplete()?"§a✓ COMPLETED":"§eRunic Surge gate"),null,null));inv.setItem(15,item(Material.SCULK_CATALYST,"§5✦ Trial of the Deep",List.of("§fDeep: "+x.deepOres()+"/"+mt.deepTarget(),"§fRare: "+x.rareOres()+"/"+mt.rareTarget(),"§fDebris: "+x.ancientDebris()+"/"+mt.ancientTarget(),x.deepComplete()?"§a✓ COMPLETED":"§eAwakening gate"),null,null));inv.setItem(22,back("back_miner"));p.openInventory(inv);}
    public void openFarmer(Player p) {
        var nodes = new ArrayList<Node>();
        for (FarmerSkill skill : FarmerSkill.values()) {
            nodes.add(new Node(skill.name(), skill.displayName(), skill.icon(), skill.description(),
                    store.getSkillRank(p.getUniqueId(), skill.key()), skill.maxRank(), skill.requiredLevel(),
                    skill.essenceCost(), skill.prerequisite() == null ? -1 : skill.prerequisite().ordinal(),
                    skill.prerequisiteRank()));
        }
        tree(p, JobType.FARMER, FARMER_TITLE, nodes, "upgrade_farmer_skill",
                new Trial("Trial of Seed", farmer.seedTrialComplete(p)), new Trial("Trial of Gaia", farmer.gaiaTrialComplete(p)),
                item(Material.FLOWERING_AZALEA,"§a✦ Trials",List.of("§eLihat progress"),"open_farmer_trials",null));
    }

    public void openFarmerTrials(Player p){Inventory inv=Bukkit.createInventory(null,27,FARMER_TRIALS_TITLE);inv.setItem(11,item(Material.WHEAT,"§a✦ Trial of Seed",List.of("§fHarvests: "+farmer.harvests(p)+"/"+farmer.seedTarget(),farmer.seedTrialComplete(p)?"§a✓ COMPLETED":"§eVerdant Bloom gate"),null,null));inv.setItem(15,item(Material.ENCHANTED_GOLDEN_APPLE,"§2✦ Trial of Gaia",List.of("§fHarvests: "+farmer.harvests(p)+"/"+farmer.gaiaHarvestTarget(),"§fRare: "+farmer.rareHarvests(p)+"/"+farmer.gaiaRareTarget(),farmer.gaiaTrialComplete(p)?"§a✓ COMPLETED":"§eAwakening gate"),null,null));inv.setItem(22,back("back_farmer"));p.openInventory(inv);}
    public void openHunter(Player p) {
        var nodes = new ArrayList<Node>();
        for (HunterSkill skill : HunterSkill.values()) {
            nodes.add(new Node(skill.name(), skill.displayName(), skill.icon(), skill.description(),
                    store.getSkillRank(p.getUniqueId(), skill.key()), skill.maxRank(), skill.requiredLevel(),
                    skill.essenceCost(), skill.prerequisite() == null ? -1 : skill.prerequisite().ordinal(),
                    skill.prerequisiteRank()));
        }
        tree(p, JobType.HUNTER, HUNTER_TITLE, nodes, "upgrade_hunter_skill",
                new Trial("Trial of Fang", hunter.fangComplete(p)), new Trial("Trial of Crimson Moon", hunter.moonComplete(p)),
                item(Material.WITHER_SKELETON_SKULL,"§c✦ Trials",List.of("§eLihat progress"),"open_hunter_trials",null));
    }

    public void openHunterTrials(Player p){Inventory inv=Bukkit.createInventory(null,27,HUNTER_TRIALS_TITLE);inv.setItem(11,item(Material.BONE,"§c✦ Trial of Fang",List.of("§fKills: "+hunter.kills(p)+"/"+hunter.fangTarget(),hunter.fangComplete(p)?"§a✓ COMPLETED":"§eCrimson Hunt gate"),null,null));inv.setItem(15,item(Material.ECHO_SHARD,"§4✦ Crimson Moon",List.of("§fKills: "+hunter.kills(p)+"/"+hunter.moonKillTarget(),"§fNight: "+hunter.nightKills(p)+"/"+hunter.moonNightTarget(),"§fDangerous: "+hunter.dangerousKills(p)+"/"+hunter.moonDangerTarget(),hunter.moonComplete(p)?"§a✓ COMPLETED":"§eAwakening gate"),null,null));inv.setItem(22,back("back_hunter"));p.openInventory(inv);}
    public void openLumber(Player p) {
        var nodes = new ArrayList<Node>();
        for (LumberjackSkill skill : LumberjackSkill.values()) {
            nodes.add(new Node(skill.name(), skill.displayName(), skill.icon(), skill.description(),
                    store.getSkillRank(p.getUniqueId(), skill.key()), skill.maxRank(), skill.requiredLevel(),
                    skill.essenceCost(), skill.prerequisite() == null ? -1 : skill.prerequisite().ordinal(),
                    skill.prerequisiteRank()));
        }
        tree(p, JobType.LUMBERJACK, LUMBER_TITLE, nodes, "upgrade_lumber_skill",
                new Trial("Trial of Timber", lumber.timberComplete(p)), new Trial("Trial of Ancient Grove", lumber.groveComplete(p)),
                item(Material.OAK_SAPLING,"§6✦ Trials",List.of("§eLihat progress"),"open_lumber_trials",null));
    }

    public void openLumberTrials(Player p){Inventory inv=Bukkit.createInventory(null,27,LUMBER_TRIALS_TITLE);inv.setItem(11,item(Material.OAK_LOG,"§6✦ Trial of Timber",List.of("§fNatural logs: "+lumber.logs(p)+"/"+lumber.timberTarget(),lumber.timberComplete(p)?"§a✓ COMPLETED":"§eGrove Rhythm gate"),null,null));inv.setItem(15,item(Material.TOTEM_OF_UNDYING,"§2✦ Ancient Grove",List.of("§fLogs: "+lumber.logs(p)+"/"+lumber.groveLogTarget(),"§fElder: "+lumber.elderLogs(p)+"/"+lumber.groveElderTarget(),lumber.groveComplete(p)?"§a✓ COMPLETED":"§eAwakening gate"),null,null));inv.setItem(22,back("back_lumber"));p.openInventory(inv);}
    public void openFisher(Player p) {
        var nodes = new ArrayList<Node>();
        for (FisherSkill skill : FisherSkill.values()) {
            nodes.add(new Node(skill.name(), skill.displayName(), skill.icon(), skill.description(),
                    store.getSkillRank(p.getUniqueId(), skill.key()), skill.maxRank(), skill.requiredLevel(),
                    skill.essenceCost(), skill.prerequisite() == null ? -1 : skill.prerequisite().ordinal(),
                    skill.prerequisiteRank()));
        }
        tree(p, JobType.FISHER, FISHER_TITLE, nodes, "upgrade_fisher_skill",
                new Trial("Trial of the Tide", fisher.tideComplete(p)), new Trial("Trial of the Abyss", fisher.abyssComplete(p)),
                item(Material.HEART_OF_THE_SEA,"§9✦ Trials",List.of("§eLihat progress"),"open_fisher_trials",null));
    }

    public void openFisherTrials(Player p){Inventory inv=Bukkit.createInventory(null,27,FISHER_TRIALS_TITLE);inv.setItem(11,item(Material.COD,"§9✦ Trial of the Tide",List.of("§fCatches: "+fisher.catches(p)+"/"+fisher.tideTarget(),fisher.tideComplete(p)?"§a✓ COMPLETED":"§eOcean's Call gate"),null,null));inv.setItem(15,item(Material.CONDUIT,"§3✦ Trial of the Abyss",List.of("§fCatches: "+fisher.catches(p)+"/"+fisher.abyssCatchTarget(),"§fTreasure: "+fisher.treasures(p)+"/"+fisher.abyssTreasureTarget(),"§fOcean catches: "+fisher.oceanCatches(p)+"/"+fisher.abyssOceanTarget(),fisher.abyssComplete(p)?"§a✓ COMPLETED":"§eAwakening gate"),null,null));inv.setItem(22,back("back_fisher"));p.openInventory(inv);}

    private record Node(String id, String name, Material icon, String description, int rank,
                        int max, int level, int cost, int parent, int required) {}
    private record Trial(String title, boolean done) {}

    private String xpBar(JobProgress progress) {
        boolean capped = progress.level() >= levels.maxLevel();
        long goal = Math.max(1L, levels.xpRequiredForNextLevel(progress.level()));
        int percentage = capped ? 100 : (int) Math.clamp(progress.xp() * 100.0 / goal, 0.0, 99.0);
        int filled = percentage / 10;
        return "§3" + "▌".repeat(filled) + "§8" + "▌".repeat(10 - filled)
                + " §b" + (capped ? "MAX" : percentage + "%");
    }

    private void link(Inventory inv, Node source, int minimum, int... slots) {
        boolean ready = source.rank() >= minimum;
        ItemStack pane = item(ready ? Material.LIME_STAINED_GLASS_PANE : Material.BROWN_STAINED_GLASS_PANE,
                (ready ? "§a✓ " : "§e◇ ") + source.name(),
                List.of("§7Rank " + source.rank() + " / " + minimum), null, null);
        for (int slot : slots) inv.setItem(slot, pane);
    }

    private boolean requirement(List<String> lines, boolean met, String text) {
        lines.add((met ? "§a✓ " : "§c✗ ") + text);
        return met;
    }

    private void tree(Player player, JobType job, String title, List<Node> nodes, String action,
                      Trial first, Trial last, ItemStack trials) {
        Inventory inv = Bukkit.createInventory(null, 54, title);
        JobProgress progress = db.getProgress(player.getUniqueId(), job);
        int balance = db.getFateEssence(player.getUniqueId());
        inv.setItem(4, item(job.icon(), "§b" + job.displayName(), List.of(
                "§7" + JobRanks.title(job, progress.level()), "§fLevel §b" + progress.level(),
                xpBar(progress), "§dFate Essence: " + balance, "§eKlik untuk menyegarkan."),
                action.replace("upgrade_", "open_").replace("_skill", ""), null));
        inv.setItem(0, item(Material.NETHERITE_UPGRADE_SMITHING_TEMPLATE,"§6Spesialisasi",
                List.of("§f"+plugin.specializations().label(player.getUniqueId(),job),"§eLihat pilihan"),"open_specialization",job.name()));
        inv.setItem(45, trials);
        inv.setItem(53, back("back_main"));
        inv.setItem(8, item(Material.BOOK, "§ePanduan skill", List.of(
                "§7Mulai dari atas, ikuti dua cabang.",
                "§aHijau §7= syarat rank terpenuhi",
                "§6Cokelat §7= rank belum cukup",
                "§7Lihat syarat lengkap pada tiap skill.",
                "§7Klik skill siap untuk menaikkan rank."), null, null));

        // Resolve the two advanced skills by prerequisite, not their declaration order.
        int left = nodes.get(4).parent() == 1 ? 4 : 5;
        int right = left == 4 ? 5 : 4;
        Node active = nodes.get(3);
        int[] slots = {13, 11, 15, active.parent() == 0 ? 22 : 19, 0, 0, 49};
        slots[left] = 29;
        slots[right] = 33;
        link(inv, nodes.get(0), nodes.get(1).required(), 12);
        link(inv, nodes.get(0), nodes.get(2).required(), 14);
        link(inv, nodes.get(1), nodes.get(left).required(), 20);
        link(inv, nodes.get(2), nodes.get(right).required(), 24);
        link(inv, nodes.get(left), 3, 38, 39);
        link(inv, nodes.get(right), 3, 41, 42);
        boolean branches = nodes.get(left).rank() >= 3 && nodes.get(right).rank() >= 3;
        inv.setItem(40, item(branches ? Material.LIME_STAINED_GLASS_PANE : Material.BROWN_STAINED_GLASS_PANE,
                "§6Awakening", List.of("§7Kedua cabang harus mencapai rank 3."), null, null));

        for (int i = 0; i < nodes.size(); i++) {
            Node node = nodes.get(i);
            List<String> lines = new ArrayList<>();
            lines.add("§7" + node.description());
            lines.add("§fRank §b" + node.rank() + "/" + node.max());
            boolean maxed = node.rank() >= node.max();
            boolean ready = !maxed;
            if (!maxed) {
                ready &= requirement(lines, progress.level() >= node.level(), "Level " + node.level());
                if (node.parent() >= 0) {
                    Node parent = nodes.get(node.parent());
                    ready &= requirement(lines, parent.rank() >= node.required(), parent.name() + " " + node.required());
                }
                if (i == 3) ready &= requirement(lines, first.done(), first.title());
                if (i == 6) {
                    for (int branch : new int[]{left, right}) {
                        Node end = nodes.get(branch);
                        ready &= requirement(lines, end.rank() >= 3, end.name() + " 3");
                    }
                    ready &= requirement(lines, last.done(), last.title());
                }
                ready &= requirement(lines, balance >= node.cost(), node.cost() + " Fate Essence");
            }
            String status = maxed ? "§6Maksimal" : ready ? "§aSiap" : node.rank() > 0 ? "§bAktif" : "§cTerkunci";
            lines.add(ready ? "§eKlik untuk upgrade." : maxed ? "§6Rank tertinggi." : "§7Penuhi syarat bertanda silang.");
            inv.setItem(slots[i], item(node.icon(), status + " §8• §f" + node.name(), lines,
                    ready ? action : null, ready ? node.id() : null));
        }
        player.openInventory(inv);
    }

    private ItemStack back(String action){return item(Material.ARROW,"§eKembali",List.of(),action,null);}
    private ItemStack item(Material material,String name,List<String> lore,String action,String skill){ItemStack stack=new ItemStack(material);ItemMeta meta=stack.getItemMeta();meta.setDisplayName(name);meta.setLore(lore);meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);if(action!=null)meta.getPersistentDataContainer().set(actionKey,PersistentDataType.STRING,action);if(skill!=null)meta.getPersistentDataContainer().set(skillKey,PersistentDataType.STRING,skill);stack.setItemMeta(meta);return stack;}
}
