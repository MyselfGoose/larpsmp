package com.larpsmp.moneyevent;

import com.larpsmp.moneyevent.acehunt.AceHuntBossBar;
import com.larpsmp.moneyevent.acehunt.AceHuntCommandController;
import com.larpsmp.moneyevent.acehunt.AceHuntConfig;
import com.larpsmp.moneyevent.acehunt.AceHuntConfigWriter;
import com.larpsmp.moneyevent.acehunt.AceHuntListener;
import com.larpsmp.moneyevent.acehunt.AceHuntService;
import com.larpsmp.moneyevent.acehunt.AceHuntTickTask;
import com.larpsmp.moneyevent.acehunt.BukkitAceHuntWorldActions;
import com.larpsmp.moneyevent.acehunt.JdbcAceHuntRepository;
import com.larpsmp.moneyevent.gladiator.BukkitGladiatorWorldActions;
import com.larpsmp.moneyevent.gladiator.GladiatorBossBar;
import com.larpsmp.moneyevent.gladiator.GladiatorCommandController;
import com.larpsmp.moneyevent.gladiator.GladiatorConfig;
import com.larpsmp.moneyevent.gladiator.GladiatorConfigWriter;
import com.larpsmp.moneyevent.gladiator.GladiatorListener;
import com.larpsmp.moneyevent.gladiator.GladiatorPlayerCommandController;
import com.larpsmp.moneyevent.gladiator.GladiatorService;
import com.larpsmp.moneyevent.gladiator.GladiatorTickTask;
import com.larpsmp.moneyevent.gladiator.JdbcGladiatorRepository;
import com.larpsmp.moneyevent.finale.BukkitFinaleWorldActions;
import com.larpsmp.moneyevent.finale.FinaleBossBar;
import com.larpsmp.moneyevent.finale.FinaleCombatListener;
import com.larpsmp.moneyevent.finale.FinaleCommandController;
import com.larpsmp.moneyevent.finale.FinalePlayerCommandController;
import com.larpsmp.moneyevent.finale.FinaleConfig;
import com.larpsmp.moneyevent.finale.FinaleConfigWriter;
import com.larpsmp.moneyevent.finale.FinaleListener;
import com.larpsmp.moneyevent.finale.FinaleService;
import com.larpsmp.moneyevent.finale.FinaleTickTask;
import com.larpsmp.moneyevent.finale.JdbcFinaleRepository;
import com.larpsmp.moneyevent.auction.AuctionCommandController;
import com.larpsmp.moneyevent.auction.AuctionConfig;
import com.larpsmp.moneyevent.auction.AuctionConfigWriter;
import com.larpsmp.moneyevent.auction.AuctionPayCommandController;
import com.larpsmp.moneyevent.auction.AuctionService;
import com.larpsmp.moneyevent.auction.BidCommandController;
import com.larpsmp.moneyevent.auction.JdbcAuctionRepository;
import com.larpsmp.moneyevent.auth.AccountAdminRepository;
import com.larpsmp.moneyevent.auth.AccountAdminService;
import com.larpsmp.moneyevent.auth.AccountRepository;
import com.larpsmp.moneyevent.auth.AuthConfig;
import com.larpsmp.moneyevent.auth.AuthConnectionListener;
import com.larpsmp.moneyevent.auth.LogoutCommandController;
import com.larpsmp.moneyevent.auth.RememberSessionRepository;
import com.larpsmp.moneyevent.auth.AuthDialogFactory;
import com.larpsmp.moneyevent.auth.AuthRateLimiter;
import com.larpsmp.moneyevent.auth.AuthService;
import com.larpsmp.moneyevent.auth.WebSessionRepository;
import com.larpsmp.moneyevent.auth.AuthSessionManager;
import com.larpsmp.moneyevent.admin.AdminOperations;
import com.larpsmp.moneyevent.webqueue.RuntimeSnapshot;
import com.larpsmp.moneyevent.webqueue.WebCommandCatalog;
import com.larpsmp.moneyevent.webqueue.WebCommandHandlers;
import com.larpsmp.moneyevent.webqueue.WebCommandProcessor;
import com.larpsmp.moneyevent.webqueue.CompetitionService;
import com.larpsmp.moneyevent.webqueue.HeartbeatWriter;
import com.larpsmp.moneyevent.webqueue.StandingsSnapshotWriter;
import com.larpsmp.moneyevent.auth.AccountPermissionAuthorizer;
import com.larpsmp.moneyevent.auth.AccountServerOperatorRepository;
import com.larpsmp.moneyevent.auth.EmailChallengeRepository;
import com.larpsmp.moneyevent.auth.EmailChallengeService;
import com.larpsmp.moneyevent.auth.PasswordHasher;
import com.larpsmp.moneyevent.auth.VerificationCodeHasher;
import com.larpsmp.moneyevent.capture.CaptureAdvantage;
import com.larpsmp.moneyevent.capture.CaptureBlockListener;
import com.larpsmp.moneyevent.capture.CaptureBossBarPresenter;
import com.larpsmp.moneyevent.capture.CapturePointDefinition;
import com.larpsmp.moneyevent.capture.CaptureCommandController;
import com.larpsmp.moneyevent.capture.CaptureConfig;
import com.larpsmp.moneyevent.capture.CaptureConfigWriter;
import com.larpsmp.moneyevent.capture.CaptureOccupancyScanner;
import com.larpsmp.moneyevent.capture.CaptureRewardNotifier;
import com.larpsmp.moneyevent.capture.CaptureService;
import com.larpsmp.moneyevent.capture.CaptureTeleportGuard;
import com.larpsmp.moneyevent.capture.CaptureTempBlockTracker;
import com.larpsmp.moneyevent.capture.CaptureTickTask;
import com.larpsmp.moneyevent.capture.JdbcCaptureRepository;
import com.larpsmp.moneyevent.combat.AttackMemory;
import com.larpsmp.moneyevent.combat.BlockOwnershipListener;
import com.larpsmp.moneyevent.combat.BlockOwnershipTracker;
import com.larpsmp.moneyevent.combat.CombatDamageListener;
import com.larpsmp.moneyevent.combat.JdbcCombatKillRepository;
import com.larpsmp.moneyevent.combat.KillAttributionService;
import com.larpsmp.moneyevent.combat.KillDeathListener;
import com.larpsmp.moneyevent.command.BukkitMoneyCommands;
import com.larpsmp.moneyevent.spawn.SpawnBlockListener;
import com.larpsmp.moneyevent.spawn.SpawnCommandController;
import com.larpsmp.moneyevent.spawn.SpawnConfig;
import com.larpsmp.moneyevent.spawn.SpawnConfigWriter;
import com.larpsmp.moneyevent.spawn.SpawnProtectionListener;
import com.larpsmp.moneyevent.spawn.SpawnService;
import com.larpsmp.moneyevent.command.BukkitOnlinePlayerAccess;
import com.larpsmp.moneyevent.command.MessageKind;
import com.larpsmp.moneyevent.command.MoneyCommandController;
import com.larpsmp.moneyevent.command.MoneyJoinListener;
import com.larpsmp.moneyevent.command.PlayerHelpCommandController;
import com.larpsmp.moneyevent.command.TeamInfoCommandController;
import com.larpsmp.moneyevent.command.WalletPlayerLookup;
import com.larpsmp.moneyevent.config.EnvSettings;
import com.larpsmp.moneyevent.db.DataSourceFactory;
import com.larpsmp.moneyevent.db.MigrationRunner;
import com.larpsmp.moneyevent.display.BalanceDisplayControl;
import com.larpsmp.moneyevent.display.BukkitBalanceSidebar;
import com.larpsmp.moneyevent.display.TeamPresenceDisplay;
import com.larpsmp.moneyevent.email.EmailSender;
import com.larpsmp.moneyevent.email.ResendClient;
import com.larpsmp.moneyevent.notification.PaymentNotificationStore;
import com.larpsmp.moneyevent.playerstate.AccountIdentityBinder;
import com.larpsmp.moneyevent.playerstate.AccountPlayerState;
import com.larpsmp.moneyevent.playerstate.AccountPlayerStateRepository;
import com.larpsmp.moneyevent.playerstate.AccountSession;
import com.larpsmp.moneyevent.playerstate.AccountSessionManager;
import com.larpsmp.moneyevent.playerstate.PlayerStateConfig;
import com.larpsmp.moneyevent.playerstate.PlayerStateListener;
import com.larpsmp.moneyevent.playerstate.PlayerStateService;
import com.larpsmp.moneyevent.team.JdbcTeamRepository;
import com.larpsmp.moneyevent.team.TeamAdminDialogFactory;
import com.larpsmp.moneyevent.team.TeamAdminListener;
import com.larpsmp.moneyevent.team.TeamAdminSession;
import com.larpsmp.moneyevent.team.TeamAdminTool;
import com.larpsmp.moneyevent.team.TeamCommandController;
import com.larpsmp.moneyevent.team.TeamService;
import com.larpsmp.moneyevent.wallet.JdbcMoneyRepository;
import com.larpsmp.moneyevent.wallet.MoneyService;
import com.larpsmp.moneyevent.wallet.WalletAccount;
import com.zaxxer.hikari.HikariDataSource;
import java.io.IOException;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;

public final class MoneyEventPlugin extends JavaPlugin {

    private MoneyService moneyService;
    private TeamService teamService;
    private CaptureService captureService;
    private CaptureBossBarPresenter captureBossBar;
    private AceHuntService aceHuntService;
    private AceHuntBossBar aceHuntBossBar;
    private GladiatorService gladiatorService;
    private GladiatorBossBar gladiatorBossBar;
    private FinaleService finaleService;
    private FinaleBossBar finaleBossBar;
    private BalanceDisplayControl balanceDisplay;
    private AuthSessionManager authSessionManager;
    private AccountSessionManager accountSessionManager;
    private PlayerStateService playerStateService;
    private HikariDataSource dataSource;
    private ExecutorService authExecutor;
    private ScheduledExecutorService rateLimitCleanupExecutor;
    private ExecutorService captureTempWriter;
    private BukkitTask autosaveTask;
    private CaptureTickTask captureTickTask;
    private AceHuntTickTask aceHuntTickTask;
    private GladiatorTickTask gladiatorTickTask;
    private FinaleTickTask finaleTickTask;
    private Thread commandProcessorThread;
    private WebCommandProcessor commandProcessor;
    private HeartbeatWriter heartbeatWriter;
    private BukkitTask heartbeatSampleTask;
    private EmailChallengeService emailChallengeService;
    private WebSessionRepository webSessionRepository;
    private java.util.concurrent.ScheduledExecutorService heartbeatExecutor;
    private boolean databaseReady;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        EnvSettings env = EnvSettings.load();
        env.loadedFrom().ifPresentOrElse(
                path -> getLogger().info("Loaded secrets from " + path.toAbsolutePath() + "."),
                () -> getLogger().info("No project .env found; using process env / config.yml fallbacks.")
        );
        AuthConfig authConfig = AuthConfig.from(getConfig(), env);
        PlayerStateConfig playerStateConfig = PlayerStateConfig.from(getConfig());
        authSessionManager = new AuthSessionManager();
        accountSessionManager = new AccountSessionManager();
        AuthDialogFactory dialogFactory = new AuthDialogFactory(authConfig.messages());

        AuthService authService = null;
        AccountRepository accountRepository = null;
        RememberSessionRepository rememberSessions = null;
        playerStateService = null;
        databaseReady = false;

        if (authConfig.enabled()) {
            try {
                dataSource = DataSourceFactory.create(authConfig.database());
                try (var connection = dataSource.getConnection()) {
                    connection.isValid(5);
                }
                new MigrationRunner(dataSource, getLogger()).migrate();

                PasswordHasher passwordHasher = new PasswordHasher();
                accountRepository = new AccountRepository(dataSource);
                rememberSessions = new RememberSessionRepository(dataSource);
                EmailChallengeRepository challengeRepository = new EmailChallengeRepository(dataSource);
                AuthRateLimiter rateLimiter = new AuthRateLimiter(authConfig.rateLimit());
                rateLimiter.setAccountFailureStore(new com.larpsmp.moneyevent.auth.AccountLoginFailureRepository(dataSource));

                EmailSender emailSender = null;
                boolean resendConfigured = authConfig.integrations().resendConfigured();
                boolean pepperConfigured = authConfig.integrations().hasExplicitEmailCodePepper();
                boolean emailConfigured = authConfig.integrations().emailChallengesReady();
                String emailMode = env.get("LARPSMP_EMAIL_MODE", "resend").trim().toLowerCase(java.util.Locale.ROOT);
                if ("sink".equals(emailMode)) {
                    java.nio.file.Path sinkDir = java.nio.file.Path.of(env.get("LARPSMP_EMAIL_SINK_DIR",
                            getDataFolder().toPath().resolve("mail-sink").toString()));
                    emailSender = new com.larpsmp.moneyevent.email.FileSinkEmailSender(sinkDir);
                    emailConfigured = true;
                    getLogger().warning("LARPSMP_EMAIL_MODE=sink: emails are written to " + sinkDir.toAbsolutePath()
                            + " instead of being sent. Development only; never use this on a live server.");
                } else if (resendConfigured && !pepperConfigured) {
                    getLogger().severe("Resend is configured but LARPSMP_EMAIL_CODE_PEPPER is missing. "
                            + "Email verification and recovery are disabled until an explicit pepper is set.");
                } else if (emailConfigured) {
                    emailSender = new ResendClient(
                            authConfig.integrations().resendApiKey(),
                            authConfig.integrations().resendFromEmail(),
                            getLogger()
                    );
                    getLogger().info("Resend email delivery configured (from "
                            + authConfig.integrations().resendFromEmail() + ").");
                } else {
                    getLogger().warning("Resend is not fully configured (need LARPSMP_RESEND_API_KEY, "
                            + "LARPSMP_RESEND_FROM_EMAIL, and LARPSMP_EMAIL_CODE_PEPPER). "
                            + "Email verification and recovery will be unavailable.");
                }

                VerificationCodeHasher codeHasher = new VerificationCodeHasher(
                        authConfig.integrations().resolveEmailCodePepper(),
                        authConfig.email().codeLength()
                );
                EmailChallengeService emailChallengeService = new EmailChallengeService(
                        challengeRepository,
                        accountRepository,
                        emailSender,
                        codeHasher,
                        authConfig.email(),
                        emailConfigured,
                        getLogger()
                );

                this.emailChallengeService = emailChallengeService;
                webSessionRepository = new WebSessionRepository(dataSource);
                authService = new AuthService(
                        accountRepository,
                        passwordHasher,
                        rateLimiter,
                        emailChallengeService,
                        authConfig.signup(),
                        authConfig.messages(),
                        rememberSessions,
                        webSessionRepository,
                        getLogger()
                );

                AccountPlayerStateRepository stateRepository = new AccountPlayerStateRepository(dataSource);
                playerStateService = new PlayerStateService(stateRepository, playerStateConfig, getLogger());

                AtomicInteger threadCounter = new AtomicInteger();
                authExecutor = Executors.newFixedThreadPool(
                        authConfig.database().poolSize(),
                        runnable -> {
                            Thread thread = new Thread(runnable, "larpsmp-auth-" + threadCounter.incrementAndGet());
                            thread.setDaemon(true);
                            return thread;
                        }
                );

                rateLimitCleanupExecutor = Executors.newSingleThreadScheduledExecutor(runnable -> {
                    Thread thread = new Thread(runnable, "larpsmp-auth-rate-limit-cleanup");
                    thread.setDaemon(true);
                    return thread;
                });
                rateLimitCleanupExecutor.scheduleAtFixedRate(
                        rateLimiter::purgeExpired,
                        60L,
                        60L,
                        TimeUnit.SECONDS
                );

                // Unverified signups that never finished expire, so abandoned or abusive signups do not pile up.
                AccountRepository expiryAccounts = accountRepository;
                int expiryHours = authConfig.signup().unverifiedExpiryHours();
                rateLimitCleanupExecutor.scheduleWithFixedDelay(() -> {
                    try {
                        int removed = expiryAccounts.purgeStaleUnverified(expiryHours);
                        if (removed > 0) {
                            getLogger().info("Removed " + removed + " unverified signup(s) older than "
                                    + expiryHours + "h.");
                        }
                    } catch (Exception exception) {
                        getLogger().warning("Unverified-signup cleanup failed: " + exception.getMessage());
                    }
                }, 5L, 600L, TimeUnit.SECONDS);

                databaseReady = true;
                getLogger().info("PostgreSQL authentication ready ("
                        + authConfig.database().jdbcUrl() + ").");
                if (authConfig.integrations().storageConfigured()) {
                    getLogger().info("Remote storage credentials present in environment.");
                }
            } catch (Exception exception) {
                getLogger().log(
                        java.util.logging.Level.SEVERE,
                        "Failed to initialize authentication database: " + exception.getMessage(),
                        exception
                );
                getLogger().severe("Players will be denied until the database is available.");
                closeDataSourceQuietly();
                databaseReady = false;
                authService = null;
                accountRepository = null;
                rememberSessions = null;
                playerStateService = null;
            }
        } else {
            getLogger().severe("Pre-join authentication is DISABLED (auth.enabled=false). "
                    + "Anyone can join the world without a LarpSMP account. Use only for local development.");
        }

        ExecutorService listenerExecutor = authExecutor != null
                ? authExecutor
                : Executors.newSingleThreadExecutor(runnable -> {
                    Thread thread = new Thread(runnable, "larpsmp-auth-fallback");
                    thread.setDaemon(true);
                    return thread;
                });
        if (authExecutor == null) {
            authExecutor = listenerExecutor;
        }

        AccountIdentityBinder identityBinder = new AccountIdentityBinder(getLogger());
        boolean commandIndexReady = identityBinder.commandNames().warmUp();
        AuthConnectionListener authListener = new AuthConnectionListener(
                authConfig,
                authService,
                authSessionManager,
                accountSessionManager,
                playerStateService,
                identityBinder,
                rememberSessions,
                dialogFactory,
                listenerExecutor,
                databaseReady,
                getLogger()
        );
        getServer().getPluginManager().registerEvents(authListener, this);

        if (authConfig.enabled() && databaseReady) {
            getLogger().info("Pre-join authentication enabled (database-backed).");
            if (commandIndexReady) {
                getLogger().info("Account identity binder ready (profile rename + vanilla command-name index).");
            } else {
                getLogger().severe("Account identity profile rename active, but vanilla command-name index "
                        + "could not be discovered — /gamemode|/tp may still need launcher nicknames.");
            }
        }

        if (!databaseReady || dataSource == null || accountRepository == null || playerStateService == null) {
            getLogger().severe("Money system requires a healthy PostgreSQL connection; money commands disabled.");
            getLogger().info("Money Event plugin enabled (auth-only until database is ready).");
            return;
        }

        try {
            getServer().getPluginManager().registerEvents(
                    new PlayerStateListener(
                            this, accountSessionManager, playerStateService, identityBinder,
                            authConfig.messages().autoLoginNotice(), getLogger()),
                    this
            );
            startAutosave(playerStateService, playerStateConfig);

            final AccountRepository moneyAccounts = accountRepository;
            JdbcMoneyRepository moneyRepository = new JdbcMoneyRepository(dataSource);
            moneyService = new MoneyService(
                    moneyAccounts, moneyRepository, message -> getLogger().severe(message));
            JdbcTeamRepository teamRepository = new JdbcTeamRepository(dataSource);
            teamService = new TeamService(
                    teamRepository, moneyAccounts, message -> getLogger().severe(message));
            moneyService.setTeamService(teamService);
            teamService.setCompetitorEnrollmentListener(accountId -> {
                try {
                    boolean granted = moneyService.grantCompetitorStartingBalanceIfNeeded(accountId);
                    if (granted) {
                        getLogger().info("Granted competitor starting balance to account " + accountId + ".");
                    }
                } catch (IOException exception) {
                    getLogger().severe("Failed to grant competitor starting balance to " + accountId
                            + ": " + exception.getMessage());
                }
            });
            AccountAdminService accountAdmins = new AccountAdminService(
                    new AccountAdminRepository(dataSource),
                    new AccountServerOperatorRepository(dataSource),
                    moneyAccounts,
                    accountSessionManager,
                    message -> getLogger().severe(message));
            AccountAdminRepository privilegeAdmins = new AccountAdminRepository(dataSource);
            AccountServerOperatorRepository privilegeOperators = new AccountServerOperatorRepository(dataSource);
            // Fail closed: a database error counts as "privileged", so remember-me never admits on doubt.
            authListener.setPrivilegedAccountCheck(accountId -> {
                try {
                    return privilegeAdmins.isAdmin(accountId) || privilegeOperators.isServerOperator(accountId);
                } catch (java.sql.SQLException exception) {
                    getLogger().warning("Privilege check failed for remember-me: " + exception.getMessage());
                    return true;
                }
            });
            TeamAdminTool teamAdminTool = new TeamAdminTool(this);
            playerStateService.setCaptureExcludedItem(teamAdminTool::isTool);
            TeamAdminSession teamAdminSessions = new TeamAdminSession();
            TeamAdminDialogFactory teamDialogs = new TeamAdminDialogFactory(teamService);
            AccountPermissionAuthorizer adminAuthorizer = new AccountPermissionAuthorizer();
            TeamAdminListener teamAdminListener = new TeamAdminListener(
                    this,
                    teamService,
                    teamDialogs,
                    teamAdminSessions,
                    teamAdminTool,
                    adminAuthorizer,
                    accountAdmins
            );
            getServer().getPluginManager().registerEvents(teamAdminListener, this);
            TeamCommandController teamCommands = new TeamCommandController(
                    teamService, adminAuthorizer, player -> teamAdminListener.openHub(player, null));
            BukkitOnlinePlayerAccess onlinePlayers = new BukkitOnlinePlayerAccess(
                    getServer(), accountSessionManager);
            PaymentNotificationStore notifications = new PaymentNotificationStore(
                    getDataFolder().toPath().resolve("notifications"),
                    moneyService,
                    message -> getLogger().severe(message));
            BukkitBalanceSidebar sidebar = new BukkitBalanceSidebar(
                    getServer(),
                    moneyService,
                    teamService,
                    moneyAccounts,
                    message -> getLogger().severe(message));
            balanceDisplay = sidebar;
            TeamPresenceDisplay teamPresence = new TeamPresenceDisplay(
                    getServer(),
                    teamService,
                    moneyAccounts,
                    sidebar,
                    message -> getLogger().severe(message));
            JdbcCombatKillRepository killRepository = new JdbcCombatKillRepository(dataSource);
            // Rankings are global: any balance change must refresh every viewer's stacked HUD.
            // Coalesced: one repaint a few ticks after the first change, however many wallets moved.
            com.larpsmp.moneyevent.display.CoalescedRefresh sidebarRefresh =
                    new com.larpsmp.moneyevent.display.CoalescedRefresh(
                            task -> getServer().getScheduler().runTaskLater(this, task, 5L),
                            balanceDisplay::refreshAll);
            moneyService.addBalanceChangeListener((playerId, ignoredBalance) -> sidebarRefresh.request());
            moneyService.addSettlementNoticeListener((accountId, message) -> {
                try {
                    moneyAccounts.findIdentityByAccountId(accountId).ifPresent(identity -> {
                        if (onlinePlayers.isOnline(identity.minecraftUuid())) {
                            onlinePlayers.send(identity.minecraftUuid(), message, MessageKind.INFO);
                        }
                    });
                } catch (java.sql.SQLException exception) {
                    getLogger().severe("Could not notify account " + accountId + " of settlement: "
                            + exception.getMessage());
                }
            });
            teamService.addRosterChangeListener((teamIds, accountIds) -> {
                // invalidate + repaint rankings for all; personal Team Money follows roster too
                balanceDisplay.refreshAll();
                teamPresence.refreshAll();
            });

            CaptureConfig captureConfig = CaptureConfig.from(getConfig());
            JdbcCaptureRepository captureRepository = new JdbcCaptureRepository(dataSource);
            captureService = new CaptureService(
                    captureConfig,
                    captureRepository,
                    moneyService,
                    teamService,
                    message -> getLogger().severe(message));
            // Temp-block changes are written through in order on one thread so block events never wait on SQL.
            captureTempWriter = Executors.newSingleThreadExecutor(runnable -> {
                Thread thread = new Thread(runnable, "larpsmp-capture-temp-writer");
                thread.setDaemon(true);
                return thread;
            });
            CaptureTempBlockTracker tempBlocks = new CaptureTempBlockTracker(
                    captureRepository,
                    java.time.Clock.systemUTC(),
                    message -> getLogger().severe(message),
                    captureTempWriter);
            CaptureBossBarPresenter bossBar = new CaptureBossBarPresenter(teamService);
            captureBossBar = bossBar;
            CaptureOccupancyScanner occupancy = new CaptureOccupancyScanner(
                    accountSessionManager,
                    moneyAccounts,
                    teamService,
                    message -> getLogger().severe(message));
            CaptureCommandController captureCommands = new CaptureCommandController(
                    captureService,
                    updated -> CaptureConfigWriter.writePoints(this, updated),
                    () -> {
                        reloadConfig();
                        captureService.replaceConfig(CaptureConfig.from(getConfig()));
                    });
            CaptureRewardNotifier captureRewardNotifier = new CaptureRewardNotifier(
                    moneyAccounts,
                    teamService,
                    onlinePlayers,
                    message -> getLogger().severe(message));
            captureService.addListener(new CaptureService.CaptureEventListener() {
                @Override
                public void onBroadcast(String message) {
                    CaptureTickTask.broadcast(message);
                }

                @Override
                public void onOpened(com.larpsmp.moneyevent.capture.CaptureSession session,
                        com.larpsmp.moneyevent.capture.CapturePointDefinition point) {
                    // Boss bar updated on next tick.
                }

                @Override
                public void onStopped(com.larpsmp.moneyevent.capture.CaptureSession session) {
                    bossBar.clear();
                }

                @Override
                public void onCompleted(
                        com.larpsmp.moneyevent.capture.CaptureSession session,
                        UUID winningTeamId,
                        com.larpsmp.moneyevent.wallet.SplitRewardResult payout) {
                    var point = captureService.config().point(session.pointId()).orElse(null);
                    captureRewardNotifier.notifyCompletion(session, point, winningTeamId, payout);
                }
            });
            captureService.restoreFromDatabase();
            tempBlocks.restoreAllFromDatabase();

            SpawnService spawnService = new SpawnService(SpawnConfig.from(getConfig()));
            SpawnCommandController spawnCommands = new SpawnCommandController(
                    spawnService,
                    updated -> SpawnConfigWriter.write(this, updated),
                    () -> {
                        reloadConfig();
                        spawnService.replaceConfig(SpawnConfig.from(getConfig()));
                    });

            AuctionConfig auctionConfig = AuctionConfig.from(getConfig());
            JdbcAuctionRepository auctionRepository = new JdbcAuctionRepository(dataSource);
            AuctionService auctionService = new AuctionService(
                    auctionConfig,
                    auctionRepository,
                    moneyService,
                    teamService,
                    moneyAccounts,
                    message -> getLogger().severe(message));
            auctionService.setConfigPersister(updated -> AuctionConfigWriter.write(this, updated));
            auctionService.setPlayerNotifier((playerId, message) -> {
                if (onlinePlayers.isOnline(playerId)) {
                    onlinePlayers.send(playerId, message);
                }
            });
            auctionService.addListener(CaptureTickTask::broadcast);
            moneyService.addTransferSuccessListener(auctionService::onTransferSuccess);
            auctionService.restoreFromDatabase();
            // Keep config.yml aligned with durable DB payee after restore.
            AuctionConfigWriter.write(this, auctionService.config());
            WalletPlayerLookup walletLookup = new WalletPlayerLookup(moneyService, onlinePlayers);
            AuctionCommandController auctionCommands = new AuctionCommandController(
                    auctionService,
                    moneyService,
                    teamService,
                    walletLookup,
                    message -> getLogger().severe(message));
            BidCommandController bidCommands = new BidCommandController(
                    auctionService,
                    moneyService,
                    message -> getLogger().severe(message));
            AuctionPayCommandController auctionPayCommands = new AuctionPayCommandController(
                    auctionService,
                    moneyService,
                    message -> getLogger().severe(message));

            AceHuntConfig aceHuntConfig = AceHuntConfig.from(getConfig());
            java.util.Map<String, java.util.UUID> slugToTeamId = new java.util.HashMap<>();
            for (com.larpsmp.moneyevent.team.Team team : teamService.listTeams()) {
                slugToTeamId.put(team.slug(), team.id());
            }
            aceHuntConfig = aceHuntConfig.rebindTeamIds(slugToTeamId);
            JdbcAceHuntRepository aceHuntRepository = new JdbcAceHuntRepository(dataSource);
            aceHuntService = new AceHuntService(
                    aceHuntConfig,
                    aceHuntRepository,
                    moneyService,
                    teamService,
                    message -> getLogger().severe(message));
            AceHuntConfigWriter.write(this, aceHuntService.config());
            AccountPlayerStateRepository aceHuntStateRepository = new AccountPlayerStateRepository(dataSource);
            BukkitAceHuntWorldActions aceHuntWorld = new BukkitAceHuntWorldActions(
                    this,
                    accountSessionManager,
                    aceHuntStateRepository,
                    message -> getLogger().severe(message));
            aceHuntService.setWorldActions(aceHuntWorld);
            AceHuntCommandController aceHuntCommands = new AceHuntCommandController(
                    aceHuntService,
                    teamService,
                    moneyService,
                    walletLookup,
                    updated -> AceHuntConfigWriter.write(this, updated),
                    () -> {
                        reloadConfig();
                        AceHuntConfig reloaded = AceHuntConfig.from(getConfig());
                        java.util.Map<String, java.util.UUID> rebound = new java.util.HashMap<>();
                        for (com.larpsmp.moneyevent.team.Team team : teamService.listTeams()) {
                            rebound.put(team.slug(), team.id());
                        }
                        AceHuntConfig withIds = reloaded.rebindTeamIds(rebound);
                        aceHuntService.replaceConfig(withIds);
                    });
            AceHuntBossBar aceBossBar = new AceHuntBossBar(aceHuntService, teamService);
            aceHuntBossBar = aceBossBar;
            AceHuntListener aceHuntListener = new AceHuntListener(
                    aceHuntService, accountSessionManager, aceHuntWorld::takePendingReturn, this);
            aceHuntService.restoreFromDatabase();

            GladiatorConfig gladiatorConfig = GladiatorConfig.from(getConfig());
            JdbcGladiatorRepository gladiatorRepository = new JdbcGladiatorRepository(dataSource);
            gladiatorService = new GladiatorService(
                    gladiatorConfig,
                    gladiatorRepository,
                    moneyService,
                    teamService,
                    message -> getLogger().severe(message));
            GladiatorConfigWriter.write(this, gladiatorService.config());
            gladiatorService.setWorldActions(new BukkitGladiatorWorldActions(
                    this,
                    accountSessionManager,
                    teamService,
                    message -> getLogger().severe(message)));
            FinaleConfig finaleConfig = FinaleConfig.from(getConfig());
            JdbcFinaleRepository finaleRepository = new JdbcFinaleRepository(dataSource);
            finaleService = new FinaleService(
                    finaleConfig,
                    finaleRepository,
                    teamService,
                    message -> getLogger().severe(message));
            FinaleConfigWriter.write(this, finaleService.config());
            finaleService.setWorldActions(new BukkitFinaleWorldActions(
                    this, accountSessionManager, message -> getLogger().severe(message)));
            finaleService.setKitDebit(moneyService::processFinaleKitPurchase);
            // FN-C capture stages: reuse the daily progress engine at a configurable speed multiplier.
            int finaleCaptureMultiplier = getConfig().getInt("finale.capture-speed-multiplier", 3);
            int finaleCaptureHeight = captureConfig.heightBlocks();
            finaleService.setCaptureSupport(
                    FinaleService.scaleCaptureConfig(captureConfig, finaleCaptureMultiplier),
                    pointIndex -> {
                        java.util.List<com.larpsmp.moneyevent.finale.FinaleCuboid> points =
                                finaleService.config().capturePoints();
                        if (pointIndex < 0 || pointIndex >= points.size()
                                || !points.get(pointIndex).isDefined()) {
                            return CaptureAdvantage.fromHeadcounts(java.util.Map.of());
                        }
                        com.larpsmp.moneyevent.finale.FinaleCuboid cuboid = points.get(pointIndex);
                        CapturePointDefinition def = new CapturePointDefinition(
                                "finale-p" + (pointIndex + 1), "Finale Point " + (pointIndex + 1),
                                cuboid.world(), cuboid.minX(), cuboid.minY(), cuboid.minZ(),
                                cuboid.maxX(), cuboid.maxY(), cuboid.maxZ());
                        return occupancy.scan(def, finaleCaptureHeight);
                    },
                    (externalId, teamId) ->
                            moneyService.processCaptureReward(externalId, teamId).successful());
            // FN-D egg escape: carry window + idempotent team reward (read at enable, like the speed).
            int finaleEggCarrySeconds = getConfig().getInt(
                    "finale.egg-carry-seconds",
                    com.larpsmp.moneyevent.finale.FinaleRules.DEFAULT_EGG_CARRY_SECONDS);
            long finaleEggTeamReward = getConfig().getLong(
                    "finale.egg-team-reward",
                    com.larpsmp.moneyevent.finale.FinaleRules.DEFAULT_EGG_TEAM_REWARD);
            finaleService.setEggSupport(
                    finaleEggCarrySeconds,
                    finaleEggTeamReward,
                    (externalId, teamId, amount) ->
                            moneyService.processFinaleEggReward(externalId, teamId, amount).successful());

            // Mutually exclusive events. Finale blocks (and is blocked by) capture, Ace Hunt and
            // Gladiators; Ace Hunt/Gladiators additionally block each other as before.
            aceHuntService.setOtherEventLiveGuard(
                    () -> gladiatorService.isLive() || finaleService.isLive());
            gladiatorService.setOtherEventLiveGuard(
                    () -> aceHuntService.isLive() || finaleService.isLive());
            captureService.setOtherEventLiveGuard(() -> finaleService.isLive());
            finaleService.setOtherEventLiveGuard(
                    () -> captureService.isLive() || aceHuntService.isLive() || gladiatorService.isLive());

            playerStateService.setFrozenBodySource(accountId -> {
                GladiatorService glad = gladiatorService;
                if (glad != null) {
                    java.util.Optional<com.larpsmp.moneyevent.playerstate.AccountPlayerState> gladBody =
                            glad.frozenBody(accountId).map(BukkitGladiatorWorldActions::toAccountState);
                    if (gladBody.isPresent()) {
                        return gladBody;
                    }
                }
                FinaleService fin = finaleService;
                if (fin != null) {
                    return fin.frozenBody(accountId).map(BukkitFinaleWorldActions::toAccountState);
                }
                return java.util.Optional.empty();
            });
            teamService.addRosterChangeListener((teamIds, accountIds) -> {
                GladiatorService service = gladiatorService;
                if (service != null) {
                    service.onRosterChanged();
                }
            });
            GladiatorCommandController gladiatorCommands = new GladiatorCommandController(
                    gladiatorService,
                    teamService,
                    moneyService,
                    walletLookup,
                    updated -> GladiatorConfigWriter.write(this, updated),
                    () -> {
                        reloadConfig();
                        gladiatorService.replaceConfig(GladiatorConfig.from(getConfig()));
                    });
            GladiatorBossBar gladBossBar = new GladiatorBossBar(gladiatorService, teamService);
            gladiatorBossBar = gladBossBar;
            GladiatorListener gladiatorListener = new GladiatorListener(
                    gladiatorService, accountSessionManager, accountAdmins, this);
            GladiatorPlayerCommandController gladiatorPlayerCommands = new GladiatorPlayerCommandController(
                    gladiatorService, teamService, accountSessionManager);
            gladiatorService.restoreFromDatabase();

            java.util.function.Function<com.larpsmp.moneyevent.command.CommandSource,
                    java.util.Optional<java.util.UUID>> finaleAccountResolver = source ->
                    source.playerId().flatMap(minecraftUuid -> {
                        try {
                            return moneyService.account(minecraftUuid).map(WalletAccount::accountId);
                        } catch (IOException exception) {
                            return java.util.Optional.empty();
                        }
                    });
            FinaleCommandController finaleCommands = new FinaleCommandController(
                    finaleService,
                    updated -> FinaleConfigWriter.write(this, updated),
                    () -> {
                        reloadConfig();
                        finaleService.replaceConfig(FinaleConfig.from(getConfig()));
                    },
                    finaleAccountResolver);
            FinalePlayerCommandController finalePlayerCommands = new FinalePlayerCommandController(
                    finaleService, finaleAccountResolver);
            FinaleBossBar finBossBar = new FinaleBossBar(finaleService);
            finaleBossBar = finBossBar;
            FinaleListener finaleListener = new FinaleListener(
                    finaleService, accountSessionManager, this);
            FinaleCombatListener finaleCombatListener = new FinaleCombatListener(
                    finaleService, accountSessionManager);
            com.larpsmp.moneyevent.finale.FinaleEggListener finaleEggListener =
                    new com.larpsmp.moneyevent.finale.FinaleEggListener(
                            finaleService, accountSessionManager);
            finaleService.restoreFromDatabase();
            finaleService.loadKit();

            MoneyCommandController controller = new MoneyCommandController(
                    moneyService,
                    walletLookup,
                    onlinePlayers,
                    notifications,
                    message -> getLogger().severe(message),
                    adminAuthorizer,
                    teamCommands,
                    teamService,
                    balanceDisplay,
                    accountAdmins,
                    captureCommands,
                    spawnCommands,
                    auctionCommands,
                    aceHuntCommands,
                    gladiatorCommands,
                    finaleCommands,
                    killRepository,
                    moneyAccounts);
            TeamInfoCommandController teamInfoCommands = new TeamInfoCommandController(
                    moneyService, teamService, message -> getLogger().severe(message));
            PlayerHelpCommandController playerHelp = new PlayerHelpCommandController();
            BukkitMoneyCommands commands = new BukkitMoneyCommands(
                    controller,
                    teamInfoCommands,
                    playerHelp,
                    accountAdmins,
                    bidCommands,
                    auctionPayCommands,
                    gladiatorPlayerCommands,
                    finalePlayerCommands);
            for (String commandName : new String[] {
                    "balance", "pay", "top", "team", "help", "bid", "auction", "gladiator", "finale", "larp"}) {
                var command = Objects.requireNonNull(getCommand(commandName),
                        "Command missing from plugin.yml: " + commandName);
                command.setExecutor(commands);
                command.setTabCompleter(commands);
            }

            // Remember-me: admin revoke via /larp auth revoke-sessions, and player /logout.
            if (rememberSessions != null) {
                controller.setRememberSessions(rememberSessions);
                var logoutCommand = getCommand("logout");
                if (logoutCommand != null) {
                    logoutCommand.setExecutor(new LogoutCommandController(
                            this, accountSessionManager, rememberSessions, authExecutor, getLogger()));
                }
            }
            getServer().getPluginManager().registerEvents(
                    new MoneyJoinListener(
                            moneyService,
                            teamService,
                            notifications,
                            message -> getLogger().severe(message),
                            balanceDisplay,
                            accountSessionManager),
                    this);

            AttackMemory attackMemory = new AttackMemory();
            BlockOwnershipTracker blockOwnership = new BlockOwnershipTracker();
            KillAttributionService killAttribution = new KillAttributionService(
                    attackMemory,
                    accountSessionManager,
                    moneyAccounts,
                    teamService,
                    moneyService,
                    killRepository,
                    (victimAccountId, killerAccountId) ->
                            aceHuntService.isEventCombat(victimAccountId, killerAccountId)
                                    || gladiatorService.isEventCombat(victimAccountId, killerAccountId),
                    message -> getLogger().severe(message)
            );
            getServer().getPluginManager().registerEvents(new BlockOwnershipListener(blockOwnership), this);
            getServer().getPluginManager().registerEvents(
                    new CombatDamageListener(attackMemory, blockOwnership), this);
            getServer().getPluginManager().registerEvents(
                    new KillDeathListener(
                            killAttribution,
                            moneyAccounts,
                            onlinePlayers,
                            getLogger(),
                            (victimMinecraftUuid, outcome) -> {
                                aceHuntListener.onCombatDeathOutcome(
                                        victimMinecraftUuid, outcome.deathId(), outcome.killerAccountId());
                                // Gladiators scoring uses PlayerDeathEvent; attribution still marks event_kill.
                            }),
                    this);

            getServer().getPluginManager().registerEvents(
                    new CaptureBlockListener(captureService, tempBlocks), this);
            getServer().getPluginManager().registerEvents(new CaptureTeleportGuard(this), this);
            getServer().getPluginManager().registerEvents(
                    new org.bukkit.event.Listener() {
                        @org.bukkit.event.EventHandler
                        public void onJoin(org.bukkit.event.player.PlayerJoinEvent event) {
                            aceBossBar.showTo(event.getPlayer());
                            gladBossBar.showTo(event.getPlayer());
                            finBossBar.showTo(event.getPlayer());
                        }
                    }, this);
            captureTickTask = new CaptureTickTask(captureService, occupancy, bossBar, tempBlocks);
            captureTickTask.start(this);

            getServer().getPluginManager().registerEvents(aceHuntListener, this);
            aceHuntTickTask = new AceHuntTickTask(aceHuntService, aceBossBar, accountSessionManager);
            aceHuntTickTask.start(this);

            getServer().getPluginManager().registerEvents(gladiatorListener, this);
            gladiatorTickTask = new GladiatorTickTask(gladiatorService, gladBossBar);
            gladiatorTickTask.start(this);

            getServer().getPluginManager().registerEvents(finaleListener, this);
            getServer().getPluginManager().registerEvents(finaleCombatListener, this);
            getServer().getPluginManager().registerEvents(finaleEggListener, this);
            finaleTickTask = new FinaleTickTask(finaleService, finBossBar);
            finaleTickTask.start(this);

            getServer().getPluginManager().registerEvents(new SpawnProtectionListener(spawnService), this);
            getServer().getPluginManager().registerEvents(new SpawnBlockListener(spawnService), this);

            // Web command processor, heartbeat, competition clock and standings snapshots.
            boolean webCommandsEnabled = getConfig().getBoolean("web-commands.enabled", true);
            CompetitionService competitionService = new CompetitionService(
                    moneyService, teamService, dataSource, getLogger());
            competitionService.onZoneChange(captureService::setEventZone);
            competitionService.restoreFromDatabase();
            StandingsSnapshotWriter snapshotWriter = new StandingsSnapshotWriter(
                    teamService, moneyService, dataSource, getLogger());
            heartbeatExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "larpsmp-heartbeat");
                t.setDaemon(true);
                return t;
            });
            heartbeatExecutor.scheduleAtFixedRate(snapshotWriter, 60, 300, TimeUnit.SECONDS);
            heartbeatExecutor.scheduleAtFixedRate(competitionService::checkCutoff, 10, 10, TimeUnit.SECONDS);
            // Operator-editable platform policy: loaded now, refreshed off the main thread every 10 s.
            com.larpsmp.moneyevent.policy.PolicyService policyService = new com.larpsmp.moneyevent.policy.PolicyService(
                    new com.larpsmp.moneyevent.policy.PolicyRepository(dataSource), getLogger());
            policyService.refresh();
            heartbeatExecutor.scheduleWithFixedDelay(policyService::refresh, 10, 10, TimeUnit.SECONDS);
            heartbeatExecutor.scheduleWithFixedDelay(() -> {
                try {
                    killAttribution.retryUnsettledDeaths(20);
                } catch (RuntimeException exception) {
                    getLogger().warning("Death settlement retry failed: " + exception.getMessage());
                }
            }, 30, 30, TimeUnit.SECONDS);
            if (webCommandsEnabled) {
                WebCommandCatalog catalog = WebCommandCatalog.loadBundled();
                heartbeatWriter = new HeartbeatWriter(dataSource, getPluginMeta().getVersion(), catalog, getLogger());
                AdminOperations adminOperations = new AdminOperations(moneyService, moneyAccounts, getLogger());
                final AccountSessionManager sessionsForKick = accountSessionManager;
                WebCommandHandlers handlers = new WebCommandHandlers(
                        controller::larp,
                        adminOperations,
                        moneyService,
                        moneyAccounts,
                        emailChallengeService,
                        webSessionRepository,
                        rememberSessions,
                        teamService,
                        auctionService,
                        competitionService,
                        (accountId, message) -> sessionsForKick.findByAccountId(accountId)
                                .map(session -> getServer().getPlayer(session.minecraftUuid()))
                                .ifPresent(player -> player.kick(net.kyori.adventure.text.Component.text(message))),
                        getLogger(),
                        policyService);
                commandProcessor = new WebCommandProcessor(
                        new WebCommandProcessor.ListenConfig(
                                authConfig.database().jdbcUrl(),
                                authConfig.database().username(),
                                authConfig.database().password()),
                        dataSource,
                        catalog,
                        handlers,
                        task -> getServer().getScheduler().runTask(this, task),
                        heartbeatWriter.instanceId(),
                        getLogger(),
                        policyService);
                commandProcessor.setChangeListener(type -> {
                    if (type.startsWith("money.") || type.startsWith("team.") || type.startsWith("role.")
                            || type.startsWith("gladiators.payout")) {
                        heartbeatExecutor.execute(() -> snapshotWriter.takeSnapshot("command:" + type));
                    }
                });
                commandProcessorThread = new Thread(commandProcessor, "larpsmp-command-processor");
                commandProcessorThread.setDaemon(true);
                commandProcessorThread.start();

                RuntimeSnapshot runtimeSnapshot = new RuntimeSnapshot(
                        captureService, auctionService, aceHuntService, gladiatorService, finaleService, moneyService);
                final HeartbeatWriter beatWriter = heartbeatWriter;
                final WebCommandProcessor processor = commandProcessor;
                final java.util.concurrent.atomic.AtomicInteger beatCounter = new java.util.concurrent.atomic.AtomicInteger();
                // Sample on the main thread once a second; write every 5 s, or every second while an event is live.
                heartbeatSampleTask = getServer().getScheduler().runTaskTimer(this, () -> {
                    boolean live = runtimeSnapshot.anyLive();
                    if (!live && beatCounter.getAndIncrement() % 5 != 0) {
                        return;
                    }
                    double[] tps = getServer().getTPS();
                    HeartbeatWriter.Snapshot sample = new HeartbeatWriter.Snapshot(
                            tps.length > 0 ? (float) Math.min(20.0, tps[0]) : -1f,
                            getServer().getOnlinePlayers().size(),
                            runtimeSnapshot.build());
                    ScheduledExecutorService executor = heartbeatExecutor;
                    if (executor != null && !executor.isShutdown()) {
                        executor.execute(() -> beatWriter.beat(sample, processor.state(), processor.queueDepth(),
                                teamService.rosterWarnings()));
                    }
                }, 20L, 20L);
                getLogger().info("Web command processor started (instance " + heartbeatWriter.instanceId()
                        + ", protocol " + catalog.protocol() + ", " + catalog.all().size() + " command types).");
            } else {
                getLogger().info("Web command processor disabled (web-commands.enabled=false).");
            }

            getLogger().info("Plugin admins are LarpSMP-account based. Grant with: /larp op <username>");
            getLogger().info("Server operators (Bukkit op) are separate. Grant with: /larp serverop <username>");
            getLogger().info("Account-linked wallets ready (competitor starting balance $"
                    + MoneyService.STARTING_BALANCE + " on first team assignment).");
            getLogger().info("Economy settlement APIs ready (split/death/rescue/kill-money).");
            getLogger().info("Kill attribution ready (60s last-attacker window → death settlement).");
            getLogger().info("Capture points ready (/larp capture start|pause|resume|stop|define).");
            getLogger().info("Auctions ready (/larp auction …, /bid, /auction pay; settlements to "
                    + auctionService.config().paymentUsername() + ").");
            getLogger().info("Ace Hunt ready (/larp acehunt …; prep → begin → surface → ban).");
            getLogger().info("Gladiators ready (/larp gladiators …, /gladiator; admin-first Day 4).");
            getLogger().info("Spawn protection ready (/larp spawn define|status|reload; region "
                    + (spawnService.region().isDefined() ? "defined" : "not set") + ").");
            getLogger().info("Teams administration ready (dialog UI + /larp team|captain|tier|teams).");
            getLogger().info("Display ready (sidebar, team nametags/tab grouping, /top kills, /team, /help).");
            getLogger().info("Account-keyed player bodies enabled (autosave "
                    + playerStateConfig.autosaveSeconds() + "s).");
        } catch (IOException exception) {
            getLogger().severe("Could not initialize money storage: " + exception.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        getLogger().info("Money Event plugin enabled.");
    }

    @Override
    public void onDisable() {
        if (heartbeatSampleTask != null) {
            heartbeatSampleTask.cancel();
            heartbeatSampleTask = null;
        }
        if (commandProcessor != null) {
            commandProcessor.shutdown();
            try {
                commandProcessorThread.join(5000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            commandProcessor = null;
            commandProcessorThread = null;
        }
        if (captureTempWriter != null) {
            // Graceful: queued temp-block writes must land or a restart would forget platform blocks.
            captureTempWriter.shutdown();
            try {
                if (!captureTempWriter.awaitTermination(5, TimeUnit.SECONDS)) {
                    getLogger().warning("Timed out flushing capture temp-block writes.");
                }
            } catch (InterruptedException interruptedException) {
                Thread.currentThread().interrupt();
            }
            captureTempWriter = null;
        }
        shutdownExecutor(heartbeatExecutor, "heartbeat executor");
        heartbeatExecutor = null;
        if (heartbeatWriter != null) {
            heartbeatWriter.markStopped();
        }
        heartbeatWriter = null;

        if (autosaveTask != null) {
            autosaveTask.cancel();
            autosaveTask = null;
        }
        if (captureTickTask != null) {
            captureTickTask.cancel();
            captureTickTask = null;
        }
        if (aceHuntTickTask != null) {
            aceHuntTickTask.cancel();
            aceHuntTickTask = null;
        }
        if (gladiatorTickTask != null) {
            gladiatorTickTask.cancel();
            gladiatorTickTask = null;
        }
        if (finaleTickTask != null) {
            finaleTickTask.cancel();
            finaleTickTask = null;
        }
        if (captureService != null) {
            captureService.flush();
            captureService = null;
        }
        if (captureBossBar != null) {
            captureBossBar.clear();
            captureBossBar = null;
        }
        if (aceHuntBossBar != null) {
            aceHuntBossBar.clear();
            aceHuntBossBar = null;
        }
        if (gladiatorBossBar != null) {
            gladiatorBossBar.clear();
            gladiatorBossBar = null;
        }
        if (finaleBossBar != null) {
            finaleBossBar.clear();
            finaleBossBar = null;
        }
        // The event services stay reachable until every body is flushed: the frozen-body source reads them,
        // and without it a fighter's event kit would be saved over their real gear.
        if (playerStateService != null && accountSessionManager != null) {
            for (Player player : getServer().getOnlinePlayers()) {
                accountSessionManager.findByMinecraftUuid(player.getUniqueId()).ifPresent(session -> {
                    if (playerStateService.savePlayer(player, session.accountId())) {
                        playerStateService.clearVanillaShell(player);
                        getLogger().info("Flushed account body for '" + session.username()
                                + "' on disable.");
                    }
                });
            }
            accountSessionManager.clear();
        }
        aceHuntService = null;
        gladiatorService = null;
        finaleService = null;

        if (balanceDisplay != null) {
            balanceDisplay.close();
            balanceDisplay = null;
        }
        if (moneyService != null) {
            moneyService.close();
            moneyService = null;
        }
        teamService = null;
        if (authSessionManager != null) {
            authSessionManager.cancelAll();
            authSessionManager = null;
        }
        playerStateService = null;
        accountSessionManager = null;
        shutdownExecutor(authExecutor, "auth executor");
        authExecutor = null;
        shutdownExecutor(rateLimitCleanupExecutor, "rate-limit cleanup executor");
        rateLimitCleanupExecutor = null;
        closeDataSourceQuietly();
        getLogger().info("Money Event plugin disabled.");
    }

    public MoneyService getMoneyService() {
        if (moneyService == null) {
            throw new IllegalStateException("Money service is not available");
        }
        return moneyService;
    }

    public TeamService getTeamService() {
        if (teamService == null) {
            throw new IllegalStateException("Team service is not available");
        }
        return teamService;
    }

    public AccountSessionManager getAccountSessionManager() {
        if (accountSessionManager == null) {
            throw new IllegalStateException("Account session manager is not available");
        }
        return accountSessionManager;
    }

    private void startAutosave(PlayerStateService states, PlayerStateConfig config) {
        int seconds = config.autosaveSeconds();
        if (seconds <= 0) {
            getLogger().info("Player-state autosave disabled.");
            return;
        }
        long periodTicks = seconds * 20L;
        autosaveTask = getServer().getScheduler().runTaskTimer(this, () -> {
            for (Player player : getServer().getOnlinePlayers()) {
                AccountSession session = accountSessionManager.findByMinecraftUuid(player.getUniqueId())
                        .orElse(null);
                if (session == null || !session.isActive()) {
                    continue;
                }
                UUIDAccountSave save = captureForAutosave(player, session, states);
                if (save == null) {
                    continue;
                }
                authExecutor.execute(() -> {
                    AccountSession still = accountSessionManager.findByMinecraftUuid(save.minecraftUuid())
                            .orElse(null);
                    if (still == null || !still.accountId().equals(save.accountId())) {
                        return;
                    }
                    try {
                        states.save(save.state());
                    } catch (Exception exception) {
                        getLogger().log(
                                java.util.logging.Level.WARNING,
                                "Autosave failed for account '" + save.username() + "'",
                                exception
                        );
                    }
                });
            }
        }, periodTicks, periodTicks);
    }

    private record UUIDAccountSave(
            UUID minecraftUuid,
            UUID accountId,
            String username,
            AccountPlayerState state
    ) {
    }

    private @Nullable UUIDAccountSave captureForAutosave(
            Player player,
            AccountSession session,
            PlayerStateService states
    ) {
        try {
            return new UUIDAccountSave(
                    player.getUniqueId(),
                    session.accountId(),
                    session.username(),
                    states.captureForSave(player, session.accountId())
            );
        } catch (Exception exception) {
            getLogger().log(
                    java.util.logging.Level.WARNING,
                    "Autosave capture failed for '" + session.username() + "'",
                    exception
            );
            return null;
        }
    }

    private void closeDataSourceQuietly() {
        if (dataSource != null) {
            try {
                dataSource.close();
            } catch (Exception exception) {
                getLogger().warning("Error closing datasource: " + exception.getMessage());
            }
            dataSource = null;
        }
    }

    private void shutdownExecutor(ExecutorService executor, String name) {
        if (executor == null) {
            return;
        }
        executor.shutdownNow();
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                getLogger().warning("Timed out waiting for " + name + " to stop.");
            }
        } catch (InterruptedException interruptedException) {
            Thread.currentThread().interrupt();
            getLogger().warning("Interrupted while shutting down " + name + ".");
        }
    }
}
