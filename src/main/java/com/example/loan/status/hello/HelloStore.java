package com.example.loan.status.hello;

import java.util.Optional;

/**
 * Hello World のデータ(呼ばれた回数と、最後に受け取ったイベント)の保存先。
 *
 * <p>保存先は 2 通りあり、設定 {@code loan.dapr.enabled} で切り替える。
 *
 * <ul>
 *   <li>false(既定): Valkey に直接保存する({@link RedisHelloStore})
 *   <li>true(プロファイル {@code dapr}): Dapr の状態管理(state store)に保存する({@link DaprHelloStore}。Ch7)
 * </ul>
 */
public interface HelloStore {

  /** 呼ばれた回数を 1 増やし、増やした後の値を返す。 */
  long incrementCount();

  void saveLastEvent(LastEvent event);

  Optional<LastEvent> findLastEvent();

  /** 保存先を使えるか(readiness のチェックに使う)。 */
  boolean isAvailable();
}
