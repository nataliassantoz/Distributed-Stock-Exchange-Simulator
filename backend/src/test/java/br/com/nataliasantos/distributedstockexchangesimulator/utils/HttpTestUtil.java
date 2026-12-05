package br.com.nataliasantos.distributedstockexchangesimulator.utils;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.TimeUnit;

public final class HttpTestUtil implements AutoCloseable {
    private final CookieManager cookies;
    private final HttpClient client;
    private final JsonMapper json = new JsonMapper();
    private final String baseUrl;

    public HttpTestUtil(int port) {
        this(port, new CookieManager());
    }

    public HttpTestUtil(int port, CookieManager cookies) {
        this.cookies = cookies;
        this.client = HttpClient.newBuilder().cookieHandler(cookies).build();
        this.baseUrl = "http://localhost:" + port;
    }

    public CookieManager cookies() {
        return cookies;
    }

    public HttpResponse<String> enviar(String metodo, String caminho, Object corpo, JsonNode csrf) throws Exception {
        return enviar(metodo, caminho, corpo, csrf, Map.of());
    }

    public HttpResponse<String> enviar(String metodo, String caminho, Object corpo, JsonNode csrf,
                                       Map<String, String> cabecalhos) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create(baseUrl + caminho));
        if (csrf != null) builder.header(csrf.get("headerName").asString(), csrf.get("token").asString());
        cabecalhos.forEach(builder::header);
        builder.header("Content-Type", "application/json").method(metodo, corpo == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(corpo)));
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    public WebSocket conectarWebSocket(String caminho, WebSocket.Listener listener) throws Exception {
        return client.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(5))
                .buildAsync(URI.create("ws" + baseUrl.substring(4) + caminho), listener)
                .get(5, TimeUnit.SECONDS);
    }

    public JsonNode dados(HttpResponse<String> response) {
        return json.readTree(response.body()).get("dados");
    }

    @Override
    public void close() {
        client.shutdownNow();
    }
}
