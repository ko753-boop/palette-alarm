# Palette Alarm（パレットアラーム）

オフラインコア・非・常駐型のカスタムアラーム＆タイマーアプリ（Kotlin + Jetpack Compose / Material 3）です。  
**Galaxy 標準時計アプリ (One UI)** を忠実に模倣したアラーム・タイマー設定UIをベースに、ローカル画像からアプリ全体のデザインシステムを自動生成する「動的着せ替えエンジン」、電車内などでの誤爆を防ぐ「鳴動条件フィルタ」、**Spotify 曲・プレイリストのアラーム再生（＋自動ローカルフォールバック）**、および **radiko 外部アプリ起動導線** を備えています。

## 主な特徴

- **オフラインコア＆非・常駐設計**: 誤爆防止の端末状態判定・画像パレット解析・日本の祝日計算・履歴保存はすべてローカル完結。24時間常駐サービスを使わず `AlarmManager` (`setAlarmClock` / `setExactAndAllowWhileIdle`) で設定時刻に1回だけ起動します。
- **Galaxy One UI 風3エリアUI**:
  - 上部: 立体感あるドラムロール型ホイールピッカー（アラーム「時:分」2列 / タイマー「時:分:秒」3列）
  - 中央: 角丸カード内に日付ヘッダー＋カレンダー、曜日選択バー（日=赤系/土=青系）、日本の祝日除外、下線アラーム名、サウンド（ローカル音声 / Spotify）、バイブ、スヌーズ、グループ管理、停止後 radiko 起動トグル、縦長スマホ型背景プレビュー、鳴動条件
  - 下部: 固定フローティングピルバー（`キャンセル | 保存`）
- **動的着せ替えエンジン**: AndroidX Palette API＋平均輝度コントラスト自動調整、複数画像取り込み、指ドラッグ＆ズーム簡易トリミング（背景/ヘッダー/アイコン用）、時計スタイル・装飾枠切替、軽量Canvas視覚演出（光粒・グラデーション揺らぎ・鳴動波紋）、名前付きプリセット保存
- **誤爆防止＆音声カスタム**: 充電種別(AC/USB/ワイヤレス)・Wi-Fi・自宅Wi-Fi(SSID、位置情報未許可時はWi-Fi有無へフォールバック)・画面消灯・単発センサー(静止/暗所)の AND/OR 判定、不一致時スキップ/バイブのみ、Bluetoothイヤホン音量制限/バイブのみ、複数ローカル音声の固定/ランダム再生、スヌーズ回数別テーマ・音声スロット、一言メッセージ付きスキップ履歴
- **Spotify アラーム再生**: アラームごとに Spotify の曲・アルバム・プレイリストの共有 URL / URI を設定可能。誤爆防止条件をクリアした場合のみ Spotify App Remote SDK で再生を試行し、オフライン・未インストール・認証エラー・5秒タイムアウト時は自動的にフォールバック用ローカル音声（または標準アラーム音）へ切り替えて確実に鳴らします。
- **radiko 外部アプリ起動（組み込みなし）**: ホーム画面のクイックボタン、アラーム鳴動画面の「radikoを開く」ボタン、および「停止後に radiko を起動」トグルから、公式アプリ（`jp.radiko.Player`）を Intent 起動します。未インストール時はクラッシュせず Toast で案内します。

---

## 1. `INTERNET` 権限を追加した理由

`app/src/main/AndroidManifest.xml` には外部連携用として `android.permission.INTERNET` を宣言しています。

- **利用範囲**: Spotify App Remote SDK による認証・再生連携（外部連携時）のみに使用します。
- **オフライン維持**: 誤爆防止の条件判定（充電・Wi-Fi・SSID・画面消灯・単発センサー）、画像からのカラーパレット解析・着せ替え生成、日本の祝日計算、DataStore 保存、スキップ履歴はすべて**オフラインのまま**動作し、独自のバックエンド通信やトラッキングは一切行いません。
- Android 11 以降のパッケージ可視性対応として `<queries>` に `com.spotify.music` と `jp.radiko.Player` を宣言しています。

---

## 2. Spotify App Remote SDK (AAR) の入手・配置先

本リポジトリは Spotify App Remote SDK の AAR ファイルを含まない状態でもコンパイルエラーにならず動作します（SDK 呼び出しを `SpotifyRemoteBridge` インターフェース＋リフレクションで分離しています）。

- **AAR 配置＆Client ID 設定済みの場合**: Spotify App Remote SDK で直接再生を開始します。オフライン・未認証・5 秒タイムアウト時は先に Spotify 接続を停止・切断してからローカル音声へ排他切替します。
- **AAR 未配置 / Client ID 未設定の場合**: Spotify 公式アプリの Intent 起動に成功した時点で Spotify へ引き継ぎ、**二重再生を防ぐためローカル音声は鳴らしません**（未インストール・オフライン・起動失敗時のみローカル音声へフォールバックします）。また、鳴動画面から手動で Spotify を停止してローカル音声へ切り替えることもできます。

Spotify 公式アプリをバックグラウンド／全画面アラームから直接再生・一時停止制御するには、以下の手順で AAR を配置してビルドしてください。

1. Spotify 公式 GitHub リポジトリ [spotify/android-sdk Releases](https://github.com/spotify/android-sdk/releases) から `spotify-app-remote-release-x.y.z.aar` をダウンロードします。
2. ダウンロードした AAR ファイルを本プロジェクトの **`app/libs/`** ディレクトリへ配置します。
   ```text
   palette-alarm/
   └── app/
       └── libs/
           └── spotify-app-remote-release-0.8.0-appremote_v2.1.0-auth.aar
   ```
3. `app/build.gradle.kts` にはあらかじめ `implementation(fileTree(mapOf("dir" to "libs", "include" to listOf("*.aar", "*.jar"))))` および依存ライブラリ `com.google.code.gson:gson` が設定済みのため、そのまま再ビルド（`gradle assembleDebug` または Android Studio で Build）すると自動的に SDK が有効化されます。

---

## 3. Spotify Developer Dashboard での登録手順

Spotify App Remote SDK で認証・再生を行うには、Spotify Developer Dashboard でアプリ情報を登録し、Client ID と Redirect URI を本アプリへ設定します。

### 手順 A: アプリ登録（Spotify Developer Dashboard）
1. [Spotify Developer Dashboard](https://developer.spotify.com/dashboard) にログインし、**Create app** をクリックします。
2. 任意の App name / Description を入力します。
3. **Redirect URIs** に以下を登録します（デフォルト値。変更する場合はアプリ側も合わせて変更してください）:
   ```text
   palettealarm://callback
   ```
4. **Which API/SDKs are you planning to use?** で **Android** にチェックを入れます。
5. Android パッケージ名と SHA-1 フィンガープリントを登録します:
   - **Package name**: `com.palettealarm.app`
   - **SHA1 fingerprint**: 下記の手順 B で取得した 40 桁の SHA-1 文字列（コロン区切り）

### 手順 B: SHA-1 フィンガープリントの取得方法
デバッグビルド用キーストア（`~/.android/debug.keystore`）の SHA-1 は、以下のいずれかのコマンドで取得できます。

**方法 1: `keytool` コマンド**
```bash
keytool -list -v \
  -keystore ~/.android/debug.keystore \
  -alias androiddebugkey \
  -storepass android \
  -keypass android
```
出力される `SHA1: XX:XX:XX:...` の値を Spotify Developer Dashboard に登録してください。

**方法 2: Gradle タスク (`signingReport`)**
```bash
gradle signingReport
```
`Variant: debug` 配下の `SHA1:` の値を使用します（リリース署名ビルドを使う場合はリリース用キーストアの SHA-1 もあわせて追加登録してください）。

### 手順 C: Client ID / Redirect URI の設定方法（2通り）
1. **アプリ内「設定（権限・外部連携・動作チェック）」画面から入力（推奨）**:
   - **Spotify Client ID** と **Spotify Redirect URI**（既定: `palettealarm://callback`）を入力して「Spotify連携設定を保存」をタップします。
2. **`local.properties` に記述してビルド時に `BuildConfig` へ埋め込む方法**（Git 管理外のため安全）:
   プロジェクトルートの `local.properties` に以下を追記します:
   ```properties
   SPOTIFY_CLIENT_ID=あなたのClientID
   SPOTIFY_REDIRECT_URI=palettealarm://callback
   ```
   ※ アプリ内設定と `local.properties` の両方に値がある場合は、アプリ内設定が優先されます。

---

## 実機（Galaxy 等）でビルド・テストする際の注意点

1. **ビルド環境**: Android Studio (Ladybug 2024.2 以降 / JDK 17+) または `gradle assembleDebug` でビルドできます（`minSdk 29` / `targetSdk 35`）。
2. **Android 12〜14+ の必須権限**: アプリ内の「設定」タブから以下を順に許可してください。
   - 正確なアラーム (`SCHEDULE_EXACT_ALARM`)
   - 通知 (`POST_NOTIFICATIONS` / Android 13+)
   - 全画面インテント (`USE_FULL_SCREEN_INTENT` / Android 14+ — ロック画面上の全画面鳴動に必須)
3. **Galaxy / One UI 特有のバッテリー制限対策**:
   - アプリ内「最適化を除外」を実行し、さらに **アプリ情報 > バッテリー >「制限なし」** を選択してください。
   - **設定 > デバイスケア > バッテリー > バックグラウンドでの使用を制限 >「スリープ状態にしないアプリ」** へ本アプリを追加すると、長期間操作していなくても `AlarmManager` 起動が抑制されません。
4. **自宅 Wi-Fi (SSID) 判定のテスト**:
   - Android 10 以降で SSID を読み取るには、位置情報権限 (`ACCESS_FINE_LOCATION`) に加えて **端末本体の位置情報(GPS)スイッチが ON** である必要があります。未許可の場合は自動的に「Wi-Fi 接続有無のみ」の判定へフォールバックします。
5. **Spotify アラームのテスト**:
   - アラーム設定 > サウンド >「Spotify」を選択し、曲またはプレイリストの共有 URL を貼り付けてフォールバック音声も設定します。
   - 機内モード（オフライン）や未認証状態でも、5 秒以内にフォールバック音声へ自動切替されて確実に鳴動することを確認できます。
