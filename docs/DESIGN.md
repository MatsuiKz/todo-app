# todo-app 設計書

## 1. 概要

TODO を管理する REST API アプリケーション。Spring Boot による単一プロセスの
サーバーで、HTTP/JSON で CRUD 操作を提供する。UI は持たない API 単体の構成。

| 項目 | 内容 |
|------|------|
| アプリ名 | todo-app |
| グループ / アーティファクト | `com.example` / `todo-app` |
| バージョン | 0.0.1-SNAPSHOT |
| 言語 / ランタイム | Java 21 |
| フレームワーク | Spring Boot 3.5.5 |
| ビルド | Maven（Maven Wrapper 同梱） |
| DB | H2（インメモリ、PostgreSQL 互換モード） |
| 待ち受けポート | 8080（既定） |

### 依存関係

| 依存 | 用途 |
|------|------|
| `spring-boot-starter-web` | REST エンドポイント、組み込み Tomcat |
| `spring-boot-starter-data-jpa` | 永続化（Hibernate） |
| `spring-boot-starter-validation` | リクエストの入力検証（Jakarta Bean Validation） |
| `com.h2database:h2` | インメモリ DB（runtime スコープ） |
| `spring-boot-starter-test` | テスト（test スコープ） |

---

## 2. アーキテクチャ

### 2.1 レイヤ構成

```mermaid
flowchart TD
    C[HTTP クライアント]
    C -->|JSON| CTRL

    subgraph app["todo-app (Spring Boot)"]
        CTRL["web 層<br/>TodoController"]
        EH["web 層<br/>GlobalExceptionHandler"]
        DTO["dto<br/>CreateTodoRequest / UpdateTodoRequest"]
        REPO["repo 層<br/>TodoRepository (Spring Data JPA)"]
        DOM["domain 層<br/>Todo (JPA Entity)"]

        CTRL -.->|検証| DTO
        CTRL --> REPO
        CTRL -.->|例外| EH
        REPO --> DOM
    end

    REPO -->|JDBC| DB[(H2 インメモリ DB<br/>todos テーブル)]
```

サービス層を持たない 3 層構成。ビジネスロジックが単純な CRUD に留まるため、
コントローラがリポジトリを直接利用する。

### 2.2 パッケージ構成

```
com.example.todo
├── TodoAppApplication          # エントリポイント（@SpringBootApplication）
├── domain
│   └── Todo                    # JPA エンティティ
├── repo
│   └── TodoRepository          # Spring Data JPA リポジトリ
└── web
    ├── TodoController          # REST コントローラ
    ├── GlobalExceptionHandler  # 例外→HTTP ステータス変換
    └── dto
        ├── CreateTodoRequest   # POST 用リクエストボディ
        └── UpdateTodoRequest   # PATCH 用リクエストボディ
```

### 2.3 設計上の方針

- **リクエストとレスポンスの非対称性** — 入力は DTO で受け、出力はエンティティ
  `Todo` をそのまま返す。入力側だけ DTO を挟むことで、`id` / `createdAt` /
  `updatedAt` といったサーバー管理項目をクライアントから書き換えられないようにしている。
- **部分更新は PATCH** — `UpdateTodoRequest` の各フィールドは null 許容で、
  null のフィールドは更新対象外として扱う。
- **例外によるフロー制御** — 対象が存在しない場合はコントローラが
  `NoSuchElementException` を投げ、`GlobalExceptionHandler` が 404 に変換する。

---

## 3. ドメインモデル

### 3.1 Todo エンティティ

テーブル名 `todos`。

| フィールド | 型 (Java) | カラム制約 | 説明 |
|-----------|-----------|-----------|------|
| `id` | `Long` | PK, IDENTITY 採番 | 識別子 |
| `title` | `String` | NOT NULL, length 200 | タイトル |
| `description` | `String` | length 2000 | 詳細説明（任意） |
| `dueDate` | `LocalDate` | — | 期限日（任意） |
| `done` | `boolean` | NOT NULL, 既定値 `false` | 完了フラグ |
| `createdAt` | `OffsetDateTime` | NOT NULL, updatable=false | 作成日時（`@CreationTimestamp`） |
| `updatedAt` | `OffsetDateTime` | NOT NULL | 更新日時（`@UpdateTimestamp`） |

`createdAt` / `updatedAt` は Hibernate が自動設定するため setter を公開していない。

### 3.2 リポジトリ

`TodoRepository extends JpaRepository<Todo, Long>`

`JpaRepository` の標準メソッド（`findAll(Pageable)` / `findById` / `save` /
`existsById` / `deleteById`）に加え、以下を宣言。

| メソッド | 説明 |
|---------|------|
| `Page<Todo> findByDone(boolean done, Pageable pageable)` | 完了状態での絞り込み（ページング付き） |

---

## 4. API 仕様

ベースパス: `/api/todos`
Content-Type: `application/json`

### 4.1 エンドポイント一覧

| メソッド | パス | 説明 | 成功時ステータス |
|---------|------|------|----------------|
| GET | `/api/todos` | 一覧取得（ページング・ソート・絞り込み） | 200 |
| GET | `/api/todos/{id}` | 単件取得 | 200 |
| POST | `/api/todos` | 新規作成 | 200 |
| PATCH | `/api/todos/{id}` | 部分更新 | 200 |
| PATCH | `/api/todos/{id}/toggle` | 完了状態の反転 | 200 |
| DELETE | `/api/todos/{id}` | 削除 | 200（ボディなし） |

> 作成が 201 Created ではなく 200 OK、削除が 204 No Content ではなく 200 を
> 返す点は REST の慣例から外れる。→ [7. 既知の制約](#7-既知の制約と改善候補)

### 4.2 GET /api/todos

クエリパラメータ:

| 名前 | 型 | 既定値 | 説明 |
|------|-----|--------|------|
| `page` | int | `0` | ページ番号（0 始まり） |
| `size` | int | `10` | 1 ページあたりの件数。**上限 100**（超過分は 100 に切り詰め） |
| `sort` | String | `id,desc` | `プロパティ名,方向` 形式。方向は `asc` のみ昇順、それ以外は降順 |
| `done` | Boolean | なし | 指定時のみ完了状態で絞り込み |

レスポンスは Spring Data の `Page<Todo>` をシリアライズしたもの。

```json
{
  "content": [
    {
      "id": 1,
      "title": "docker test",
      "description": null,
      "dueDate": null,
      "done": false,
      "createdAt": "2026-08-20T02:08:18.330849Z",
      "updatedAt": "2026-08-20T02:08:18.330893Z"
    }
  ],
  "pageable": { "pageNumber": 0, "pageSize": 10, "offset": 0, "paged": true, "unpaged": false },
  "totalPages": 1,
  "totalElements": 1,
  "size": 10,
  "number": 0,
  "first": true,
  "last": true,
  "numberOfElements": 1,
  "empty": false
}
```

### 4.3 POST /api/todos

リクエストボディ（`CreateTodoRequest`）:

| フィールド | 型 | 必須 | 検証 |
|-----------|-----|------|------|
| `title` | String | ○ | `@NotBlank` `@Size(max=200)` |
| `description` | String | — | `@Size(max=2000)` |
| `dueDate` | LocalDate (`YYYY-MM-DD`) | — | — |

```bash
curl -X POST http://localhost:8080/api/todos \
  -H 'Content-Type: application/json' \
  -d '{"title":"買い物","description":"牛乳と卵","dueDate":"2026-08-25"}'
```

`done` は指定できず、常に `false` で作成される。

### 4.4 PATCH /api/todos/{id}

リクエストボディ（`UpdateTodoRequest`）。すべて任意で、**指定したフィールドのみ**更新される。

| フィールド | 型 | 検証 |
|-----------|-----|------|
| `title` | String | `@Size(max=200)` |
| `description` | String | `@Size(max=2000)` |
| `dueDate` | LocalDate | — |
| `done` | Boolean | — |

```bash
curl -X PATCH http://localhost:8080/api/todos/1 \
  -H 'Content-Type: application/json' \
  -d '{"done":true}'
```

null 判定で更新可否を決めているため、**フィールドを null にクリアする操作はできない**。

### 4.5 PATCH /api/todos/{id}/toggle

ボディ不要。`done` を現在値の反転にして保存する。

### 4.6 エラーレスポンス

`GlobalExceptionHandler` が以下の 3 種に変換する。

| 例外 | ステータス | ボディ |
|------|-----------|--------|
| `NoSuchElementException` | 404 | `{"error":"NOT_FOUND","message":"Todo 99 not found"}` |
| `MethodArgumentNotValidException` | 400 | `{"error":"VALIDATION_FAILED","details":{"title":"must not be blank"}}` |
| その他の `Exception` | 500 | `{"error":"INTERNAL_ERROR","message":"..."}` |

`details` はフィールド名をキー、違反メッセージを値とするマップ。

---

## 5. 処理フロー

### 5.1 作成

```mermaid
sequenceDiagram
    participant C as クライアント
    participant Ctrl as TodoController
    participant V as Bean Validation
    participant R as TodoRepository
    participant DB as H2

    C->>Ctrl: POST /api/todos {title, ...}
    Ctrl->>V: @Valid CreateTodoRequest
    alt 検証 NG
        V-->>Ctrl: MethodArgumentNotValidException
        Ctrl-->>C: 400 VALIDATION_FAILED
    else 検証 OK
        Ctrl->>Ctrl: DTO → Todo エンティティへ詰め替え
        Ctrl->>R: save(todo)
        R->>DB: INSERT（createdAt/updatedAt は Hibernate が付与）
        DB-->>R: 採番された id
        R-->>Ctrl: 永続化済み Todo
        Ctrl-->>C: 200 Todo（JSON）
    end
```

### 5.2 部分更新

```mermaid
sequenceDiagram
    participant C as クライアント
    participant Ctrl as TodoController
    participant R as TodoRepository
    participant DB as H2

    C->>Ctrl: PATCH /api/todos/{id}
    Ctrl->>R: findById(id)
    R->>DB: SELECT
    alt 該当なし
        R-->>Ctrl: Optional.empty
        Ctrl-->>C: 404 NOT_FOUND
    else 該当あり
        R-->>Ctrl: Todo
        Ctrl->>Ctrl: null でないフィールドだけ上書き
        Ctrl->>R: save(todo)
        R->>DB: UPDATE（updatedAt を更新）
        Ctrl-->>C: 200 Todo（JSON）
    end
```

---

## 6. 実行環境

### 6.1 データストア

`application.yml` で H2 のインメモリ DB を使用。

```
jdbc:h2:mem:todo;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false
```

- `MODE=PostgreSQL` — 将来 PostgreSQL へ移行する前提で方言を寄せている
- `DB_CLOSE_DELAY=-1` — 接続が切れても JVM 終了までデータを保持
- `ddl-auto: update` — エンティティ定義からスキーマを自動生成

**インメモリのためプロセス終了でデータは失われる。**

H2 コンソールを `/h2-console` で有効化している（`web-allow-others: true`）。

### 6.2 コンテナでの実行

このリポジトリは Docker コンテナ内で開発する。詳細はリポジトリルートの
`CLAUDE.md` を参照。

```bash
cd ubuntu-dev
docker compose up -d
docker compose exec -w /src/todo-app ubuntu-dev ./mvnw spring-boot:run
```

| コマンド | 用途 |
|---------|------|
| `./mvnw package` | ビルド（実行可能 JAR を `target/` に出力） |
| `./mvnw test` | テスト実行 |
| `./mvnw spring-boot:run` | 開発起動 |

ホストからは `http://localhost:8080` でアクセスできる（compose でポート公開済み）。

### 6.3 テスト

現状は `TodoAppApplicationTests#contextLoads` のみ。Spring コンテキストが
起動することだけを確認しており、API の振る舞いは検証していない。

---

## 7. 既知の制約と改善候補

設計書作成時点でコードから読み取れる制約を記録する。いずれも現時点では
未対応で、対応要否は判断されていない。

| # | 内容 | 影響 |
|---|------|------|
| 1 | データがインメモリで永続化されない | 再起動で全件消失 |
| 2 | POST が 201 ではなく 200、DELETE が 204 ではなく 200 を返す | REST 慣例との差異。`Location` ヘッダも返さない |
| 3 | `sort` に存在しないプロパティ名を渡すと `PropertyReferenceException` が発生し 500 になる | 本来はクライアント起因なので 400 が妥当 |
| 4 | PATCH でフィールドを null にクリアできない | 一度設定した `dueDate` / `description` を消せない |
| 5 | レスポンスにエンティティを直接返している | スキーマ変更が API 仕様に直結する |
| 6 | 500 のレスポンスに例外メッセージをそのまま含める | 内部情報が外部に漏れうる |
| 7 | H2 コンソールが `web-allow-others: true` で有効 | 開発用途向けの設定。外部公開環境では無効化が必要 |
| 8 | 認証・認可、CORS 設定がない | 誰でも全件を操作できる |
| 9 | テストがコンテキスト起動のみ | 回帰検知ができない |
| 10 | `application.properties` と `application.yml` が併存 | 設定の所在が分かれている |
