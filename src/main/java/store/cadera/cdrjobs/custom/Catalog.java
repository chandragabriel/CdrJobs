package store.cadera.cdrjobs.custom;

import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.GameMode;

import java.nio.file.*;
import java.util.*;

final class Catalog {
    enum Activity {
        BREAK(Material.IRON_PICKAXE), PLACE(Material.BRICKS), HARVEST(Material.WHEAT),
        KILL(Material.IRON_SWORD), FISH(Material.FISHING_ROD), CRAFT(Material.CRAFTING_TABLE),
        SMELT(Material.FURNACE), BREED(Material.EGG), ENCHANT(Material.ENCHANTING_TABLE),
        BREW(Material.BREWING_STAND);
        final Material icon;
        Activity(Material icon) { this.icon = icon; }
    }

    record Rule(int xp, int seconds, Set<String> targets) {}
    record Job(UUID id, YamlConfiguration data, Map<Activity,Rule> rules, Set<String> allow,
               Set<String> deny, Set<String> modes) {
        String name() { return data.getString("name"); }
        boolean enabled() { return data.getBoolean("enabled"); }
        Material icon() { return Material.valueOf(data.getString("icon")); }
        boolean permits(Player player) {
            String perm = data.getString("permission","");
            return perm.isEmpty() || player.hasPermission(perm);
        }
        boolean accepts(Player player) {
            String world = player.getWorld().getName().toUpperCase(Locale.ROOT);
            return enabled() && permits(player) && modes.contains(player.getGameMode().name())
                    && !deny.contains(world) && (allow.isEmpty() || allow.contains(world));
        }
    }

    private final Path folder;
    private final Map<UUID,Job> jobs = new LinkedHashMap<>();
    private Map<UUID,String> originals = new HashMap<>();
    int revision;

    Catalog(Path folder) throws Exception {
        this.folder = Files.createDirectories(folder);
        reload();
    }

    List<Job> list() {
        return jobs.values().stream().sorted(Comparator.comparing(Job::name,String.CASE_INSENSITIVE_ORDER)).toList();
    }
    Collection<Job> all() { return jobs.values(); }

    static YamlConfiguration fresh() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("name","Profesi baru"); y.set("icon","BOOK"); y.set("enabled",false);
        y.set("max-level",100); y.set("xp-per-level",100); y.set("modes","SURVIVAL");
        y.set("daily-actions",250); y.set("daily-money",1000);
        y.set("reward.level",0); y.set("reward.chance",100); y.set("reward.money",0);
        y.set("reward.item","AIR"); y.set("reward.count",1); y.set("reward.essence",0);
        return y;
    }

    static YamlConfiguration copy(YamlConfiguration source) {
        var y = new YamlConfiguration();
        try { y.loadFromString(source.saveToString()); }
        catch (Exception ex) { throw new IllegalArgumentException("Draf rusak.", ex); }
        return y;
    }

    static int number(YamlConfiguration y, String key, int min, int max) {
        if (!y.isInt(key) || y.getInt(key) < min || y.getInt(key) > max)
            throw new IllegalArgumentException(key + " harus " + min + "–" + max);
        return y.getInt(key);
    }

    static Set<String> tokens(String text) {
        Set<String> values = new LinkedHashSet<>();
        for (String raw : text.split(",")) if (!raw.isBlank()) values.add(raw.trim().toUpperCase(Locale.ROOT));
        return Set.copyOf(values);
    }

    static Job parse(UUID id, YamlConfiguration y) {
        String name = y.getString("name","");
        if (name.isBlank() || name.length() > 32 || y.getString("description","").length() > 100)
            throw new IllegalArgumentException("Nama 1–32 karakter, deskripsi maksimal 100.");
        if (!y.getString("permission","").matches("[a-zA-Z0-9_.-]{0,80}")
                || !y.getString("reward.template","").matches("[a-zA-Z0-9_-]{0,48}"))
            throw new IllegalArgumentException("Permission atau ID templat tidak valid.");
        Material icon = Material.valueOf(y.getString("icon",""));
        Material item = Material.valueOf(y.getString("reward.item",""));
        if (!icon.isItem() || icon.isAir() || (item != Material.AIR && !item.isItem()))
            throw new IllegalArgumentException("Gunakan material item vanilla.");
        int max = number(y,"max-level",2,1000);
        number(y,"xp-per-level",1,10000000);
        number(y,"daily-actions",1,1000000);
        number(y,"daily-money",0,100000000);
        number(y,"reward.money",0,1000000);
        number(y,"reward.essence",0,100);
        number(y,"reward.count",1,item == Material.AIR ? 64 : item.getMaxStackSize());
        number(y,"reward.chance",0,100);
        if (number(y,"reward.level",0,max) == 1) throw new IllegalArgumentException("Level hadiah harus 0 atau 2 ke atas.");
        Set<String> modes = tokens(y.getString("modes",""));
        if (modes.isEmpty() || !Set.of("SURVIVAL","ADVENTURE").containsAll(modes))
            throw new IllegalArgumentException("Mode SURVIVAL atau ADVENTURE.");
        var rules = new EnumMap<Activity,Rule>(Activity.class);
        for (Activity type : Activity.values()) {
            String path = "activities." + type;
            if (!y.contains(path)) continue;
            Set<String> targets = tokens(y.getString(path+".targets",""));
            for (String key : targets) {
                if (type == Activity.KILL || type == Activity.BREED) EntityType.valueOf(key);
                else Material.valueOf(key);
            }
            rules.put(type,new Rule(number(y,path+".xp",1,100000),number(y,path+".cooldown",1,86400),targets));
        }
        if (y.getBoolean("enabled") && rules.isEmpty()) throw new IllegalArgumentException("Pilih minimal satu aktivitas.");
        return new Job(id,y,Map.copyOf(rules),tokens(y.getString("allow","")),tokens(y.getString("deny","")),modes);
    }

    void reload() throws Exception {
        Map<UUID,Job> next = new LinkedHashMap<>();
        Map<UUID,String> raw = new HashMap<>();
        try (var files = Files.newDirectoryStream(folder,"*.yml")) {
            for (Path file : files) {
                UUID id = UUID.fromString(file.getFileName().toString().replaceFirst("\\.yml$",""));
                var y = new YamlConfiguration();
                String text = Files.readString(file);
                y.loadFromString(text);
                raw.put(id,text);
                next.put(id,parse(id,y));
            }
        }
        jobs.clear(); jobs.putAll(next); originals = raw; revision++;
    }

    void save(UUID id, YamlConfiguration draft, int version, boolean delete) throws Exception {
        if (version != revision) throw new IllegalStateException("Data berubah. Buka ulang editor.");
        Job checked = delete ? null : parse(id,copy(draft));
        if (!delete && jobs.values().stream().anyMatch(j -> !j.id.equals(id) && j.name().equalsIgnoreCase(checked.name())))
            throw new IllegalArgumentException("Nama sudah digunakan.");
        Path file = folder.resolve(id+".yml");
        String before = Files.exists(file) ? Files.readString(file) : null;
        if (!Objects.equals(before, originals.get(id))) throw new IllegalStateException("File berubah. Reload dahulu.");
        if (before != null) {
            Path archive = Files.createDirectories(folder.resolve("backups"));
            Files.writeString(Files.createTempFile(archive,id+"-", ".yml"),before);
        }
        if (delete) {
            Files.delete(file); jobs.remove(id); originals.remove(id);
        } else {
            String text = checked.data.saveToString();
            Path tmp = Files.createTempFile(folder,"draft-", ".tmp");
            try {
                Files.writeString(tmp,text);
                Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            } finally { Files.deleteIfExists(tmp); }
            jobs.put(id,checked); originals.put(id,text);
        }
        revision++;
    }
}
