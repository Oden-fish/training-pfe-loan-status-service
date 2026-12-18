package com.example.loan.status.hello;

import jakarta.enterprise.inject.Instance;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

/** Hello World。呼ばれた回数と、最後に受け取ったイベントを返す。どちらも {@link HelloStore} に保存している。 */
@Path("/hello")
public class HelloResource {

  static final String SERVICE_NAME = "loan-status-service";

  private final Instance<HelloStore> store;

  /** 保存先は設定 loan.dapr.enabled で決まる(@LookupIfProperty)ので、Instance から取り出す。 */
  public HelloResource(Instance<HelloStore> store) {
    this.store = store;
  }

  @GET
  @Produces(MediaType.APPLICATION_JSON)
  public HelloResponse hello() {
    HelloStore s = store.get();
    long count = s.incrementCount();
    return new HelloResponse(SERVICE_NAME, "Hello, World", count, s.findLastEvent().orElse(null));
  }

  /** {@code lastEvent} は、まだイベントを受け取っていないときは null。 */
  public record HelloResponse(String service, String message, long count, LastEvent lastEvent) {}
}
