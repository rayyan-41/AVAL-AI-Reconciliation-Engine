package aval.api;

import aval.common.Config;
import aval.common.enums.UserRole;
import aval.domain.SystemUser;
import aval.domain.core.ClientOrganization;
import aval.domain.core.MatchingConfig;
import aval.engine.HybridMatchingEngine;
import aval.engine.LangChain4jVectorizationEngine;
import aval.engine.RuleBasedMatchingEngine;
import aval.engine.SemanticMatchingEngine;
import aval.engine.VectorizationEngine;
import aval.persistence.DataStore;
import aval.service.EmailService;
import aval.service.IngestionService;
import aval.service.ReconciliationService;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import io.javalin.Javalin;
import io.javalin.http.BadRequestResponse;
import io.javalin.http.ConflictResponse;
import io.javalin.http.Context;
import io.javalin.http.Handler;
import io.javalin.http.UnauthorizedResponse;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import org.eclipse.jetty.http.HttpCookie;
import org.mindrot.jbcrypt.BCrypt;

/** HTTP API used by the React frontend. Run with: mvnw compile exec:java -Dexec.mainClass=aval.api.ApiServer */
public final class ApiServer {

    private ApiServer() {}

    record Credentials(String username, String password) {}

    record NewUser(String fullName, String cnic, String username, String password, UserRole role, String location) {}

    record NewClient(String name) {}

    record Client(UUID id, String name) {}

    static Javalin create(WorkspaceRoutes.Services services) {
        DataStore store = services.store();
        Javalin app = Javalin.create(config ->
            config.jetty.modifyServletContextHandler(handler ->
                handler.getSessionHandler().setSameSite(HttpCookie.SameSite.STRICT)
            )
        );

        Handler requireUser = ctx -> {
            if (ctx.sessionAttribute("user") == null) throw new UnauthorizedResponse("Sign in first.");
        };
        app.before("/api/clients", requireUser);
        app.before("/api/clients/*", requireUser);

        app.get("/api/session", ctx -> {
            Map<String, Object> body = new HashMap<>();
            body.put("user", ctx.sessionAttribute("user"));
            ctx.json(body);
        });

        app.post("/api/login", ctx -> {
            Credentials in = ctx.bodyAsClass(Credentials.class);
            SystemUser user = store.findSystemUserByCredentials(
                text(in.username(), "Username", 50), secret(in.password()));
            if (user == null) throw new UnauthorizedResponse("Username or password is incorrect.");
            signIn(ctx, user);
        });

        app.post("/api/logout", ctx -> {
            ctx.req().getSession().invalidate();
            ctx.status(204);
        });

        // Open registration matches the desktop app; the server only listens on localhost.
        app.post("/api/users", ctx -> {
            NewUser in = ctx.bodyAsClass(NewUser.class);
            String username = text(in.username(), "Username", 50);
            if (in.role() == null) throw new BadRequestResponse("Role is required.");
            if (store.findSystemUserByUsername(username) != null) {
                throw new ConflictResponse("That username is taken.");
            }
            store.registerUser(
                text(in.fullName(), "Full name", 100),
                text(in.cnic(), "CNIC", 20),
                username,
                in.role(),
                text(in.location(), "Location", 50),
                BCrypt.hashpw(secret(in.password()), BCrypt.gensalt(12)));
            ctx.status(201);
        });

        app.get("/api/clients", ctx -> {
            List<Client> clients = store.findAllClients().stream()
                .map(c -> new Client(c.getOrgId(), c.getName()))
                .toList();
            ctx.json(clients);
        });

        app.post("/api/clients", ctx -> {
            String name = text(ctx.bodyAsClass(NewClient.class).name(), "Client name", 100);
            ClientOrganization client = new ClientOrganization(UUID.randomUUID(), name, "");
            store.saveClientOrganization(client);
            ctx.status(201).json(new Client(client.getOrgId(), client.getName()));
        });

        new WorkspaceRoutes(services).register(app);
        return app;
    }

    private static void signIn(Context ctx, SystemUser user) {
        ctx.req().getSession(true);
        ctx.req().changeSessionId(); // prevents session fixation
        ctx.sessionAttribute("user", user);
        ctx.json(Map.of("user", user));
    }

    private static String text(String value, String field, int max) {
        if (value == null || value.isBlank()) throw new BadRequestResponse(field + " is required.");
        if (value.length() > max) throw new BadRequestResponse(field + " is too long (max " + max + ").");
        return value.strip();
    }

    // Not stripped: the desktop app hashes passwords exactly as typed.
    private static String secret(String password) {
        text(password, "Password", 72);
        return password;
    }

    public static void main(String[] args) throws IOException {
        Properties config = Config.load();
        HikariConfig hikari = new HikariConfig();
        hikari.setJdbcUrl(Config.require(config, "db.url"));
        hikari.setUsername(Config.require(config, "db.username"));
        hikari.setPassword(Config.require(config, "db.password"));
        hikari.setMaximumPoolSize(Integer.parseInt(config.getProperty("db.pool.maxSize", "10")));
        HikariDataSource dataSource = new HikariDataSource(hikari);
        Runtime.getRuntime().addShutdownHook(new Thread(dataSource::close));
        DataStore store = new DataStore(dataSource);
        VectorizationEngine vectorization = new LangChain4jVectorizationEngine(
            Config.require(config, "ollama.baseUrl"), Config.require(config, "ollama.model"));
        MatchingConfig matching = new MatchingConfig();
        ReconciliationService reconciliation = new ReconciliationService(vectorization,
            new HybridMatchingEngine(new RuleBasedMatchingEngine(matching),
                new SemanticMatchingEngine(vectorization, store, matching)),
            store);
        create(new WorkspaceRoutes.Services(store, new IngestionService(store, vectorization),
            reconciliation, vectorization, email(config))).start("127.0.0.1", 7070);
    }

    private static EmailService email(Properties config) {
        String username = config.getProperty("mail.smtp.username", "CHANGE_ME");
        if (username.isBlank() || username.equals("CHANGE_ME")) return null;
        return new EmailService(Config.require(config, "mail.smtp.host"),
            Integer.parseInt(Config.require(config, "mail.smtp.port")), username,
            Config.require(config, "mail.smtp.password"), Config.require(config, "mail.from"));
    }
}
