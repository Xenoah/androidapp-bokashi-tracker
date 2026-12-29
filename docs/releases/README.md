# 配布履歴

## v0.22.0 振り向き追跡

正式署名済みの [ARM64版（35.6 MB）](https://github.com/Xenoah/androidapp-bokashi-tracker/releases/download/v0.22.0/bokashi-0.22.0-arm64.apk) または [汎用版（157.7 MB）](https://github.com/Xenoah/androidapp-bokashi-tracker/releases/download/v0.22.0/bokashi-0.22.0.apk) をダウンロードできます。2026-12-29にGitHub Releaseへの添付を修復し、双方を公開URLから再取得してSHA-256一致を確認しました。[検証結果](../tests/v0.22.0/)・[Release](https://github.com/Xenoah/androidapp-bokashi-tracker/releases/tag/v0.22.0)

## GitHub Releasesの配布状況

動画版の旧APKは配布を保留しています。2人が写る生成動画で、小さな顔が初めて検出される前の3コマを要確認にせず保存できました。0.12.1候補の署名済みAPKで再現し、保存MP4の画素をFFmpegでも確認しました。 v0.8.0〜v0.12.0にも同じ判定があるため、以前用意した配布キットからの公開を停止しました。[再現試験](../tests/initial-face-baseline/README.md)

v0.21.0（旧版）では動画の要確認区間を選び、前後への枠の反映と区間だけの全面モザイクを使えます。GitHubのAPK添付先はHTTP 401を返しました。正式署名のARM64版と汎用版は依頼者のLibraryに保存し、再取得したファイルを全バイト照合しました。[Release](https://github.com/Xenoah/androidapp-bokashi-tracker/releases/tag/v0.21.0)・[実画面と試験](../tests/v0.21.0/)

| タグ | 主な変更 | APK |
| --- | --- | --- |
| [v0.1.0](https://github.com/Xenoah/androidapp-bokashi-tracker/tree/v0.1.0) | 手動の写真編集 | 透明画素の問題があるため履歴のみ |
| [v0.2.0](https://github.com/Xenoah/androidapp-bokashi-tracker/tree/v0.2.0) | 顔・全身の写真検出 | 透明画素の問題があるため履歴のみ |
| [v0.2.1](https://github.com/Xenoah/androidapp-bokashi-tracker/tree/v0.2.1) | 半透明PNGの修正 | [横顔と広い姿勢で輪郭が残ったため保留](../tests/v0.2.1/legacy-bounds/) |
| [v0.6.2](https://github.com/Xenoah/androidapp-bokashi-tracker/tree/v0.6.2) | 動画の追跡・焼き付け・複数音声 | 鏡像・編集済み入力での表示の問題があるため履歴のみ |
| [v0.7.0](https://github.com/Xenoah/androidapp-bokashi-tracker/tree/v0.7.0) | 小さい顔・消灯中の保存 | 編集済み入力の連続表示の問題があるため履歴のみ |
| [v0.8.0](https://github.com/Xenoah/androidapp-bokashi-tracker/tree/v0.8.0) | 鏡像・編集済み動画の連続確認 | 冒頭の未検出による配布保留 |
| [v0.9.0](https://github.com/Xenoah/androidapp-bokashi-tracker/tree/v0.9.0) | 48メガピクセル写真の保存 | 冒頭の未検出による配布保留 |
| [v0.10.0](https://github.com/Xenoah/androidapp-bokashi-tracker/tree/v0.10.0) | 重なる顔枠と全身枠の個別編集 | 冒頭の未検出による配布保留 |
| [v0.11.0](https://github.com/Xenoah/androidapp-bokashi-tracker/tree/v0.11.0) | SDR色行列・フルレンジ・片方の顔の遮蔽を検証 | 冒頭の未検出による配布保留 |
| [v0.12.0](https://github.com/Xenoah/androidapp-bokashi-tracker/tree/v0.12.0) | 連続プレビューと保存モザイクの画素を一致させる処理 | 冒頭の未検出による配布保留 |
| [v0.12.1](https://github.com/Xenoah/androidapp-bokashi-tracker/tree/v0.12.1) | Android 11のAVC色信号と高速端末での中断試験 | 冒頭の未検出による配布保留 |
| [v0.13.0](https://github.com/Xenoah/androidapp-bokashi-tracker/tree/v0.13.0) | 初回未検出の遡及確認 | 全編で小さい顔が未検出のため保留 |
| [v0.14.0](https://github.com/Xenoah/androidapp-bokashi-tracker/tree/v0.14.0) | 最低人数・最初の自動検出コマの確認 | 似た物体の交差で輪郭が残るため保留 |
| [v0.15.0](https://github.com/Xenoah/androidapp-bokashi-tracker/tree/v0.15.0) | 保存先の復旧 | 交差時の輪郭のため保留 |
| [v0.16.0](https://github.com/Xenoah/androidapp-bokashi-tracker/tree/v0.16.0) | 交差時の追跡中断と再指定 | 横顔と広い姿勢の自動枠が一部不足するため保留 |
| [v0.17.0](https://github.com/Xenoah/androidapp-bokashi-tracker/tree/v0.17.0) | 横顔・広い姿勢の枠、旧編集の再確認 | 鏡像写真で靴先が一部残ったため履歴のみ |
| [v0.18.0](https://github.com/Xenoah/androidapp-bokashi-tracker/tree/v0.18.0) | 反転写真を含む全身枠と旧編集の復元 | 配布APKの検証記録は版別の試験ページ参照 |
| [v0.19.0](https://github.com/Xenoah/androidapp-bokashi-tracker/tree/v0.19.0) | 共有から解析、動画の要確認区間一覧 | [共有中にホームから戻るときの問題で保留](../tests/v0.19.0/android11-launcher-regression.json) |
| [v0.19.1](https://github.com/Xenoah/androidapp-bokashi-tracker/releases/tag/v0.19.1) | 共有した素材へ復帰、実際のコールド・起動中の共有を確認 | [配布用APKの試験と実画面](../tests/v0.19.1/) |
| [v0.19.2](https://github.com/Xenoah/androidapp-bokashi-tracker/releases/tag/v0.19.2) | ホーム・写真と動画の共有先・処理通知のアイコンを更新 | [署名済みAPKの更新試験と実画面](../tests/v0.19.2/) |
| [v0.20.0](https://github.com/Xenoah/androidapp-bokashi-tracker/releases/tag/v0.20.0) | 素材選択から顔を自動検出・モザイク表示 | [署名済みAPKの試験と実画面](../tests/v0.20.0/) |
| [v0.21.0](https://github.com/Xenoah/androidapp-bokashi-tracker/releases/tag/v0.21.0) | 動画の要確認区間をまとめて修正 | [配布用APKの実画面と保存結果](../tests/v0.21.0/) |
| [v0.22.0](https://github.com/Xenoah/androidapp-bokashi-tracker/releases/tag/v0.22.0) | 振り向き時の頭の追跡 | [ARM64版（35.6 MB）](https://github.com/Xenoah/androidapp-bokashi-tracker/releases/download/v0.22.0/bokashi-0.22.0-arm64.apk) または [汎用版（157.7 MB）](https://github.com/Xenoah/androidapp-bokashi-tracker/releases/download/v0.22.0/bokashi-0.22.0.apk)・[検証結果](../tests/v0.22.0/) |

配布用APKの署名証明書、ファイルのSHA-256、公開タグとビルド元の対応を記録しました。初期の半透明PNGでは元の模様が透ける場合があります。旧動画版にはプレビューと編集位置が一致しない入力があります。[署名とチェックサム](verified-apks.json)

実画面と試験記録は、表の各タグの `docs/screenshots` と `docs/tests` にあります。端末試験はAndroidエミュレータで実行しています。GitHub Actionsの記録は実行ごとに確認できます。[Actions](https://github.com/Xenoah/androidapp-bokashi-tracker/actions)

v0.10.0の配布APKはAndroid 11の端末試験44件が最終試行で合格しました。再試行は1件です。実際の処理中にプロセスを終了し、保存済みの編集計画から再度1080p全72コマを保存しました。[端末試験とFFmpeg検査](../tests/v0.10.0/tagged-android11/test-summary.json)・[配布物の照合](../tests/v0.10.0/tagged-android11/distribution.json)

Android 11のオフライン試験でも、v0.12.0候補の8件が合格しました。同じ端末上で修正前と修正後を比較し、2枠のモザイクの表示と保存後の平均誤差は15.268から1.536／255になりました。映像36コマと音声142パケットの時刻も一致しました。 一方、v0.12.0タグのGitHub ActionsはAndroid 11が49件中47件、Android 15が50件中47件の合格でした。Android 11の高速化エミュレータでは、フルレンジSDRの保存後に色票の最大チャンネル誤差が16／255でした。Android 15では、書き出しが先に終わって消灯中の処理を確認できない試行がありました。両方の環境で写真編集のUI操作にも失敗がありました。 [Android 11の試験](../tests/v0.12.0/android11/summary.json)・[FFmpegによる画素照合](../verification/v0.12.0/android11/baked-audit.json)・[タグのGitHub Actions](https://github.com/Xenoah/androidapp-bokashi-tracker/actions/runs/48177632745)

v0.12.0の署名済み汎用APKをAndroid 15 AOSP ATDでも検査しました。オフラインの3件が合格し、OSから実際に通知されたバックグラウンド処理上限の後、編集内容を保持して再実行できました。色票4本と、連続プレビューから保存した36コマ・AAC142パケットをFFmpegで検査しました。 [Android 15の試験](../tests/v0.12.0/signed-android15/summary.json)・[画素の照合](../verification/v0.12.0/signed-android15/baked-audit.json)

v0.11.0の旧署名済みAPKはAndroid 10の端末試験48件が最終試行で合格しました。再試行は0件です。実際の処理中にプロセスを終了し、保存済みの編集計画から再度1080p全72コマを保存しました。[端末試験とFFmpeg検査](../tests/v0.11.0/tagged-android10/test-summary.json)・[配布物の照合](../tests/v0.11.0/tagged-android10/distribution.json)

この48件は当時のテスト項目です。後から加えた冒頭の小さい顔の回帰試験については、上記の配布保留を適用しています。

v0.12.1と同一コミットのGitHub Actionsでは、Android 11の49件・Android 15の50件と、別工程のFFmpeg検査・プロセス終了後の復旧が合格しました。この版に冒頭の顔の修正は含まれません。[CI実行結果](https://github.com/Xenoah/androidapp-bokashi-tracker/actions/runs/48186876613)・[件数と4色票の結果](../tests/v0.12.1/ci/result.json)

v0.12.0の旧署名済みAPKはAndroid 10の端末試験49件が最終試行で合格しました。再試行は0件です。実際の処理中にプロセスを終了し、保存済みの編集計画から再度1080p全72コマを保存しました。[端末試験とFFmpeg検査](../tests/v0.12.0/tagged-android10/test-summary.json)・[配布物の照合](../tests/v0.12.0/tagged-android10/distribution.json)

後から追加した2人目の冒頭の顔については、v0.12.0タグの署名済み汎用APKでも実際の未加工部分を確認しました。配布保留を継続します。[追加した試験の保存画素](../tests/initial-face-baseline/v0.12.0-android10.json)

## v0.13.0

後から初めて検出された顔を含む生成動画で、先頭の3コマを要確認として保存前に止め、全面モザイクを指定したMP4を独立に検査しました。Android 10で写真、動画のファイル選択、登場位置の修正、通知に移った後の保存の4件に成功。Android 15では消灯中の1080p書き出しやOSの処理時間上限を含む6件、別途プロセスを強制終了した後の再保存に成功しました。0.12.1候補からの上書き更新で手動修正点が残り、旧自動検出データは再解析を求めました。いずれも署名済み候補、オフラインのx86_64エミュレータです。物理実機は未試験です。

同じアプリコードのGitHub ActionsはAndroid 11で53件、Android 15で54件成功しました。小さな顔が最後まで見つからない対照試験では、署名済み0.13.0候補が通常の確認だけで保存し、保存した全6コマで小さい顔の模様が残りました。この版のAPKを配布しません。[CI](https://github.com/Xenoah/androidapp-bokashi-tracker/actions/runs/48188629074)・[各試験の実測と対照試験](../tests/v0.13.0/)・[実画面](../screenshots/initial-review.png)

## v0.14.0

自動検出を最初に使うコマの確認を保存前に求めます。顔と全身に別々の最低人数を設定でき、不足したコマをすべて要確認にします。確認は解析した素材と編集内容に結び付け、修正後はもう一度確認します。自動検出を使わない手動区間はそのまま編集できます。

小さい顔が全編で検出されない2人の生成動画を署名済み候補で検査しました。最低人数を2にすると全6コマが要確認となり、全面モザイク後のMP4で小さい顔の画素の変化を確認しました。表示時刻6件とAAC72パケットが一致しました。Android 10で6件と写真・動画の操作2件、Android 15で4件が成功しました。初回は試験のエラー文言との比較が1件失敗し、実際の文言に直して再実行しました。APK本体の変更はありません。別の交差試験ではAI追跡が2コマでカメラの輪郭を覆い切らず、この版のAPKは配布を保留しています。物理実機は未試験です。[交差した2台の検証](../tests/v0.14.0/lookalike-cameras/decoded.json)・[端末別の試験](../tests/v0.14.0/)・[Android 10の実画面](../screenshots/minimum-review.png)。GitHub Actionsのx86_64通常試験はAndroid 11で56件、Android 15で57件成功。Android 11ジョブ末尾のARM64追加試験が終了コード1となり、ジョブ全体は失敗です。[最初の実行ログ](https://github.com/Xenoah/androidapp-bokashi-tracker/actions/runs/48192046575)・[ABI指定と診断を追加した実行](https://github.com/Xenoah/androidapp-bokashi-tracker/actions/runs/48194122846)

## v0.15.0

書き出しの復旧時に、前回の未完成ファイルが端末に残っている間は、その保存先を保持して再実行を待ちます。公開済みの写真は保持し、別の編集や、所有する編集を特定できない旧版の出力は、現在の編集結果に表示しません。

Android 15で、削除件数0を返す試験用プロバイダーと、実際のMediaStoreに保存した写真で比較しました。0.14.0候補では未処理の保存先を失い、0.15.0候補では保存先を保持して再試行できました。最終候補で復旧、最小人数、OS時間上限、消灯中の書き出しを含む10件に成功しました。別の強制終了試験では未完成の行を破棄し、1080pの72コマとAAC283パケットを再保存しました。Android 10で写真と動画を画面から編集・保存した2件も成功しました。物理実機は未試験です。[試験側の削除失敗と実際の保存結果](../tests/v0.15.0/)・[中断後のMP4照合](../tests/v0.15.0/android15/process-loss/frame-audit.json)

任意の対象の追跡では、同じ外観のカメラが交差する生成動画で、2コマの輪郭がそれぞれ108画素ずつ枠外に残りました。レンズ付近にはモザイクがかかっています。この版はソースと試験記録を公開し、APKの配布を保留しました。[21コマの位置と保存後の画素](../tests/v0.15.0/crossing/decoded.json)

タグ作成時のGitHub Actionsの状況はverify (30, arm64-v8a, arm64) failure、verify (35, x86_64, full) in_progress、verify (30, x86_64, full) in_progressです。[実行ログ](https://github.com/Xenoah/androidapp-bokashi-tracker/actions/runs/48196100945)

## v0.16.0

同じ外観の物体が交差したとき、ViTTrackの位置と局所的な模様照合の位置が離れた場合や、追跡枠の縦横比が大きく変わった場合に追跡を止めます。要確認区間を全面モザイクにするか、対象が再び見えたコマで枠を描き直せます。0.15.0からの上書き更新では手で描いた修正点を保持し、以前のAI追跡結果を再解析しました。[更新時の端末試験](../tests/v0.16.0/upgrade-android10/result.json)

生成した2台のカメラが交差する21コマを、AI、軽量、修正点ありの3通りで保存しました。Android 10と15の署名済み候補で、対象の見えている部分が枠から外れた画素は0でした。修正点を置くと9〜14コマ目が要確認になり、15コマ目から選び直したカメラを追跡しました。各MP4をFFmpegで復号し、全面モザイクの細部、表示時刻、AAC125パケットを調べました。生成した駅の手提げの試験では12コマ中3コマが全面モザイクとなりました。[Android 10の画素照合](../tests/v0.16.0/android10/crossing-audit.json)・[Android 15の画素照合](../tests/v0.16.0/crossing-emulator-5560/decoded-latest.json)・[手提げの保存結果](../tests/v0.16.0/android10/scene-audit.json)

Android 10では追跡・修正画面を含む5件、最低人数2件、写真と動画を画面から保存する2件に成功。Android 15では顔・全身それぞれの最低人数、消灯中の処理、OSの時間制限、未完成出力の復旧など6件に成功しました。さらに処理中の強制終了から72コマを再保存し、音声283パケットの一致を確認しました。[Android 15の復旧](../tests/v0.16.0/android15/process-loss/frame-audit.json)

生成した駅の写真では、顔だけを検出して保存すると横顔の耳の一部が、全身だけでは手前の人物の靴先の一部が元の画素のまま残りました。このためこの版はソースと試験のみ公開しました。[保存したPNGでの照合](../tests/v0.16.0/profile-baseline-verified/pixel-audit.json) 物理端末は未試験です。

タグ作成時点のGitHub Actionsはverify (35, x86_64, full) success、verify (30, arm64-v8a, arm64) failure、verify (30, x86_64, full) successです。[実行ログ](https://github.com/Xenoah/androidapp-bokashi-tracker/actions/runs/48197942684)

## v0.17.0

横向きの顔では、目と鼻の位置から向きを推定し、頬と耳の側に自動枠を広げます。全身は体の幅が広い姿勢で左右に余白を追加します。生成した駅の写真を顔のみ・全身のみで別々にPNGに保存し、事前に決めた顔3枠・全身4枠すべてが処理範囲に入ることを確認しました。Android 10の旧候補で元画像の細部が残った横顔の耳と靴先は、それぞれ150色と217色。0.17.0候補の同じ位置はAndroid 10と15で各1色でした。これはこの写真で測った結果です。[Android 10の画素](../tests/v0.17.0/profile-android10/pixel-audit.json)・[Android 15の画素](../tests/v0.17.0/profile-android15/pixel-audit.json)・[保存PNGの同じ位置を切り出した画像](../tests/v0.17.0/exported-crops/)

0.16.0からの上書き更新では、手で描いた修正点を保ち、以前の自動解析結果を再解析しました。古い写真を開くと自動枠だけに余白を追加し、手動枠の位置を保持します。Android 10で追跡が外れた対象の再指定、最低人数、写真・動画の画面からの保存を試験しました。Android 15で画面消灯中の1080p保存、OSの処理時間制限、処理中の強制終了からの再保存を確認。FFmpegで72コマとAAC283パケットの時刻を照合しました。[更新試験](../tests/v0.17.0/upgrade-android10/result.json)・[実画面の試験](../tests/v0.17.0/review-android10/summary.json)・[中断後のMP4](../tests/v0.17.0/android15/process-loss/frame-audit.json)

GitHub ActionsのAndroid 15でARM64専用デバッグAPKの端末内検出・追跡・動画出力を5件試験しました。x86_64エミュレータのARM命令変換を使用しています。Android 11の変換器は前版の補助試験でSIMD命令の解釈中にSIGILLを返しました。物理端末は未試験です。[Android 15のARM64ジョブ](https://github.com/Xenoah/androidapp-bokashi-tracker/actions/runs/48199783007/job/147948839612)・[Android 11の命令変換エラー](https://github.com/Xenoah/androidapp-bokashi-tracker/actions/runs/48197693440/job/147941676003)

## v0.18.0

JPEGのEXIFで左右が反転する写真を、端末の「顔のみ」「全身のみ」の設定でそれぞれPNGに保存しました。v0.17.0では、幅広い姿勢の人物で靴の先端が枠を越えました。靴先の5×9画素は元画像40色、旧版の保存後35色、v0.18.0候補では1色でした。横顔の耳は保存後2色です。この生成素材の顔3枠と全身4枠すべてが出力の処理範囲内に入りました。[同じ座標で復号したPNGと集計](../tests/v0.18.0/mirror/)

広い姿勢ほど左右に余白を追加します。過去の写真編集を再び開くと旧版の自動全身枠が広がります。動画は以前の全身検出結果を再解析し、保存した手動の修正点を引き継ぎます。v0.17.0の顔だけで解析した動画は継続して利用できます。

実測に使った端末はAndroid 10のx86_64エミュレータです。物理端末での動作、未収録の実写や高速に移動する対象の精度は未測定です。

Android 15では16 KiBページのx86_64エミュレータで、ARM64専用デバッグAPKの顔・全身・追跡・保存を5件検証しました。4 GiB設定で全件合格しました。[GitHub Actions](https://github.com/Xenoah/androidapp-bokashi-tracker/actions/runs/48203496155)
