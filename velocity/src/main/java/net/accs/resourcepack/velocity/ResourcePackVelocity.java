package net.accs.resourcepack.velocity;

import com.google.inject.Inject;
import com.velocitypowered.api.command.CommandMeta;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.connection.LoginEvent;
import com.velocitypowered.api.event.connection.PluginMessageEvent;
import com.velocitypowered.api.event.player.PlayerChooseInitialServerEvent;
import com.velocitypowered.api.event.player.ServerConnectedEvent;
import com.velocitypowered.api.event.player.ServerPreConnectEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.messages.ChannelIdentifier;
import com.velocitypowered.api.proxy.messages.MinecraftChannelIdentifier;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import net.accs.resourcepack.common.BackendStatusProtocol;
import net.accs.resourcepack.common.MarkerCheckProtocol;
import net.accs.resourcepack.common.PackDistributionProtocol;
import net.accs.resourcepack.common.PublishedPackManifest;
import net.accs.resourcepack.common.ConnectionSession;
import net.accs.resourcepack.common.ResourcePackConfig;
import net.accs.resourcepack.common.ResourcePackConfigKeys;
import net.accs.resourcepack.common.SessionRegistry;
import net.accs.resourcepack.common.VerificationMethod;
import net.accs.resourcepack.common.VerificationResult;
import net.accs.resourcepack.common.VerificationState;
import net.kyori.adventure.text.Component;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@com.velocitypowered.api.plugin.Plugin(id = "accs-companion", name = "ACCSCompanion", version = "1.3.2")
public final class ResourcePackVelocity {
    private static final ChannelIdentifier CHANNEL = MinecraftChannelIdentifier.from("accs:resourcepack");
    private static final ChannelIdentifier MARKER_CHANNEL = MinecraftChannelIdentifier.from("accs:rp_check");
    private static final ChannelIdentifier DISTRIBUTION_CHANNEL = MinecraftChannelIdentifier.from("accs:pack_distribution");
    private final ProxyServer proxy;
    private final Logger logger;
    private final Path dataDirectory;
    private final SessionRegistry sessions = new SessionRegistry();
    private final ConcurrentMap<UUID, UUID> connectionIds = new ConcurrentHashMap<>();
    private String hub;
    private String main;
    private String secret;
    private String requiredVersion;
    private Set<String> protectedServers;
    private Set<String> trustedServers;
    private boolean autoTransfer;
    private URI manifestUri;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL).build();

    @Inject
    public ResourcePackVelocity(ProxyServer proxy, Logger logger,
                                @com.velocitypowered.api.plugin.annotation.DataDirectory Path dataDirectory) {
        this.proxy = proxy;
        this.logger = logger;
        this.dataDirectory = dataDirectory;
    }

    @Subscribe
    public void onInitialize(com.velocitypowered.api.event.proxy.ProxyInitializeEvent event) {
        try { loadConfig(); }
        catch (IOException | RuntimeException exception) {
            throw new IllegalStateException("Could not load ACCS ResourcePack proxy configuration", exception);
        }
        proxy.getChannelRegistrar().register(CHANNEL);
        proxy.getChannelRegistrar().register(MARKER_CHANNEL);
        proxy.getChannelRegistrar().register(DISTRIBUTION_CHANNEL);
        registerCommand("resourcepack", new ResourcePackCommand());
        registerCommand("play", new PlayCommand());
        registerCommand("hub", new HubCommand());
        proxy.getEventManager().register(this, this);
        refreshManifest();
        proxy.getScheduler().buildTask(this, this::refreshManifest).repeat(Duration.ofMinutes(5)).schedule();
        logger.info("ACCS ResourcePack enabled; protected servers: {}", protectedServers);
    }

    private void loadConfig() throws IOException {
        Files.createDirectories(dataDirectory);
        Path path = dataDirectory.resolve("resourcepack.properties");
        Properties properties = new Properties();
        if (Files.notExists(path)) {
            properties.setProperty("hub-server", "hub");
            properties.setProperty("main-server", "main");
            properties.setProperty("protected-servers", "main");
            properties.setProperty("trusted-verification-servers", "hub");
            properties.setProperty("required-version", "1.0.0");
            properties.setProperty("manifest-url", "");
            properties.setProperty("auto-transfer", "true");
            properties.setProperty("shared-secret", "");
            try (OutputStream out = Files.newOutputStream(path)) {
                properties.store(out, "Configure your server names. Set a random 32+ character shared-secret on the proxy and Paper hub.");
            }
        }
        try (InputStream in = Files.newInputStream(path)) { properties.load(in); }
        hub = properties.getProperty("hub-server", "hub").trim();
        main = properties.getProperty("main-server", "main").trim();
        requiredVersion = new ResourcePackConfig(ResourcePackConfigKeys.TRANSLATION_KEY,
                properties.getProperty("required-version", "1.0.0"), Set.of(), null, 5000, 1, false).requiredVersion();
        protectedServers = csv(properties.getProperty("protected-servers", "main"));
        trustedServers = csv(properties.getProperty("trusted-verification-servers", "hub"));
        autoTransfer = Boolean.parseBoolean(properties.getProperty("auto-transfer", "true"));
        secret = properties.getProperty("shared-secret", "").trim();
        String manifest = properties.getProperty("manifest-url", "").trim();
        manifestUri = manifest.isEmpty() ? null : URI.create(manifest);
    }

    private void refreshManifest() {
        if (manifestUri == null) return;
        PublishedPackManifest.fetch(http, manifestUri).whenComplete((manifest, failure) -> {
            if (failure != null) logger.warn("Could not refresh the ACCS Companion resource pack manifest: {}", failure.getMessage());
            else {
                requiredVersion = manifest.version();
                logger.info("ACCS Companion requires published resource pack version {}", requiredVersion);
            }
        });
    }

    private static Set<String> csv(String raw) {
        Set<String> values = new HashSet<>();
        Arrays.stream(raw.split(",")).map(String::trim).filter(s -> !s.isEmpty())
                .map(s -> s.toLowerCase(java.util.Locale.ROOT)).forEach(values::add);
        return Set.copyOf(values);
    }

    private void registerCommand(String name, SimpleCommand command) {
        CommandMeta meta = proxy.getCommandManager().metaBuilder(name).plugin(this).build();
        proxy.getCommandManager().register(meta, command);
    }

    private ConnectionSession connectSession(Player player) {
        ConnectionSession session = sessions.connect(player.getUniqueId(), requiredVersion);
        connectionIds.put(player.getUniqueId(), UUID.randomUUID());
        return session;
    }

    @Subscribe
    public void onLogin(LoginEvent event) { connectSession(event.getPlayer()); }

    @Subscribe
    public void onChooseInitialServer(PlayerChooseInitialServerEvent event) {
        ensureSession(event.getPlayer());
        proxy.getServer(hub).ifPresent(event::setInitialServer);
    }

    @Subscribe
    public void onServerConnected(ServerConnectedEvent event) {
        if (!name(event.getServer()).equalsIgnoreCase(hub)) return;
        UUID connection = connectionIds.computeIfAbsent(event.getPlayer().getUniqueId(), ignored -> UUID.randomUUID());
        if (secret.length() < 32) return;
        event.getPlayer().getCurrentServer().ifPresent(serverConnection ->
                serverConnection.sendPluginMessage(CHANNEL, BackendStatusProtocol.encodeConnection(
                        event.getPlayer().getUniqueId(), connection, secret)));
    }

    @Subscribe
    public void onProtectedServerConnect(ServerPreConnectEvent event) {
        ensureSession(event.getPlayer());
        String target = name(event.getOriginalServer());
        if (protectedServers.contains(target) && !sessions.isVerified(event.getPlayer().getUniqueId(), requiredVersion)) {
            event.setResult(ServerPreConnectEvent.ServerResult.denied());
            event.getPlayer().sendMessage(Component.text("Resource pack compatibility is not verified. Stay in the hub while the automatic compatibility check runs, or use /resourcepack verify to retry."));
        }
    }

    @Subscribe
    public void onBackendMessage(PluginMessageEvent event) {
        if (!CHANNEL.equals(event.getIdentifier())) return;
        event.setResult(PluginMessageEvent.ForwardResult.handled());
        if (!(event.getSource() instanceof ServerConnection backend)) return;
        String sourceName = backend.getServerInfo().getName().toLowerCase(java.util.Locale.ROOT);
        if (!trustedServers.contains(sourceName) || secret.length() < 32 || event.getData().length > 256) return;
        BackendStatusProtocol.Decoded decoded;
        try { decoded = BackendStatusProtocol.decode(event.getData(), secret); }
        catch (IllegalArgumentException exception) {
            logger.warn("Rejected invalid ACCS ResourcePack backend message from {}", sourceName);
            return;
        }
        if (!(decoded instanceof BackendStatusProtocol.Status status)) return;
        Player player = proxy.getPlayer(status.playerId()).orElse(null);
        if (player == null || !status.requiredVersion().equals(requiredVersion)) return;
        if (!status.connectionId().equals(connectionIds.get(status.playerId()))) return;
        ConnectionSession session = ensureSession(player);
        session.begin(VerificationMethod.VANILLA_RESOURCE_PACK);
        session.complete(session.connectionId(), new VerificationResult(status.state(),
                VerificationMethod.VANILLA_RESOURCE_PACK,
                status.state() == VerificationState.VERIFIED ? Optional.of(status.requiredVersion()) : Optional.empty(),
                "Trusted Paper hub status"), new ResourcePackConfig(ResourcePackConfigKeys.TRANSLATION_KEY,
                requiredVersion, Set.of(), null, 5000, 1, false));
        player.sendMessage(Component.text(switch (status.state()) {
            case VERIFIED -> "ACCS resource pack version verified.";
            case PENDING -> "ACCS resource pack check is pending; protected access is paused.";
            default -> "Resource pack verification did not pass; remain in the hub and check your ACCS pack.";
        }));
        if (status.state() == VerificationState.VERIFIED && autoTransfer && isOn(player, hub)) connect(player, main);
    }

    @Subscribe
    public void onMarkerPacket(PluginMessageEvent event) {
        if (!MARKER_CHANNEL.equals(event.getIdentifier())) return;
        MarkerCheckProtocol.Message message;
        try { message = MarkerCheckProtocol.decode(event.getData()); }
        catch (IllegalArgumentException exception) {
            event.setResult(PluginMessageEvent.ForwardResult.handled());
            return;
        }
        // Forward only a hub request to a player or a marker response back to the hub.
        if (event.getSource() instanceof ServerConnection backend) {
            String sourceName = backend.getServerInfo().getName().toLowerCase(java.util.Locale.ROOT);
            boolean valid = trustedServers.contains(sourceName) && sourceName.equalsIgnoreCase(hub)
                    && message.kind() == MarkerCheckProtocol.REQUEST;
            event.setResult(valid ? PluginMessageEvent.ForwardResult.forward()
                    : PluginMessageEvent.ForwardResult.handled());
        } else if (event.getSource() instanceof Player) {
            boolean valid = event.getTarget() instanceof ServerConnection backend
                    && name(backend.getServer()).equalsIgnoreCase(hub)
                    && message.kind() == MarkerCheckProtocol.RESPONSE;
            event.setResult(valid ? PluginMessageEvent.ForwardResult.forward()
                    : PluginMessageEvent.ForwardResult.handled());
        } else {
            event.setResult(PluginMessageEvent.ForwardResult.handled());
        }
    }

    @Subscribe
    public void onDistributionPacket(PluginMessageEvent event) {
        if (!DISTRIBUTION_CHANNEL.equals(event.getIdentifier())) return;
        PackDistributionProtocol.Message message;
        try { message = PackDistributionProtocol.decode(event.getData()); }
        catch (IllegalArgumentException exception) {
            event.setResult(PluginMessageEvent.ForwardResult.handled());
            return;
        }
        if (event.getSource() instanceof ServerConnection backend) {
            String sourceName = backend.getServerInfo().getName().toLowerCase(java.util.Locale.ROOT);
            boolean valid = trustedServers.contains(sourceName) && sourceName.equalsIgnoreCase(hub)
                    && message.kind() == PackDistributionProtocol.OFFER;
            event.setResult(valid ? PluginMessageEvent.ForwardResult.forward() : PluginMessageEvent.ForwardResult.handled());
        } else if (event.getSource() instanceof Player) {
            boolean valid = event.getTarget() instanceof ServerConnection backend
                    && name(backend.getServer()).equalsIgnoreCase(hub)
                    && (message.kind() == PackDistributionProtocol.READY || message.kind() == PackDistributionProtocol.FAILED);
            event.setResult(valid ? PluginMessageEvent.ForwardResult.forward() : PluginMessageEvent.ForwardResult.handled());
        } else event.setResult(PluginMessageEvent.ForwardResult.handled());
    }

    @Subscribe
    public void onDisconnect(DisconnectEvent event) {
        sessions.disconnect(event.getPlayer().getUniqueId());
        connectionIds.remove(event.getPlayer().getUniqueId());
    }

    private ConnectionSession ensureSession(Player player) {
        ConnectionSession session = sessions.get(player.getUniqueId());
        return session == null ? connectSession(player) : session;
    }

    private boolean isOn(Player player, String serverName) {
        return player.getCurrentServer().map(sc -> name(sc.getServer()).equalsIgnoreCase(serverName)).orElse(false);
    }

    private static String name(RegisteredServer server) { return server.getServerInfo().getName(); }

    private void connect(Player player, String serverName) {
        proxy.getServer(serverName).ifPresentOrElse(server -> player.createConnectionRequest(server).connect(),
                () -> player.sendMessage(Component.text("The configured server '" + serverName + "' is unavailable.")));
    }

    private final class ResourcePackCommand implements SimpleCommand {
        @Override public boolean hasPermission(Invocation invocation) {
            return invocation.source().hasPermission("accs.resourcepack.use");
        }
        @Override public void execute(Invocation invocation) {
            if (!(invocation.source() instanceof Player player)) {
                invocation.source().sendMessage(Component.text("This command requires a player.")); return;
            }
            ConnectionSession session = ensureSession(player);
            ConnectionSession.Snapshot snapshot = session.snapshot();
            player.sendMessage(Component.text("State: " + snapshot.state() + " | Required version: "
                    + requiredVersion + " | Protected access: "
                    + (sessions.isVerified(player.getUniqueId(), requiredVersion) ? "available" : "unavailable")
                    + " | The hub checks automatically on join; /resourcepack verify retries."));
        }
    }

    private final class PlayCommand implements SimpleCommand {
        @Override public boolean hasPermission(Invocation invocation) {
            return invocation.source().hasPermission("accs.resourcepack.play");
        }
        @Override public void execute(Invocation invocation) {
            if (!(invocation.source() instanceof Player player)) return;
            ensureSession(player);
            if (!sessions.isVerified(player.getUniqueId(), requiredVersion)) {
                connect(player, hub);
                player.sendMessage(Component.text("Resolve resource pack compatibility in the hub before joining."));
                return;
            }
            connect(player, main);
        }
    }

    private final class HubCommand implements SimpleCommand {
        @Override public boolean hasPermission(Invocation invocation) {
            return invocation.source().hasPermission("accs.resourcepack.use");
        }
        @Override public void execute(Invocation invocation) {
            if (invocation.source() instanceof Player player) connect(player, hub);
        }
    }
}
