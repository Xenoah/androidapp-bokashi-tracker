# 継続作業メモ

着手は2026-12-08 15:25 UTC。8時間の目安は同日23:25 UTC。

## 配布先

指定は `Xenoah/androidapp-bokashi-tracker`。GitHubのコネクタとCLIのログイン名は所有者と一致した。照会は404で、`gh repo create Xenoah/androidapp-bokashi-tracker --private` はGitHubの `Resource not accessible by integration (createRepository)` で拒否された。16:00 UTC時点の `git ls-remote origin HEAD` もRepository not found。ローカルタグはGitHub Releaseとは別。公開範囲はprivateを維持する。

## 検証と配布候補

- 写真版v0.1.0のローカルタグは `72d0dc7`。JVM 4件＋Android 11 x86_64・機内モードで端末試験1件。署名済みAPKをGUIで操作して素材選択・手動範囲・PNG出力を確認。実画面3枚はそのタグの `docs/screenshots/` にある。
- 署名済み候補と結果は作業環境 `/workspace/artifacts/v*/` に保管する。v0.1.0のSHA-256は `f60f1664dcf20b9c4c155dcad007fce505e44525d34c13ad901b2f16b3b0a327`。同版の配布署名証明書SHA-256は `0fef58033a9a042c89e5437082273a5648b76455936630fba5f463fee54aab79`。
- v0.2.0のソース `bab1ea2` に顔・人物モデル同梱。v0.3.0のソース `75b3623` に動画解析・任意物追跡・修正・MP4書き出し。各版の端末試験は成果物フォルダの最新ログで確認する。
- 追跡修正後のJVM試験は9件合格。生成カメラ動画36フレームをホストで展開しKotlinの追跡器に渡したとき、正解枠とのIoUは最小0.8937、平均0.9146。一般動画での測定ではない。
- API 30と35のx86_64エミュレータはソフトウェアCPU。API 30は `-cores 1` と480×854でシステム再起動後の試験が通った。API 35はAOSP ATD。両端末を使う場合は必ずADBのシリアルを指定する。物理端末での速度は未計測。

## 作業環境での再開

```sh
cd /workspace/androidapp-bokashi-tracker
source /workspace/toolchain/env.sh
git status --short
git log -5 --oneline
adb devices -l
gradle -PtargetAbi=x86_64 testDebugUnitTest assembleDebug assembleDebugAndroidTest
ANDROID_SERIAL=emulator-5554 gradle -PtargetAbi=x86_64 connectedDebugAndroidTest
```

Android 11のエミュレータ起動設定は `/workspace/toolchain/avd/Bokashi30.avd/config.ini`。API 35のシリアルは `emulator-5560`。同一エミュレータ上でのインストール・試験・UI操作は重ねない。実行中の端末試験は `adb shell dumpsys activity instrumentation` と成果物フォルダのログで確認できる。

本番署名はGit管理外。現在の環境では `source /workspace/toolchain/sign.sh` の後に `gradle assembleRelease` で同じ鍵を使用できる。鍵・パスワードをログ、Git、リリース添付に含めない。別環境への引き継ぎでは利用者の私的な鍵保管先が必要。

作業先が利用可能になったら、最初に `gh repo view Xenoah/androidapp-bokashi-tracker --json isPrivate,viewerPermission` と既存履歴を確認する。実機能のテストが通ったタグだけに対して、対応する署名済みAPK・チェックサム・スクリーンショット・試験結果を配布する。既存履歴には強制pushしない。

## 16:24 UTCの節目

- v0.2.0 のローカルタグは `f02eb2c`。Android 15 AOSP ATDで端末試験3件合格。Android 11で署名済みAPKの画面3枚を撮影済み。該当タグのREADMEとテストログに記録した。
- v0.3.0候補では負の時刻を持つAAC先頭パケットの欠落を確認したため配布しない。v0.4.0の実装 `3b832af` で全音声トラックの時刻と圧縮データを引き継ぐよう修正した。Android 11でエンジン試験9件合格。UI試験は写真を使った2件が合格、動画試験は実画面保存先を開けず中断した。
- v0.5.0候補にはViTTrackと模様照合、要確認区間、修正点、コマ送り／連続プレビュー、通知付き写真・動画書き出しを実装した。v0.2.0→v0.5.0の署名済み上書きと起動をAndroid 11で確認した。試験専用APKを同じ鍵でローカル署名し、配布するAPK自体でUI試験を実行中。鍵や試験用の署名済みAPKは配布しない。
- 動作中の試験は API 30 `/workspace/artifacts/v0.5.0/ui-signed-android11.txt`、API 35 `movie-android15.txt`。専用エミュレータの生成素材だけを証跡として `Download/BokashiTests/v05-release` に保存する。`adb -s emulator-5554 pull /sdcard/Download/BokashiTests/v05-release /workspace/artifacts/v0.5.0/` の後、`python3 tools/audit_movie.py /workspace/artifacts/v0.5.0/v05-release/camera-export.mp4` で全コマ・音声を検査する。
- 未完は動画UI・複数物体・中断復旧試験の完走と、結果／スクショのREADMEへの収録、端末出力の独立検証、最終タグの確定、GitHubへの配布。GitHub作成が拒否された状態に変化は伝えられていない。

## 16:54 UTCの節目

- v0.2.0の署名済み写真版（153844669バイト）と実画面・試験ZIPを利用者の保存済みファイルに登録した。GitHub Releaseは未作成。
- v0.6.0のアプリ実装は `57cda94`。署名済みARM64とユニバーサルを `/workspace/artifacts/v0.6.0/` に作成した。Android 15で動画形式・写真・中断復旧・実際のFGSタイムアウト計11件が合格した。詳細は `docs/tests/platform-android15.txt`。動画版のタグ・リリースは未確定。
- API 29（emulator-5562、フルAOSP）は署名済みv0.6.0を新規インストールしてGUI試験中、API 30（emulator-5554）は修正後のv0.5.0を上書きしてGUI試験中、API 35（emulator-5560、ATD）はv0.6.0エンジン試験中。ログは版別の成果物フォルダにある。ソフトウェアエミュレーションのため試験は数十分単位。
- 今回の入力名は `v06-api29` と `v05-fixed`。完走後に各機器の `/sdcard/Download/BokashiTests/<入力名>/` をadb pullし、カメラMP4を `tools/audit_movie.py` で検査する。署名済みの試験専用APKと鍵は配布物に含めない。
