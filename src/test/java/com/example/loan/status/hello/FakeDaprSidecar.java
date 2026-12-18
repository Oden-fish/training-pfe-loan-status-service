package com.example.loan.status.hello;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Dapr のサイドカーの模擬。state store の API(ETag による楽観的排他制御を含む)と healthz だけを、メモリ上で実装する。
 *
 * <p>Dapr 本体を使うテストは KinD で行う(training-pfe-workshop の Ch7)。ここでは、アプリが API を正しく呼ぶことを確認する。
 */
public class FakeDaprSidecar implements QuarkusTestResourceLifecycleManager {

  /** true にすると、次の first-write の保存を 1 回だけ 409 にする(ほかの Pod が先に書き換えた状況)。 */
  static final AtomicBoolean CONFLICT_ONCE = new AtomicBoolean();

  private record Entry(String json, long version) {}

  private final Map<String, Entry> state = new ConcurrentHashMap<>();
  private final JsonMapper json = JsonMapper.builder().build();
  private HttpServer server;

  @Override
  public Map<String, String> start() {
    try {
      server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
    server.createContext("/v1.0/state/", this::handleState);
    server.createContext("/v1.0/healthz/outbound", exchange -> respond(exchange, 204, null, null));
    server.start();
    return Map.of(
        "quarkus.rest-client.dapr.url", "http://localhost:" + server.getAddress().getPort());
  }

  @Override
  public void stop() {
    server.stop(0);
  }

  private void handleState(HttpExchange exchange) throws IOException {
    // /v1.0/state/<store>/<key> または /v1.0/state/<store>
    String[] parts = exchange.getRequestURI().getPath().split("/");
    String store = parts[3];
    if ("GET".equals(exchange.getRequestMethod()) && parts.length == 5) {
      Entry entry = state.get(store + "||" + parts[4]);
      if (entry == null) {
        respond(exchange, 204, null, null);
      } else {
        respond(exchange, 200, entry.json(), String.valueOf(entry.version()));
      }
      return;
    }
    if ("POST".equals(exchange.getRequestMethod()) && parts.length == 4) {
      JsonNode items = json.readTree(exchange.getRequestBody().readAllBytes());
      for (JsonNode item : items) {
        String key = store + "||" + item.path("key").asString();
        Entry current = state.get(key);
        if ("first-write".equals(item.path("options").path("concurrency").asString(""))) {
          String etag = item.path("etag").isMissingNode() ? null : item.path("etag").asString();
          boolean conflict =
              CONFLICT_ONCE.getAndSet(false)
                  || (etag == null
                      ? current != null
                      : current == null || !etag.equals(String.valueOf(current.version())));
          if (conflict) {
            respond(exchange, 409, "{\"errorCode\":\"ERR_STATE_SAVE\"}", null);
            return;
          }
        }
        long version = current == null ? 1 : current.version() + 1;
        state.put(key, new Entry(json.writeValueAsString(item.path("value")), version));
      }
      respond(exchange, 204, null, null);
      return;
    }
    respond(exchange, 404, null, null);
  }

  private static void respond(HttpExchange exchange, int status, String body, String etag)
      throws IOException {
    if (etag != null) {
      exchange.getResponseHeaders().add("ETag", etag);
    }
    if (body == null) {
      exchange.sendResponseHeaders(status, -1);
    } else {
      byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
      exchange.getResponseHeaders().add("Content-Type", "application/json");
      exchange.sendResponseHeaders(status, bytes.length);
      exchange.getResponseBody().write(bytes);
    }
    exchange.close();
  }
}
