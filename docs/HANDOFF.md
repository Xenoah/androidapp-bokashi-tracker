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
