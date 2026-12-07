package com.example.loan.status.hello;

import static io.restassured.RestAssured.given;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.CoreMatchers.is;

import io.quarkus.test.junit.QuarkusTest;
import java.time.Duration;
import org.junit.jupiter.api.Test;

/** アプリを起動するテスト。Quarkus の Dev Services(内部で Testcontainers を使う)が Valkey と Kafka のコンテナを起動する。 */
@QuarkusTest
class HelloResourceTest {

  @Test
  void returnsGreetingAndCountsCalls() {
    int first =
        given()
            .when()
            .get("/hello")
            .then()
            .statusCode(200)
            .body("service", is("loan-status-service"))
            .body("message", is("Hello, World"))
            .extract()
            .path("count");

    given().when().get("/hello").then().statusCode(200).body("count", is(first + 1));
  }

  @Test
  void healthIsUp() {
    // Kafka の consumer がつながるまで DOWN になることがあるので、UP になるまで待つ
    await()
        .atMost(Duration.ofSeconds(30))
        .untilAsserted(
            () -> given().when().get("/q/health").then().statusCode(200).body("status", is("UP")));
  }
}
