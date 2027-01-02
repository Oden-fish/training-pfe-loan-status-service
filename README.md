# training-pfe-loan-status-service

与信審査アプリ: 審査状況の照会 (Quarkus)

> **現在は Hello World の段階です。** 開発環境が動くことと、依存サービスに接続できることを確かめるための最小限のコードだけが入っています。審査状況の照会は、これから実装します。

| 項目 | 内容 |
|---|---|
| 言語 | Java 25、Quarkus 4.0(ビルドは Maven Wrapper の `./mvnw`) |
| アプリのポート | 8082 |
| 依存サービス | Valkey(Redis 互換。読み取りモデルの保存先)、Kafka(イベントの受信) |
| Dapr(Ch7) | プロファイル `dapr` で、Valkey と Kafka に直接ではなく、Dapr の状態管理と pub/sub を使う。Dapr の SDK は使わず、サイドカーの HTTP API を REST Client で呼ぶ。購読は Dapr の Subscription リソースで宣言する |
| カタログ(Backstage) | `catalog-info.yaml`(サービスと API の情報)と `api/openapi.yaml`(API の定義)。API を変えるときは、一緒に変える |

## 開発環境

標準の開発環境は「Windows の VS Code から Remote-SSH で RHEL 10 のサーバーにつなぎ、その上で Dev Container を動かす」構成です。PC とサーバーの準備は、`training-pfe-workshop` リポジトリの開発環境ガイド(`docs/dev-environment/`)の 1章と 2章を参照してください。この README では、このリポジトリに固有の手順を説明します。

### 1. クローンして Dev Container で開く

サーバーの上でクローンします(`GH_OWNER` は開発環境ガイドの 3.1 で設定した Owner)。

```bash
cd ~/work
gh repo clone "$GH_OWNER/training-pfe-loan-status-service"
```

1. VS Code で **File → Open Folder...** を選び、`~/work/training-pfe-loan-status-service` を開きます。
2. 通知の **Reopen in Container** をクリックします(またはコマンドパレットから **Dev Containers: Reopen in Container**)。
3. 初回はイメージの取得、ツールのインストール、`.devcontainer/post-create.sh`(kind のインストールなど)の実行で数分かかります。

VS Code のターミナル(コンテナの中)で、ツールが使えることを確認します。

```bash
java -version            # 25
docker version           # Client と Server の両方が表示される(サーバーの Docker Engine を使っている)
docker compose version
kubectl version --client
helm version
kind version
gh auth status           # サーバーでのログインが引き継がれている
```

### 2. ビルドと単体テスト

```bash
make help    # ターゲットの一覧
make build   # コンパイルとパッケージの作成(target/quarkus-app/)
make test    # 単体テスト(Dev Services が Valkey と Kafka のコンテナを起動する)
make lint    # フォーマットのチェック(Spotless)。指摘があれば make fmt で直す
```

初回の `make build` は、Maven 本体と依存ライブラリをダウンロードするので時間がかかります。ダウンロードしたものは Docker の volume(`pfe-m2-cache`。Java のリポジトリで共通)に保存されるので、コンテナを作り直しても再取得しません。

`make test` のテストは `@QuarkusTest` でアプリを起動します。テストでは Valkey と Kafka の接続先を設定していないので、Quarkus の **Dev Services** が Testcontainers を使って、それぞれのコンテナ(`valkey/valkey:9.2.1`、`apache/kafka:4.3.2`)を自動で起動します。テストの実行中に別のターミナルで `docker ps` を実行すると、これらと `testcontainers/ryuk` のコンテナが見えます。

| テスト | 内容 |
|---|---|
| `HelloResourceTest` | API の応答とヘルスチェック |
| `HelloEventConsumerTest` | Kafka に送ったイベントが Valkey に保存され、API の応答に出ること。読めないイベントがあっても受信が止まらないこと |
| `DaprModeTest` | プロファイル `dapr`。Valkey と Kafka は使わず(Dev Services も起動しない)、Dapr のサイドカーの模擬(`FakeDaprSidecar`。メモリ上の state store)を呼ぶ。ETag による回数の更新(競合したときのやり直しを含む)、Dapr から届くイベントの保存、readiness。Docker が無くても動く |

テストのアプリは空いているポートで起動します(`quarkus.http.test-port=0`)。Dev Container はサーバーとネットワークを共有しているので、ほかのリポジトリのアプリ(8081 など)を起動したままでもテストできます。

### 3. ローカルで起動して API を呼ぶ

依存サービスを起動してから、アプリを dev mode で起動します。

```bash
make deps-up   # Valkey と Kafka を起動し、Kafka のトピック loan-application-events を作る
make deps-ps   # 2 つとも (healthy) になっていることを確認する
make run       # http://localhost:8082 で起動する(ソースを保存すると自動で反映される)
```

dev mode では Dev Services を無効にしているので、`make deps-up` で起動した Valkey と Kafka に接続します。dev mode は `q` で終了します。

別のターミナルで API を呼びます。VS Code で `api/hello.http` を開き、**Send Request** をクリックしても同じです。

```bash
curl -s http://localhost:8082/hello
# {"service":"loan-status-service","message":"Hello, World","count":1,"lastEvent":null}
curl -s http://localhost:8082/hello
# count が 2 になる(呼んだ回数を Valkey に保存している)

curl -s http://localhost:8082/q/health
# "status": "UP"。checks に保存先(hello-store。type は RedisHelloStore)と Kafka への接続のチェックが含まれる
```

Kafka にイベントを送り、アプリが受け取ることを確認します。

```bash
make kafka-publish EVENT=dev/events/hello.txt   # アプリのログに「イベントを受け取りました: id=hello-0001」と出る
curl -s http://localhost:8082/hello
# lastEvent が {"id":"hello-0001","message":"Hello, World"} になる
```

どちらの値も Valkey に保存されています。

```bash
make valkey-cli
```

```
GET hello:count
GET hello:last-event
exit
```

終わったら停止します。依存サービスのデータは消えます。

```bash
make deps-down
```

### 4. コンテナイメージを作る

```bash
make image                      # Jib でイメージを作り、サーバーの Docker に入れる(push しない)
docker images loan-status-service
```

タグは `sha-<コミットの短い SHA>` です。作ったイメージは次のように起動できます(`make deps-up` で依存サービスを起動しておく)。

```bash
docker run --rm --network=host loan-status-service:sha-<SHA>
```

`REGISTRY` を指定すると、そのレジストリに push します(例: `make image REGISTRY=docker.io/<namespace>`)。事前に `docker login` が必要です。勉強会では CI が push するので、手元で push する必要はありません。

イメージには、コミットの時刻のラベル(`platform.example.com/committed-at`)を付けます。コミットから環境に出るまでの時間(DORA メトリクスの「変更のリードタイム」。Ch9)を測るためです。

### PC のブラウザで開く

Dev Container の中で起動したアプリ(8082)は、VS Code が PC に転送します。**PORTS** ビューで転送先のアドレスを確認し、ブラウザで開いてください。dev mode では Dev UI(`http://localhost:8082/q/dev-ui`)も使えます。

## make のターゲット

| ターゲット | 内容 |
|---|---|
| `make help` | ターゲットの一覧を表示する |
| `make build` | コンパイルとパッケージの作成(`./mvnw package -DskipTests`) |
| `make test` | 単体テスト(`./mvnw verify`) |
| `make lint` / `make fmt` | フォーマットのチェックと自動修正(Spotless、google-java-format) |
| `make run` | アプリを dev mode で起動する(`./mvnw quarkus:dev`) |
| `make image` | コンテナイメージを作る(Quarkus の container-image-jib)。`REGISTRY` を指定すると push する |
| `make scan` | イメージの脆弱性を調べる(Trivy)。直し方のある CRITICAL があれば失敗する。基準は `SCAN_SEVERITY` で変えられる(例: `SCAN_SEVERITY=HIGH,CRITICAL`) |
| `make sbom` / `make sign` | SBOM(イメージに入っている部品の一覧)を `bin/sbom.cdx.json` に作る(Syft)/ push したイメージに署名し、SBOM を付ける(cosign)。どちらも `training-pfe-workshop` の `docs/extra/03-supply-chain.md` |
| `make sonar` | ソースコードを SonarQube で解析する。`SONAR_HOST_URL` と `SONAR_TOKEN` を環境変数で渡す(`training-pfe-workshop` の `docs/extra/04-sonarqube.md`) |
| `make release-image` / `make print-version` | タグ `v1.2.3` のコミットで、このコミットのイメージ(`sha-<短い SHA>`)に `1.2.3` のタグを追加する(作り直さない)/ このコミットのイメージのタグを表示する。どちらも CI が使う(`training-pfe-workshop` の Ch4-4) |
| `make clean` | ビルドの成果物を消す |
| `make deps-up` / `make deps-down` | 依存サービス(`compose.yaml`)の起動と停止 |
| `make deps-ps` / `make deps-logs` | 依存サービスの状態とログ |
| `make valkey-cli` | Valkey に接続する |
| `make kafka-consume` / `make kafka-publish EVENT=<ファイル>` | Kafka のイベントの表示と送信 |

`make conformance`(API の conformance テスト)は、OpenAPI の定義を作るときに追加します。

## ディレクトリ構成

```
.devcontainer/          Dev Container の定義と、初回に実行するスクリプト
.mvn/wrapper/           Maven Wrapper の設定(使う Maven のバージョン)
api/                    動作確認用の .http ファイル(今後 OpenAPI の定義も置く)
dev/events/             Kafka に送るサンプルのイベント
src/main/java/          アプリのコード(.../dapr/ は Dapr のサイドカーの HTTP API の REST Client)
src/main/resources/     設定(application.properties)
src/test/java/          テスト
compose.yaml            ローカルの依存サービス
Makefile                共通のターゲット(CI も同じターゲットを呼ぶ)
```

## 設定

既定値は、ローカルの依存サービス(`compose.yaml`)の接続情報です。クラスター上では環境変数で上書きします。

| 設定 | 既定値 | 上書きする環境変数 |
|---|---|---|
| Valkey の接続先 | `redis://localhost:6379`(テストのときは Dev Services が起動したコンテナ) | `QUARKUS_REDIS_HOSTS` |
| Kafka の接続先 | `localhost:9092`(テストのときは Dev Services が起動したコンテナ) | `KAFKA_BOOTSTRAP_SERVERS` |
| イベントを受け取るトピック | `loan-application-events` | `LOAN_EVENTS_TOPIC` |
| ポート | `8082` | `QUARKUS_HTTP_PORT` |
| 保存先とイベントの受け取り方 | Valkey と Kafka に直接。プロファイル `dapr` では Dapr の状態管理と pub/sub | `QUARKUS_PROFILE=prod,dapr` |
| Dapr の state store(Component)の名前 | `loan-statestore` | `LOAN_DAPR_STATE_STORE` |
| Dapr のサイドカーの HTTP API | `http://localhost:3500`(Dapr が渡す `DAPR_HTTP_PORT` を使う) | `QUARKUS_REST_CLIENT_DAPR_URL` |

プロファイル `dapr` では、Kafka のチャンネル `loan-events` を無効にし、Dapr の Subscription(`training-pfe-helm-loan-screening-application` の chart にある)が `POST /dapr/events/hello` にイベントを届けます。呼ばれた回数は、Dapr の state store に INCR が無いので、ETag を使って「読む → 1 足す → 変わっていなければ書く」で増やします。Dapr のサイドカーと一緒に動かすためのものなので、ローカルでは使わず、KinD で確かめます(`training-pfe-workshop` の Ch7-1)。

## バージョン

ツールとイメージのバージョンは `training-pfe-workshop` の `versions.env` に合わせています。変えるときは、次のファイルをそろえて更新してください。

| 対象 | ファイル |
|---|---|
| Quarkus | `pom.xml` |
| Maven | `.mvn/wrapper/maven-wrapper.properties` |
| JDK、kubectl、Helm、GitHub CLI | `.devcontainer/devcontainer.json` |
| kind | `.devcontainer/post-create.sh` |
| Valkey、Kafka | `compose.yaml`、`src/main/resources/application.properties`(Dev Services) |

## トラブルシューティング

| 症状 | 原因と対処 |
|---|---|
| `make test` が `Could not find a valid Docker environment` で失敗する | コンテナの中で `docker ps` が動くか確認する。動かない場合は、サーバーのユーザーが `docker` グループに入っているか確認する(開発環境ガイド 2.4) |
| `make run` の後、`/hello` が Valkey に接続できないエラーになる | 依存サービスが起動していない。`make deps-up` を実行する |
| `make run` で `Port(s) already bound: 8082` や 5005 が使用中 | 同じポートを使うアプリがすでに動いている。`ss -ltnp` で確認する(5005 は dev mode のデバッグ用) |
| `make deps-up` で `port is already allocated` | 別のリポジトリの依存サービスが動いている。そのリポジトリで `make deps-down` を実行する |
