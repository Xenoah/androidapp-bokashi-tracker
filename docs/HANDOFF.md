# 開発と配布の引き継ぎ

作業開始は2026年12月8日15時25分UTC。配布先は `Xenoah/androidapp-bokashi-tracker`。22時05分UTCに所有者が公開リポジトリとして作成し、作成順のpushを依頼した。以下には作成前の経緯も含む。

## v0.22.0 振り向き追跡

GitHubへのAPK添付はHTTP 401でした。正式署名のARM64版と汎用版は依頼者のLibraryに保存し、双方とも再取得して全バイトを照合しました。[検証結果](tests/v0.22.0/)・[Release](https://github.com/Xenoah/androidapp-bokashi-tracker/releases/tag/v0.22.0)

## v0.21.0 動画の区間修正

要確認の時間帯から対象を一度囲み、前後に届いた枠を確認して確定できます。遮蔽で止まった部分は要確認として残り、その区間だけ全面モザイクにできます。配布用の2種類のAPKで、生成映像の保存画素・音声を原本と照合しました。[実画面・残る制限・再試験手順](tests/v0.21.0/)・[配布記録](releases/verified-apks.json)

## v0.20.0 ファイル選択からの顔モザイク

「写真・動画を選ぶ」から開いた素材を端末内のYuNetで処理します。新しい素材だけで検出を開始し、前回の編集を開いた場合は保存済みの枠を使います。書き出す前に顔の見落としを確認できます。署名済みAPKの再試験手順と保存結果は版別ページにあります。[配布記録](releases/verified-apks.json)・[実画面と試験](tests/v0.20.0/)

## 2026年12月9日 v0.19.2 のアイコン更新

配布用APKはソース `9a4579d77e99d80c121b8572b9e826871fc4d958` から署名しました。Android 10でホームに置いた旧ショートカットの自動更新と、標準「ファイル」からの写真・動画の共有を確認しました。Android 11のARM64変換環境でも上書きとアイコン解決試験が通りました。写真・動画の共有は `ANDROID_SERIAL=<端末ID> python3 tools/test_shared_start.py --files-app build/share-ui`、アイコン単体はAndroidJUnitRunnerで `jp.local.bokashi.LauncherIconTest` を指定して再試験できます。[試験・実画面・端末条件](tests/v0.19.2/)・[配布記録](releases/verified-apks.json)

## 2026年12月9日 18時締切の引き継ぎ

Android 10の配布用汎用APKをオフラインで新規インストールし、端末試験71件すべてが合格しました。 Android 11の署名済みARM64 APKでは、標準「ファイル」の共有から写真・動画の解析、アプリ内ファイル選択からの保存・再生・36コマとAAC142パケットの一致を確認しました。Android 15の16 KiB環境では更新と共有先の登録を確認し、システムUI・ストレージの応答不良で共有画面の操作を完走できませんでした。物理端末の速度と動作は未測定です。[版別の通し試験・再試験コマンド](tests/v0.19.1/)

再試験では対応する配布APKを入れた専用端末で、標準「ファイル」からの共有は `ANDROID_SERIAL=<端末ID> python3 tools/test_shared_start.py --files-app build/files-share`、生成素材の保存画素は `python3 tools/audit_initial_faces.py --saved-file <保存したMP4>` で確認します。Android 15の共有・保存は共有ストレージの動作する端末での実測が残っています。

## 2026年12月9日 16:48 JSTの配布

v0.19.1を最新版として公開しました。公開タグのコミットは `bc5beb9d6c33acd8a2538694f71f217c00df5689`。タグは19個です。共有先からの写真・動画の自動解析、ホームに戻ったときの編集の復帰、要確認区間の一覧に対応しています。GitHub Releaseのファイル添付はHTTP 401で0件。署名済みARM64版と汎用版は依頼者向けの保存先から再取得して照合済みです。[Release](https://github.com/Xenoah/androidapp-bokashi-tracker/releases/tag/v0.19.1)・[実画面と試験](tests/v0.19.1/)・[配布記録](releases/verified-apks.json)

新規の検証用エミュレータでは `tools/test_emulator.sh` を配布APKと対応する試験用APKで実行できます。別アプリからコールド起動した写真・起動中の動画を続けて共有する操作は `ANDROID_SERIAL=<端末ID> python3 tools/test_shared_start.py build/shared-start`、処理中の強制停止から保存までの再試験は `ANDROID_SERIAL=<端末ID> bash tools/test_process_loss.sh build/process-loss`。それぞれ同じ専用端末を順番に使用します。物理ARM端末の速度と未収録の被写体での検出率は未測定です。

## v0.12.0配布時の記録

10個のタグを作成順に公開しました。v0.12.0は公開コミット `9837143e42511b712dfcd5f8a1d21a2d4dfc4ae7` です。GitHub Releasesの添付ホストがHTTP 401を返したため6個の下書きに添付はなく、公開リリースは0件です。署名済み配布物とSHA-256は所有者に別途引き渡しました。公開用履歴は個人用連絡先と配布リンクを除いてあります。[配布履歴](releases/README.md)

v0.12.0候補のオフライン試験はAndroid 10と11で各8件が合格しました。タグから作成した署名済みAPKでも、別のAndroid 10で合成動画を編集、連続表示、書き出し、再生し、保存MP4の全36コマとAAC142パケットを検査しました。[配布APKの検査と実画面](tests/v0.12.0/signed-android10)・[タグのCI結果](tests/v0.12.0/ci/result.json)

現行Cloudでは `source /workspace/toolchain/env.sh` でADBとビルド環境を利用できます。署名済みv0.11.0・v0.12.0の通し試験は `/workspace/artifacts/<tag>/release/tagged`、Android 15の追加試験は `/workspace/artifacts/v0.12.0/android15` です。作業中のv0.12.1は、フルレンジ動画のエンコーダー、システムファイル選択、消灯の試験を更新しています。通し試験終了時は同梱の `tools/summarize_tests.py` と `tools/test_emulator.sh` のFFmpeg検査を確認し、署名済みAPKのSHA-256と照合してください。

## 配布状況

- ローカルに写真の初版 `v0.1.0`、顔・全身の検出版 `v0.2.0`、透過PNGを修正した `v0.2.1` のタグがある。写真版を使用する場合は `v0.2.1` を選ぶ。旧2版で半透明画素を含むPNGにモザイクを重ねると、元の模様が重なる場合があった。
- 写真版 `v0.2.1` のコミットは `b26c456`。Android 10で同じ鍵の `v0.2.0` から上書きし、オフラインで端末試験4件とJVM試験4件が合格した。本人用の保存済みファイルにAPKと画面3枚・試験結果のZIPを登録した。
- 動画の開発版ではAndroid 11で生成素材全36コマのモザイク画素・時刻、AAC全142パケットの時刻・内容をFFmpegで照合。Android 15では720p HEVC、写真EXIF・透過、未完の出力の回収、FGSの時間上限から再実行を確認した。Android 10の端末標準MP4書き込みで見つかったAAC先頭時刻のずれをMedia3で修正した。
- 17時37分UTCの時点で `v0.6.1` 候補のソースは `e732365`。Android 10では異なるサンプリング周波数のAAC2本の142＋125パケットと時刻が保持できた。編集済み動画の非表示部分まで返す端末があるため、映像のトリミング対応を追加した `v0.6.2` が現在の配布候補。2版の署名済みAPKとログは `/workspace/artifacts/v0.6.1/` と `/workspace/artifacts/v0.6.2/` にある。
- GitHub認証の所有者名は一致した。リポジトリ照会は404、private作成操作は `Resource not accessible by integration (createRepository)` で拒否された。17時31分UTCの再照会でもリポジトリにアクセスできなかった。GitHubへのpush、Release、Actionsの実行結果URLは未取得。

## この作業環境での再開

```sh
cd /workspace/androidapp-bokashi-tracker
source /workspace/toolchain/env.sh
git status --short
git log -3 --oneline
adb devices -l
./gradlew -PtargetAbi=x86_64 testDebugUnitTest assembleDebugAndroidTest
```

同じ更新用署名鍵はGit管理外。現在の環境では次の方法で配布APKを再生成し、配布バイナリ自体を検査できる。試験は専用エミュレータで実行する。機器1台では一度に1つのinstrumentationを動かす。

```sh
source /workspace/toolchain/sign.sh
bash tools/package_release.sh build/distribution
BOKASHI_TEST_RELEASE_APK="$PWD/build/distribution/bokashi-0.6.2.apk" \
  ANDROID_SERIAL=emulator-5562 bash tools/test_emulator.sh build/device-evidence
```

Android 10は `emulator-5562`、Android 15の16 KiBページ・ARM64変換実行環境は `emulator-5564`。Android 11フルシステムとAndroid 15 AOSP ATDのAVDもツールチェーンの `avd/` にある。ホストはソフトウェアCPU。ARM実機の処理速度は未計測。

GitHubへのアクセスが付与されたら、`gh repo view Xenoah/androidapp-bokashi-tracker --json isPrivate,viewerPermission` と `git ls-remote origin` で公開範囲・既存履歴を確認する。対応するタグのビルド、署名、チェックサム、試験・実画面を照合してからpushし、版ごとにReleaseに添付する。鍵・資格情報・同じ鍵で署名した試験用APKは配布物に含めない。CI設定は `.github/workflows/android.yml`。

## 17時59分UTCの引き継ぎ

動画版の配布候補 `v0.6.2`（機能コミット `391ce87`）はAndroid 10で `v0.6.1` から初回インストール時刻を維持して更新できた。端末の動画形式試験6件に合格。元動画36コマの中央だけを見せるMP4では、出力の物理12コマが元のコマ12～23（ゼロ始まり）に一致し、それ以外の映像を含まないことをホスト側でも確認した。別々の周波数のAAC2本は142＋125パケットの時刻とデータが一致した。[試験ログ](tests/v0.6.2/android10-formats.txt)・[独立検査](verification/v0.6.2)

署名済み `bokashi-0.6.2.apk`（全ABI）を本人用の保存済みファイルに登録済み。SHA-256は `aec6b6b3bc7b620f71fb3b365ebfb5958353dfef082f25e40d69d9f931100050`。ARM64版のSHA-256は `c899bf0ef28e6e2384060a8f4991e4b05f85ea90ea0c3f7724b9e3857a3a04ac`。実画面と残りの試験が揃ったらタグとRelease用資料を確定する。

追加機能は `screen-off` ブランチの `4fb7d28`、作業ツリーは `/workspace/bokashi-background`。小さい顔・人物のための任意の分割検出と、画面を消したときの通知付き処理、1080p・72コマの試験を追加した。署名済み `v0.7.0` 候補は `/workspace/artifacts/v0.7.0/` にある。端末での分割検出の成績と画面消灯試験は未確定。

実行中のAndroid 10端末試験は `/workspace/artifacts/v0.6.2/android10/gui.txt` と `engine-platform.txt`。前回の割り込み後に写真編集が復元されたため、先頭のファイル選択試験は開始画面の待機で失敗した。画面が落ち着いた専用機で再実行する。API 35の16 KiBイメージではARM64版をインストールできた。端末側の共有ストレージが起動時のタイムアウトでマウントされないため、ストレージに依存しないモデル試験を別に実行中。エミュレータのARM変換と物理ARM端末は区別して記録する。

## v0.6.2の配布用確定（18時20分UTC）

Android 10のネットワークを無効にして更新インストールし、端末試験27件が最終試行で全件合格。初回の画面選択試験1件は前回の中断状態から編集画面が復元されて失敗した。試験の開始処理を修正し、同じアプリAPKで再実行した。JVM試験は11件合格。各試行と再実行を含めた[集計](tests/v0.6.2/test-summary.json)、[検出と追跡の実測](tests/v0.6.2/model-metrics.txt)、[動画・音声の独立検査](verification/v0.6.2)を保存した。署名済みの候補から撮った7枚はREADME掲載の実画面。配布タグからの再ビルドはAPK内のGitリビジョンと全ランタイム項目を照合する。

Android 15・16 KiBページのx86_64エミュレータでARM64版を変換実行した。無地画像のモデル試験1件は合格した。共有ストレージがマウントされず、別実行ではOSが再起動したため、この環境での動画処理・人物検出は未検証。[16 KiB環境のログ](tests/v0.6.2/arm64-16k)

GitHubのリポジトリ作成は連携側から権限不足で拒否された。18時19分UTCの読み取り照会でも対象が見つからず、push、GitHub Releases、CIは保留。配布鍵はGit外に保管する。次の版では小さい対象の分割検出と画面消灯中の1080p書き出しをAndroid 11で検証する。

## 18時39分UTCの引き継ぎ

v0.6.2のGitタグは `2bf9639cc0e810c6f5174111fdba93360d2866d1`。タグからの再ビルドとZIP内の比較が完了した。ARM64のSHA-256は `67ca335ae160a13a988225723a53012efe6b7fc9f5074e236887529fa76d32d0`、全ABI版は `f9da7c36ceefa24928dc128071d052339e752a75d6cbb6948d412a18cc364164`。Android 10でタグ版も更新インストールし、写真・動画の操作試験2件が合格。タグ版で撮影した実画面7枚、全36コマ・AAC142パケットを独立に確認したMP4、検査ログは `/workspace/artifacts/v0.6.2/release/bokashi-0.6.2-verification.zip`。このZIPと両APK、復元検査済みソースZIPを本人用ライブラリに保存済み。

v0.7.0の署名済み候補をAndroid 11に更新インストールした。ネットワーク切断、画面消灯で1920×1080の出力が完了し、全72コマの焼き付けと音声283パケットをホストでも確認した。小さい顔は同一の4対象で通常1件・詳細4件。全身は両方4件。[実測値](verification/v0.7.0)・[端末試験](tests/v0.7.0)。Android 10の33件の通し試験は `/workspace/artifacts/v0.7.0/android10/android-test.txt` に記録中。GitHub配布は引き続き作成権限待ち。

次の版でMP4の反転・回転行列を扱うコードと、別の生成場面での精度・遮蔽試験を `display-orientation` ブランチ（作業ツリー `/workspace/bokashi-orientation`）に用意した。端末試験前の開発版。v0.7.0の検証と配布資料を先に確定する。

## 18時51分UTCの試験状態

`display-orientation` の `e63c26c` で、MP4のトラック行列による左右反転を、顔検出・追跡・プレビュー・焼き付けの前に正規化した。8種類の向き、変形・元ファイル置き換え時の停止を確認する試験を追加。署名済みの0.8.0候補は `/workspace/artifacts/v0.8.0/`、候補の組み込みコミットは `230fc91c97f9b67b54f4c0fb776def92342b73e8`。通勤者4人の生成素材と、12コマの手提げの追跡・遮蔽・修正試験を含む。判定前は検出精度や向きの成功を報告しない。

追加のプロセス終了試験は `tools/test_process_loss.sh`。専用エミュレータの合成1080p出力がMediaStoreで非公開かつ処理中であることを確認してからアプリを実際に強制停止する。ホームの前回編集から復帰し、未完成の行が削除され、72コマの計画と修正点を保持して再書き出しできるかを検査する。準備と再開の間の強制停止はこの試験の設計であり、成功判定には再開側の合格とFFmpegでの全コマ検査が必要。

Android 11のv0.7.0は画面消灯・詳細検出・8方向EXIF・写真内蔵サムネイルの除去・MP4表紙除去に合格。消灯後、Software TCG環境のSystem UIとDocumentsUIが応答停止し、詳細写真のファイル選択は2回完走しなかった。アプリに入る前の失敗の記録は `v0.7.0/android11/added-ui-formats.txt` と `detail-ui-rerun.txt`。同じAVDを1コアで再起動し `detail-ui-cold.txt` に再試験する。Android 10の通し試験ではAAPTが全角空白を通常空白に変換した保存先ラベルの照合1件が失敗。テスト側をリソースの値を使用するよう変更した。実行中のログと再試行を必ず併記する。

Android 16 AOSP ATDイメージを公式配布のハッシュ照合後に準備した（`Bokashi36`）。Android 15の短縮した本物のFGSタイムアウトとAndroid 16での動作は新しい候補でも検証する。1台で同時に複数のinstrumentationを実行しない。ハードウェア加速は使えないためQEMUの同時起動は2台までにしている。

## 19時08分UTCの引き継ぎ

署名済みv0.8.0候補をAndroid 11に更新し、ネットワークを切ったまま、8通りの回転・鏡像、駅の4人の認識、手提げの遮蔽と修正を試験した。4件合格。生成写真の横顔は通常85.4%、詳細87.1%の被覆に留まった。手提げの遮蔽と再出現直後は3コマが要確認、修正後を含む可視9コマの最小IoUは0.791。出力した12コマは選んだ処理内容と一致し、AAC95パケット・時刻を保持した。別シナリオで1080p書き出し4%の時点でプロセスを強制停止。非公開行の削除、72コマの計画の復元、再実行したMP4の全72コマとAAC283パケットが一致した。テストの準備側にある「Process crashed」はホストの意図的な強制停止。[端末ログ](tests/v0.8.0)・[FFmpeg検査](verification/v0.8.0)

v0.7.0の全試験・進捗画面をAndroid 10で取得中。v0.8.0候補とAndroid 11の結果は `/workspace/artifacts/v0.8.0/`、追加の48MP写真の縮小保存候補はブランチ `large-photos` の `0706770`。次は署名済みv0.7.0の全端末試験・タグ版の画面再取得と、Android 15の実OSによる時間切れ試験。GitHubへのprivate作成は連携の権限で拒否され、18時57分UTC時点の照会も404。ドキュメント内のGitHub公開実績やCI URLは未記載。

## 19時20分UTCの引き継ぎ

48MP写真の原寸・縮小寸法の事前確認と、保存結果に実際のPNGの寸法を表示する変更は `large-photos` ブランチ。JVM試験14件が合格。Android 11のシステム選択画面から48MP JPEGを開く初回試験と再試行では、OSのMediaProviderが応答停止した。初回は共有ボリュームが見つからず、2回目はOSがこのプロバイダーに依存する試験アプリも終了した。復旧前の初回候補は配布せず、元の合成画像をそのまま使ってAndroid 10と、新しいAPIで処理と画面操作を別々に確認する。[試行ログ](tests/v0.9.0)

動画のコマ送りと保存は可視フレームを選ぶが、連続プレビューは別の読み出し経路を使っていた。`screen-off` の `a3c604c` から同じ可視時刻で復号する。v0.8系・v0.9系にも統合した。v0.7.0の修正候補APKは `/workspace/artifacts/v0.7.0/continuous-review`。Android 10で修正前後の実際のプレビュー描画をテストし、その後、同じ候補で写真と動画の操作試験を実行中。Android 15では時間切れからの再実行を検証中。19時16分UTCのGitHub再照会でも対象リポジトリは利用できなかった。

## 19時22分UTCの引き継ぎ

v0.7.0の最初の候補はAndroid 10で33項目が最終試行で成功した。先行の写真結果画面試験はAAPTが区切りの全角空白を半角へ変換したため文字列照合で失敗し、同じAPKで実際のリソース値を使って再試験した。1080pの画面消灯書き出しは59秒間、ディスプレイを消した状態で実行し72コマ・AAC283パケットを確認。追加のスクリーンショット取得を目的とした試行では、書き出し開始前に画面見出し待ちが時間切れになった。通知から実際の進捗画面を開く試験を追加した。[各試行](tests/v0.7.0/android10-first)

Android 10で編集済み動画の連続プレビューのずれを実画面の表示ビットマップで再現した。0始まりの表示コマ11に、正しい元コマ23より前の元コマ11が表示されていた。動くカメラ位置で緑チャネルの平均絶対誤差は、正しいコマに対して58.83。修正候補 `a3c604c` では1.17まで下がり、非表示コマに対して59.42に上がった。書き出し側は元の検査でも区間の12コマを保存していた。古いv0.6.2でトリミング済み動画を確認するときはコマ送りを利用する。[修正前後の端末ログ](tests/v0.7.0/continuous-review)・[修正後の実画面](screenshots/review-trim.png)

Android 15のATDエミュレータは5分以上の起動と、複数のOSプロセスの応答停止・パッケージサービスの再起動があった。配布候補のインストール状態は更新後に確認してから試験する。物理ARM端末は接続されていない。

## 19時29分UTCの引き継ぎ

v0.7.0の連続プレビュー修正候補をAndroid 10に更新し、トリミング済み動画の表示1件、サンプルの写真・動画の操作2件が合格。書き出し画面には実際に「動画を書き出し中　1 / 36フレーム」が表示された。写真の手動修正、動画の範囲・連続プレビュー・保存した動画の再生を含む7枚をREADMEに掲載した。出力は3秒・全36コマ・AAC142パケットで照合した。[操作結果](tests/v0.7.0/continuous-review/summary.json)・[保存したMP4の検査](verification/v0.7.0/frame-audit.json)

同じ修正候補をAndroid 15 AOSP ATD（x86_64・4 KiB・オフライン）にもインストールした。専用エミュレータの以前の開発版はデバッグ署名が異なるため、生成素材だけの旧試験アプリを取り除いて新規インストールした。OSのメディア処理時間上限からの復旧1件、映像・写真・保存回復16件が全件合格。時間上限設定は試験後に復元した。[試験一覧](tests/v0.7.0/android15/summary.json)・[音声と編集区間の検査](verification/v0.7.0/android15)

## 19時45分UTCの引き継ぎ

Android 10の1080p編集画面で有効な動画のサムネイルを取得できない事象を再現した。MediaCodecで可視フレームを復号する代替処理を実装し、実際の通知からは映像読み込みを待たず書き出し進捗とキャンセル操作に戻れるようにした。署名済み候補で回帰3件と写真・動画の操作2件が合格。JVM11件合格。通知で6／72コマを開いた後に消灯し、44.821秒間消灯したまま保存を完了。72コマの画素と音声283パケットを検査した。[端末ログと試行](tests/v0.7.0/hd-preview)・[書き出し中の実画面](screenshots/export-progress.png)・[画素検査](verification/v0.7.0/hd-preview)

タグのソースから両APKを再ビルドして ZIP 内容と署名を照合する。配布資料は `/workspace/artifacts/v0.7.0/release`。次の端末試験は `ANDROID_SERIAL=emulator-5562 BOKASHI_TEST_RELEASE_APK=/workspace/artifacts/v0.7.0/release/bokashi-0.7.0.apk bash tools/test_emulator.sh /workspace/artifacts/v0.7.0/release/tagged`。GitHubの対象リポジトリを19時16分UTCに再照会したが参照できず、push・Release・Actionsは未実行。

## 20時10分UTCの引き継ぎ

v0.7.0の配布タグは `ffa1558705f236f40d398343723878bb1007df9f`。スマートフォン用ARM64 APKのSHA-256は `3f627c62f37e9c8528c649a7b18ccda8540635fc481c7091865fe69f8dc8b2ce`、全ABI版は `eb224425da569dc717266216170b3a99dbd8f3a2d9014782f78d27a03fa08ff3`。タグから再ビルドした両APKと復元検査済みソースZIPを本人用ライブラリに保存した。対応するファイルIDは作業環境の `/workspace/artifacts/v0.7.0/release/library-files.json`。同じディレクトリに署名・権限・モデルハッシュとZIP項目の比較結果がある。

Android 10で実際のタグ版を更新インストールし、35項目の全試験を実行中。写真のファイル選択、写真・動画のサンプルの編集・保存・再生は通過した。タグ版で撮った6枚を `release/tagged/screenshots` に取り出し、追跡画面をライブラリにも保存した。試験全体の判定は `release/tagged/test-summary.json`、FFmpegによる全72コマの検査は `release/tagged/full-hd-audit.json` の確定を待つ。

次版の `display-orientation` では、Android 11専用エミュレータ起動時のシステムサービス再起動を経て、回転・鏡像の結果表示と実際の書き出しを確認した。初回のトリミング連続プレビュー試験はSystem UI応答停止ダイアログが重なって失敗し、ダイアログの「Wait」を選んでから同じ署名済みAPKで再試験する。`large-photos` の48MP写真はAndroid 15で保存PNGを検査済み。Android 10の実ファイル選択からの再検証はv0.7.0の通し試験に続けて行う。`overlap-editing` は同じ位置に重なった顔・全身の編集と1分間の可変フレームレート素材の検証中。未確定の版を公開しない。

GitHubの対象privateリポジトリは19時49分UTCでも照会できず、リポジトリ作成は権限不足で拒否されたまま。push、GitHub Releases、Actionsは保留。配布鍵はこの環境のGit管理外に保管し、ソースアーカイブと試験資料には含めていない。

## 20時14分UTCの引き継ぎ

v0.8.0の署名済み最終候補をAndroid 11でオフライン確認した。1080p編集、トリミングと鏡像の連続プレビュー、向きが変わった原本の検出、8通りの向き、写真・動画の編集操作の7項目が最終試行で合格。初回のトリミング試験はシステムUIの応答停止ダイアログに重なり失敗、同一APKの再試行で合格した。[初回・再試験のログ](tests/v0.8.0/android11-hd)・[検査](verification/v0.8.0/android11-hd)。READMEに生成素材の実画面を保存した。Android 15の先行候補でも5項目合格した。

次はタグを再ビルドし、両ABI版の署名・モデル・ランタイム内容を照合する。Android 11では `ANDROID_SERIAL=emulator-5554 BOKASHI_TEST_RELEASE_APK=/workspace/artifacts/v0.8.0/release/bokashi-0.8.0.apk bash tools/test_emulator.sh /workspace/artifacts/v0.8.0/release/tagged` で全項目とプロセス中断からの復元を再実行する。GitHubの作成権限は引き続き保留。

## 20時25分UTCの引き継ぎ

タグ版 `v0.7.0` をネットワークのないAndroid 10で更新インストールし、端末の35件がすべて合格した。書き出した動画を別途FFmpegで検査し、3秒の36コマと音声142パケット、1080pの72コマと音声283パケット、トリミング後の12コマと音声48パケットが一致した。実画面9枚・生ログ・保存動画を収めた検証ZIPのSHA-256は `ca4634f068b5e220ce4cec312f414e8791d12faeb141a74b30a88403aafe5a4b`。

`v0.8.0` タグは `c908755b0b637aa327090ac9d7ae91a357b6fd08`。本人用のARM64 APK、汎用APK、ソースと復元可能な履歴、反転動画の実画面を保存した。タグ版のAndroid 11の40項目は実行中。`/workspace/artifacts/v0.8.0/release/tagged/` の最終ログを確認する。20時25分UTCのGitHub再照会でも対象リポジトリは解決できなかった。GitHubにアクセスできたら、上記のprivateリポジトリの照会と既存履歴の確認から再開する。

`large-photos` のAndroid 10は、48メガピクセルの実ファイル選択と縮小の確認画面まで到達した。保護された画面に対するAndroidのスクリーンショットAPIがnullを返し、初回のテスト側で停止した。取り込み画面の保護を維持し、寸法の確認・取消・再選択・保存結果の画素を検査するよう試験を変更した。Android 15では48メガピクセルの処理など6件が合格し、時間上限コールバックを待つ試験1件が不合格。その後の再起動ではエミュレータのシステムプロセスが繰り返し終了した。Android 16の初期ディスク作成は空き容量が足りず保留。署名済みARM64版をAndroid 15（16 KiB）の変換環境で別途試している。

## 20時47分UTCの引き継ぎ

署名済み `v0.9.0` は `0b7c371471b946fe2d36e12ddbef5beb25b31023`。本人用のARM64 APK、汎用APK、ソースと履歴、結果画面がある。ARM64版のSHA-256は `5cd52e335c0d007600e75d99297c151ce06565411624afcfc847b50e58c3fa69`、汎用は `d588aae500fc64601858ea4e87087294c750952ff657085533a86e932b1360e4`。Android 10の48メガピクセル写真を実際のファイル選択から4898 × 6531で保存し、原本とPNGをFFmpegで照合した。タグ版はAndroid 10で42項目を実行中。開始前に同じランタイム項目の候補を使った編集6件とJVM14件が最終試行で合格した。

Android 11のタグ版 `v0.8.0` の通し試験では、動画選択1件がDocumentsUIの「最近」の検索で時間切れになった。最初のログを保持し、生成フィクスチャの入った内部ストレージを通常のファイル選択画面から開く再試験を用意した。完了時の証拠は `/workspace/artifacts/v0.8.0/release/tagged/` と `/workspace/artifacts/v0.9.0/release/tagged/` に集約する。Android 15の16 KiBゲストは共有ボリュームがマウントできず、システムUIとJITのクラッシュで更新用APKの設置確認が終わらなかった。Android 16の新しい専用ゲストを起動した。

開発枝 `overlap-editing` では重なる顔・全身をタップで切り替え、選んだ顔を移動・削除する操作を追加した。v0.9.0の実画面で従来の不具合（顔の代わりに全身が選ばれた）を再現済み。候補の検査先は `/workspace/artifacts/v0.10.0/hd-preview/`。60秒・720コマの可変フレームレート動画を初回の枠ひとつで追い、保存後の全コマ・AACをホストで検査する。開発枝 `sdr-preview` では色行列・レンジを参照したプレビューと、2人のうち片方の顔だけが隠れる生成動画を試験する。どちらもこの時点では端末の判定前。

再開時の確認コマンド（同じ端末で重複実行しない）:

```sh
source /workspace/toolchain/env.sh
adb devices -l
git -C /workspace/androidapp-bokashi-tracker worktree list
tail -12 /workspace/artifacts/v0.8.0/release/tagged/android-test.txt
tail -12 /workspace/artifacts/v0.9.0/release/tagged/android-test.txt
ls /workspace/artifacts/v0.9.0/release/android16
```

最終候補が正しく保存できたら、タグの通常クローンからAPKを再ビルドし、署名とランタイム、モデル、オフライン状態、実画面を再照合する。通常クローン用の `tools/package_release.sh` はAGPの組み込みコミットを照合する。リンクされたworktreeではAGPがGitリビジョンを記録しない場合がある。GitHub照会の最終結果は作成権限不足。プッシュ・Releases・CIには成功していない。

## 21時13分UTCの引き継ぎ

Android 11のタグ版 v0.8.0 の端末試験40件が、各項目の最終試行で合格した。初回は39件合格、1件はDocumentsUIの「最近」で生成した動画を見つけられなかった。端末内のAPKハッシュを再照合し、システムのファイル選択から内部ストレージのMovies/BokashiTestsを開く同じ操作で合格した。タグ版のスクリーンショット10枚を回収。1080pを46.064秒間消灯したまま処理し、保存した全72コマとAAC283パケットを検査した。別試験では書き出し5%でプロセスを終了した。21時14分UTC、未完成出力の回収、編集内容の保持、再発行した全72コマとAAC283パケットの照合が完了した。実画面10枚を含む検証ZIPのSHA-256は `8ca537bdc3e7d54fda4d843586111132d6b1cf84992941b2bbbea4e57cd77e10`。

Android 10のタグ版 v0.9.0 は実ファイル選択から48メガピクセルの写真を保存できた。全42件の結果と復旧試験を待つ。新設した別のAndroid 10は `emulator-5566`。v0.10.0候補と同じ署名の試験APKがインストールされ、長さ60秒・720コマの検査を開始した。ログは `/workspace/artifacts/v0.10.0/hd-preview/android10-fresh`。v0.11.0側の署名済み試験APK `/tmp/bokashi-0110-private-tests.apk` で、SDR色票、片方の顔の遮蔽、合成した縞模様が前面スクリーンショット・タスク一覧に写らないことを検査する。 `tools/test_process_loss.sh` には中断中の上書き更新試験用に `BOKASHI_TEST_UPGRADE_APK` を追加した。いずれも実測前。

Android 16（API 36）は初回起動と共有ストレージのマウントまで到達した。PackageManagerの応答停止とシステムサービスの再起動により、APKのインストールを確認できず、5回の試行後に終了した。原本のダウンロード情報とシステムログは `/workspace/artifacts/v0.10.0/hd-preview/android16` と `/workspace/artifacts/v0.9.0/release/android16` に保存。追加のARM64版検証用にGoogle公式Android 11 Google APIsイメージを取得し、アーカイブのチェックサムと抽出内容を照合した。実行時は独立した `Bokashi30Arm` を起動し、端末のABI・実際にインストールされたARM64版のSHA-256・オフライン状態を照合する。物理ARM端末の実測はない。

### GitHubの作成権限が付いた後の配布

公開先は依頼されたprivateリポジトリ。タグ版のAPKは実機用のARM64版と汎用版をGitHub Releaseに添付する。次は `v0.7.0` の例。対象先と既存履歴の照会を先に行い、既存コミットを保持した状態で通常のpushを行う。

```sh
cd /workspace/androidapp-bokashi-tracker
repo=Xenoah/androidapp-bokashi-tracker
gh repo view "$repo" --json nameWithOwner,isPrivate,viewerPermission,url
git ls-remote origin
tag=v0.7.0
version=${tag#v}
dist="/workspace/artifacts/$tag/release"
(cd "$dist" && sha256sum -c SHA256SUMS)
git push origin main "refs/tags/$tag"
gh run list --repo "$repo" --commit "$(git rev-parse "$tag^{commit}")" --json name,status,conclusion,url
```

タグの実際のActions結果・端末試験件数・未検証事項を `$dist/RELEASE.md` に反映する。端末で撮った画像と検証記録を確認して次のコマンドを実行する。タグはGitHubで既に存在するものを指定する。[GitHub CLIのRelease作成仕様](https://cli.github.com/manual/gh_release_create)

```sh
gh release create "$tag" --repo "$repo" --verify-tag --title "ぼかし手帖 $tag" --notes-file "$dist/RELEASE.md" \
  "$dist/bokashi-$version-arm64.apk" "$dist/bokashi-$version.apk" "$dist/SHA256SUMS" \
  "$dist/bokashi-$version-source.zip" "$dist/bokashi-$version-verification.zip" "$dist"/bokashi-*.png
gh release view "$tag" --repo "$repo" --json url,tagName,assets
```

`v0.8.0` 以降も、各タグに対応する同じ配布フォルダを使う。初期の写真版・動画版の配布物は各版の保存先を参照する。APK更新に使う鍵や試験専用APKはGitとReleaseの対象外。

## 21時24分UTCの引き継ぎ

v0.10.0最終候補はAndroid 11で重なった顔と全身の選択・移動・削除、写真の検出と保存、動画の解析・保存・再生、トリミングと鏡像の連続確認など編集6件に合格。Android 10で、先頭の1枠から軽量追跡した60秒の生成動画の全720コマとAAC2814パケットを照合した。最小IoUは0.895で、映像・音声PTSの最大ずれは0。解析164.1秒、書き出し232.1秒は加速なしのソフトウェアエミュレータ上の値。実画面は署名済み最終候補で撮影し、READMEとテストに格納した。新規Android 10のタップ試験で初回に出たSystem UIの応答停止画面も保存した。

タグ版は `/workspace/artifacts/v0.10.0/release` にビルドし、最終候補と同じモデル・ランタイム項目・署名を照合する。次はAndroid 11にタグ版を更新インストールし、全44件、保存したファイルの独立検査、プロセス終了後の再書き出しを実行する。21時19分UTCのGitHub再照会でも対象リポジトリを参照できなかった。

## 21時31分UTCのタグ版と配布物

v0.9.0はオフラインのAndroid 10でタグ版42件がすべて初回に合格し、別試験でプロセス終了後に未完の出力を回収して1080p全72コマ・音声283パケットを書き出した。確認用ZIPに実画面11枚と出力ファイルを収録した。SHA-256 `da3e5cccbf3d6f7b2adf1285f8710e59bdf372a9291fe2939ce01e72dd2da429`。[タグ版試験](tests/v0.9.0/tagged-android10/test-summary.json)・検証ZIP

v0.10.0のコミットは `e32af536f97a1e5d8582c079e8e32cccba5fe5ed`。ARM64版SHA-256は `0187c5e1dcc8dcc3e1b18ef7115fcf024593763d7d61f9a177bccce5905673bd`。汎用版SHA-256は `4ac2fe98650c8aaf7d789832a3ad7817b1e8d7f7e06efec0080d34147d32c48c`。APKと試験済み候補の全ZIP項目を照合し、埋め込みコミット番号のみが異なる。Android 11でも60秒の全720コマとAAC2814パケットが一致し、時刻のずれは0だった。Android 11でタグ版全44件の試験を開始した。ARM64版・汎用版・ソースとGit履歴・顔の枠だけを動かした実画面

## 21時45分UTCの端末試験

v0.10.0候補は別の新規Android 10でも7件が最終試行で合格。システムUIの応答停止後に同じバイナリでタップ試験を再実行し、顔枠のみの移動・削除を確認した。[全試行](tests/v0.10.0/android10-fresh/summary.json)

Android 11のGoogle APIsイメージでARM64版を動かす専用ゲストを起動した。エミュレータが7.2GiBの初期空きを要求したため、以前の失敗したAndroid 16試験の空の書き込みディスクと再取得可能なSDKキャッシュを整理した。元SDK ZIPの配布元と検証値を `/workspace/artifacts/arm64-android11/recoverable-sdk-cache.json` に保存した。タグ版をインストールできたかは未確認。

v0.11.0の初回候補ではAndroid 10で顔の遮蔽2コマの全面モザイク、縞模様の画面保護、v0.9.0から更新して中断中の72コマを再保存できた。色票2件が失敗。H.264の原色が未指定のときに行列が失われ、出力MP4に色情報が欠落していた。SPSの行列を読む修正とテストを `sdr-preview` に実装した。修正候補は `/workspace/artifacts/v0.11.0/color-fixed`。単体試験18件が合格し、Androidで再試験する。

## 22時14分UTCのGitHub配布

全コミットの親順序とマイルストーンを保持した公開用履歴を作成し、元のファイルと照合した。個人用配布先を含む引き継ぎと作者メタデータのみを匿名化した。署名鍵はGit対象外。v0.1.0、v0.2.0、写真の独立した修正版v0.2.1、v0.6.2、v0.7.0、v0.8.0、v0.9.0、v0.10.0の順に通常のpushが成功した。公開タグの個別SHAと配布APKの対応は公開作業フォルダの `provenance.json` で照合できる。

古い写真版v0.1.0・v0.2.0は半透明画素のモザイク漏れがある。動画版v0.6.2・v0.7.0は鏡像や編集済み入力で表示を取り違えることがある。これらのAPKは配布対象外。v0.2.1のGitHub Release下書きは作成できたが、添付先で認証エラーとなりアセットは0件。GitHub Actionsの開始後、旧版のSDK初期化が廃止パッケージ `tools` を要求して失敗したため、現在のビルドが使用するSDKパッケージを明記した。

## 22時20分UTCの色票・復旧・実画面

v0.11.0の最終候補でAndroid 10の10項目とJVMの18項目が合格した。4種類の色票の元と保存後でRGB誤差は修正前最大32から最大3／255、鏡像の連続表示は32から1／255になった。2人の顔の遮蔽では該当2コマを全面モザイクで保存した。上書き更新後の1080p出力は72コマ・音声283パケット、通常の編集から保存した動画は36コマ・142パケットをFFmpegで確認した。エミュレータ実画面をREADMEに掲載した。公開タグと元のAPKはアプリ・モデル・テストが同一であることを全ファイルで照合する。

## 22時32分UTCのAndroid 11タグ版通し試験

v0.10.0の署名済み汎用APKで44件が最終試行で合格した。初回は48MP写真のファイル選択に失敗し、同じAPKのままシステムの内部ストレージから写真を選び、保存先のPNGと元写真を検査した。別試験で実際にアプリのプロセスを終了し、復旧後の1080p全72コマとAAC283パケットをFFmpegで照合した。1分動画の720コマは表示時刻ずれ0、AAC2814パケットが一致した。GitHub ActionsのSDK初期化は修正済み。初回の修正後ジョブではAPI30の写真画面に関する2件が失敗し、API35は機内モード切り替えの直後にオフライン確認が失敗した。該当箇所をスクロールして照合し、端末側で切り替わったことを確認してからテストを始めるようにした。[端末試験](tests/v0.10.0/tagged-android11/test-summary.json)

## 22時32分UTCのプレビューと保存画素の照合

v0.12.0の最終候補はオフラインのAndroid 10で8項目とJVMの18項目が合格した。カメラ動画で2つの枠を重ね、編集画面から連続プレビューで36コマを表示した。保存した最終コマと画面の枠内70,089画素の緑成分をFFmpegで比較し、修正前の平均誤差15.268／255が1.536になった。映像時刻の最大ずれは0、AAC142パケットも一致した。初回のAndroidシステムUI応答停止と再試行を記録した。Android 11でも別に前後比較を実行中。タグのAPKでは全体の端末試験を行う。GitHubのRelease添付は401のため下書きの状態。 [Android 10の比較](verification/v0.12.0/android10/baked-audit.json)

## 22時45分UTCの追加検証

Android 11のオフライン試験でも、v0.12.0候補の8件が合格しました。同じ端末上で修正前と修正後を比較し、2枠のモザイクの表示と保存後の平均誤差は15.268から1.536／255になりました。映像36コマと音声142パケットの時刻も一致しました。 一方、v0.12.0タグのGitHub ActionsはAndroid 11が49件中47件、Android 15が50件中47件の合格でした。Android 11の高速化エミュレータでは、フルレンジSDRの保存後に色票の最大チャンネル誤差が16／255でした。Android 15では、書き出しが先に終わって消灯中の処理を確認できない試行がありました。両方の環境で写真編集のUI操作にも失敗がありました。 [Android 11の比較](verification/v0.12.0/android11/baked-audit.json)

## 23時17分UTC・旧動画版の配布保留

動画版の旧APKは配布を保留しています。2人が写る生成動画で、小さな顔が初めて検出される前の3コマを要確認にせず保存できました。0.12.1候補の署名済みAPKで再現し、保存MP4の画素をFFmpegでも確認しました。 以前の動画配布キットは使用停止。GitHubに公開済みの添付APKは0件。実測は [旧判定の再現試験](tests/initial-face-baseline/README.md)。

## v0.13.0

後から初めて検出された顔を含む生成動画で、先頭の3コマを要確認として保存前に止め、全面モザイクを指定したMP4を独立に検査しました。Android 10で写真、動画のファイル選択、登場位置の修正、通知に移った後の保存の4件に成功。Android 15では消灯中の1080p書き出しやOSの処理時間上限を含む6件、別途プロセスを強制終了した後の再保存に成功しました。0.12.1候補からの上書き更新で手動修正点が残り、旧自動検出データは再解析を求めました。いずれも署名済み候補、オフラインのx86_64エミュレータです。物理実機は未試験です。

同じアプリコードのGitHub ActionsはAndroid 11で53件、Android 15で54件成功しました。小さな顔が最後まで見つからない対照試験では、署名済み0.13.0候補が通常の確認だけで保存し、保存した全6コマで小さい顔の模様が残りました。この版のAPKを配布しません。[CI](https://github.com/Xenoah/androidapp-bokashi-tracker/actions/runs/48188629074)・[各試験の実測と対照試験](tests/v0.13.0/)・[実画面](screenshots/initial-review.png)

同じ生成素材で次版の先頭コマ確認と最低人数の機能を試験する。専用端末で `ANDROID_SERIAL=emulator-5554 bash tools/test_emulator.sh build/device-evidence` を実行する。

## v0.14.0

自動検出を最初に使うコマの確認を保存前に求めます。顔と全身に別々の最低人数を設定でき、不足したコマをすべて要確認にします。確認は解析した素材と編集内容に結び付け、修正後はもう一度確認します。自動検出を使わない手動区間はそのまま編集できます。

小さい顔が全編で検出されない2人の生成動画を署名済み候補で検査しました。最低人数を2にすると全6コマが要確認となり、全面モザイク後のMP4で小さい顔の画素の変化を確認しました。表示時刻6件とAAC72パケットが一致しました。Android 10で6件と写真・動画の操作2件、Android 15で4件が成功しました。初回は試験のエラー文言との比較が1件失敗し、実際の文言に直して再実行しました。APK本体の変更はありません。別の交差試験ではAI追跡が2コマでカメラの輪郭を覆い切らず、この版のAPKは配布を保留しています。物理実機は未試験です。[交差した2台の検証](tests/v0.14.0/lookalike-cameras/decoded.json)・[端末別の試験](tests/v0.14.0/)・[Android 10の実画面](screenshots/minimum-review.png)。GitHub Actionsのx86_64通常試験はAndroid 11で56件、Android 15で57件成功。Android 11ジョブ末尾のARM64追加試験が終了コード1となり、ジョブ全体は失敗です。[最初の実行ログ](https://github.com/Xenoah/androidapp-bokashi-tracker/actions/runs/48192046575)・[ABI指定と診断を追加した実行](https://github.com/Xenoah/androidapp-bokashi-tracker/actions/runs/48194122846)

配布用は公開タグのコミットで `BOKASHI_RELEASE_REF=v0.14.0 bash tools/package_release.sh build/distribution` を実行する。署名済み汎用APKで `tools/test_emulator.sh` を実行し、前回出力の中断・再開と正午JSTまでの配布確認を続ける。

## v0.15.0

書き出しの復旧時に、前回の未完成ファイルが端末に残っている間は、その保存先を保持して再実行を待ちます。公開済みの写真は保持し、別の編集や、所有する編集を特定できない旧版の出力は、現在の編集結果に表示しません。

Android 15で、削除件数0を返す試験用プロバイダーと、実際のMediaStoreに保存した写真で比較しました。0.14.0候補では未処理の保存先を失い、0.15.0候補では保存先を保持して再試行できました。最終候補で復旧、最小人数、OS時間上限、消灯中の書き出しを含む10件に成功しました。別の強制終了試験では未完成の行を破棄し、1080pの72コマとAAC283パケットを再保存しました。Android 10で写真と動画を画面から編集・保存した2件も成功しました。物理実機は未試験です。[試験側の削除失敗と実際の保存結果](tests/v0.15.0/)・[中断後のMP4照合](tests/v0.15.0/android15/process-loss/frame-audit.json)

任意の対象の追跡では、同じ外観のカメラが交差する生成動画で、2コマの輪郭がそれぞれ108画素ずつ枠外に残りました。レンズ付近にはモザイクがかかっています。この版はソースと試験記録を公開し、APKの配布を保留しました。[21コマの位置と保存後の画素](tests/v0.15.0/crossing/decoded.json)

タグ作成時のGitHub Actionsの状況はverify (30, arm64-v8a, arm64) failure、verify (35, x86_64, full) in_progress、verify (30, x86_64, full) in_progressです。[実行ログ](https://github.com/Xenoah/androidapp-bokashi-tracker/actions/runs/48196100945)

次版は似た物体が交差する部分の再解析、更新時の修正点保持、配布用署名APKの実通し試験を行う。

## v0.16.0

同じ外観の物体が交差したとき、ViTTrackの位置と局所的な模様照合の位置が離れた場合や、追跡枠の縦横比が大きく変わった場合に追跡を止めます。要確認区間を全面モザイクにするか、対象が再び見えたコマで枠を描き直せます。0.15.0からの上書き更新では手で描いた修正点を保持し、以前のAI追跡結果を再解析しました。[更新時の端末試験](tests/v0.16.0/upgrade-android10/result.json)

生成した2台のカメラが交差する21コマを、AI、軽量、修正点ありの3通りで保存しました。Android 10と15の署名済み候補で、対象の見えている部分が枠から外れた画素は0でした。修正点を置くと9〜14コマ目が要確認になり、15コマ目から選び直したカメラを追跡しました。各MP4をFFmpegで復号し、全面モザイクの細部、表示時刻、AAC125パケットを調べました。生成した駅の手提げの試験では12コマ中3コマが全面モザイクとなりました。[Android 10の画素照合](tests/v0.16.0/android10/crossing-audit.json)・[Android 15の画素照合](tests/v0.16.0/crossing-emulator-5560/decoded-latest.json)・[手提げの保存結果](tests/v0.16.0/android10/scene-audit.json)

Android 10では追跡・修正画面を含む5件、最低人数2件、写真と動画を画面から保存する2件に成功。Android 15では顔・全身それぞれの最低人数、消灯中の処理、OSの時間制限、未完成出力の復旧など6件に成功しました。さらに処理中の強制終了から72コマを再保存し、音声283パケットの一致を確認しました。[Android 15の復旧](tests/v0.16.0/android15/process-loss/frame-audit.json)

生成した駅の写真では、顔だけを検出して保存すると横顔の耳の一部が、全身だけでは手前の人物の靴先の一部が元の画素のまま残りました。このためこの版はソースと試験のみ公開しました。[保存したPNGでの照合](tests/v0.16.0/profile-baseline-verified/pixel-audit.json) 物理端末は未試験です。

タグ作成時点のGitHub Actionsはverify (35, x86_64, full) success、verify (30, arm64-v8a, arm64) failure、verify (30, x86_64, full) successです。[実行ログ](https://github.com/Xenoah/androidapp-bokashi-tracker/actions/runs/48197942684)

次の検証は横顔と広い姿勢の保存済みPNG、ARM64専用APKの推論、最終タグから生成した署名APKの全工程。

## v0.17.0

横向きの顔では、目と鼻の位置から向きを推定し、頬と耳の側に自動枠を広げます。全身は体の幅が広い姿勢で左右に余白を追加します。生成した駅の写真を顔のみ・全身のみで別々にPNGに保存し、事前に決めた顔3枠・全身4枠すべてが処理範囲に入ることを確認しました。Android 10の旧候補で元画像の細部が残った横顔の耳と靴先は、それぞれ150色と217色。0.17.0候補の同じ位置はAndroid 10と15で各1色でした。これはこの写真で測った結果です。[Android 10の画素](tests/v0.17.0/profile-android10/pixel-audit.json)・[Android 15の画素](tests/v0.17.0/profile-android15/pixel-audit.json)・[保存PNGの同じ位置を切り出した画像](tests/v0.17.0/exported-crops/)

0.16.0からの上書き更新では、手で描いた修正点を保ち、以前の自動解析結果を再解析しました。古い写真を開くと自動枠だけに余白を追加し、手動枠の位置を保持します。Android 10で追跡が外れた対象の再指定、最低人数、写真・動画の画面からの保存を試験しました。Android 15で画面消灯中の1080p保存、OSの処理時間制限、処理中の強制終了からの再保存を確認。FFmpegで72コマとAAC283パケットの時刻を照合しました。[更新試験](tests/v0.17.0/upgrade-android10/result.json)・[実画面の試験](tests/v0.17.0/review-android10/summary.json)・[中断後のMP4](tests/v0.17.0/android15/process-loss/frame-audit.json)

GitHub ActionsのAndroid 15でARM64専用デバッグAPKの端末内検出・追跡・動画出力を5件試験しました。x86_64エミュレータのARM命令変換を使用しています。Android 11の変換器は前版の補助試験でSIMD命令の解釈中にSIGILLを返しました。物理端末は未試験です。[Android 15のARM64ジョブ](https://github.com/Xenoah/androidapp-bokashi-tracker/actions/runs/48199783007/job/147948839612)・[Android 11の命令変換エラー](https://github.com/Xenoah/androidapp-bokashi-tracker/actions/runs/48197693440/job/147941676003)

配布用タグから `BOKASHI_RELEASE_REF=$(git rev-parse v0.17.0^{commit}) bash tools/package_release.sh <出力先>` で再ビルドし、`BOKASHI_TEST_RELEASE_APK=<汎用APK> ANDROID_SERIAL=<専用端末> bash tools/test_emulator.sh <試験先>` で端末試験とFFmpeg照合を行う。署名情報は外部の私有環境から渡す。

## v0.18.0

JPEGのEXIFで左右が反転する写真を、端末の「顔のみ」「全身のみ」の設定でそれぞれPNGに保存しました。v0.17.0では、幅広い姿勢の人物で靴の先端が枠を越えました。靴先の5×9画素は元画像40色、旧版の保存後35色、v0.18.0候補では1色でした。横顔の耳は保存後2色です。この生成素材の顔3枠と全身4枠すべてが出力の処理範囲内に入りました。[同じ座標で復号したPNGと集計](tests/v0.18.0/mirror/)

広い姿勢ほど左右に余白を追加します。過去の写真編集を再び開くと旧版の自動全身枠が広がります。動画は以前の全身検出結果を再解析し、保存した手動の修正点を引き継ぎます。v0.17.0の顔だけで解析した動画は継続して利用できます。

実測に使った端末はAndroid 10のx86_64エミュレータです。物理端末での動作、未収録の実写や高速に移動する対象の精度は未測定です。

配布用の公開タグに埋め込むリビジョンと同一のコミットからビルドする。署名済みAPKと端末のインストール済みAPKのSHA-256を照合する。次に、ネットワークを切った専用端末で `BOKASHI_TEST_RELEASE_APK=<汎用APK> ANDROID_SERIAL=<端末> bash tools/test_emulator.sh <記録先>` を実行する。ARM64専用は `tools/test_arm_bridge.sh`、実際のプロセス終了と再開は `tools/test_process_loss.sh` で再現できる。

## 2026年12月9日 11:15 JSTの配布確認

v0.18.0をGitHubの最新版として公開し、認証なしのAPIでもタグ・URL・添付0件を確認した。添付要求はHTTP 401。17個のタグを作成順のまま公開している。署名済み汎用APKをAndroid 10にオフラインで入れ、画面操作を含む11件と別の強制終了・再実行を確認した。消灯中の1080p書き出し、復旧後の書き出しはそれぞれ72コマ・AAC283パケットが一致した。汎用APK、チェックサム、試験ZIPは依頼者の保存先で再取得照合済み。[Release](https://github.com/Xenoah/androidapp-bokashi-tracker/releases/tag/v0.18.0)・[署名済み端末試験](tests/v0.18.0/tagged/)

旧v0.2.1は署名済み写真版で横顔の耳と靴先の漏れを確認。旧APKの提供を取り下げ、既存の配布キットは試験記録に差し替えた。[旧写真版の検査](tests/v0.2.1/legacy-bounds/)

ARM64はCIで展開内容28件がすべて一致する一時鍵の再ビルドを検査した。Android 15・16 KiBページで検出・追跡5件、消灯とOS時間上限の2件、および実際の強制終了からの回復を確認した。クラウドの別のAndroid 15に配布鍵のARM64専用APKを入れた初回検査は4件合格、動画保存時にOSの共有ボリュームがunmountableで1件失敗。物理端末は未試験。署名済みAPKの再試験には `BOKASHI_TEST_ARM64_APK=<ARM64専用APK> BOKASHI_SIGNED_TEST_APK=<同じ鍵の試験APK> ANDROID_SERIAL=<専用端末> bash tools/test_arm_bridge.sh <記録先>` を使う。

## 2026年12月9日 11:52 JSTの確認

配布鍵の汎用APKを新規導入したAndroid 10の通し試験65件が合格した。端末の元ログから集計を復元し、同じ実行で保存された動画・写真を再検査した。v0.17.0からの上書き更新では手動修正点を保持した。GitHubの独立したARM64 releaseビルドは一時鍵で署名し、配布APKと展開後の全28ファイルが一致した。16 KiBページのAndroid 15で通し試験66件とプロセス中断後の再保存が成功した。配布鍵のARM64専用APKと汎用APK、チェックサム、試験記録は依頼者の保存先から再取得して照合した。[通し試験・更新・書き出しの検査記録](tests/v0.18.0/tagged/)・[ARM64のCI](https://github.com/Xenoah/androidapp-bokashi-tracker/actions/runs/48212746040)

公開Releaseへの添付はHTTP 401。公開されたAPKは0件。物理端末、長時間の省電力制御、実写一般の精度は未測定。実機で検査する際は配布APKのハッシュを照合し、生成素材で写真・動画保存、消灯、追跡が外れた区間の再指定を確認する。

別のAndroid 11（4 KiB、ARM命令変換）にも配布鍵のARM64専用APKをオフラインで入れ、インストール先のSHA-256が配布物と一致しました。この環境での写真・動画の保存までの通し試験は期限内に確認できませんでした。[配布鍵ARM64の端末記録](tests/v0.18.0/tagged/arm64-android11.json)

## 2026年12月9日 15時台の再開

v0.18.0のARM64配布鍵APKで、Android 11の共有ストレージから動画を選び、2か所のキーフレーム、キャンセル・再実行、書き出し、最後までの再生が成功。36コマのモザイクとAAC142パケットを確認。同じゲストのViTは命令変換のSIGILLが発生し、この操作では軽量追跡を使用。通常認証でのRelease添付の再試行はHTTP 401。次の版ではAndroidの共有シートからのオフライン解析を検査中。[再開時の端末試験](tests/v0.18.0/tagged/arm64-picked/)
