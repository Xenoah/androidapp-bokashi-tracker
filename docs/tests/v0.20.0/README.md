# v0.20.0　ファイル選択から顔の自動モザイク

ホームの「写真・動画を選ぶ」で素材を1件選ぶと、APKに同梱したYuNetが端末内で顔を探します。検出した顔の枠を調整し、モザイクを確認してから保存できます。「手動で範囲を指定」から開くと、任意の範囲を先に囲めます。写真・動画の元ファイルはそのまま残ります。[モデルとライセンス](../../MODELS.md)

| ホーム | 生成した写真を自動処理した編集画面 | 生成した動画を自動解析した確認画面 |
| --- | --- | --- |
| <img src="android10/auto-face-home.png" width="200" alt="新しい素材選択画面"> | <img src="android10/auto-face-editor.png" width="200" alt="2人の顔を自動で隠した写真"> | <img src="android10/auto-face-video.png" width="200" alt="検出数が変わった箇所の確認画面"> |

Android 10の汎用版をオフラインにし、Androidのファイル選択から実際に操作しました。写真・動画のどちらも選択後に「自動検出」「動画を解析する」を押す操作は0回です。端末の出力欄が空であることを確認してから、試験内で明示的に保存しました。編集画面の画像は、画面保護を有効にしたまま同じ署名の試験プロセスから表示中の生成素材を撮影しました。[システムのファイル選択](android10/system-video-picker.png)・[ARM64版の写真編集](android11-arm64/auto-face-editor.png)・[ARM64版の動画確認](android11-arm64/auto-face-video.png)

| 保存ファイル | 照合結果 |
| --- | --- |
| [写真の保存PNG](android10/auto-face-output.png) | 生成写真の顔2件を検出。各顔の中心11×11画素を原本と照合し、Android 10では121・120画素、Android 11では121・120画素が変化。背景の基準画素は一致。[Android 10](android10/auto-face-pixels.json)・[Android 11](android11-arm64/auto-face-pixels.json) |
| [動画の保存MP4](android10/picked-auto-faces.mp4) | 小さい顔が後から検出される6コマの動画。先頭3コマは要確認になり、全面モザイクを選んで検出範囲を確認してから保存。保存MP4をFFmpegでデコードし、左右の顔の画素、全6コマの時刻、AAC音声72パケットの一致を確認。[Android 10の画素・音声](android10/saved-video-audit.json)・[Android 11の画素・音声](android11-arm64/saved-video-audit.json)・[ARM64版で保存したMP4](android11-arm64/picked-auto-faces.mp4) |

Android 10はx86_64、Android 11はx86_64上のARM64命令変換で、どちらも4 KiBページのエミュレータです。両端末でインストール後のAPKハッシュを照合しました。Android 10では手動編集も含む3件が合格。Android 11での初期試行では、解析完了前に画面探索が時間切れになりました。配布候補の最終試行では新しい素材の解析完了を待ってから画面と保存PNGを確認しました。動画の初回は任意のファイル選択画面の撮影、次の試行はレビュー画面の探索が時間切れになりました。同じ配布APKに解析状態の記録を加えた試験ドライバーを接続して再試行し、解析完了、要確認1区間、明示的な保存と再生を確認しました。最後に通常の同一タグの試験ドライバーへ戻し、同じ操作が再度合格しました。掲載したARM64動画はこの最終試行の保存ファイルです。[Android 10の実行結果](android10/summary.json)・[Android 11の全試行](android11-arm64/summary.json)・[初期試行](android11-arm64/preliminary.json)

JVM単体試験は24件合格。同じコミットを一時鍵でビルドしたGitHub Actionsの端末試験は35, x86_64, fullで76件、35, arm64-v8a, arm64で5件、30, x86_64, fullで75件が合格しました。物理端末での処理速度と、一般の写真・動画での検出率は未測定です。[GitHub Actions](https://github.com/Xenoah/androidapp-bokashi-tracker/actions/runs/48303155913)・[CIのケース数](ci/48303155913.json)・[JVM結果](packaging/jvm.json)・[同じタグのCI](https://github.com/Xenoah/androidapp-bokashi-tracker/actions/runs/48306141984)

API 35のx86_64 CIの初回は、エミュレータのネットワークが切断される前に事前確認が終了し、アプリのインストール前に停止しました。[初回の状態](ci/initial-network-check.json)

ソースは `2fa624ef4c1e35697e5db8e39f0ff3b82a1cfc45`、versionCodeは25、パッケージ名は `jp.local.bokashi` です。配布署名、権限、モデル3個を照合しました。モデルの初回ダウンロードもネットワーク通信も不要です。GitHubのファイル添付先はHTTP 401を返しました。署名済みのARM64版と汎用版を依頼者向け保存先から再取得し、両方をバイト単位で照合しました。[検証したAPK](packaging/packages.json)・[配布ファイルの再取得](packaging/readback-apks.json)

## 再試験

専用エミュレータに配布APKと同じ署名の試験用APKを入れ、ネットワークを切った状態で実行します。`evidenceRun` には試行ごとに異なる名前を使います。

```sh
adb shell am instrument -w -r -e class jp.local.bokashi.EditorFlowTest#pickedPhotoAutomaticallyMosaicsBothFacesInTheSavedPng,jp.local.bokashi.EditorFlowTest#pickTwoFaceClipAndCoverTheFramesBeforeTheSecondDetection -e evidenceRun picker-faces jp.local.bokashi.test/androidx.test.runner.AndroidJUnitRunner
adb pull /sdcard/Download/BokashiTests/picker-faces/picked-auto-faces.mp4 .
python3 tools/audit_initial_faces.py --saved-file picked-auto-faces.mp4
```
