package com.example.loan.status.dapr;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Map;

/** Dapr の state store に保存する 1 件。{@code etag} と {@code options} は省略できる。 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record StateItem(String key, Object value, String etag, Map<String, String> options) {

  /** 前回の値を無視して上書きする(last-write-wins)。 */
  public static StateItem of(String key, Object value) {
    return new StateItem(key, value, null, null);
  }

  /**
   * 読んだときから変わっていなければ書き込む(楽観的排他制御)。
   *
   * @param etag 読んだときの ETag。null のときは「まだ無い」ことを条件にする
   */
  public static StateItem ifUnchanged(String key, Object value, String etag) {
    return new StateItem(key, value, etag, Map.of("concurrency", "first-write"));
  }
}
