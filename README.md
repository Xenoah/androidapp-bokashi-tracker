# ぼかし手帖

Android 10以降で使える、写真と動画のモザイク編集アプリです。顔・全身の自動検出と、指で囲んだ対象の追跡を組み合わせられます。モデルをAPKに同梱しており、初回起動から端末のCPUで処理します。

## Androidへのインストール

最新版は **v0.22.0** です。正式署名済みの [ARM64版（35.6 MB）](https://github.com/Xenoah/androidapp-bokashi-tracker/releases/download/v0.22.0/bokashi-0.22.0-arm64.apk) または [汎用版（157.7 MB）](https://github.com/Xenoah/androidapp-bokashi-tracker/releases/download/v0.22.0/bokashi-0.22.0.apk) をダウンロードできます。2026-12-29にGitHub Releaseへの添付を修復し、双方を公開URLから再取得してSHA-256一致を確認しました。[配布ページとSHA-256](https://github.com/Xenoah/androidapp-bokashi-tracker/releases/tag/v0.22.0)・[署名と試験](docs/tests/v0.22.0/)

動画で自動検出を使う場合は、解析後に最初の自動検出コマの範囲を確認します。小さい顔が動画の最後まで見つからないことがあります。顔や全身の数が分かる素材では最低人数を指定すると、不足する各コマが「要確認」になります。GitHubでソース・実画面・試験結果を確認できます。v0.18.0では、左右反転した写真で全身のモザイクから靴先が出る問題を修正しました。[前後の保存画像と測定結果](docs/tests/v0.18.0/mirror/)・[配布履歴](docs/releases/README.md)

ギャラリーやファイルアプリで写真か動画を1件選び、「共有」→「ぼかし手帖」を押すと、端末内で解析が始まります。写真は顔と全身、動画は顔を検出します。編集画面で全身や手動の枠を追加できます。動画の「区間の一覧」から、見直したいコマに移動できます。保存は編集結果を確認し、書き出しを選んだ時に始まります。

共有元の読み取り許可が切れた後も編集を続けられるよう、受け取った素材はアプリ専用領域にコピーします。同じ種類の素材を入れ替えるか、編集を破棄すると、使い終えたコピーを削除します。取り込み中にアプリが強制終了した場合は、元のアプリからもう一度共有してください。通知を許可した端末では、処理中の通知から進捗を確認し、キャンセルできます。[Androidの共有の仕組み](https://developer.android.com/training/sharing/receive?hl=ja)

Android 11 の Google x86_64 エミュレータで ARM64 版を実行した場合は、手動枠に軽量追跡を使います。この組み合わせで AI 追跡中に命令変換処理が停止する現象を確認しました。

64ビットARMのスマートフォンには、配布ファイルのうち名前が `-arm64.apk` で終わるものを使います。端末の種類が分からない場合は、ファイル名に `-arm64` が付かない汎用APKを選べます。Android 10以降が必要です。

ダウンロードしたAPKを端末で開き、「インストール」を押します。初めての配布元で確認が出たときは、開いたファイルアプリまたはブラウザに対する許可を確認してください。更新時は新しい版のAPKを同じ手順で開きます。[Androidの配布元ごとのインストール設定](https://developer.android.com/distribute/marketing-tools/alternative-distribution?hl=ja#unknown-sources)

## 後ろ姿まで頭を隠す

動画を開き、「顔を検出」の下の「後ろ向きの頭も追跡」をオンにして「動画を解析する」を押します。顔が見えるコマを基準に、体の位置と服の色が続く前後のコマで頭にモザイクをかけます。

| 追跡の設定 | 最後の後ろ姿 |
| --- | --- |
| <img src="docs/tests/v0.22.0/android10/turnaround-setting.png" width="230" alt="後ろ向きの頭も追跡を選んだ編集画面"> | <img src="docs/tests/v0.22.0/android10/turnaround-rear-preview.png" width="230" alt="後ろ姿の頭にモザイクをかけた保存前のプレビュー"> |

人物が重なる、場面が切り替わるなど、追跡が曖昧になった区間は要確認に残ります。全編で一度も顔を検出できない人や、同じ服の別人が同じ位置に入る場合は見落とすことがあります。保存前に連続プレビューで確認してください。

## 動画の要確認区間を修正する

動画の解析後、タイムラインの色が付いた区間をタップします。対象が見えるコマで「この区間の対象を囲む」を押し、指で枠を一度描きます。前後に反映したモザイクを再生し、隠したい範囲を確認してから確定してください。

| 要確認の時間帯をタップ | 一度囲んだ顔を前後3コマで確認 | 追跡が切れて残った2コマ |
| --- | --- | --- |
| <img src="docs/tests/v0.21.0/android11-arm64/interval-both-directions-timeline.png" width="210" alt="要確認の時間帯と現在のコマを示した編集画面"> | <img src="docs/tests/v0.21.0/android11-arm64/interval-both-directions-proposal.png" width="210" alt="中央で囲んだ顔の3コマ分のモザイクを確認する画面"> | <img src="docs/tests/v0.21.0/android11-arm64/interval-occlusion-unresolved.png" width="210" alt="別の人が現れ、追跡が止まった要確認区間"> |

追跡が途中で止まると、その先のコマは要確認として残ります。残りの区間で囲み直すか、「この区間だけ全面モザイク」を選べます。「連続プレビューで確認」から動画全体を見直せます。[保存した動画と試験結果](docs/tests/v0.21.0/)

## 選んだ素材の顔を自動で隠す

| 写真・動画を選ぶ | 検出した顔を確認 | 動画の見落としを確認 |
| --- | --- | --- |
| <img src="docs/tests/v0.20.0/android10/auto-face-home.png" width="200" alt="写真・動画を選ぶホーム画面"> | <img src="docs/tests/v0.20.0/android10/auto-face-editor.png" width="200" alt="2人の顔にかかったモザイク"> | <img src="docs/tests/v0.20.0/android10/auto-face-video.png" width="200" alt="要確認区間がある動画"> |

顔以外を囲むときは「手動で範囲を指定」を選べます。Androidの共有先から開く方法にも対応しています。[生成素材を使った保存PNG・MP4と照合結果](docs/tests/v0.20.0/)

## ホームと共有先のアイコン

Android 10のホームでは既存のショートカットが新しいアイコンに変わり、Android 11の丸い共有アイコンでも6枚のモザイクが見えます。どちらもv0.19.1から上書きした配布用APKの実画面です。「ファイル」で写真や動画を選んで共有すると、同じアイコンから解析を開始できます。[更新前との比較、動画の共有先、試験結果](docs/tests/v0.19.2/)

| ホーム画面（Android 10） | 「ファイル」の共有先（Android 11） | 共有後の写真編集（Android 10） |
| --- | --- | --- |
| <img src="docs/tests/v0.19.2/android10/launcher/home.png" alt="更新後のホームに表示された濃紺のモザイクアイコン" width="210"> | <img src="docs/tests/v0.19.2/android11-arm64/files/chooser-photo.png" alt="標準の共有先一覧に表示された丸いモザイクアイコン" width="210"> | <img src="docs/tests/v0.19.2/android10/sharing/shared-photo-editor.png" alt="共有後、自動検出した生成写真を表示する編集画面" width="210"> |

## 共有の実画面

下の3枚は Android 10 に配布用の v0.19.1 汎用APKを入れ、別のアプリから生成素材を共有して撮影したものです。Android 11 の配布用 ARM64 APK では、標準「ファイル」からの写真・動画の共有も確認しました。[標準「ファイル」の実画面](docs/tests/v0.19.1/arm64-android11/files-app/)・[共有の試験方法](docs/tests/v0.19.1/)

| 動画の共有先を選ぶ | 写真の顔・全身を確認 | 動画の要確認区間を開く |
| --- | --- | --- |
| <img src="docs/tests/v0.19.1/android10/sharing/sharesheet-video.png" alt="システムの共有先一覧に表示されたぼかし手帖" width="210"> | <img src="docs/tests/v0.19.1/android10/sharing/shared-photo-editor.png" alt="共有した写真から見つかった2人の顔と全身" width="210"> | <img src="docs/tests/v0.19.1/android10/sharing/shared-video-review.png" alt="動画の解析結果と要確認区間の一覧を開くボタン" width="210"> |

## 実際の画面

下の6枚は、Android 10でv0.19.1の署名済み配布APKを操作し、同梱の生成素材を使って撮影しました。保存した3秒の動画も再生できます。[保存したMP4](docs/tests/v0.19.1/android10/full/camera-export.mp4)・[36コマの画素と音声の照合](docs/tests/v0.19.1/android10/full/frame-audit.json)

| 素材を選ぶ | 写真の顔・全身を確認 | 動画で追跡する範囲 |
| --- | --- | --- |
| <img src="docs/tests/v0.19.1/android10/full/screenshots/home.png" alt="写真と動画の素材選択" width="210"> | <img src="docs/tests/v0.19.1/android10/full/screenshots/photo.png" alt="生成した人物写真のモザイク編集" width="210"> | <img src="docs/tests/v0.19.1/android10/full/screenshots/track.png" alt="動くカメラを囲んだ追跡の修正点" width="210"> |

| 追跡結果を確認 | 書き出し中 | 保存した動画を再生 |
| --- | --- | --- |
| <img src="docs/tests/v0.19.1/android10/full/screenshots/review.png" alt="動画をコマ送りして範囲を確認" width="210"> | <img src="docs/tests/v0.19.1/android10/full/screenshots/export.png" alt="動画を書き出している実画面とキャンセルボタン" width="210"> | <img src="docs/tests/v0.19.1/android10/full/screenshots/result.png" alt="モザイクを焼き付けたMP4の再生" width="210"> |

書き出しが完了すると、通知パネルに動画の保存先が表示されます。[v0.18.0で撮影した保存完了通知](docs/tests/v0.18.0/tagged/screenshots/saved-notification.png)

顔と全身の枠が重なる位置でタップを繰り返すと、移動する枠を選べます。[顔だけを動かした実画面](docs/screenshots/overlap-edit.png)

保存した写真は結果画面で実際のピクセル寸法を確認できます。[900 × 600の写真を保存した画面](docs/tests/v0.19.1/android10/full/screenshots/photo-result.png)

書き出し前に連続プレビューを再生し、途中のコマから修正できます。[連続プレビューの実画面](docs/tests/v0.19.1/android10/full/screenshots/playback.png)・[反転・回転した動画の連続プレビュー](docs/screenshots/review-mirror.png)

鏡像のBT.709フルレンジ動画で、確認画面に表示された8色を元映像と照合しました。[色票を表示した実画面](docs/screenshots/review-sdr.png)

後のコマで顔・全身の数が増えた場合は、前のコマを開いて確認できます。実際に途中から登場した対象は登場位置を指定できます。[登場前の要確認コマを表示した実画面](docs/tests/v0.19.1/android10/full/screenshots/initial-review.png)

小さい顔を含む2人の動画で顔の最低人数を2に指定した例です。全6コマで1人しか検出できず、要確認区間として表示されました。[最低人数が不足した実画面](docs/tests/v0.18.0/tagged/screenshots/minimum-review.png)・[保存後の画素・表示時刻・音声の照合](docs/tests/v0.17.0/review-android10/minimum-audit.json)

| 似たカメラが交差して追跡を中断 | 通過後のカメラに修正点を置く |
| --- | --- |
| <img src="docs/tests/v0.19.1/android10/full/screenshots/crossing-lost.png" alt="9コマ目で対象を見失った要確認表示" width="210"> | <img src="docs/tests/v0.19.1/android10/full/screenshots/crossing-anchor.png" alt="15コマ目で対象を選び直した画面" width="210"> |

## 使い方

1. **素材を選ぶ**　「写真・動画を選ぶ」から画像または動画を開きます。「写真サンプル」「動画サンプル」で同じ操作を試せます。
2. **範囲を決める**　「顔」「全身」を個別または同時に選びます。手動では画面をタップするか、指でドラッグして囲みます。顔と全身の枠が重なるときは、同じ場所を繰り返しタップして枠を切り替えます。選んだ枠をドラッグすると移動し、右下の点をドラッグすると大きさが変わります。「モザイクの強さ」は10段階です。小さい対象の見落としが気になるときは「小さい顔・人物も探す」をオンにすると、全体に加えて4つの重なった範囲を検出します。1コマあたりの処理時間が延びます。
3. **動画を確認する**　「動画を解析する」の後、コマ送り・連続プレビューで位置を確認します。「このコマを修正する」から枠を直して再解析できます。複数の手動枠を同時に追跡できます。対象が隠れたり場面が切り替わったりして「要確認」が出たら、修正点を置くか、要確認区間の全コマを全面モザイクにする設定を選びます。自動検出の開始コマで「このコマの検出範囲を確認」を押します。足りない枠は手動で追加できます。「検出する最低人数を指定」では顔と全身を個別に設定できます。人数が不足するコマは修正するか、全面モザイクを選びます。
4. **保存する**　写真は `Pictures/Bokashi` にPNG、動画は `Movies/Bokashi` にH.264のMP4で保存します。画像の画素と動画の各フレームにモザイクを焼き付けます。通常は原寸で保存し、大きな写真を縮小する場合は保存前に縦横の寸法を表示します。保存した写真と音声付き動画はアプリ内で開けます。

写真の自動検出、動画解析、書き出しは通知付きで進みます。ホーム画面に移っても続行でき、通知を許可するとそこから編集画面に戻れます。ジョブの間だけ端末のCPUを起こしておくため、画面を消して実行できます。処理をキャンセルしても原本と保存済みの編集枠が残ります。Androidの実行時間上限やプロセスの終了で中断したときはアプリを開き、保存済みの枠から処理を再実行してください。

Android 15以降では、アプリを画面に表示していない間のメディア処理サービスに、24時間あたり合計6時間の制限があります。本アプリはAndroid 15（API 35）を対象とし、時間切れの通知をOSから受けるとサービスを終了します。画面を開いて前回の編集を選ぶと、保存した修正点から処理をやり直せます。[Androidのフォアグラウンドサービスの時間制限](https://developer.android.com/develop/background-work/services/fgs/timeout)

## 撮影素材と対応形式

- システムのファイル選択画面から、選んだ素材だけを読み込みます。アプリにインターネット権限はありません。取り込んだ素材の編集画面・再生画面にはAndroidの画面キャプチャ保護を適用します。公開する画面例には同梱の生成サンプルを使っています。
- 元ファイルを上書きせず、完成した出力だけを端末のメディア一覧に公開します。出力には原本のGPS・撮影者等のタグを転記しません。編集計画はアプリ専用領域に保存し、OSバックアップから除外します。解析後に入力映像が変わった場合は書き出しを停止します。
- 写真は端末の画像デコーダーで開ける静止画に対応します。EXIFの向きを適用し、透過PNGは色とアルファを一緒に置き換えます。通常は表示方向の元解像度で保存します。端末の処理上限を超える写真では、原寸と縮小後の寸法を表示します。「縮小して保存」を選ぶと、指定されたサイズでモザイクを焼き付けます。
- 動画は映像トラックが1本で縦横が偶数のSDR素材に対応します。端末が入力をデコードでき、H.264でエンコードできることが必要です。MP4・QuickTimeのトラックに記録された90度単位の回転と鏡像を適用してから検出・追跡します。斜めの変形など、表示位置を安全に確定できない素材を開くと理由を表示します。音声はMP4に格納できる圧縮トラックを引き継ぎます。MP4の単一区間のトリミングでは表示対象のコマだけを書き出します。複数区間のつなぎ合わせ、コマの途中から始まる映像など、再生範囲を確認できない素材は、先に編集元で一本の動画に書き出してください。HDR・DRM付き映像には対応していません。
- 顔はYuNet、全身はNanoDet、任意枠にはViTTrackと模様照合を使います。「手動枠の追跡にAIを使う」を外すと軽量な模様照合に切り替わります。[モデル・素材の出典、ライセンス、SHA-256](docs/MODELS.md)

## 保存ファイルの検証

v0.12.0の連続プレビューは、書き出しと同じ画素・モザイク計算で各コマを作ってから画面サイズに縮小します。オフラインのAndroid 10で、2つの枠を重ねた動画を編集画面から最後まで連続表示しました。その画面の画像と、同じ編集計画で保存したMP4の最終コマをFFmpegで照合しました。枠内70,089画素の緑成分の平均誤差は修正前15.268から修正後1.536／255に下がり、元映像と保存ファイルとの枠内の差は11.599でした。修正前後は同じAndroid 10イメージの別のエミュレータで確認しました。初回はAndroidのシステムUIが応答停止し、ダイアログの「待機」を選んだ後の再試行で編集画面を操作できました。映像36コマと音声142パケットも照合しました。[連続プレビューの実画面](docs/screenshots/review-baked.png)・[FFmpegによる照合](docs/verification/v0.12.0/android10/baked-audit.json)・[修正前の照合](docs/verification/v0.12.0/android10/before-baked-audit.json)

v0.11.0では、オフラインのAndroid 10で8色の色票を使い、BT.601・BT.709のフルレンジとリミテッドレンジをそれぞれ調べました。元映像と保存後の厳密なコマ表示をFFmpegと比べ、RGB各成分の最大誤差は修正前32から修正後3に減りました（255段階）。鏡像の連続プレビューでは32から1でした。保存後のファイルでは、AVCに色情報がなくMP4のコンテナだけに指定される場合も検査しました。別のFFmpeg検査で4本すべての色の行列・レンジ、モザイクの画素、全12コマの時刻を照合しました。[色票の照合](docs/verification/v0.11.0/android10/after-charts.json)・[MP4の検査](docs/verification/v0.11.0/android10/sdr-audit.json)

架空の2人のうち1人の顔を2コマだけ隠した動画では、その2コマで書き出し前の確認が必要になりました。全面モザイクを選んで保存し、該当2コマは衣服までモザイクがかかり、ほかの4コマでは顔の周囲に限って画素が変わったことを確認しました。取り込んだ写真を使った画面保護試験では、テストの縞模様は編集画面内で26行に見え、Androidのタスク一覧では0行でした。[顔が隠れた6コマ](docs/verification/v0.11.0/android10/face-audit.json)・[画面保護の結果](docs/verification/v0.11.0/android10/private-preview.json)

書き出し途中でプロセスを実際に終了し、v0.9.0にv0.11.0の候補を上書きインストールしました。アプリのUID・初回インストール日時と編集が残り、未完成の出力を取り除いてから1080p全72コマとAAC283パケットを再保存できました。[上書き更新後の復旧](docs/verification/v0.11.0/android10/upgrade.json)・[再保存した動画の検査](docs/verification/v0.11.0/android10/upgrade-export-audit.json)

| 生成した試験素材 | 測定結果 |
| --- | --- |
| 駅に立つ架空の4人 | 事前に指定した顔3件と全身4件を検出。横顔の基準枠を詳細検出で87.1%覆いました。[個々の枠と基準との照合](docs/verification/v0.8.0/platform-evaluation.json) |
| 移動する手提げ | 隠れた2コマと再出現直後の1コマが要確認になりました。修正後に見えている9コマで正解枠との最小IoUは0.791でした。[追跡記録](docs/verification/v0.8.0/platform-tracking.json) |
| 1分間往復するカメラ | Android 10と11で先頭の手動枠から軽量追跡し、全720コマを保存。最小IoUは0.895で、AAC2814パケットに時刻のずれはありませんでした。[全フレームの照合](docs/verification/v0.10.0/android11/long-audit.json) |

48メガピクセルの写真、90度刻みの回転・鏡像、消灯中の1080p書き出し、Android 15の時間上限と再実行も検査しています。実写全般の検出率・物理スマートフォンの処理速度は未測定です。[過去の版の素材、端末、合否と処理時間](docs/DEVICE-TESTS.md)

## ビルド・テスト

JDK 17、Android SDK 35、Build Tools 35.0.0を使用します。Gradle Wrapperを同梱しています。

```sh
./gradlew testDebugUnitTest assembleDebug
# 専用のx86_64エミュレータを起動・ロック解除して実行
ANDROID_SERIAL=emulator-5554 bash tools/test_emulator.sh build/device-evidence
ANDROID_SERIAL=emulator-5554 python3 tools/test_shared_start.py build/share-start
```

後者はアプリと試験用APKを入れ、端末をオフラインにして、システムのファイル選択・編集・通知・書き出しを操作します。実画面、端末ログ、生成素材の出力MP4を指定フォルダに取り出します。ホストの `ffmpeg` と `ffprobe` で全コマの画素・表示時刻・音声パケットを検査します。画面撮影にはフルシステムのエミュレータを使用してください。既に別の署名でアプリをインストールしている場合は、新しい専用エミュレータを使えます。

署名済み配布APKは鍵をGit管理外に置き、環境変数 `BOKASHI_KEYSTORE` と `BOKASHI_KEY_PASSWORD` を設定してビルドします。鍵のエイリアスは `bokashi` です。

```sh
bash tools/package_release.sh build/distribution
```

一般的な64ビットARM端末用の `*-arm64.apk` と全ABIを含むAPK、署名検証結果、`SHA256SUMS` を生成します。上書き更新には同じ署名鍵が必要です。

リリースと同じ署名済みAPK自体を検査する場合は、同じソースをチェックアウトし、署名鍵の環境変数に加えて `BOKASHI_TEST_RELEASE_APK` にAPKの絶対パスを設定して上のエミュレータ試験を実行します。署名した試験用APKは一時フォルダでのみ使用し、配布物には含めません。
