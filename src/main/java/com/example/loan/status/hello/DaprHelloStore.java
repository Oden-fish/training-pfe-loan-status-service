package com.example.loan.status.hello;

import com.example.loan.status.dapr.DaprApi;
import com.example.loan.status.dapr.StateItem;
import io.quarkus.arc.lookup.LookupIfProperty;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import java.util.List;
import java.util.Optional;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.rest.client.inject.RestClient;
import tools.jackson.databind.ObjectMapper;

/**
 * Dapr の状態管理(state store)に保存する(プロファイル {@code dapr}。Ch7)。
 *
 * <p>アプリは Valkey を知らない。保存先は Dapr の Component(state store の名前)で決まり、プラットフォームチームが用意する。
 *
 * <p>state store には Valkey の INCR のような操作が無いので、回数は「読む → 1 足す → ETag が変わっていなければ書く」で増やす。 ほかの Pod
 * が先に書き換えていたら(409)、読み直してやり直す。
 */
@ApplicationScoped
@LookupIfProperty(name = "loan.dapr.enabled", stringValue = "true")
public class DaprHelloStore implements HelloStore {

  static final String COUNTER_KEY = "hello-count";
  static final String LAST_EVENT_KEY = "hello-last-event";
  static final int MAX_ATTEMPTS = 5;

  private final DaprApi dapr;
  private final String stateStore;
  private final ObjectMapper objectMapper;

  public DaprHelloStore(
      @RestClient DaprApi dapr,
      @ConfigProperty(name = "loan.dapr.state-store") String stateStore,
      ObjectMapper objectMapper) {
    this.dapr = dapr;
    this.stateStore = stateStore;
    this.objectMapper = objectMapper;
  }

  @Override
  public long incrementCount() {
    for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
      try (Response current = dapr.getState(stateStore, COUNTER_KEY)) {
        long next = current.getStatus() == 200 ? Long.parseLong(body(current)) + 1 : 1;
        String etag = current.getHeaderString("ETag");
        try {
          dapr.saveState(stateStore, List.of(StateItem.ifUnchanged(COUNTER_KEY, next, etag)))
              .close();
          return next;
        } catch (WebApplicationException e) {
          if (e.getResponse().getStatus() != 409) {
            throw e;
          }
          // ほかの Pod が先に書き換えた。読み直してやり直す
        }
      }
    }
    throw new IllegalStateException(
        "could not increment " + COUNTER_KEY + " after " + MAX_ATTEMPTS + " attempts");
  }

  @Override
  public void saveLastEvent(LastEvent event) {
    dapr.saveState(stateStore, List.of(StateItem.of(LAST_EVENT_KEY, event))).close();
  }

  @Override
  public Optional<LastEvent> findLastEvent() {
    try (Response response = dapr.getState(stateStore, LAST_EVENT_KEY)) {
      if (response.getStatus() != 200) {
        return Optional.empty();
      }
      return Optional.of(objectMapper.readValue(body(response), LastEvent.class));
    }
  }

  @Override
  public boolean isAvailable() {
    try (Response response = dapr.healthzOutbound()) {
      return response.getStatus() / 100 == 2;
    } catch (RuntimeException e) {
      return false;
    }
  }

  private static String body(Response response) {
    return response.readEntity(String.class).trim();
  }
}
