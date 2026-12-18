package com.example.loan.status.hello;

import jakarta.enterprise.inject.Instance;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.jboss.logging.Logger;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Dapr の pub/sub から届く Hello World のイベントを受け取り、保存する(プロファイル {@code dapr}。Ch7)。
 *
 * <p>どのトピックのどのイベントをこのパスに届けるかは、アプリのコードではなく Dapr の Subscription リソース(宣言的な購読)に書く
 * (training-pfe-helm-loan-screening-application の chart)。Subscription の規則で種類(type)を絞るので、ここには
 * loan.hello.v1 だけが届く。
 *
 * <p>形式は CloudEvents の structured モード(JSON の中に id、type、data などがある)。応答の status で、Dapr に処理の結果を返す。
 * SUCCESS: 処理した。DROP: 読めないので捨てる。5xx: Dapr が送り直す。
 */
@Path(DaprEventResource.PATH)
public class DaprEventResource {

  static final String PATH = "/dapr/events/hello";

  private static final Logger LOG = Logger.getLogger(DaprEventResource.class);

  private final Instance<HelloStore> store;
  private final ObjectMapper objectMapper;

  public DaprEventResource(Instance<HelloStore> store, ObjectMapper objectMapper) {
    this.store = store;
    this.objectMapper = objectMapper;
  }

  @POST
  @Consumes({"application/cloudevents+json", MediaType.APPLICATION_JSON})
  @Produces(MediaType.APPLICATION_JSON)
  public Response receive(String body) {
    String id = null;
    try {
      JsonNode event = objectMapper.readTree(body);
      id = event.path("id").asString();
      String message = event.path("data").path("message").asString("");
      if (message.isEmpty()) {
        LOG.warnf("イベントにメッセージがありません: id=%s", id);
        return status("DROP");
      }
      store.get().saveLastEvent(new LastEvent(id, message));
      LOG.infof("イベントを受け取りました(Dapr): id=%s", id);
      return status("SUCCESS");
    } catch (JacksonException e) {
      LOG.warnf("イベントを読めませんでした: id=%s", id);
      return status("DROP");
    }
  }

  private static Response status(String status) {
    return Response.ok("{\"status\":\"" + status + "\"}").build();
  }
}
