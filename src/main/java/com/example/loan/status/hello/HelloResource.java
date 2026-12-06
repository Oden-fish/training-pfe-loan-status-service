package com.example.loan.status.hello;

import io.quarkus.redis.datasource.RedisDataSource;
import io.quarkus.redis.datasource.value.ValueCommands;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

/** Hello World。呼ばれた回数を Valkey に数えて、Valkey への接続を確認する。 */
@Path("/hello")
public class HelloResource {

  static final String SERVICE_NAME = "loan-status-service";
  static final String COUNTER_KEY = "hello:count";

  private final ValueCommands<String, Long> counter;

  public HelloResource(RedisDataSource redis) {
    this.counter = redis.value(Long.class);
  }

  @GET
  @Produces(MediaType.APPLICATION_JSON)
  public HelloResponse hello() {
    long count = counter.incr(COUNTER_KEY);
    return new HelloResponse(SERVICE_NAME, "Hello, World", count);
  }

  public record HelloResponse(String service, String message, long count) {}
}
