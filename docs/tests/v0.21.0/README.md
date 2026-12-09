# v0.21.0　動画の要確認区間をまとめて修正

動画の解析後、タイムラインの色が付いた区間をタップします。対象が見えるコマで「この区間の対象を囲む」を押し、指で枠を一度描きます。前後に反映したモザイクを再生し、隠したい範囲を確認してから確定してください。追跡が途中で止まると、その先のコマは要確認として残ります。残りの区間で囲み直すか、「この区間だけ全面モザイク」を選べます。「連続プレビューで確認」から動画全体を見直せます。

| 要確認の時間帯をタップ | 一度囲んだ顔を前後3コマで確認 | 追跡が切れて残った2コマ |
| --- | --- | --- |
| <img src="android11-arm64/interval-both-directions-timeline.png" width="210" alt="要確認の時間帯と現在のコマを示した編集画面"> | <img src="android11-arm64/interval-both-directions-proposal.png" width="210" alt="中央で囲んだ顔の3コマ分のモザイクを確認する画面"> | <img src="android11-arm64/interval-occlusion-unresolved.png" width="210" alt="別の人が現れ、追跡が止まった要確認区間"> |

画面は正式署名のARM64 APKをAndroid 11エミュレーターで操作して撮影しました。入力はテスト用に生成した2人の映像です。区間表示は解析が要確認と判定したコマを対象とします。全編で検出されない顔がある場合は、連続プレビューや最低人数の指定で確認してください。

## 保存した動画で確認したこと

| 操作 | Android 11・ARM64版 | Android 10・汎用版 |
| --- | --- | --- |
| 先頭3コマの中央で小さい顔を1回囲む。前後3コマで顔を隠し、服の画素を保持 | [保存MP4](android11-arm64/interval-both-directions.mp4)・[操作記録](android11-arm64/interval-both-directions.json) | [保存MP4](android10/interval-both-directions.mp4)・[操作記録](android10/interval-both-directions.json) |
| 1コマ目で囲み、2コマ目に別人が現れる。元の人が戻る3コマ目も要確認として残り、指定した2コマだけ全面モザイク | [保存MP4](android11-arm64/interval-occlusion.mp4)・[操作記録](android11-arm64/interval-occlusion.json) | [保存MP4](android10/interval-occlusion.mp4)・[操作記録](android10/interval-occlusion.json) |
| FFmpegで保存済み動画をデコード。2人の顔と服の輝度、全6コマの提示時刻、AAC全72パケットの中身と時刻を原本と照合 | [画素・音声の測定値](android11-arm64/saved-pixel-audio.json) | [画素・音声の測定値](android10/saved-pixel-audio.json) |

どちらの端末でもAndroidのファイル選択から取り込み、結果を確認して保存し、プレーヤーで開きました。既存の顔枠、先頭コマの確認、全編プレビュー、編集の復元、修正の取り消し、再解析時の再確認を検証しました。検査が未加工の映像と先頭3コマをすべて全面モザイクにした映像の両方を拒否することも確認しました。[Android 11の3件](android11-arm64/interval-tests.json)・[Android 10の3件](android10/interval-tests.json)・[画素検査の対照試験](audit-controls.json)

Android 11はx86_64上のARM64命令変換で、正式署名のv0.20.0 ARM64版から上書き更新しました。Android 10はネイティブx86_64で、汎用版を使用しました。どちらも4 KiBページで、通信を切り、インストールされたAPKのSHA-256を配布物と照合しました。物理端末の動作、一般素材での追跡精度、長時間動画の処理速度は未測定です。[Android 11の環境](android11-arm64/environment.json)・[Android 10の環境](android10/environment.json)

Android 10では写真の顔を自動で隠した保存PNGと、標準共有画面からの写真・動画の取り込みも確認しました。共有操作だけでは保存されず、写真の画面再生成後も編集が続きます。[3件の実行結果](android10/regression-tests.json)・[写真の画素検証](android10/auto-face-pixels.json)・[写真共有](android10/shared-photo.json)・[動画共有](android10/shared-video.json)

## ビルドと再試験

配布元のコミットは `63aaf213fffd996d6c6e405b6322d5e4ae4e49df`、パッケージ名は `jp.local.bokashi`、versionCodeは26です。前版と署名証明書・権限・モデル3個のハッシュが一致しました。JVM単体試験28件が合格しました。GitHub Actionsでは一時鍵のデバッグAPKで30, x86_64, fullで78件、35, x86_64, fullで79件、35, arm64-v8a, arm64で5件が合格しました。GitHubのAPK添付先はHTTP 401を返しました。正式署名のARM64版と汎用版は依頼者のLibraryに保存し、再取得したファイルを全バイト照合しました。[APKとハッシュ](packaging/packages.json)・[再取得結果](packaging/readback-apks.json)・[JVM](packaging/jvm.json)・[GitHub Actions](https://github.com/Xenoah/androidapp-bokashi-tracker/actions/runs/48328684762)・[ジョブ別の件数](ci/48328684762.json)

専用エミュレーターにこの版のAPKと同じ署名の試験用APKを入れ、ネットワークを切って次のコマンドを実行します。ARM64命令変換を使う場合は `am instrument` に `--abi arm64-v8a` を追加します。リポジトリのルートでFFmpegとPython 3を使います。

```bash
adb shell am instrument -w -r -e class 'jp.local.bokashi.IntervalStoreTest,jp.local.bokashi.EditorFlowTest#correctThreeInitialFramesWithOneOutline,jp.local.bokashi.EditorFlowTest#leaveAnOcclusionForReviewAndCoverOnlyTheUnresolvedSpan' -e preferFolder true -e capturePickedMovie false -e evidenceRun interval-check jp.local.bokashi.test/androidx.test.runner.AndroidJUnitRunner
adb pull /sdcard/Download/BokashiTests/interval-check/. ./interval-check/
python3 tools/audit_interval.py interval-check
```
