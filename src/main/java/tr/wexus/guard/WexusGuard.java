package tr.wexus.guard;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Method;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

public final class WexusGuard extends JavaPlugin {
    private final SecureRandom random = new SecureRandom();
    private HttpClient http;
    private String apiBase;
    private String apiKey;
    private String storeUrl;
    private String moneyPlaceholder;
    private String crystalPlaceholder;
    private long lastWarningAt;
    private double warningPercent;
    private double criticalPercent;
    private long cooldownMillis;
    private long intervalTicks;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        apiBase = trimSlash(getConfig().getString("api-base-url", "https://wexus-magaza.onrender.com"));
        storeUrl = getConfig().getString("store-url", "https://wexus-magaza.onrender.com/");
        apiKey = getConfig().getString("api-key", "").trim();
        moneyPlaceholder = getConfig().getString("money-placeholder", "%vault_eco_balance%");
        crystalPlaceholder = getConfig().getString("crystal-placeholder", "%playerpoints_points%");
        warningPercent = clamp(getConfig().getDouble("warning-percent", 80.0), 1.0, 99.0);
        criticalPercent = clamp(getConfig().getDouble("critical-percent", 92.0), warningPercent, 99.9);
        cooldownMillis = Math.max(10_000L, getConfig().getLong("warning-cooldown-seconds", 60L) * 1000L);
        intervalTicks = Math.max(20L, getConfig().getLong("check-interval-seconds", 10L) * 20L);
        http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).followRedirects(HttpClient.Redirect.NORMAL).build();

        getServer().getGlobalRegionScheduler().runAtFixedRate(this, task -> checkHeap(), intervalTicks, intervalTicks);
        getServer().getAsyncScheduler().runAtFixedRate(this, task -> pollOrders(), 5L, 5L, TimeUnit.SECONDS);
        getServer().getGlobalRegionScheduler().runAtFixedRate(this, task -> publishOnlinePlayers(), 20L, 300L);

        if (apiKey.isBlank() || apiKey.equalsIgnoreCase("CHANGE_ME")) {
            getLogger().warning("API anahtari ayarlanmamis. Web magaza baglantisi config.yml icinde api-key ayarlanana kadar devre disi.");
        } else {
            getLogger().info("WexusSMP magaza koprusu etkin: " + apiBase);
        }
        getLogger().info("WEXUS-GUARD 2.0.0 etkin. Folia 26.1.2 uyumlu scheduler'lar kullaniliyor.");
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
        String message = String.format(Locale.US,
            "[WEXUS-GUARD] %s: Java heap kullanimi %.1f%% (%s / %s).",
            level, percent, formatBytes(used), formatBytes(max));
        getLogger().warning(message);
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.isOp()) {
                player.getScheduler().run(this, task -> player.sendMessage(message), null);
            }
        }
    }

    private void publishOnlinePlayers() {
        if (!bridgeReady()) return;
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.getScheduler().run(this, task -> {
                String money = numericPlaceholder(player, moneyPlaceholder);
                String crystal = numericPlaceholder(player, crystalPlaceholder);
                String line = player.getName() + "|" + player.getUniqueId() + "|" + money + "|" + crystal;
                getServer().getAsyncScheduler().runNow(this, asyncTask -> sendStats(line));
            }, null);
        }
    }

    private String numericPlaceholder(Player player, String placeholder) {
        if (placeholder == null || placeholder.isBlank()) return "0";
        try {
            if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
                Class<?> api = Class.forName("me.clip.placeholderapi.PlaceholderAPI");
                Method method = api.getMethod("setPlaceholders", Player.class, String.class);
                Object result = method.invoke(null, player, placeholder);
                String value = String.valueOf(result).trim().replace(",", "");
                double parsed = Double.parseDouble(value);
                if (!Double.isFinite(parsed) || parsed < 0) return "0";
                return String.format(Locale.US, "%.2f", parsed);
            }
        } catch (ReflectiveOperationException | NumberFormatException ex) {
            getLogger().fine("Placeholder okunamadi (" + placeholder + "): " + ex.getMessage());
        }
        return "0";
    }

    private void sendStats(String line) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(apiBase + "/api/plugin/stats"))
                .timeout(Duration.ofSeconds(10))
                .header("X-Key", apiKey)
                .header("Content-Type", "text/plain; charset=utf-8")
                .POST(HttpRequest.BodyPublishers.ofString(line, StandardCharsets.UTF_8))
                .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) getLogger().warning("Magaza oyuncu bilgisi gonderilemedi. HTTP " + response.statusCode());
        } catch (Exception ex) {
            getLogger().fine("Magaza stats baglantisi: " + ex.getMessage());
        }
    }

    private void pollOrders() {
        if (!bridgeReady()) return;
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(apiBase + "/api/plugin/pending"))
                .timeout(Duration.ofSeconds(10)).header("X-Key", apiKey).GET().build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200 || response.body().isBlank()) return;
            for (String line : response.body().split("\\R")) {
                String[] fields = line.split("\\|", 6);
                if (fields.length < 6) continue;
                int id;
                try { id = Integer.parseInt(fields[0]); } catch (NumberFormatException ignored) { continue; }
                String player = fields[1];
                String command = fields[5].trim();
                if (command.isBlank() || !claimOrder(id)) continue;
                getServer().getGlobalRegionScheduler().run(this, task -> {
                    boolean dispatched = Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command);
                    getServer().getAsyncScheduler().runNow(this, asyncTask ->
                        reportOrder(id, dispatched, dispatched ? "Komut sunucuya iletildi." : "Komut bulunamadi veya calistirilamadi."));
                    getLogger().info("Magaza siparisi #" + id + " (" + player + "): " + (dispatched ? "komut iletildi" : "komut hatasi"));
                });
            }
        } catch (Exception ex) {
            getLogger().fine("Magaza siparis kontrolu: " + ex.getMessage());
        }
    }

    private boolean claimOrder(int id) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(apiBase + "/api/plugin/claim"))
                .timeout(Duration.ofSeconds(8)).header("X-Key", apiKey)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"id\":" + id + "}", StandardCharsets.UTF_8)).build();
            return http.send(request, HttpResponse.BodyHandlers.ofString()).statusCode() == 200;
        } catch (Exception ex) {
            getLogger().fine("Siparis claim hatasi: " + ex.getMessage());
            return false;
        }
    }

    private void reportOrder(int id, boolean ok, String message) {
        try {
            String json = "{\"id\":" + id + ",\"ok\":" + ok + ",\"msg\":\"" + jsonEscape(message) + "\"}";
            HttpRequest request = HttpRequest.newBuilder(URI.create(apiBase + "/api/plugin/result"))
                .timeout(Duration.ofSeconds(8)).header("X-Key", apiKey)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8)).build();
            http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (Exception ex) {
            getLogger().warning("Siparis sonucu siteye bildirilemedi (#" + id + "): " + ex.getMessage());
        }
    }

    private boolean bridgeReady() {
        return apiKey != null && !apiKey.isBlank() && !apiKey.equalsIgnoreCase("CHANGE_ME");
    }

    private void requestLoginCode(Player player) {
        if (!bridgeReady()) {
            player.sendMessage("§cMagaza baglantisi ayarlanmamis. Yetkili config.yml dosyasina API anahtarini eklemeli.");
            return;
        }
        String code = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
        String json = "{\"code\":\"" + code + "\",\"player\":\"" + jsonEscape(player.getName())
            + "\",\"uuid\":\"" + player.getUniqueId() + "\"}";
        getServer().getAsyncScheduler().runNow(this, task -> {
            boolean success = false;
            String detail = "Baglanti hatasi";
            try {
                HttpRequest request = HttpRequest.newBuilder(URI.create(apiBase + "/api/plugin/code"))
                    .timeout(Duration.ofSeconds(10)).header("X-Key", apiKey)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8)).build();
                HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
                success = response.statusCode() == 200;
                detail = success ? "" : "HTTP " + response.statusCode();
            } catch (Exception ex) {
                detail = ex.getMessage() == null ? "Baglanti hatasi" : ex.getMessage();
            }
            final boolean result = success;
            final String error = detail;
            player.getScheduler().run(this, entityTask -> {
                if (result) {
                    player.sendMessage("§aWexusSMP magaza giris kodun: §e§l" + code);
                    player.sendMessage("§7Site: §b" + storeUrl);
                    player.sendMessage("§7Kod 5 dakika boyunca gecerlidir.");
                } else {
                    player.sendMessage("§cGiris kodu olusturulamadi: " + error);
                }
            }, null);
        });
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("magaza")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage("Bu komutu oyun icinden kullanmalisin.");
                return true;
            }
            requestLoginCode(player);
            return true;
        }
        if (command.getName().equalsIgnoreCase("wexusram")) {
            Runtime runtime = Runtime.getRuntime();
            long used = runtime.totalMemory() - runtime.freeMemory();
            long max = runtime.maxMemory();
            double percent = max > 0 ? used * 100.0 / max : 0.0;
            sender.sendMessage(String.format(Locale.US,
                "[WEXUS-GUARD] Java heap: %.1f%% (%s / %s).", percent, formatBytes(used), formatBytes(max)));
            return true;
        }
        return false;
    }

    private static String jsonEscape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"")
            .replace("\n", "\\n").replace("\r", "\\r");
    }

    private static String trimSlash(String value) {
        if (value == null || value.isBlank()) return "https://wexus-magaza.onrender.com";
        return value.replaceAll("/+$", "");
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private static String formatBytes(long bytes) {
        return String.format(Locale.US, "%.0f MiB", bytes / 1024.0 / 1024.0);
    }
}