package com.example.loan.status.hello;

import static io.restassured.RestAssured.given;
import static org.hamcrest.CoreMatchers.is;

import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * プロファイル dapr のテスト。Valkey と Kafka は使わず(Dev Services も起動しない)、Dapr のサイドカーの模擬({@link
 * FakeDaprSidecar})を呼ぶ。Docker が無くても動く。
 */
@QuarkusTest
@TestProfile(DaprModeTest.DaprProfile.class)
@QuarkusTestResource(value = FakeDaprSidecar.class, restrictToAnnotatedClass = true)
class DaprModeTest {

  /** application.properties の %dapr の設定を使う。接続先の無い Valkey と Kafka を指定し、使っていないことを確かめる。 */
  public static class DaprProfile implements QuarkusTestProfile {
    @Override
    public String getConfigProfile() {
      return "dapr";
    }

    @Override
    public Map<String, String> getConfigOverrides() {
      return Map.of(
          "quarkus.devservices.enabled", "false",
          "quarkus.redis.hosts", "redis://localhost:1",
          "kafka.bootstrap.servers", "localhost:1");
    }
  }

  @Test
  void countsCallsWithEtag() {
    int first = given().when().get("/hello").then().statusCode(200).extract().path("count");
    given().when().get("/hello").then().statusCode(200).body("count", is(first + 1));

    // ほかの Pod が先に書き換えても(409)、読み直して 1 だけ増やす
    FakeDaprSidecar.CONFLICT_ONCE.set(true);
    given().when().get("/hello").then().statusCode(200).body("count", is(first + 2));
  }

  @Test
  void savesEventFromDapr() {
    given()
        .contentType("application/cloudevents+json")
        .body(
            """
            {"specversion": "1.0", "id": "evt-dapr", "type": "loan.hello.v1", "source": "/test",
             "datacontenttype": "application/json", "data": {"message": "Hello, Dapr"}}
            """)
        .when()
        .post(DaprEventResource.PATH)
        .then()
        .statusCode(200)
        .body("status", is("SUCCESS"));

    given()
        .when()
        .get("/hello")
        .then()
        .statusCode(200)
        .body("lastEvent.id", is("evt-dapr"))
        .body("lastEvent.message", is("Hello, Dapr"));
  }

  @Test
  void dropsInvalidEvent() {
    given()
        .contentType("application/cloudevents+json")
        .body("not json")
        .when()
        .post(DaprEventResource.PATH)
        .then()
        .statusCode(200)
        .body("status", is("DROP"));
  }

  @Test
  void readinessDependsOnSidecar() {
    // Kafka の consumer(チャンネル loan-events)が無効なので、Kafka が無くても UP になる
    given()
        .when()
        .get("/q/health/ready")
        .then()
        .statusCode(200)
        .body("status", is("UP"))
        .body("checks.find { it.name == 'hello-store' }.data.type", is("DaprHelloStore"));
  }
}
