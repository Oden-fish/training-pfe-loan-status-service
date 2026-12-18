package com.example.loan.status.hello;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import org.eclipse.microprofile.health.HealthCheck;
import org.eclipse.microprofile.health.HealthCheckResponse;
import org.eclipse.microprofile.health.Readiness;

/**
 * 保存先(Valkey、または Dapr のサイドカー)を使えるかを readiness に含める。
 *
 * <p>Quarkus の Redis の拡張機能のヘルスチェックは使わない(application.properties で無効にしている)。 Dapr を使うときは、アプリが Valkey
 * に接続しないため。
 */
@Readiness
@ApplicationScoped
public class HelloStoreHealthCheck implements HealthCheck {

  private final Instance<HelloStore> store;

  public HelloStoreHealthCheck(Instance<HelloStore> store) {
    this.store = store;
  }

  @Override
  public HealthCheckResponse call() {
    HelloStore s = store.get();
    return HealthCheckResponse.named("hello-store")
        .status(s.isAvailable())
        .withData("type", s.getClass().getSimpleName().replace("_ClientProxy", ""))
        .build();
  }
}
