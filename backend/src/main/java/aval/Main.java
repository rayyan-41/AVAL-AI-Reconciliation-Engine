//Dev: Rayyan
//Use Cases: All (entry point)
//@desc:   JavaFX application entry point. Initializes UI, database connection, and service layer.
//@grasp:  Controller, Facade
//@gof:    N/A
package aval;

import aval.common.Config;
import aval.domain.core.MatchingConfig;
import aval.engine.AnomalyDetectionEngine;
import aval.engine.HybridMatchingEngine;
import aval.engine.LangChain4jVectorizationEngine;
import aval.engine.MatchingEngine;
import aval.engine.RuleBasedMatchingEngine;
import aval.engine.SemanticMatchingEngine;
import aval.engine.VectorizationEngine;
import aval.persistence.DataStore;
import aval.service.EmailService;
import aval.service.IngestionService;
import aval.service.ReconciliationService;
import aval.service.ReportService;
import aval.ui.MainUIContext;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.util.Properties;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.text.Font;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

/**
 * Main entry point for the AVAL AI Reconciliation Engine.
 */
public class Main extends Application {

    @Override
    public void start(Stage primaryStage) {
        try {
            System.out.println(
                "[BOOT] Starting AVAL AI Reconciliation Engine..."
            );

            Platform.setImplicitExit(true);

            // Load fonts before any Scene is created
            Font.loadFont(
                getClass().getResourceAsStream(
                    "/aval/ui/fonts/Jura-VariableFont_wght.ttf"
                ),
                72
            );

            DataStore dataStore = null;
            IngestionService ingestionService = null;
            ReconciliationService reconciliationService = null;
            HikariDataSource hikariDataSource = null;

            try {
                Properties appConfig = Config.load();
                HikariConfig hikariConfig = new HikariConfig();
                hikariConfig.setJdbcUrl(Config.require(appConfig, "db.url"));
                hikariConfig.setUsername(
                    Config.require(appConfig, "db.username")
                );
                hikariConfig.setPassword(
                    Config.require(appConfig, "db.password")
                );
                hikariConfig.setMaximumPoolSize(
                    Integer.parseInt(
                        appConfig.getProperty("db.pool.maxSize", "10")
                    )
                );
                hikariConfig.setMinimumIdle(2);
                hikariConfig.setConnectionTimeout(30000);
                hikariConfig.setIdleTimeout(600000);

                hikariDataSource = new HikariDataSource(hikariConfig);
                dataStore = new DataStore(hikariDataSource);
                MatchingConfig matchingConfig = new MatchingConfig();
                VectorizationEngine vectorizationEngine =
                    new LangChain4jVectorizationEngine(
                        Config.require(appConfig, "ollama.baseUrl"),
                        Config.require(appConfig, "ollama.model")
                    );

                MainUIContext context = MainUIContext.getInstance();
                if (!vectorizationEngine.healthCheck()) {
                    System.err.println(
                        "[STARTUP] Ollama is not reachable. Ingestion will be unavailable."
                    );
                    context.setVectorizationAvailable(false);
                } else {
                    context.setVectorizationAvailable(true);
                }

                MatchingEngine ruleEngine = new RuleBasedMatchingEngine(
                    matchingConfig
                );
                MatchingEngine semanticEngine = new SemanticMatchingEngine(
                    vectorizationEngine,
                    dataStore,
                    matchingConfig
                );
                MatchingEngine matchingEngine = new HybridMatchingEngine(
                    ruleEngine,
                    semanticEngine
                );

                ingestionService = new IngestionService(
                    dataStore,
                    vectorizationEngine
                );
                reconciliationService = new ReconciliationService(
                    vectorizationEngine,
                    matchingEngine,
                    dataStore
                );

                EmailService emailService = new EmailService(
                    Config.require(appConfig, "mail.smtp.host"),
                    Integer.parseInt(
                        Config.require(appConfig, "mail.smtp.port")
                    ),
                    Config.require(appConfig, "mail.smtp.username"),
                    Config.require(appConfig, "mail.smtp.password"),
                    Config.require(appConfig, "mail.from")
                );
                context.setDataStore(dataStore);
                context.setIngestionService(ingestionService);
                context.setReconciliationService(reconciliationService);
                context.setReportService(new ReportService());
                context.setAnomalyDetectionEngine(new AnomalyDetectionEngine());
                context.setEmailService(emailService);
            } catch (Exception e) {
                Alert alert = new Alert(Alert.AlertType.ERROR);
                alert.setTitle("Database Unavailable");
                alert.setHeaderText("Cannot connect to AVAL database.");
                alert.setContentText(
                    "Check aval.properties configuration and ensure dependencies are running.\n\nError: " +
                        e.getMessage()
                );
                alert.showAndWait();
                Platform.exit();
                return;
            }

            if (hikariDataSource != null) {
                HikariDataSource finalDataSource = hikariDataSource;
                Runtime.getRuntime().addShutdownHook(
                    new Thread(finalDataSource::close)
                );
            }

            System.out.println("[BOOT] Displaying Splash Screen...");
            FXMLLoader splashLoader = new FXMLLoader(
                getClass().getResource("/aval/ui/views/Splash.fxml")
            );
            Parent splashRoot = splashLoader.load();
            Scene splashScene = new Scene(splashRoot, 800, 500);

            // Add the light theme css
            splashScene
                .getStylesheets()
                .add(
                    getClass()
                        .getResource("/aval/ui/styles/fintech-light.css")
                        .toExternalForm()
                );

            primaryStage.initStyle(StageStyle.UNDECORATED);
            primaryStage.setScene(splashScene);
            primaryStage.show();
        } catch (Exception e) {
            System.err.println("[FATAL ERROR] Boot failed:");
            e.printStackTrace();
            Platform.exit();
        }
    }

    public static void main(String[] args) {
        launch(args);
    }
}
