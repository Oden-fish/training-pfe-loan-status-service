package com.example.loan.status.hello;

import io.quarkus.arc.lookup.LookupIfProperty;
import io.quarkus.redis.datasource.RedisDataSource;
import io.quarkus.redis.datasource.value.ValueCommands;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Optional;

/** Valkey に直接保存する(既定)。 */
@ApplicationScoped
@LookupIfProperty(name = "loan.dapr.enabled", stringValue = "false", lookupIfMissing = true)
public class RedisHelloStore implements HelloStore {

  static final String COUNTER_KEY = "hello:count";
  static final String LAST_EVENT_KEY = "hello:last-event";

  private final RedisDataSource redis;
  private final ValueCommands<String, Long> counter;
  private final ValueCommands<String, LastEvent> lastEvents;

  public RedisHelloStore(RedisDataSource redis) {
    this.redis = redis;
    this.counter = redis.value(Long.class);
    this.lastEvents = redis.value(LastEvent.class);
  }

  @Override
  public long incrementCount() {
    return counter.incr(COUNTER_KEY);
  }

  @Override
  public void saveLastEvent(LastEvent event) {
    lastEvents.set(LAST_EVENT_KEY, event);
  }

  @Override
  public Optional<LastEvent> findLastEvent() {
    return Optional.ofNullable(lastEvents.get(LAST_EVENT_KEY));
  }

  @Override
  public boolean isAvailable() {
    try {
      redis.execute("PING");
      return true;
    } catch (RuntimeException e) {
      return false;
    }
  }
}
