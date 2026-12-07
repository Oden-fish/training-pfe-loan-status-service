package com.example.loan.status.hello;

import io.smallrye.common.annotation.Blocking;
import io.smallrye.reactive.messaging.kafka.api.IncomingKafkaRecordMetadata;
import jakarta.enterprise.context.ApplicationScoped;
import java.nio.charset.StandardCharsets;
import org.eclipse.microprofile.reactive.messaging.Incoming;
import org.jboss.logging.Logger;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Hello World のイベントを Kafka から受け取り、Valkey に保存する。
 *
 * <p>形式は CloudEvents の Kafka 用の binary モード。種類と ID は、{@code ce_type} と {@code ce_id} のヘッダーに入っている。
 */
@ApplicationScoped
public class HelloEventConsumer {

  static final String EVENT_TYPE = "loan.hello.v1";

  private static final Logger LOG = Logger.getLogger(HelloEventConsumer.class);

  private final LastEventStore store;
  private final ObjectMapper objectMapper;

  public HelloEventConsumer(LastEventStore store, ObjectMapper objectMapper) {
    this.store = store;
    this.objectMapper = objectMapper;
  }

  @Incoming("loan-events")
  @Blocking
  public void consume(String data, IncomingKafkaRecordMetadata<String, String> metadata) {
    if (!EVENT_TYPE.equals(header(metadata, "ce_type"))) {
      return; // ほかの種類のイベントは扱わない
    }
    String id = header(metadata, "ce_id");
    try {
      String message = objectMapper.readTree(data).path("message").asString();
      store.save(new LastEvent(id, message));
      LOG.infof("イベントを受け取りました: id=%s", id);
    } catch (JacksonException e) {
      // 読めないイベントで受信が止まらないように、記録だけして次に進む
      LOG.warnf("イベントのデータを読めませんでした: id=%s", id);
    }
  }

  private static String header(IncomingKafkaRecordMetadata<String, String> metadata, String name) {
    var header = metadata.getHeaders().lastHeader(name);
    return header == null ? null : new String(header.value(), StandardCharsets.UTF_8);
  }
}
