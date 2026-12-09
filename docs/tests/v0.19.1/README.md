# v0.19.1 の実画面と試験

共有中にホームへ戻ったとき、アプリを開き直すと共有した素材の編集に戻れるようにしました。以前から開いていたシステムのファイル選択画面の上に進捗画面を表示します。[前の版で起きた現象](../v0.19.0/android11-launcher-regression.json)

## Android 10の配布用汎用APK

ネットワークを切ったAndroidエミュレータで、別UIDのテストアプリから生成素材を共有しました。端末にインストールしたAPKのSHA-256と配布ファイルを照合しています。[実行環境](android10/sharing/environment.json)・[端末試験4件](android10/sharing/summary.json)・[JVM試験24件](packaging/jvm-tests.json)

| 操作 | 確認できたこと |
| --- | --- |
| ファイル選択画面を開いたまま、別アプリから写真を共有 | 取り込み中に画面を再生成し、ホームへ移動。バックグラウンドで顔2件・全身2件を検出し、ランチャーから同じ写真の編集に復帰。保存出力は0件。[写真の記録](android10/sharing/shared-photo.json) |
| 動画を共有 | 6コマを解析。最初の3コマが要確認になり、「区間の一覧」から先頭へ移動。再生成後も同じ編集を保持。保存出力は0件。[動画の記録](android10/sharing/shared-video.json) |
| 読み込みをキャンセル | 以前の写真・動画の編集と保存先一覧を保持。取り込み途中の一時ファイルを削除。 |
| 複数件・未対応形式・読み取り不可・画像として壊れたファイル | エラーを表示。以前の編集を保持。 |

共有先一覧はAndroidのシステム画面から撮影しました。編集画面はスクリーンショット保護を有効にした配布APKで、同じ署名のテストプロセスが生成素材の表示中に、実際の画面の描画内容を取得しました。[共有から編集までの実画面](android10/sharing/)

署名、同梱モデルのSHA-256、APK権限、各ABIの検査結果を保存しています。[パッケージの照合](packaging/)

## Android 11の配布用ARM64 APK

既存のファイル選択画面を開いた状態から写真を共有し、取り込み中にホームへ移動しました。顔2件・全身2件の検出後、ランチャーから共有した写真の編集に戻り、画面の再生成後も同じ編集を保持しました。Android 11（4 KiBページ）のx86_64エミュレータで、配布鍵によるARM64 APKを命令変換で実行した結果です。[APK照合](arm64-android11/sharing/launcher-return.json)・[検出結果](arm64-android11/sharing/shared-photo.json)・[実画面](arm64-android11/sharing/shared-photo-editor.png)

## 検出結果と処理時間

Android 10 のソフトウェアエミュレータ（1 vCPU）で、900 × 600 の生成写真から2人の顔と全身を検出しました。全身の参照枠とのIoUは0.778と0.848で、この1回の検出には62.46秒かかりました。512ピクセルの別の写真では顔1件・全身候補4件で、人物以外にも候補が生じました。物理端末での速度と一般的な検出率は未測定です。[測定値](android10/model-observations.json)

## GitHub Actionsでの再ビルド

タグのCIでは、Android 11 x86_64で71件、Android 15 x86_64で72件、Android 15のARM64命令変換環境で5件の端末試験が通りました。[タグの実行結果](https://github.com/Xenoah/androidapp-bokashi-tracker/actions/runs/48252053172)

配布用と同じタグからARM64のリリース構成を一時鍵で再ビルドしました。DEX・モデル・ネイティブライブラリなどの28項目のハッシュが配布用ARM64 APKと一致しました。Android 15の16 KiBページ環境で72件を実行し、ファイル選択から保存までの36コマとAAC全142パケットを確認しました。処理中にプロセスを停止した追加試験では、編集を開き直して保存した1080p動画の72コマ・AAC283パケットを照合しました。[72件の実行結果](https://github.com/Xenoah/androidapp-bokashi-tracker/actions/runs/48252053207)・[別に実行した消灯・中断からの復旧](https://github.com/Xenoah/androidapp-bokashi-tracker/actions/runs/48252059664)・[復号した映像と音声の数値](ci/recovered-full-48252053207.json)

生成した37コマの動画で、一度画面外に出た対象が似た物体の近くに戻る場面を検査しました。AI追跡と軽量追跡のそれぞれで保存したMP4を復号し、見えている対象の画素が各コマのモザイク範囲に入ったことを確認しました。[各コマの測定値](ci/reentry-full-48252053207.json)

Android 11の配布用ARM64 APKでは、アプリのプロセスを停止した状態から別アプリで写真を共有し、顔2件・全身2件が検出されるまでを画面から確認しました。同じプロセスが動いている状態で今度は動画を共有し、要確認区間の一覧に到達しました。Androidの共有先を選んだ後、ファイル選択や解析開始の操作は0回です。[起動状態とAPKの照合](arm64-android11/external/external-share.json)・[写真の共有先](arm64-android11/external/external-sharesheet-photo.png)・[動画の共有先](arm64-android11/external/external-sharesheet-video.png)

Android 11の最初の共有操作試験は4件中3件が合格。低速読み込みのキャンセル試験では、進捗画面のボタンを操作する前に取り込み画面が切り替わりました。Android 10では同じ共有試験4件が合格しました。[Android 11の初回結果](arm64-android11/sharing/first-run.json)

Android 10に配布用汎用APKをオフラインで新規インストールし、生成動画を保存して再生しました。3秒・36コマの出力にモザイクが焼き付いており、元動画のAAC142パケットと表示時刻が一致しました。2つの対象が交差する21コマと、画面外に出て戻る37コマも、保存したMP4を復号して確認しました。[保存・再生の実画面](android10/full/screenshots/)・[保存動画](android10/full/camera-export.mp4)・[交差時の画素と音声](android10/full/crossing-audit.json)・[再登場時の2種類の追跡](android10/full/reentry-audit.json)

配布用の2つのAPKは、依頼者向け保存先から再取得して元のバイト列と照合しました。[サイズとSHA-256](packaging/distribution-readback.json)

Android 11の配布用ARM64 APKで「写真・動画を選ぶ」から端末ストレージの生成動画を開き、2コマに手動枠を描きました。解析をキャンセルして再実行し、ホームに移動してから編集を開き直し、書き出して最後まで再生しました。初回は「最近使ったファイル」の選択後に編集画面へ到達できず、端末内の「Movies」フォルダから選ぶと成功しました。このエミュレータでは軽量追跡を使用します。保存MP4の全36コマでモザイクを検査し、AAC142パケットは内容・時刻とも元動画と一致しました。[2回の操作試験](arm64-android11/picked/attempts.json)・[配布用ARM64 APKの照合](arm64-android11/picked/environment.json)・[保存したMP4](arm64-android11/picked/picked-camera-export.mp4)・[画素と音声](arm64-android11/picked/picked-frame-audit.json)

同じ配布用ARM64 APK・試験用APKのまま、エミュレータの画面遷移アニメーションを一時的に無効にして、遅い取り込みをキャンセルする試験を再実行しました。以前の編集を保持し、一時ファイルを削除して合格しました。試験後にアニメーション設定を元に戻しました。4つの共有試験の最終試行はすべて合格です。[初回の失敗と再試行を含む全結果](arm64-android11/sharing/summary.json)

Android 11で共有元の一時許可をフォアグラウンドサービスが受け取った後、読み込み中にアプリのプロセスを強制停止しました。ランチャーから開き直すと「取り込みが中断されました。元のアプリからもう一度共有してください。」と表示され、「閉じる」で素材選択に戻りました。試験前後で共有ストレージの保存結果は増えていません。[強制停止後の確認](arm64-android11/interrupted-share.json)

小さい顔が途中で初めて検出される6コマの動画では、冒頭3コマを要確認にし、未確認のままの保存を止めました。別の6コマの動画では2人のうち1人が見えなくなる中央2コマに要確認を表示しました。Android 10の配布用汎用APKで全面モザイクを選んで保存し、出力の画素と元のAAC各72パケットを確認しました。[冒頭の見落とし](android10/full/initial-faces-audit.json)・[遮蔽された顔](android10/full/face-dropout-audit.json)・[先頭の要確認コマの実画面](android10/full/screenshots/initial-review.png)

## Android標準「ファイル」からの共有

Android 11の標準「ファイル」で生成した写真を1枚選び、共有アイコンから「ぼかし手帖」を選択しました。停止していた配布用ARM64アプリが起動し、顔2件・全身2件を検出しました。続いて標準「ファイル」で動画を1本共有すると、同じプロセスで解析が始まり、要確認区間の一覧が表示されました。どちらも追加の素材選択や開始操作は0回でした。送信側は `com.google.android.documentsui` です。[写真を選択した実画面](arm64-android11/files-app/files-photo.png)・[動画の共有先一覧](arm64-android11/files-app/external-sharesheet-video.png)・[コールド起動と起動中の記録](arm64-android11/files-app/external-share.json)

専用のオフラインエミュレータに配布APKをインストールし、リポジトリのルートで `ANDROID_SERIAL=<端末ID> python3 tools/test_shared_start.py --files-app build/files-share` と実行すると再試験できます。このモードは公開可能な生成素材を2つの一時フォルダに置き、Android標準「ファイル」の選択・共有を操作します。
