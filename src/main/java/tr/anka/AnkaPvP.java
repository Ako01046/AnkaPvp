package tr.anka;

import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.configuration.file.*;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.*;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scoreboard.*;
import org.bukkit.util.Vector;
import java.io.*;
import java.lang.reflect.Array;
import java.util.*;

public class AnkaPvP extends JavaPlugin implements CommandExecutor, TabCompleter, Listener {

    private final Map<String, Arena> arenalar = new HashMap<>();
    private final Map<UUID, Mac> aktifMaclar = new HashMap<>();
    private final Map<UUID, DuelloIstek> istekler = new HashMap<>();
    private final Map<String, UUID> siraBekleyenler = new HashMap<>();
    private final Map<UUID, ItemStack[]> yedekInv = new HashMap<>();
    private final Map<UUID, Location> yedekKonum = new HashMap<>();
    private File arenaFile;
    private FileConfiguration arenaCfg;

    private final List<String> modlar = List.of("netherite", "crystal", "uhc", "sumo", "boxing", "archer", "gapple", "axe");

    @Override
    public void onEnable() {
        dosyaYukle();
        PluginCommand pvpCmd = getCommand("pvp");
        if (pvpCmd != null) { pvpCmd.setExecutor(this); pvpCmd.setTabCompleter(this); }
        PluginCommand duelCmd = getCommand("duello");
        if (duelCmd != null) { duelCmd.setExecutor(this); duelCmd.setTabCompleter(this); }
        Bukkit.getPluginManager().registerEvents(this, this);
        arenalariYukle();
        macDongusu();
    }

    @Override
    public void onDisable() {
        for (Mac m : new ArrayList<>(aktifMaclar.values())) m.haritayiTemizle();
        arenalariKaydet();
    }

    private void dosyaYukle() {
        arenaFile = new File(getDataFolder(), "arenalar.yml");
        if (!arenaFile.exists()) {
            getDataFolder().mkdirs();
            arenaCfg = new YamlConfiguration();
            try { arenaCfg.save(arenaFile); } catch (IOException ignored) {}
        }
        arenaCfg = YamlConfiguration.loadConfiguration(arenaFile);
    }

    private void dosyaKaydet() {
        try { arenaCfg.save(arenaFile); } catch (IOException ignored) {}
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String... args) {
        List<String> a = Arrays.asList(args);
        List<String> liste = new ArrayList<>();
        if (cmd.getName().equalsIgnoreCase("duello")) {
            if (a.size() == 1) {
                liste.add("kabul");
                for (Player pl : Bukkit.getOnlinePlayers()) if (!pl.getName().equals(sender.getName())) liste.add(pl.getName());
            } else if (a.size() == 2 && !a.get(0).equalsIgnoreCase("kabul")) {
                liste.addAll(modlar);
            }
        } else {
            if (a.size() == 1) {
                liste.addAll(List.of("sira", "bot", "ayril"));
                if (sender.isOp()) liste.addAll(List.of("arenaolustur", "pos1", "pos2", "sil", "liste"));
            } else if (a.size() == 2) {
                String alt = a.get(0).toLowerCase();
                if (alt.equals("sira") || alt.equals("bot")) liste.addAll(modlar);
                else if (alt.equals("arenaolustur") && sender.isOp()) liste.addAll(List.of("arena1", "arena2", "sumo1"));
                else if (sender.isOp()) liste.addAll(arenalar.keySet());
            } else if (a.size() == 3 && a.get(0).equalsIgnoreCase("arenaolustur") && sender.isOp()) {
                liste.addAll(List.of("kolezyum", "buz", "nether", "japon"));
            }
        }
        String son = a.get(a.size() - 1).toLowerCase();
        return liste.stream().filter(s -> s.toLowerCase().startsWith(son)).toList();
    }
    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String... args) {
        if (!(sender instanceof Player p)) return true;
        String prf = "§8[§cAnkaPvP§8] ";
        List<String> a = Arrays.asList(args);

        if (cmd.getName().equalsIgnoreCase("duello")) {
            if (aktifMaclar.containsKey(p.getUniqueId())) { p.sendMessage(prf + "§cZaten bir duellodasin!"); return true; }
            if (a.isEmpty()) { p.sendMessage(prf + "§e/duello <oyuncu> [mod] §7veya §e/duello kabul"); return true; }
            if (a.get(0).equalsIgnoreCase("kabul")) {
                DuelloIstek istek = istekler.remove(p.getUniqueId());
                if (istek == null || System.currentTimeMillis() - istek.zaman > 60000) {
                    p.sendMessage(prf + "§cGecerli bir duello istegin yok!"); return true;
                }
                Player gonderen = Bukkit.getPlayer(istek.gonderen);
                if (gonderen == null || !gonderen.isOnline() || aktifMaclar.containsKey(gonderen.getUniqueId())) {
                    p.sendMessage(prf + "§cRakip su an musait degil!"); return true;
                }
                Arena bosArena = bosArenaBul();
                if (bosArena == null) { p.sendMessage(prf + "§cSu an tum arenalar dolu!"); return true; }
                macBaslat(gonderen, p, bosArena, istek.mod);
                return true;
            }
            Player hedef = Bukkit.getPlayer(a.get(0));
            if (hedef == null || hedef == p) { p.sendMessage(prf + "§cOyuncu bulunamadi!"); return true; }
            if (a.size() >= 2 && modlar.contains(a.get(1).toLowerCase())) {
                istekGonder(p, hedef, a.get(1).toLowerCase());
            } else {
                modMenusuAc(p, hedef, false);
            }
            return true;
        }

        if (a.isEmpty()) {
            p.sendMessage(prf + "§e/pvp sira [mod] §7- Otomatik eslesme (15sn rakip gelmezse Bot gelir)");
            p.sendMessage(prf + "§e/pvp bot [mod] §7- Tek basina aninda Yapay Zeka Bot ile 1v1 gir");
            if (p.isOp()) p.sendMessage(prf + "§cOP: /pvp arenaolustur <ad> [kolezyum|buz|nether|japon], pos1, pos2, sil, liste");
            return true;
        }

        String alt = a.get(0).toLowerCase();
        if (alt.equals("sira")) {
            if (aktifMaclar.containsKey(p.getUniqueId())) { p.sendMessage(prf + "§cZaten duellodasin!"); return true; }
            if (a.size() < 2 || !modlar.contains(a.get(1).toLowerCase())) {
                modMenusuAc(p, null, false);
                return true;
            }
            sirayaGir(p, a.get(1).toLowerCase());
            return true;
        } else if (alt.equals("bot")) {
            if (aktifMaclar.containsKey(p.getUniqueId())) { p.sendMessage(prf + "§cZaten duellodasin!"); return true; }
            if (a.size() < 2 || !modlar.contains(a.get(1).toLowerCase())) {
                modMenusuAc(p, null, true);
                return true;
            }
            Arena bosArena = bosArenaBul();
            if (bosArena == null) { p.sendMessage(prf + "§cBos arena yok! Once /pvp arenaolustur arena1 yaz."); return true; }
            botMacBaslat(p, bosArena, a.get(1).toLowerCase());
            return true;
        } else if (alt.equals("ayril")) {
            siraBekleyenler.values().remove(p.getUniqueId());
            Mac m = aktifMaclar.get(p.getUniqueId());
            if (m != null) macBitir(m, m.p2, p);
            else p.sendMessage(prf + "§eSiradan ayrildin.");
            return true;
        }

        if (!p.isOp()) { p.sendMessage(prf + "§cYetkin yok!"); return true; }
        if (alt.equals("arenaolustur") && a.size() >= 2) {
            String ad = a.get(1).toLowerCase();
            String tema = a.size() >= 3 ? a.get(2).toLowerCase() : "kolezyum";
            Location m = p.getLocation().getBlock().getLocation();
            m.setY(80);
            arenaInsaEt(p, m, ad, tema);
        } else if (alt.equals("pos1") && a.size() >= 2) {
            Arena ar = arenalar.computeIfAbsent(a.get(1).toLowerCase(), Arena::new);
            ar.pos1 = p.getLocation(); arenalariKaydet(); p.sendMessage(prf + "§a1. dogus noktasi ayarlandi!");
        } else if (alt.equals("pos2") && a.size() >= 2) {
            Arena ar = arenalar.computeIfAbsent(a.get(1).toLowerCase(), Arena::new);
            ar.pos2 = p.getLocation(); arenalariKaydet(); p.sendMessage(prf + "§a2. dogus noktasi ayarlandi!");
        } else if (alt.equals("sil") && a.size() >= 2) {
            arenalar.remove(a.get(1).toLowerCase()); arenalariKaydet(); p.sendMessage(prf + "§cArena silindi!");
        } else if (alt.equals("liste")) {
            p.sendMessage(prf + "§eArenalar: §f" + String.join(", ", arenalar.keySet()));
        }
        return true;
    }
    private void sirayaGir(Player p, String mod) {
        String prf = "§8[§cAnkaPvP§8] ";
        UUID bekleyen = siraBekleyenler.get(mod);
        if (bekleyen != null && !bekleyen.equals(p.getUniqueId())) {
            Player rakip = Bukkit.getPlayer(bekleyen);
            siraBekleyenler.remove(mod);
            if (rakip != null && rakip.isOnline() && !aktifMaclar.containsKey(rakip.getUniqueId())) {
                Arena ar = bosArenaBul();
                if (ar != null) { macBaslat(rakip, p, ar, mod); return; }
            }
        }
        siraBekleyenler.put(mod, p.getUniqueId());
        p.sendMessage(prf + "§e" + mod.toUpperCase() + " §asirasina girdin! 15 saniye icinde rakip gelmezse §eAnkaBot §aile mac baslayacak...");
        new BukkitRunnable() {
            int s = 15;
            @Override
            public void run() {
                if (!p.isOnline() || !p.getUniqueId().equals(siraBekleyenler.get(mod))) { cancel(); return; }
                if (s <= 0) {
                    siraBekleyenler.remove(mod);
                    Arena ar = bosArenaBul();
                    if (ar != null) botMacBaslat(p, ar, mod);
                    else p.sendMessage(prf + "§cSu an bos arena yok!");
                    cancel();
                    return;
                }
                s--;
            }
        }.runTaskTimer(this, 20L, 20L);
    }

    private void arenaInsaEt(Player p, Location m, String ad, String tema) {
        World w = m.getWorld();
        int mx = m.getBlockX(), my = m.getBlockY(), mz = m.getBlockZ();

        Material ana = switch (tema) {
            case "buz" -> Material.PACKED_ICE;
            case "nether" -> Material.NETHER_BRICKS;
            case "japon" -> Material.DARK_PRISMARINE;
            default -> Material.STONE_BRICKS;
        };
        Material sus = switch (tema) {
            case "buz" -> Material.BLUE_ICE;
            case "nether" -> Material.CHISELED_NETHER_BRICKS;
            case "japon" -> Material.POLISHED_BLACKSTONE_BRICKS;
            default -> Material.CHISELED_STONE_BRICKS;
        };
        Material ahsap = switch (tema) {
            case "buz" -> Material.SPRUCE_PLANKS;
            case "nether" -> Material.CRIMSON_PLANKS;
            case "japon" -> Material.CHERRY_PLANKS;
            default -> Material.OAK_PLANKS;
        };

        for (int x = -26; x <= 26; x++) {
            for (int z = -26; z <= 26; z++) {
                double d = Math.sqrt(x * x + z * z);
                if (d <= 24.5) {
                    w.getBlockAt(mx + x, my - 2, mz + z).setType(Material.COBBLESTONE, false);
                    w.getBlockAt(mx + x, my - 1, mz + z).setType(d < 4 ? sus : ((x + z) % 3 == 0 ? ahsap : ana), false);
                } else if (d <= 26.2) {
                    for (int y = 0; y <= 5; y++) {
                        Material duvar = (y == 5) ? Material.SEA_LANTERN : ((x + z) % 2 == 0 ? ana : sus);
                        w.getBlockAt(mx + x, my + y, mz + z).setType(duvar, false);
                    }
                }
            }
        }
        List<int[]> koseler = List.of(new int[]{14, 14}, new int[]{-14, 14}, new int[]{14, -14}, new int[]{-14, -14});
        for (int[] k : koseler) {
            int kx = Array.getInt(k, 0), kz = Array.getInt(k, 1);
            for (int y = 0; y <= 6; y++) w.getBlockAt(mx + kx, my + y, mz + kz).setType(sus, false);
            w.getBlockAt(mx + kx, my + 7, mz + kz).setType(Material.LANTERN, false);
        }

        Arena ar = new Arena(ad);
        ar.pos1 = new Location(w, mx + 0.5, my, mz - 17.5, 0f, 0f);
        ar.pos2 = new Location(w, mx + 0.5, my, mz + 18.5, 180f, 0f);
        arenalar.put(ad, ar);
        arenalariKaydet();

        p.teleport(ar.pos1);
        p.sendMessage("§8[§cAnkaPvP§8] §a1v1 Kolezyum Arenasi insa edildi: §e" + ad);
    }
    private void modMenusuAc(Player p, Player hedef, boolean botMu) {
        String baslik = hedef != null ? "§81v1 Mod Sec: §c" + hedef.getName() : (botMu ? "§8Bot 1v1 Mod Sec" : "§8Sira 1v1 Mod Sec");
        Inventory inv = Bukkit.createInventory(null, 27, baslik);
        inv.setItem(10, ikon(Material.NETHERITE_SWORD, "§5Netherite PvP", "netherite"));
        inv.setItem(11, ikon(Material.END_CRYSTAL, "§dCrystal PvP", "crystal"));
        inv.setItem(12, ikon(Material.LAVA_BUCKET, "§6Classic / UHC PvP", "uhc"));
        inv.setItem(13, ikon(Material.SLIME_BALL, "§aSumo PvP", "sumo"));
        inv.setItem(14, ikon(Material.RED_DYE, "§cBoxing (100 Vurus)", "boxing"));
        inv.setItem(15, ikon(Material.BOW, "§eOkcu (Archer) PvP", "archer"));
        inv.setItem(16, ikon(Material.ENCHANTED_GOLDEN_APPLE, "§6Gapple (OP) PvP", "gapple"));
        inv.setItem(22, ikon(Material.DIAMOND_AXE, "§bBalta & Kalkan (Axe)", "axe"));
        p.openInventory(inv);
    }

    private ItemStack ikon(Material m, String ad, String kod) {
        ItemStack i = new ItemStack(m);
        ItemMeta meta = i.getItemMeta();
        meta.setDisplayName(ad);
        meta.setLore(List.of("§7Mod: §f" + kod, "§aTikla ve basla!"));
        i.setItemMeta(meta);
        return i;
    }

    private void istekGonder(Player gonderen, Player hedef, String mod) {
        istekler.put(hedef.getUniqueId(), new DuelloIstek(gonderen.getUniqueId(), mod, System.currentTimeMillis()));
        gonderen.sendMessage("§8[§cAnkaPvP§8] §e" + hedef.getName() + " §aadli oyuncuya §b" + mod.toUpperCase() + " §aduello istegi gonderildi!");
        hedef.sendMessage("§8[§cAnkaPvP§8] §e" + gonderen.getName() + " §asana §b" + mod.toUpperCase() + " §aduellosu gonderdi! Kabul etmek icin: §a/duello kabul");
    }

    private Arena bosArenaBul() {
        for (Arena ar : arenalar.values()) if (!ar.dolu && ar.pos1 != null && ar.pos2 != null) return ar;
        return null;
    }

    private void oyuncuHazirla(Player pl, String mod) {
        yedekInv.put(pl.getUniqueId(), pl.getInventory().getContents());
        yedekKonum.put(pl.getUniqueId(), pl.getLocation());
        pl.getInventory().clear();
        pl.getInventory().setArmorContents(null);
        for (PotionEffect pe : pl.getActivePotionEffects()) pl.removePotionEffect(pe.getType());
        pl.setHealth(20.0);
        pl.setFoodLevel(20);
        pl.setGameMode(GameMode.SURVIVAL);
        kitVer(pl, mod);
    }

    private void macBaslat(Player p1, Player p2, Arena arena, String mod) {
        arena.dolu = true;
        Mac mac = new Mac(p1, p2, null, arena, mod);
        aktifMaclar.put(p1.getUniqueId(), mac);
        aktifMaclar.put(p2.getUniqueId(), mac);
        oyuncuHazirla(p1, mod);
        oyuncuHazirla(p2, mod);
        p1.teleport(arena.pos1);
        p2.teleport(arena.pos2);
        p1.sendTitle("§c§l1v1 DUELLO", "§eMod: §f" + mod.toUpperCase() + " §7vs §c" + p2.getName(), 5, 40, 5);
        p2.sendTitle("§c§l1v1 DUELLO", "§eMod: §f" + mod.toUpperCase() + " §7vs §c" + p1.getName(), 5, 40, 5);
    }

    private void botMacBaslat(Player p1, Arena arena, String mod) {
        arena.dolu = true;
        oyuncuHazirla(p1, mod);
        p1.teleport(arena.pos1);

        Husk bot = (Husk) arena.pos2.getWorld().spawnEntity(arena.pos2, EntityType.HUSK);
        bot.setCustomName("§eAnkaBot");
        bot.setCustomNameVisible(true);
        bot.setSilent(true);
        bot.setAdult();
        bot.setRemoveWhenFarAway(false);
        bot.setMaxHealth(20.0);
        bot.setHealth(20.0);

        ItemStack kafa = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta sm = (SkullMeta) kafa.getItemMeta();
        if (sm != null) { sm.setOwningPlayer(Bukkit.getOfflinePlayer("Steve")); kafa.setItemMeta(sm); }
        bot.getEquipment().setHelmet(kafa);
        if (!mod.equals("sumo")) {
            bot.getEquipment().setChestplate(new ItemStack(mod.equals("netherite") || mod.equals("crystal") ? Material.NETHERITE_CHESTPLATE : Material.DIAMOND_CHESTPLATE));
            bot.getEquipment().setLeggings(new ItemStack(mod.equals("netherite") || mod.equals("crystal") ? Material.NETHERITE_LEGGINGS : Material.DIAMOND_LEGGINGS));
            bot.getEquipment().setBoots(new ItemStack(mod.equals("netherite") || mod.equals("crystal") ? Material.NETHERITE_BOOTS : Material.DIAMOND_BOOTS));
            bot.getEquipment().setItemInMainHand(new ItemStack(mod.equals("axe") ? Material.DIAMOND_AXE : (mod.equals("archer") ? Material.BOW : Material.NETHERITE_SWORD)));
        }

        Mac mac = new Mac(p1, null, bot, arena, mod);
        aktifMaclar.put(p1.getUniqueId(), mac);
        p1.sendTitle("§c§l1v1 BOT DUELLO", "§eMod: §f" + mod.toUpperCase() + " §7vs §eAnkaBot", 5, 40, 5);
    }
    private void kitVer(Player p, String mod) {
        PlayerInventory inv = p.getInventory();
        switch (mod) {
            case "netherite" -> {
                inv.setHelmet(buyulu(Material.NETHERITE_HELMET, Enchantment.PROTECTION, 4));
                inv.setChestplate(buyulu(Material.NETHERITE_CHESTPLATE, Enchantment.PROTECTION, 4));
                inv.setLeggings(buyulu(Material.NETHERITE_LEGGINGS, Enchantment.PROTECTION, 4));
                inv.setBoots(buyulu(Material.NETHERITE_BOOTS, Enchantment.PROTECTION, 4));
                inv.setItem(0, buyulu(Material.NETHERITE_SWORD, Enchantment.SHARPNESS, 5));
                inv.setItem(1, new ItemStack(Material.GOLDEN_APPLE, 16));
                inv.setItemInOffHand(new ItemStack(Material.TOTEM_OF_UNDYING));
            }
            case "crystal" -> {
                inv.setHelmet(buyulu(Material.NETHERITE_HELMET, Enchantment.PROTECTION, 4));
                inv.setChestplate(buyulu(Material.NETHERITE_CHESTPLATE, Enchantment.PROTECTION, 4));
                inv.setLeggings(buyulu(Material.NETHERITE_LEGGINGS, Enchantment.BLAST_PROTECTION, 4));
                inv.setBoots(buyulu(Material.NETHERITE_BOOTS, Enchantment.PROTECTION, 4));
                inv.setItem(0, buyulu(Material.NETHERITE_SWORD, Enchantment.SHARPNESS, 5));
                inv.setItem(1, new ItemStack(Material.END_CRYSTAL, 64));
                inv.setItem(2, new ItemStack(Material.OBSIDIAN, 64));
                inv.setItem(3, new ItemStack(Material.RESPAWN_ANCHOR, 16));
                inv.setItem(4, new ItemStack(Material.GLOWSTONE, 64));
                inv.setItem(5, new ItemStack(Material.GOLDEN_APPLE, 16));
                inv.setItemInOffHand(new ItemStack(Material.TOTEM_OF_UNDYING));
            }
            case "uhc" -> {
                inv.setHelmet(buyulu(Material.DIAMOND_HELMET, Enchantment.PROTECTION, 2));
                inv.setChestplate(buyulu(Material.DIAMOND_CHESTPLATE, Enchantment.PROTECTION, 2));
                inv.setLeggings(buyulu(Material.DIAMOND_LEGGINGS, Enchantment.PROTECTION, 2));
                inv.setBoots(buyulu(Material.DIAMOND_BOOTS, Enchantment.PROTECTION, 2));
                inv.setItem(0, buyulu(Material.DIAMOND_SWORD, Enchantment.SHARPNESS, 3));
                inv.setItem(1, new ItemStack(Material.FISHING_ROD));
                inv.setItem(2, buyulu(Material.BOW, Enchantment.POWER, 2));
                inv.setItem(3, new ItemStack(Material.GOLDEN_APPLE, 8));
                inv.setItem(4, new ItemStack(Material.WATER_BUCKET));
                inv.setItem(5, new ItemStack(Material.LAVA_BUCKET));
                inv.setItem(6, new ItemStack(Material.COBBLESTONE, 64));
                inv.setItem(8, new ItemStack(Material.ARROW, 32));
            }
            case "boxing" -> {
                inv.setItem(0, buyulu(Material.DIAMOND_SWORD, Enchantment.UNBREAKING, 10));
                p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 999999, 1));
            }
            case "archer" -> {
                inv.setHelmet(new ItemStack(Material.LEATHER_HELMET));
                inv.setChestplate(new ItemStack(Material.LEATHER_CHESTPLATE));
                inv.setLeggings(new ItemStack(Material.LEATHER_LEGGINGS));
                inv.setBoots(new ItemStack(Material.LEATHER_BOOTS));
                ItemStack yay = buyulu(Material.BOW, Enchantment.POWER, 3);
                yay.addUnsafeEnchantment(Enchantment.INFINITY, 1);
                inv.setItem(0, yay);
                inv.setItem(1, new ItemStack(Material.GOLDEN_APPLE, 4));
                inv.setItem(8, new ItemStack(Material.ARROW, 1));
                p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 999999, 1));
            }
            case "gapple" -> {
                inv.setHelmet(buyulu(Material.DIAMOND_HELMET, Enchantment.PROTECTION, 4));
                inv.setChestplate(buyulu(Material.DIAMOND_CHESTPLATE, Enchantment.PROTECTION, 4));
                inv.setLeggings(buyulu(Material.DIAMOND_LEGGINGS, Enchantment.PROTECTION, 4));
                inv.setBoots(buyulu(Material.DIAMOND_BOOTS, Enchantment.PROTECTION, 4));
                inv.setItem(0, buyulu(Material.DIAMOND_SWORD, Enchantment.SHARPNESS, 5));
                inv.setItem(1, new ItemStack(Material.ENCHANTED_GOLDEN_APPLE, 32));
            }
            case "axe" -> {
                inv.setHelmet(new ItemStack(Material.DIAMOND_HELMET));
                inv.setChestplate(new ItemStack(Material.DIAMOND_CHESTPLATE));
                inv.setLeggings(new ItemStack(Material.DIAMOND_LEGGINGS));
                inv.setBoots(new ItemStack(Material.DIAMOND_BOOTS));
                inv.setItem(0, new ItemStack(Material.DIAMOND_AXE));
                inv.setItem(1, new ItemStack(Material.DIAMOND_SWORD));
                inv.setItem(2, new ItemStack(Material.BOW));
                inv.setItem(3, new ItemStack(Material.CROSSBOW));
                inv.setItem(8, new ItemStack(Material.ARROW, 16));
                inv.setItemInOffHand(new ItemStack(Material.SHIELD));
            }
        }
    }

    private ItemStack buyulu(Material m, Enchantment e, int lvl) {
        ItemStack i = new ItemStack(m);
        i.addUnsafeEnchantment(e, lvl);
        return i;
    }

    private void macBitir(Mac mac, Player kazanan, Player kaybeden) {
        if (mac.bitti) return;
        mac.bitti = true;
        mac.haritayiTemizle();
        mac.arena.dolu = false;
        if (mac.bot != null && !mac.bot.isDead()) mac.bot.remove();

        String kazananAd = (kazanan != null) ? kazanan.getName() : "AnkaBot";
        String kaybedenAd = (kaybeden != null) ? kaybeden.getName() : "AnkaBot";
        Bukkit.broadcastMessage("§8[§cAnkaPvP§8] §a" + kazananAd + " §f(" + mac.mod.toUpperCase() + ") duellosunda §c" + kaybedenAd + " §fadli rakibini yendi!");

        for (Player pl : List.of(mac.p1, mac.p2)) {
            if (pl == null) continue;
            aktifMaclar.remove(pl.getUniqueId());
            pl.getInventory().clear();
            pl.getInventory().setArmorContents(null);
            for (PotionEffect pe : pl.getActivePotionEffects()) pl.removePotionEffect(pe.getType());
            pl.setScoreboard(Bukkit.getScoreboardManager().getNewScoreboard());
            pl.setHealth(20.0);
            pl.setFoodLevel(20);
            pl.setFireTicks(0);
            if (yedekInv.containsKey(pl.getUniqueId())) pl.getInventory().setContents(yedekInv.remove(pl.getUniqueId()));
            if (yedekKonum.containsKey(pl.getUniqueId())) pl.teleport(yedekKonum.remove(pl.getUniqueId()));
        }
    }
    private void macDongusu() {
        new BukkitRunnable() {
            @Override
            public void run() {
                for (Mac m : new HashSet<>(aktifMaclar.values())) {
                    if (m.bitti) continue;
                    m.sure++;
                    if (m.bot != null) {
                        if (m.bot.isDead()) { macBitir(m, m.p1, null); continue; }
                        m.bot.setTarget(m.p1);
                        if (m.bot.getLocation().distance(m.p1.getLocation()) <= 3.2) {
                            m.bot.swingMainHand();
                            Vector yon = m.p1.getLocation().toVector().subtract(m.bot.getLocation().toVector()).normalize();
                            m.p1.setVelocity(yon.multiply(0.42).setY(0.25));
                            if (!m.mod.equals("sumo") && !m.mod.equals("boxing")) m.p1.damage(3.0, m.bot);
                            if (m.mod.equals("boxing") && m.vuruslar.merge(m.bot.getUniqueId(), 1, Integer::sum) >= 100) {
                                macBitir(m, null, m.p1); continue;
                            }
                        }
                    }
                    if (m.mod.equals("sumo")) {
                        if (m.p1.getLocation().getY() < m.arena.pos1.getY() - 3) { macBitir(m, m.p2, m.p1); continue; }
                        if (m.p2 != null && m.p2.getLocation().getY() < m.arena.pos2.getY() - 3) { macBitir(m, m.p1, m.p2); continue; }
                        if (m.bot != null && m.bot.getLocation().getY() < m.arena.pos2.getY() - 3) { macBitir(m, m.p1, null); continue; }
                    }
                    m.tabloGuncelle();
                }
            }
        }.runTaskTimer(this, 10L, 10L);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        String baslik = e.getView().getTitle();
        if (baslik.startsWith("§81v1 Mod Sec: §c") || baslik.equals("§8Bot 1v1 Mod Sec") || baslik.equals("§8Sira 1v1 Mod Sec")) {
            e.setCancelled(true);
            if (e.getCurrentItem() == null || e.getCurrentItem().getItemMeta() == null) return;
            String mod = e.getCurrentItem().getItemMeta().getLore().get(0).replace("§7Mod: §f", "");
            p.closeInventory();
            if (baslik.equals("§8Bot 1v1 Mod Sec")) {
                Arena ar = bosArenaBul();
                if (ar != null) botMacBaslat(p, ar, mod);
                else p.sendMessage("§8[§cAnkaPvP§8] §cBos arena yok!");
            } else if (baslik.equals("§8Sira 1v1 Mod Sec")) {
                sirayaGir(p, mod);
            } else {
                Player hedef = Bukkit.getPlayer(baslik.replace("§81v1 Mod Sec: §c", ""));
                if (hedef != null) istekGonder(p, hedef, mod);
            }
        }
    }

    @EventHandler
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player saldiran)) return;
        Mac m = aktifMaclar.get(saldiran.getUniqueId());
        if (m == null) return;
        if (e.getEntity() == m.p2 || e.getEntity() == m.bot) {
            if (m.mod.equals("sumo") || m.mod.equals("boxing")) e.setDamage(0.0);
            if (m.mod.equals("boxing")) {
                if (m.vuruslar.merge(saldiran.getUniqueId(), 1, Integer::sum) >= 100) {
                    macBitir(m, saldiran, m.p2);
                }
            }
        }
    }

    @EventHandler
    public void onPlace(BlockPlaceEvent e) {
        Mac m = aktifMaclar.get(e.getPlayer().getUniqueId());
        if (m != null) m.degisenBloklar.add(e.getBlock().getLocation());
    }

    @EventHandler
    public void onBucket(PlayerBucketEmptyEvent e) {
        Mac m = aktifMaclar.get(e.getPlayer().getUniqueId());
        if (m != null) m.degisenBloklar.add(e.getBlock().getLocation());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        Player olen = e.getEntity();
        Mac m = aktifMaclar.get(olen.getUniqueId());
        if (m == null) return;
        e.setDeathMessage(null);
        e.getDrops().clear();
        Player kazanan = (olen == m.p1) ? m.p2 : m.p1;
        Bukkit.getScheduler().runTaskLater(this, () -> {
            olen.spigot().respawn();
            macBitir(m, kazanan, olen);
        }, 1L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        siraBekleyenler.values().remove(e.getPlayer().getUniqueId());
        Mac m = aktifMaclar.get(e.getPlayer().getUniqueId());
        if (m != null) macBitir(m, (e.getPlayer() == m.p1) ? m.p2 : m.p1, e.getPlayer());
    }

    private void arenalariKaydet() {
        arenaCfg.set("arenalar", null);
        for (Arena ar : arenalar.values()) {
            arenaCfg.set("arenalar." + ar.ad + ".pos1", ar.pos1);
            arenaCfg.set("arenalar." + ar.ad + ".pos2", ar.pos2);
        }
        dosyaKaydet();
    }

    private void arenalariYukle() {
        if (!arenaCfg.contains("arenalar")) return;
        for (String ad : arenaCfg.getConfigurationSection("arenalar").getKeys(false)) {
            Arena ar = new Arena(ad);
            ar.pos1 = arenaCfg.getLocation("arenalar." + ad + ".pos1");
            ar.pos2 = arenaCfg.getLocation("arenalar." + ad + ".pos2");
            arenalar.put(ad, ar);
        }
    }

    static class Arena {
        String ad; Location pos1, pos2; boolean dolu = false;
        Arena(String ad) { this.ad = ad; }
    }

    record DuelloIstek(UUID gonderen, String mod, long zaman) {}

    class Mac {
        Player p1, p2; Husk bot; Arena arena; String mod; int sure = 0; boolean bitti = false;
        Map<UUID, Integer> vuruslar = new HashMap<>();
        Set<Location> degisenBloklar = new HashSet<>();

        Mac(Player p1, Player p2, Husk bot, Arena arena, String mod) { this.p1 = p1; this.p2 = p2; this.bot = bot; this.arena = arena; this.mod = mod; }

        void haritayiTemizle() {
            for (Location loc : degisenBloklar) loc.getBlock().setType(Material.AIR, false);
            degisenBloklar.clear();
        }

        void tabloGuncelle() {
            for (Player pl : List.of(p1, p2)) {
                if (pl == null) continue;
                String rakipAd = (pl == p1) ? (p2 != null ? p2.getName() : "AnkaBot") : p1.getName();
                UUID rakipId = (pl == p1) ? (p2 != null ? p2.getUniqueId() : bot.getUniqueId()) : p1.getUniqueId();
                Scoreboard sb = Bukkit.getScoreboardManager().getNewScoreboard();
                Objective obj = sb.registerNewObjective("pvp", Criteria.DUMMY, "§c§l1v1 DUELLO");
                obj.setDisplaySlot(DisplaySlot.SIDEBAR);
                obj.getScore("§7Mod: §e" + mod.toUpperCase()).setScore(6);
                obj.getScore("§7Sure: §f" + (sure / 2) + "s").setScore(5);
                obj.getScore(" ").setScore(4);
                obj.getScore("§7Rakip: §c" + rakipAd).setScore(3);
                if (mod.equals("boxing")) {
                    obj.getScore("§aSenin Vurusun: §f" + vuruslar.getOrDefault(pl.getUniqueId(), 0) + "/100").setScore(2);
                    obj.getScore("§cRakip Vurusu: §f" + vuruslar.getOrDefault(rakipId, 0) + "/100").setScore(1);
                } else {
                    obj.getScore("§aCanin: §c" + (int) Math.ceil(pl.getHealth()) + "❤").setScore(2);
                }
                pl.setScoreboard(sb);
            }
        }
    }
}
