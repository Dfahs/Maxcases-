package ru.vanillahunt.cases;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public class DonateCases extends JavaPlugin implements Listener {
    private final MiniMessage mm = MiniMessage.miniMessage();
    private File keysFile;
    private YamlConfiguration keysData;
    private boolean isSpinning = false;

    private record Prize(String id, String name, double weight, String command, Material blockMat) {}

    @Override
    public void onEnable() {
        saveDefaultConfig();
        keysFile = new File(getDataFolder(), "keys.yml");
        if (!keysFile.exists()) {
            try { keysFile.createNewFile(); } catch (IOException ignored) {}
        }
        keysData = YamlConfiguration.loadConfiguration(keysFile);
        Bukkit.getPluginManager().registerEvents(this, this);
    }

    private int getKeys(UUID uuid) { return keysData.getInt(uuid.toString(), 0); }
    private void setKeys(UUID uuid, int amount) {
        keysData.set(uuid.toString(), Math.max(0, amount));
        try { keysData.save(keysFile); } catch (IOException ignored) {}
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!sender.hasPermission("donatecases.admin")) {
            sender.sendMessage(mm.deserialize("<red>У вас нет прав!"));
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("setblock")) {
            if (!(sender instanceof Player p)) return true;
            Block b = p.getTargetBlockExact(5);
            if (b == null) {
                p.sendMessage(mm.deserialize("<red>Посмотрите на шалкер кейса!"));
                return true;
            }
            getConfig().set("block.world", b.getWorld().getUID().toString());
            getConfig().set("block.x", b.getX());
            getConfig().set("block.y", b.getY());
            getConfig().set("block.z", b.getZ());
            saveConfig();
            p.sendMessage(mm.deserialize("<green>Блок кейса успешно установлен!"));
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            reloadConfig();
            sender.sendMessage(mm.deserialize("<green>Конфигурация кейсов перезагружена!"));
            return true;
        }
        if (args.length >= 3 && args[0].equalsIgnoreCase("give")) {
            OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
            int add;
            try { add = Integer.parseInt(args[2]); } catch (NumberFormatException e) { return true; }
            setKeys(target.getUniqueId(), getKeys(target.getUniqueId()) + add);
            sender.sendMessage(mm.deserialize("<green>Выдано <yellow>" + add + " <green>ключей игроку <white>" + args[1]));
            return true;
        }
        sender.sendMessage(mm.deserialize("<gold>Команды: <white>/case give <ник> <кол-во> | /case setblock | /case reload"));
        return true;
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null) return;

        Block b = e.getClickedBlock();
        String wUid = getConfig().getString("block.world", "");
        int bx = getConfig().getInt("block.x");
        int by = getConfig().getInt("block.y");
        int bz = getConfig().getInt("block.z");

        if (b.getWorld().getUID().toString().equals(wUid) && b.getX() == bx && b.getY() == by && b.getZ() == bz) {
            e.setCancelled(true);
            openCaseMenu(e.getPlayer());
        }
    }

    private void openCaseMenu(Player player) {
        Inventory inv = Bukkit.createInventory(null, 27, mm.deserialize("<dark_gray>КЕЙС"));
        int keys = getKeys(player.getUniqueId());

        ItemStack chest = new ItemStack(Material.CHEST);
        ItemMeta meta = chest.getItemMeta();
        meta.displayName(mm.deserialize("<gold><bold>Открыть кейс"));
        List<Component> lore = new ArrayList<>();
        lore.add(mm.deserialize("<gray>Количество кейсов: <yellow>" + keys));
        lore.add(Component.empty());
        lore.add(mm.deserialize("<gold><bold>ДОНАТ НИЖЕ ИМЕЮЩЕГОСЯ НЕ ВЫПАДАЕТ!"));
        lore.add(Component.empty());
        lore.add(mm.deserialize("<white>Открыв этот кейс, вы гарантированно"));
        lore.add(mm.deserialize("<white>получите одну из привилегий сервера."));
        lore.add(Component.empty());
        lore.add(keys > 0 ? mm.deserialize("<green>▶ Нажмите, чтобы крутить!") : mm.deserialize("<red>✖ У вас нет ключей!"));
        meta.lore(lore);
        chest.setItemMeta(meta);

        inv.setItem(13, chest);
        player.openInventory(inv);
    }

    @EventHandler
    public void onMenuClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player player)) return;
        String title = mm.serialize(e.getView().title());
        if (!title.contains("КЕЙС")) return;
        e.setCancelled(true);

        if (e.getRawSlot() == 13) {
            int keys = getKeys(player.getUniqueId());
            if (keys <= 0) {
                player.sendMessage(mm.deserialize("<red>У вас нет ключей от донат-кейса!"));
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
                return;
            }
            if (isSpinning) {
                player.sendMessage(mm.deserialize("<yellow>Кейс уже открывается, подождите пару секунд!"));
                return;
            }
            player.closeInventory();
            setKeys(player.getUniqueId(), keys - 1);
            startWheelAnimation(player);
        }
    }

    private Material matchShulkerByColor(String name) {
        String low = name.toLowerCase();
        if (low.contains("<green>")) return Material.LIME_SHULKER_BOX;
        if (low.contains("<dark_green>")) return Material.GREEN_SHULKER_BOX;
        if (low.contains("<aqua>")) return Material.LIGHT_BLUE_SHULKER_BOX;
        if (low.contains("<dark_aqua>")) return Material.CYAN_SHULKER_BOX;
        if (low.contains("<blue>") || low.contains("<dark_blue>")) return Material.BLUE_SHULKER_BOX;
        if (low.contains("<gold>")) return Material.ORANGE_SHULKER_BOX;
        if (low.contains("<yellow>")) return Material.YELLOW_SHULKER_BOX;
        if (low.contains("<red>") || low.contains("<dark_red>")) return Material.RED_SHULKER_BOX;
        if (low.contains("<light_purple>")) return Material.PINK_SHULKER_BOX;
        if (low.contains("<dark_purple>")) return Material.PURPLE_SHULKER_BOX;
        return Material.MAGENTA_SHULKER_BOX;
    }

    private List<Prize> loadPrizes() {
        List<Prize> list = new ArrayList<>();
        ConfigurationSection sec = getConfig().getConfigurationSection("prizes");
        if (sec == null) return list;

        for (String key : sec.getKeys(false)) {
            String name = sec.getString(key + ".name", key);
            double weight = sec.getDouble(key + ".weight", 1.0);
            String cmd = sec.getString(key + ".command", "");
            list.add(new Prize(key, name, weight, cmd, matchShulkerByColor(name)));
        }
        return list;
    }
    private Prize pickWinner(List<Prize> prizes) {
        double total = prizes.stream().mapToDouble(Prize::weight).sum();
        double r = ThreadLocalRandom.current().nextDouble(total);
        double cur = 0;
        for (Prize p : prizes) {
            cur += p.weight();
            if (r <= cur) return p;
        }
        return prizes.get(prizes.size() - 1);
    }

    private void startWheelAnimation(Player player) {
        List<Prize> allPrizes = loadPrizes();
        if (allPrizes.isEmpty()) return;
        isSpinning = true;

        World world = Bukkit.getWorld(UUID.fromString(getConfig().getString("block.world")));
        // Центр вращения — ровно сам стоящий на полу блок кейса!
        Location caseCenter = new Location(world,
                getConfig().getInt("block.x") + 0.5,
                getConfig().getInt("block.y") + 0.5,
                getConfig().getInt("block.z") + 0.5);

        Prize winner = pickWinner(allPrizes);
        String winnerBaseId = winner.id().replace("_30d", "");

        // По 1 уникальному шалкеру на каждую привилегию в случайном порядке
        List<Prize> wheelPrizes = new ArrayList<>();
        for (Prize p : allPrizes) {
            if (p.id().endsWith("_30d")) continue;
            if (p.id().equals(winnerBaseId)) {
                wheelPrizes.add(winner);
            } else {
                wheelPrizes.add(p);
            }
        }
        Collections.shuffle(wheelPrizes, ThreadLocalRandom.current());

        int winnerIndex = wheelPrizes.indexOf(winner);
        if (winnerIndex < 0) {
            wheelPrizes.add(winner);
            winnerIndex = wheelPrizes.size() - 1;
        }

        int count = wheelPrizes.size();
        List<BlockDisplay> blocks = new ArrayList<>();
        List<TextDisplay> labels = new ArrayList<>();

        for (int i = 0; i < count; i++) {
            Prize p = wheelPrizes.get(i);
            BlockDisplay bd = (BlockDisplay) world.spawnEntity(caseCenter, EntityType.BLOCK_DISPLAY);
            bd.setBlock(p.blockMat().createBlockData());
            bd.setTransformation(new Transformation(
                    new Vector3f(-0.225f, -0.225f, -0.225f),
                    new AxisAngle4f(0, 0, 1, 0),
                    new Vector3f(0.45f, 0.45f, 0.45f),
                    new AxisAngle4f(0, 0, 1, 0)
            ));
            blocks.add(bd);

            TextDisplay td = (TextDisplay) world.spawnEntity(caseCenter, EntityType.TEXT_DISPLAY);
            td.text(mm.deserialize("<bold>" + p.name()));
            td.setBillboard(Display.Billboard.CENTER);
            td.setBackgroundColor(Color.fromARGB(160, 0, 0, 0));
            td.setTransformation(new Transformation(
                    new Vector3f(0f, 0f, 0f),
                    new AxisAngle4f(0, 0, 1, 0),
                    new Vector3f(0.75f, 0.75f, 0.75f),
                    new AxisAngle4f(0, 0, 1, 0)
            ));
            labels.add(td);
        }

        float yaw = player.getLocation().getYaw();
        boolean alongX = Math.abs(Math.sin(Math.toRadians(yaw))) < 0.7;
        double radius = 1.45;

        int totalTicks = 180;
        double stepAngle = (Math.PI * 2.0) / count;
        // Останавливаем выигравший шалкер ровно над стоящим на полу кейсом (+PI/2)
        double endAngle = Math.PI / 2.0 - (winnerIndex * stepAngle);
        double startAngle = endAngle - (Math.PI * 4.0);

        new BukkitRunnable() {
            int tick = 0;
            int lastStep = -1;

            @Override
            public void run() {
                if (tick <= totalTicks) {
                    double progress = (double) tick / totalTicks;
                    double eased = 1.0 - Math.pow(1.0 - progress, 3.0);
                    double baseAngle = startAngle + (endAngle - startAngle) * eased;

                    for (int i = 0; i < count; i++) {
                        double angle = baseAngle + (i * stepAngle);
                        double offsetH = Math.cos(angle) * radius;
                        double offsetY = Math.sin(angle) * radius;

                        Location loc = caseCenter.clone().add(
                                alongX ? offsetH : 0,
                                offsetY,
                                alongX ? 0 : offsetH
                        );
                        blocks.get(i).teleport(loc);
                        labels.get(i).teleport(loc.clone().add(0, 0.42, 0));
                    }

                    int step = (int) Math.floor(eased * count * 2);
                    if (step != lastStep) {
                        lastStep = step;
                        world.playSound(caseCenter, Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 1.35f);
                        world.spawnParticle(Particle.END_ROD, caseCenter.clone().add(0, radius, 0), 3, 0.1, 0.1, 0.1, 0.01);
                    }
                    tick++;
                } else if (tick == totalTicks + 1) {
                    world.playSound(caseCenter, Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
                    Firework fw = (Firework) world.spawnEntity(caseCenter.clone().add(0, radius + 0.3, 0), EntityType.FIREWORK_ROCKET);
                    FireworkMeta fm = fw.getFireworkMeta();
                    fm.addEffect(FireworkEffect.builder().withColor(Color.ORANGE, Color.YELLOW).with(FireworkEffect.Type.BALL).build());
                    fm.setPower(0);
                    fw.setFireworkMeta(fm);

                    if (!winner.command().isEmpty()) {
                        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), winner.command().replace("%player%", player.getName()));
                    }
                    Bukkit.broadcast(Component.empty());
                    Bukkit.broadcast(mm.deserialize("  <gold>▎ <white>Игрок <yellow>" + player.getName() + " <white>открыл <gold>Донат-Кейс"));
                    Bukkit.broadcast(mm.deserialize("  <gold>▎ <white>И выиграл привилегию: <bold>" + winner.name()));
                    Bukkit.broadcast(Component.empty());
                    tick++;
                } else if (tick >= totalTicks + 50) {
                    blocks.forEach(Entity::remove);
                    labels.forEach(Entity::remove);
                    isSpinning = false;
                    cancel();
                } else {
                    tick++;
                }
            }
        }.runTaskTimer(this, 0L, 1L);
    }
}
