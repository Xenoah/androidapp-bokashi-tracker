# v0.19.1 の実画面と試験

Androidの共有先で「ぼかし手帖」を選んだ後、写真は顔と全身、動画は顔の解析を自動で始めます。以前開いていたファイル選択画面が、ホームから戻った際に共有した素材を隠す問題を修正しました。[v0.19.0で再現した現象](https://github.com/Xenoah/androidapp-bokashi-tracker/blob/9aa4a0aaf39db79056d110385c6ab6a9a6dce016/docs/tests/v0.19.0/android11-launcher-regression.json)

## 配布用APKで操作した共有

| エミュレータとAPK | 出発点 | 確認した結果 |
| --- | --- | --- |
| Android 11・ARM64版 | 標準「ファイル」で写真1枚を選択して共有 | 停止中のアプリが起動し、顔2件・全身2件を検出。続いて同じアプリプロセスに動画を共有し、要確認区間の一覧を表示。追加の素材選択・解析開始操作は0回。[写真の選択](arm64-android11/files-app/files-photo.png)・[動画の共有先一覧](arm64-android11/files-app/external-sharesheet-video.png)・[起動記録](arm64-android11/files-app/external-share.json) |
| Android 11・ARM64版 | 別UIDの試験用アプリからAndroidの共有先を選択 | コールド起動の写真と、起動中の動画で同じ結果。アプリのランチャーからファイル選択を開いたまま写真を共有し、取り込み中に画面再生成・ホーム移動しても、元の共有写真に復帰。[起動状態](arm64-android11/external/external-share.json)・[復帰](arm64-android11/sharing/launcher-return.json)・[写真の編集画面](arm64-android11/sharing/shared-photo-editor.png) |
| Android 10・汎用版 | 別UIDの試験用アプリからAndroidの共有先を選択 | 写真で顔2件・全身2件を検出。6コマの動画では冒頭3コマを要確認にし、「区間の一覧」から移動。写真・動画とも自動保存0件。再生成後も同じ編集を維持。[写真](android10/sharing/shared-photo.json)・[動画](android10/sharing/shared-video.json)・[共有先と編集の実画面](android10/sharing/) |

Android 10では共有操作4件が合格しました。読み込みを取り消すと以前の編集を保ち、一時ファイルを削除します。複数・未対応形式・読み取り不可・内容の壊れたファイルではエラーを表示して以前の編集を保持しました。Android 11は初回3件合格、キャンセル操作1件はボタンを押す前に画面が切り替わって失敗しました。同じAPK・試験用APKで画面遷移アニメーションを一時的に無効にして再試験し、4件すべての最終試行が合格しました。[Android 10](android10/sharing/summary.json)・[Android 11の全試行](arm64-android11/sharing/summary.json)

Android 11は4 KiBページのx86_64エミュレータでARM64命令を変換実行しました。Android 10は4 KiBページのx86_64エミュレータで汎用APKのx86_64ライブラリを実行しました。端末のネットワークを切り、インストールされたAPKのSHA-256を配布ファイルと照合しています。共有先一覧はシステム画面から撮影し、保護された編集画面は同じ署名の試験プロセスから表示中の描画内容を取得しました。掲載素材は生成した試験素材です。[Android 10の照合](android10/sharing/environment.json)・[Android 11の照合](arm64-android11/picked/environment.json)

## Android 15の配布用ARM64 APK

16 KiBページのAndroid 15エミュレータでv0.18.0から上書き更新し、更新前後のAPKハッシュ、アプリのUID維持、ARM64ライブラリの選択を確認しました。AndroidのパッケージマネージャーはJPEGとMP4の単一共有を受け付け、PDFと複数共有を対象外と判定しました。[端末と上書き更新](arm64-android15/environment.json)・[共有先の登録](arm64-android15/resolver.json)

この端末ではAndroidのシステムUIとメディアプロバイダーが応答停止し、共有ストレージのマウントに失敗しました。標準の再マウント操作もタイムアウト。共有先で写真を選ぶ操作と動画の保存・再生は完走できず、別に開始した人物検出1件も終了結果を取得できませんでした。同じタグの一時鍵版を使ったCIの結果は下段に記載しています。[配布用APKで試せた範囲](arm64-android15/local-runtime.json)・[人物検出の試行](arm64-android15/models/summary.json)

## 保存した動画と追跡結果

| 実際の操作・素材 | 保存ファイルでの確認 |
| --- | --- |
| Android 11のシステムファイル選択から動画を開き、2コマに手動枠を追加。追跡のキャンセル・再解析・ホーム移動・編集再開・保存・最後まで再生 | 初回の「最近使ったファイル」では編集画面に到達できず、端末ストレージのMoviesフォルダからの選択で成功。軽量追跡を使い、全36コマの焼き付け、表示時刻、AAC142パケットの一致を確認。[初回と再試行](arm64-android11/picked/attempts.json)・[保存MP4](arm64-android11/picked/picked-camera-export.mp4)・[FFmpegでの測定](arm64-android11/picked/picked-frame-audit.json) |
| Android 10にオフラインで新規インストールし、動画を編集・保存・再生 | 3秒の全36コマでモザイクを確認。AAC142パケットの内容・時刻が一致。[実画面](android10/full/screenshots/)・[保存MP4](android10/full/camera-export.mp4)・[画素と音声](android10/full/frame-audit.json) |
| 生成した2つの似たカメラが交差。対象が画面外に出て別の物体の近くに再登場 | 交差21コマを検査。再登場を含む37コマでは、全面モザイクによる要確認部分の保護を含め、AI・軽量追跡どちらの出力も各コマの見えている対象画素がすべて処理範囲内に入りました。[交差の画素](android10/full/crossing-audit.json)・[再登場の画素と音声](android10/full/reentry-audit.json)・[2種類の保存MP4](android10/full/reentry/) |
| 2人のうち片方の顔が途中で大きくなる、または途中で隠れる | 小さい顔を初めて検出する前の3コマは未確認の保存をブロック。遮蔽の素材でも中央の2コマが要確認になりました。全面モザイクを指定し、各6コマとAAC各72パケットを照合しました。[冒頭の見落とし](android10/full/initial-faces-audit.json)・[遮蔽](android10/full/face-dropout-audit.json)・[確認画面](android10/full/screenshots/initial-review.png)・[保存MP4](android10/full/initial-faces-covered.mp4) |

Android 10の配布用汎用版では、書き出し中に54.8秒間消灯し、画面を消したまま6秒の1080p動画を保存できました。端末側で終了後のCPUロック解除を確認しました。保存した映像72コマにモザイクがあり、音声283パケットの内容と時刻も一致しました。[消灯時間](android10/full/screen-off.json)・[保存MP4](android10/full/screen-off-export.mp4)・[画素と音声](android10/full/full-hd-audit.json)

生成した2人の顔に対し、保存MP4だけを使う追加検査でも6コマすべてで両方の顔にモザイクの画素変化を確認しました。片方の顔だけを元に戻した対照動画では、検査が1コマ目で未処理部分を検出しました。[両顔の画素と音声](android10/full/initial-faces-saved-pixels.json)・[対照試験](android10/full/initial-faces-control.json)

Android 11では共有元の読み取り許可をサービスが受け取った後、読み込み中にアプリを強制停止しました。開き直すと元のアプリから再度共有する案内が出ました。「閉じる」で素材選択に戻り、保存結果の件数も変わっていません。[中断からの画面復帰](arm64-android11/interrupted-share.json)

<!-- latest-distribution-qa -->
## 配布用APKの追加試験

Android 10の配布用汎用APKをオフラインで新規インストールし、端末試験71件すべてが合格しました。[配布用APKと端末の照合](android10/full/environment.json)・[端末試験の全項目](android10/full/test-summary.json)

Android 11の標準「ファイル」から共有した6コマの動画は、送信元のコピーを削除した後も編集できました。冒頭3コマの全面モザイクと最初の検出範囲を確認して保存し、同じ保存結果を公開メディアから再取得しました。2人の顔を全6コマで検査し、元動画と音声72パケットの内容・時刻が一致しました。再起動後にアプリを開いた際にAndroidシステムが応答停止し、この共有動画のアプリ上での最後までの再生は未確認です。[再生を試した際のシステム画面](arm64-android11/shared-export/playback-system-dialog.png)[保存MP4](arm64-android11/shared-export/shared-export.mp4)・[保存結果の画素と音声](arm64-android11/shared-export/pixels.json)

Android 10の配布用汎用版でも、別アプリから共有して自動解析した動画を、3コマの全面モザイクと先頭の検出範囲を確認して保存しました。保存MP4の全6コマにある2人の顔と音声全72パケットを照合しました。保存動画の再生画面は開きましたが、この追加試験で最後まで再生できたかは未確認です。[保存動画](android10/shared-export/shared-export.mp4)・[画素と音声](android10/shared-export/pixels.json)

Android 10の配布用汎用版で、書き出し中のプロセスを強制停止し、以前の編集を開き直して再保存しました。[中断と復帰](android10/process-loss/process-loss.json)・[復帰後に保存した映像・音声](android10/process-loss/frame-audit.json)

<!-- end-distribution-qa -->

## 検出結果と処理時間

Android 10のソフトウェアエミュレータ（1 vCPU）で、900×600の生成写真から顔2件・全身2件を検出しました。全身の参照枠とのIoUは0.778と0.848で、1回の検出に62.46秒かかりました。512ピクセルの別の写真は顔1件・全身候補4件で、人物以外にも候補が生じました。物理端末での速度と、未収録の素材での検出率は未測定です。[測定値](android10/model-observations.json)

同じ端末で、画面の離れた位置に小さい顔が4つある生成写真を検査しました。通常検出は顔1件・全身4件で68.04秒、詳細検出は顔4件・全身4件で334.82秒でした。詳細検出は4つの顔の参照範囲をすべて覆いました。[小さい顔の件数・範囲・処理時間](android10/full/small-subjects.json)

1分間の可変フレームレートの生成動画では、書き出し後の720コマすべての画素を検査しました。表示時刻の差は0マイクロ秒で、AAC2814パケットの内容と時刻が一致しました。[1分間の保存動画の検査](android10/full/long-audit.json)

## CIと配布ファイル

JVM単体試験24件が合格しました。タグのCIではAndroid 11 x86_64で71件、Android 15 x86_64で72件、Android 15のARM64命令変換で5件の端末試験が通りました。[JVM](packaging/jvm-tests.json)・[タグのCI](https://github.com/Xenoah/androidapp-bokashi-tracker/actions/runs/48252053172)

別のCIでは一時鍵で同じタグのARM64リリース構成をビルドし、DEX・ライブラリ・モデル等28項目すべてのハッシュが配布用APKと一致しました。16 KiBページのAndroid 15で72件が通り、システムファイル選択から保存した36コマ・AAC142パケットを照合。追加の強制終了試験では編集を開き直して保存した1080p動画72コマとAAC283パケットが一致しました。[一時鍵の全件試験](https://github.com/Xenoah/androidapp-bokashi-tracker/actions/runs/48252053207)・[独立した消灯・復旧試験](https://github.com/Xenoah/androidapp-bokashi-tracker/actions/runs/48252059664)・[復旧後の動画の測定](ci/recovered-full-48252053207.json)

同じ更新用の鍵で署名したARM64版と汎用版を、依頼者向けの保存先から再取得して元のファイルとバイト単位で照合しました。GitHubへの通常のファイル添付はHTTP 401で、公開Releaseの添付は0件です。[署名・権限・モデル](packaging/)・[再取得したAPKのサイズとSHA-256](packaging/distribution-readback.json)・[Releaseの公開状態](packaging/github-release.json)

## 再試験

配布APKを専用のオフラインエミュレータに入れ、リポジトリのルートから実行します。共有の試験は標準「ファイル」に生成素材を1件ずつ用意し、共有先一覧からアプリを選択します。保存済みMP4の検査はFFmpegとFFprobeを使用します。

```sh
ANDROID_SERIAL=emulator-5554 python3 tools/test_shared_start.py --files-app build/files-share
python3 tools/audit_initial_faces.py --saved-file docs/tests/v0.19.1/android10/full/initial-faces-covered.mp4
```
