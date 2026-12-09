# v0.19.2 のアイコンと共有の試験

同じAndroid 10のホームに置いたショートカットを、配布用の汎用APKでv0.19.1から上書き更新しました。以前の白い縁に囲まれた茶色のタイルが、濃紺に大小6枚のモザイクを配したアイコンに変わりました。いずれもAndroidの画面から撮影しています。

| 更新前のホーム（v0.19.1） | 更新後のホーム（v0.19.2） | 更新後のアプリ一覧 |
| --- | --- | --- |
| <img src="before-v0.19.1/home.png" width="200" alt="更新前の茶色いアイコン"> | <img src="android10/launcher/home.png" width="200" alt="更新後の濃紺のアイコン"> | <img src="android10/launcher/drawer.png" width="200" alt="アプリ一覧のぼかし手帖"> |

Android 10の標準ランチャーで角丸・しずく型のシステム設定も適用し、同じショートカットを撮影しました。いずれも6枚のタイルを分離して測定できました。しずく型ではランチャーが図形全体を少し大きく描画しました。[角丸のホーム](android10/masks/roundedrect.png)・[しずく型のホーム](android10/masks/teardrop.png)・[各タイルの実画素数](android10/masks/comparison.json)

## 標準「ファイル」からの共有

端末のネットワークを切り、「ファイル」で生成した素材を1件選び、「共有」→「ぼかし手帖」を押しました。初回の写真共有にはアプリを終了した状態を使い、動画は同じアプリプロセスのまま続けて共有しました。どちらも新しいアイコンから編集まで進み、追加のファイル選択・開始操作は0回でした。[操作記録と共有先の色の照合](android10/files/share.json)・[更新前の共有先](before-v0.19.1/chooser-photo.png)

| 素材 | 「ファイル」で選択 | システムの共有先 | アプリの自動解析後 |
| --- | --- | --- | --- |
| 生成写真 | <img src="android10/files/files-photo.png" width="160" alt="写真を選んだファイル画面"> | <img src="android10/files/chooser-photo.png" width="160" alt="写真共有先の新しいアイコン"> | <img src="android10/sharing/shared-photo-editor.png" width="160" alt="顔2件と全身2件の編集画面"> |
| 生成動画 | <img src="android10/files/files-video.png" width="160" alt="動画を選んだファイル画面"> | <img src="android10/files/chooser-video.png" width="160" alt="動画共有先の新しいアイコン"> | <img src="android10/sharing/shared-video-review.png" width="160" alt="解析後の動画と要確認表示"> |

編集画面の2枚は同じ配布APKに同じ生成素材を別のテストアプリから共有し、表示中の画面を同じ署名の試験プロセスから撮影したものです。画面のキャプチャ保護を有効にした状態で確認しました。写真は顔2件・全身2件を検出し、動画は6コマ中で最初の3コマが要確認になりました。どちらも自動解析と画面の再生成を終えた時点で、出力先に新しいファイルは0件でした。読み込みの取消、複数共有、読み取り許可のない共有も含めて4件の端末試験が合格しました。[写真の結果](android10/sharing/shared-photo.json)・[動画の結果](android10/sharing/shared-video.json)・[4件の試験記録](android10/sharing/summary.json)

## 配布用APK

| 端末 | 配布APKで確認したこと |
| --- | --- |
| Android 10・x86_64・4 KiBページ | 汎用APKを上書き。更新前後でアプリのUIDが一致し、同じホームショートカットを維持。アプリ一覧・共有先・通知用リソースと、アイコンの端末試験3件が合格。[上書きとAPK照合](android10/upgrade.json)・[試験3件](android10/icon-summary.json)・[解析完了・要確認1区間の通知](android10/notification/analysis-complete.png)・[処理中の通知が指定した小アイコン](android10/posted-icon.json) |
| Android 11・x86_64上のARM64命令変換・4 KiBページ | ARM64専用APKを上書き。更新前後のUIDとAPKハッシュを照合し、ホーム・JPEG/MP4の共有先の解決、前景の安全領域、通知用アイコンの端末試験3件が合格。[上書きとAPK照合](android11-arm64/upgrade.json)・[試験3件](android11-arm64/icon-summary.json) |

2種類のAPKは同じ従来の配布証明書で署名しています。パッケージ名は `jp.local.bokashi`、versionCodeは24です。v0.19.1との比較で、要求権限、3つのモデル、各ABIのネイティブライブラリが一致しました。処理通知には透明地に白一色の図形を使います。JVMの単体試験は24件合格しました。[署名・SHA-256・内容比較](packaging/apks.json)・[依頼者向け配布ファイルの再取得とバイト照合](packaging/distribution-readback.json)・[JVMの結果](jvm.json)

前景の画素が108×108の中央に置いた直径66の円に収まることを端末で調べました。Android 13以降には同じ前景のアルファ値を使うテーマ用の単色レイヤーを用意しています。テーマアイコンの表示には、対応ランチャーでその設定を有効にする必要があります。[Androidのアダプティブアイコン仕様](https://developer.android.com/develop/ui/compose/system/icon_design_adaptive)

Android 11の配布用ARM64版でも、別のテストアプリからシステムの共有先を選び、停止状態からの写真の自動検出（顔2件・全身2件）と、同一プロセスでの動画の要確認区間の表示まで進みました。[ARM64版の共有起動](android11-arm64/external-share.json)

Android 11の標準「ファイル」では初回、システムUIの応答停止でファイル一覧の読み込みがタイムアウトしました。システムのダイアログを閉じてから操作をやり直し、写真と動画の共有先に丸い新しいアイコンを確認しました。写真は顔2件・全身2件、動画は同じプロセスで要確認区間の一覧まで進みました。どちらも追加の開始操作は0回です。ホームのPixel Launcherも応答停止したため、ホームの比較にはAndroid 10を使用しています。[ARM64版の「ファイル」](android11-arm64/files/files-photo.png)・[写真の丸い共有先アイコン](android11-arm64/files/chooser-photo.png)・[動画の共有先](android11-arm64/files/chooser-video.png)・[両方の操作記録](android11-arm64/files/share.json)

## GitHub Actions

同じソースからビルドしたデバッグ用APKの端末試験はAPI 30の74件、API 35の75件、API 35のARM64変換では5件が合格しました。API 35のx86_64では単色レイヤーをAndroidで描画し、108×108の全画素について通常の前景とアルファ値が一致しました。物理端末と、ランチャーでテーマ色を適用した状態の目視は未確認です。[タグのActions実行](https://github.com/Xenoah/androidapp-bokashi-tracker/actions/runs/48284142615)・[タグでの試験数とケース別の結果](ci/48284142615.json)・[同じコミットをmainにpushしたときの結果](ci/48283107634.json)

## 再試験

専用のAndroidエミュレータにv0.19.1をインストールし、ホームにショートカットを置きます。同じ証明書で署名したv0.19.2を `adb install -r` で上書きし、ホーム・アプリ一覧・標準「ファイル」の共有先を画面キャプチャで記録できます。試験用APKを同じ端末にインストールすれば、次のコマンドで生成素材を使って確認できます。

```sh
adb shell am instrument -w -e class jp.local.bokashi.LauncherIconTest jp.local.bokashi.test/androidx.test.runner.AndroidJUnitRunner
ANDROID_SERIAL=emulator-5554 python3 tools/test_shared_start.py --files-app build/stock-files
adb shell am instrument -w -e class jp.local.bokashi.ShareFlowTest -e evidenceRun share-ui jp.local.bokashi.test/androidx.test.runner.AndroidJUnitRunner
```
