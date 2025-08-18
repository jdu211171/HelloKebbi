■ 新規タスク
・サブタスク
○ 進行中タスク
◑ 半分進行タスク
● レビュー中タスク
※ 開発ルールと注意点
✅ 完了タスク

- UI から字幕（テキストデルトラ/トランスクリプト表示）を非表示化：`activity_main.xml` / `activity_realtime.xml` の `conversationText` を非表示、`MainActivity` / `RealtimeActivity` のテキスト更新コードを削除

---

● アプリ凍結/フリーズの可能性がある箇所（Android 9 実機）
・UIスレッドでのブロッキング動作：`motionPlay(..., true)` をメインスレッドで実行している可能性
  - 対象: `MainActivity` の初期ウェルカム/接続/エラー時、`RealtimeActivity` の接続/エラー時
  - 対応: すべて `motionPlay(..., false)` に変更し、完了は `onCompleteOfMotionPlay` コールバックで扱う

● Java 9+ API 使用による互換性問題：`Map.of(...)` の実行時クラッシュ/ハング懸念
・対象: `RealtimeRobotHelper#initializeSessionConfig` の `sessionConfig.put("input_audio_transcription", Map.of("model", "whisper-1"));`
  - 対応: 互換性のある `HashMap` に置き換え（例: `Map<String, Object> m = new HashMap<>(); m.put("model", "whisper-1");`）
  - 備考: coreLibraryDesugaring 未導入のため Android 9 で `Map.of` は未サポートの可能性が高い

● メインスレッドの短時間スリープ：UI停止の原因になり得る
・対象: `RealtimeRobotHelper#stopVoiceInput` の `Thread.sleep(100)`（UIから直呼び出しされるケースあり）
  - 対応: `Handler.postDelayed(...)` など非ブロッキング手段へ変更

○ ロボットウィンドウ操作のブロッキング懸念
・対象: `hideWindow(true)`/`showWindow(true)` を UI スレッドから呼ぶ箇所
  - 対応: 必要に応じてワーカースレッド化、もしくはコールバックで制御し UI スレッドを占有しない

○ 音声入出力の互換性と初期化コスト
・対象: `AudioRecord/AudioTrack` の 24kHz 固定（端末差で初期化失敗/リソース負荷になり得る）
  - 対応: サポート有無を検証しフォールバックサンプルレートを用意、初期化は必要時に遅延実行

○ 高頻度 UI 更新によるカクつき
・対象: `runOnUiThread` でのテキスト差分更新（デルタごとに更新）
  - 対応: バッファリング/スロットリングで更新頻度を抑制

○ 依存関係/ビルド設定の整合性
・対象: Java 11 言語レベル使用中だが、Java 9+ ライブラリ API 利用が混在
  - 対応: Java 9+ ライブラリ API の使用禁止、または `coreLibraryDesugaring` の導入を検討

○ 初期化処理の重さによる初回操作時の体感フリーズ

✅ 対応済み（コード修正）
- `MainActivity`/`RealtimeActivity`: すべての `motionPlay(..., true)` を `false` に変更（非ブロッキング化）
- `RealtimeRobotHelper#initializeSessionConfig`: `Map.of` を `HashMap` 実装に置換（Android 9 互換）
- `RealtimeRobotHelper#stopVoiceInput`: `Thread.sleep(100)` を UI ブロックしない `executorService` 経由遅延送信に変更

✅ ビルド/デプロイ
- `./gradlew :app:assembleDebug` 成功
- `./deploy.sh` で実機へ `adb install -r` 成功（ログ閲覧はスキップ）

● レビュー中タスク（動作確認）
- 実機で以下のフローを確認：起動→「Connect」→（接続失敗可）→「Mic」→一度目のクリック後にフリーズしないこと
- OpenAI キー未設定時でも UI が固まらず、エラーメッセージ表示・操作継続できること
・対象: `onWikiServiceStart` 直後に重い処理（ロボット動作や各種初期化）を UI スレッドで実行
  - 対応: 初回ジェスチャは非ブロッキング実行＋バックグラウンド初期化へ分離
