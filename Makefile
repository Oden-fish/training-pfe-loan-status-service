# 共通のターゲット(training-pfe-workshop の開発環境ガイド 3.4)。
# CI(GitHub Actions と Tekton)も、このターゲットを呼ぶだけにする。
SHELL := /bin/bash
.SHELLFLAGS := -eu -o pipefail -c
.DEFAULT_GOAL := help

APP_NAME := loan-status-service
MVNW := ./mvnw -B

# イメージの push 先(例: docker.io/<namespace>)。空のときは push せず、ローカルの Docker にだけ作る
REGISTRY ?=
IMAGE_TAG ?= sha-$(shell git rev-parse --short HEAD 2>/dev/null || echo dev)
# このコミットの時刻。イメージのラベルに入れる(DORA メトリクスの「変更のリードタイム」で、デプロイまでの時間を測るため。Ch9)
COMMITTED_AT := $(shell git log -1 --format=%cI 2>/dev/null)
# タグ v1.2.3 を付けたコミットでは 1.2.3。make release-image で、このコミットのイメージ(IMAGE_TAG)に追加するタグ
RELEASE_TAG := $(patsubst v%,%,$(shell git describe --tags --exact-match --match 'v[0-9]*.[0-9]*.[0-9]*' 2>/dev/null))
# crane(イメージにタグを追加する)。バージョンは training-pfe-workshop の versions.env に合わせる
CRANE_VERSION := v0.22.1
CRANE := $(CURDIR)/bin/crane-$(CRANE_VERSION)
IMAGE ?= $(if $(REGISTRY),$(REGISTRY)/)$(APP_NAME):$(IMAGE_TAG)

KAFKA_TOPIC := loan-application-events
COMPOSE := docker compose

##@ ビルドとテスト

.PHONY: help
help: ## ターゲットの一覧を表示する
	@awk 'BEGIN {FS = ":.*##"} /^[a-zA-Z0-9_-]+:.*##/ { printf "  \033[36m%-16s\033[0m %s\n", $$1, $$2 } /^##@/ { printf "\n%s\n", substr($$0, 5) }' $(MAKEFILE_LIST)

.PHONY: build
build: ## コンパイルとパッケージの作成(テストは実行しない)
	$(MVNW) package -DskipTests

.PHONY: test
test: ## 単体テスト(Dev Services が Valkey と Kafka のコンテナを起動する)
	$(MVNW) verify

.PHONY: lint
lint: ## フォーマットのチェック(Spotless)
	$(MVNW) spotless:check

.PHONY: fmt
fmt: ## フォーマットの自動修正(Spotless)
	$(MVNW) spotless:apply

.PHONY: run
run: ## アプリを dev mode で起動する(http://localhost:8082、ホットリロードあり)
	$(MVNW) quarkus:dev

.PHONY: image
image: ## コンテナイメージを作る(Jib)。REGISTRY を指定すると push する
	$(MVNW) package -DskipTests \
	  -Dquarkus.container-image.build=true \
	  -Dquarkus.container-image.image=$(IMAGE) \
	  '-Dquarkus.container-image.labels."platform.example.com/committed-at"=$(COMMITTED_AT)' \
	  -Dquarkus.container-image.push=$(if $(strip $(REGISTRY)),true,false)

##@ リリース

.PHONY: release-image
release-image: $(CRANE) ## このコミットのイメージ(sha-<短い SHA>)にバージョンのタグを追加する。作り直さない(タグ v1.2.3 のコミットで、REGISTRY を指定する)
	@test -n "$(REGISTRY)" || { echo "REGISTRY=<push 先>(例: docker.io/<namespace>)を指定してください" >&2; exit 1; }
	@test -n "$(RELEASE_TAG)" || { echo "タグ v<x.y.z> を付けたコミットで実行してください" >&2; exit 1; }
	$(CRANE) tag $(REGISTRY)/$(APP_NAME):$(IMAGE_TAG) $(RELEASE_TAG)

.PHONY: print-version
print-version: ## このコミットのイメージのタグを表示する(タグ v1.2.3 のコミットでは 1.2.3)。CI が環境の更新に使う
	@echo $(or $(RELEASE_TAG),$(IMAGE_TAG))

.PHONY: clean
clean: ## ビルドの成果物を消す
	$(MVNW) clean

##@ 依存サービス(compose.yaml)

.PHONY: deps-up
deps-up: ## 依存サービスを起動し、Kafka のトピックを作る
	$(COMPOSE) up -d --wait
	$(COMPOSE) exec kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 \
	  --create --if-not-exists --topic $(KAFKA_TOPIC) --partitions 1 --replication-factor 1

.PHONY: deps-down
deps-down: ## 依存サービスを停止し、データも消す
	$(COMPOSE) down -v

.PHONY: deps-ps
deps-ps: ## 依存サービスの状態を表示する
	$(COMPOSE) ps

.PHONY: deps-logs
deps-logs: ## 依存サービスのログを表示する(Ctrl+C で終了)
	$(COMPOSE) logs -f

.PHONY: valkey-cli
valkey-cli: ## Valkey に valkey-cli で接続する
	$(COMPOSE) exec valkey valkey-cli

.PHONY: kafka-consume
kafka-consume: ## Kafka のイベントを先頭から表示する(Ctrl+C で終了)
	$(COMPOSE) exec kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 \
	  --topic $(KAFKA_TOPIC) --from-beginning --formatter-property print.headers=true

.PHONY: kafka-publish
kafka-publish: ## Kafka にイベントを送る(例: make kafka-publish EVENT=dev/events/hello.txt)
	@test -n "$(EVENT)" || { echo "EVENT=<ファイル> を指定してください" >&2; exit 1; }
	$(COMPOSE) exec -T kafka /opt/kafka/bin/kafka-console-producer.sh --bootstrap-server localhost:9092 \
	  --topic $(KAFKA_TOPIC) --reader-property parse.headers=true < $(EVENT)

$(CRANE):
	mkdir -p $(dir $@)
	arch=$$(uname -m | sed -e 's/aarch64/arm64/'); \
	  curl -fsSL "https://github.com/google/go-containerregistry/releases/download/$(CRANE_VERSION)/go-containerregistry_$$(uname -s)_$$arch.tar.gz" \
	  | tar -xz -C $(dir $@) crane
	mv $(dir $@)crane $@
