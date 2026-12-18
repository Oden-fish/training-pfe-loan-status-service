package com.example.loan.status.dapr;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.util.List;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;

/**
 * Dapr のサイドカーの HTTP API(使う部分だけ)。SDK を使わず、REST Client で直接呼ぶ。
 *
 * <p>接続先は設定 {@code quarkus.rest-client.dapr.url}(既定は http://localhost:3500。サイドカーは同じ Pod の中にいる)。 4xx
 * / 5xx の応答は、REST Client が {@link jakarta.ws.rs.WebApplicationException} にする。
 *
 * @see <a href="https://docs.dapr.io/reference/api/state_api/">State management API</a>
 */
@RegisterRestClient(configKey = "dapr")
@Path("/v1.0")
public interface DaprApi {

  /** 値を読む。無いときは 204、あるときは 200 で、ヘッダー ETag にバージョンが入る。 */
  @GET
  @Path("/state/{store}/{key}")
  Response getState(@PathParam("store") String store, @PathParam("key") String key);

  /** 値を保存する。ETag が合わないとき(ほかの誰かが先に書き換えたとき)は 409。 */
  @POST
  @Path("/state/{store}")
  @Consumes(MediaType.APPLICATION_JSON)
  Response saveState(@PathParam("store") String store, List<StateItem> items);

  /** サイドカーが Component(state store など)を使えるようになっていれば 204。アプリの準備は待たない。 */
  @GET
  @Path("/healthz/outbound")
  Response healthzOutbound();
}
