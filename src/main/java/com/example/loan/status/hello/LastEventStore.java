package com.example.loan.status.hello;

import io.quarkus.redis.datasource.RedisDataSource;
import io.quarkus.redis.datasource.value.ValueCommands;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Optional;

/** 最後に受け取ったイベントを Valkey に保存する。 */
@ApplicationScoped
public class LastEventStore {

  static final String KEY = "hello:last-event";

  private final ValueCommands<String, LastEvent> values;

  public LastEventStore(RedisDataSource redis) {
    this.values = redis.value(LastEvent.class);
  }

  public void save(LastEvent event) {
    values.set(KEY, event);
  }

  public Optional<LastEvent> find() {
    return Optional.ofNullable(values.get(KEY));
  }
}
