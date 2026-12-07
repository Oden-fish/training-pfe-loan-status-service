package com.example.loan.status.hello;

import io.quarkus.redis.datasource.RedisDataSource;
import io.quarkus.redis.datasource.value.ValueCommands;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

/** Hello World。呼ばれた回数と、Kafka から最後に受け取ったイベントを返す。どちらも Valkey に保存している。 */
@Path("/hello")
public class HelloResource {

  static final String SERVICE_NAME = "loan-status-service";
  static final String COUNTER_KEY = "hello:count";

  private final ValueCommands<String, Long> counter;
  private final LastEventStore lastEventStore;

  public HelloResource(RedisDataSource redis, LastEventStore lastEventStore) {
    this.counter = redis.value(Long.class);
    this.lastEventStore = lastEventStore;
  }

  @GET
  @Produces(MediaType.APPLICATION_JSON)
  public HelloResponse hello() {
    long count = counter.incr(COUNTER_KEY);
    return new HelloResponse(
        SERVICE_NAME, "Hello, World", count, lastEventStore.find().orElse(null));
  }

  /** {@code lastEvent} は、まだイベントを受け取っていないときは null。 */
  public record HelloResponse(String service, String message, long count, LastEvent lastEvent) {}
}
