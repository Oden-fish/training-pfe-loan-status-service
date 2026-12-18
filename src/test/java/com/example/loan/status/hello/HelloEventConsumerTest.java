package com.example.loan.status.hello;

import static io.restassured.RestAssured.given;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.CoreMatchers.is;

import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.kafka.InjectKafkaCompanion;
import io.quarkus.test.kafka.KafkaCompanionResource;
import io.smallrye.reactive.messaging.kafka.companion.KafkaCompanion;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.Test;

/** Kafka に送ったイベントが、Valkey を経由して API の応答に出ることを確認する。 */
@QuarkusTest
@QuarkusTestResource(value = KafkaCompanionResource.class, restrictToAnnotatedClass = true)
class HelloEventConsumerTest {

  @InjectKafkaCompanion KafkaCompanion kafka;

  @ConfigProperty(name = "loan.events.topic")
  String topic;

  @Test
  void showsLastEvent() {
    send("loan.hello.v1", "evt-1", "{\"message\":\"Hello, Kafka\"}");
    // 読めないイベントと、ほかの種類のイベントは無視する。その後のイベントも受け取れる
    send("loan.hello.v1", "evt-broken", "not json");
    send("loan.other.v1", "evt-other", "{\"message\":\"ignored\"}");
    awaitLastEvent("evt-1", "Hello, Kafka");

    send("loan.hello.v1", "evt-2", "{\"message\":\"Hello again\"}");
    awaitLastEvent("evt-2", "Hello again");
  }

  private void send(String type, String id, String data) {
    var record = new ProducerRecord<String, String>(topic, data);
    record.headers().add("ce_specversion", "1.0".getBytes(StandardCharsets.UTF_8));
    record.headers().add("ce_type", type.getBytes(StandardCharsets.UTF_8));
    record.headers().add("ce_source", "/test".getBytes(StandardCharsets.UTF_8));
    record.headers().add("ce_id", id.getBytes(StandardCharsets.UTF_8));
    record.headers().add("content-type", "application/json".getBytes(StandardCharsets.UTF_8));
    kafka.produceStrings().fromRecords(record).awaitCompletion();
  }

  private static void awaitLastEvent(String id, String message) {
    await()
        .atMost(Duration.ofSeconds(30))
        .untilAsserted(() ->
            given()
                .when()
                .get("/hello")
                .then()
                .statusCode(200)
                .body("lastEvent.id", is(id))
                .body("lastEvent.message", is(message)));
  }
}
