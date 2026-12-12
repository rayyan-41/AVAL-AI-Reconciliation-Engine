package aval.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import aval.common.enums.UserRole;
import aval.domain.SystemUser;
import aval.persistence.DataStore;
import io.javalin.Javalin;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ApiServerTest {

    @Test
    void clientsNeedASignedInSession() throws Exception {
        DataStore store = mock(DataStore.class);
        when(store.findSystemUserByCredentials("amna", "right"))
            .thenReturn(new SystemUser(UUID.randomUUID(), "Amna", "1", "amna", UserRole.ADMIN, "DHA V"));
        Javalin app = ApiServer.create(new WorkspaceRoutes.Services(store, null, null, null, null)).start("127.0.0.1", 0);
        try {
            HttpClient http = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
            String base = "http://127.0.0.1:" + app.port() + "/api";
            assertEquals(401, send(http, base + "/clients", null));
            assertEquals(401, send(http, base + "/clients/" + UUID.randomUUID() + "/workspace", null));
            assertEquals(401, send(http, base + "/login", "{\"username\":\"amna\",\"password\":\"wrong\"}"));
            assertEquals(400, send(http, base + "/login", "{\"username\":\"\",\"password\":\"x\"}"));
            assertEquals(200, send(http, base + "/login", "{\"username\":\"amna\",\"password\":\"right\"}"));
            assertEquals(200, send(http, base + "/clients", null));
            assertEquals(400, send(http, base + "/clients", "{\"name\":\" \"}"));
            assertEquals(204, send(http, base + "/logout", ""));
            assertEquals(401, send(http, base + "/clients", null));
        } finally {
            app.stop();
        }
    }

    private static int send(HttpClient http, String url, String body) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(url));
        if (body != null) request.POST(HttpRequest.BodyPublishers.ofString(body));
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString()).statusCode();
    }
}
