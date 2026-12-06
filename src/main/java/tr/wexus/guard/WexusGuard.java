package tr.wexus.guard;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public final class WexusGuard extends JavaPlugin {
    private long lastWarningAt;
    private double warningPercent;
    private double criticalPercent;
    private long cooldownMillis;
    private long intervalTicks;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        warningPercent = clamp(getConfig().getDouble("warning-percent", 80.0), 1.0, 99.0);
        criticalPercent = clamp(getConfig().getDouble("critical-percent", 92.0), warningPercent, 99.9);
        cooldownMillis = Math.max(10_000L, getConfig().getLong("warning-cooldown-seconds", 60L) * 1000L);
        intervalTicks = Math.max(20L, getConfig().getLong("check-interval-seconds", 10L) * 20L);
        getServer().getScheduler().runTaskTimer(this, this::checkHeap, intervalTicks, intervalTicks);
        getLogger().info("WEXUS-GUARD etkin. Java heap izleme baslatildi.");
    }

    private void checkHeap() {
        Runtime runtime = Runtime.getRuntime();
        long used = runtime.totalMemory() - runtime.freeMemory();
        long max = runtime.maxMemory();
        if (max <= 0L) return;
        double percent = used * 100.0 / max;
        if (percent < warningPercent) return;

        long now = System.currentTimeMillis();
        if (now - lastWarningAt < cooldownMillis) return;
        lastWarningAt = now;

        String level = percent >= criticalPercent ? "KRITIK" : "UYARI";
        String message = String.format(
            "[WEXUS-GUARD] %s: Java heap kullanimi %.1f%% (%s / %s). Fiziksel RAM siniri plugin tarafindan artirilamaz.",
            level, percent, formatBytes(used), formatBytes(max)
        );
        getLogger().warning(message);
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.isOp()) player.sendMessage(message);
        }
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private static String formatBytes(long bytes) {
        return String.format("%.0f MiB", bytes / 1024.0 / 1024.0);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!command.getName().equalsIgnoreCase("wexusram")) return false;
        Runtime runtime = Runtime.getRuntime();
        long used = runtime.totalMemory() - runtime.freeMemory();
        long max = runtime.maxMemory();
        double percent = max > 0 ? used * 100.0 / max : 0.0;
        sender.sendMessage(String.format(
            "[WEXUS-GUARD] Java heap: %.1f%% (%s / %s). Bu deger fiziksel RAM'in tamami degildir.",
            percent, formatBytes(used), formatBytes(max)
        ));
        return true;
    }
}