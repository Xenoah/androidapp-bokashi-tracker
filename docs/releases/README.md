# 配布履歴

## GitHub Releasesの配布状況

動画版の旧APKは配布を保留しています。2人が写る生成動画で、小さな顔が初めて検出される前の3コマを要確認にせず保存できました。0.12.1候補の署名済みAPKで再現し、保存MP4の画素をFFmpegでも確認しました。 v0.8.0〜v0.12.0にも同じ判定があるため、以前用意した配布キットからの公開を停止しました。[再現試験](../tests/initial-face-baseline/README.md)

11個のソースタグを古い順に公開しました。6版のReleaseは下書きです。GitHubの添付サーバーが認証エラー（HTTP 401）を返したため、公開済みのRelease・添付APKはいずれも0件です。署名済みの手元のAPKと、GitHubにあるコード・実画面・ローカル試験記録の対応は下表を参照してください。

| タグ | 主な変更 | APK |
| --- | --- | --- |
| [v0.1.0](https://github.com/Xenoah/androidapp-bokashi-tracker/tree/v0.1.0) | 手動の写真編集 | 透明画素の問題があるため履歴のみ |
| [v0.2.0](https://github.com/Xenoah/androidapp-bokashi-tracker/tree/v0.2.0) | 顔・全身の写真検出 | 透明画素の問題があるため履歴のみ |
| [v0.2.1](https://github.com/Xenoah/androidapp-bokashi-tracker/tree/v0.2.1) | 半透明PNGの修正 | 署名済み写真版 |
| [v0.6.2](https://github.com/Xenoah/androidapp-bokashi-tracker/tree/v0.6.2) | 動画の追跡・焼き付け・複数音声 | 鏡像・編集済み入力での表示の問題があるため履歴のみ |
| [v0.7.0](https://github.com/Xenoah/androidapp-bokashi-tracker/tree/v0.7.0) | 小さい顔・消灯中の保存 | 編集済み入力の連続表示の問題があるため履歴のみ |
| [v0.8.0](https://github.com/Xenoah/androidapp-bokashi-tracker/tree/v0.8.0) | 鏡像・編集済み動画の連続確認 | 冒頭の未検出による配布保留 |
| [v0.9.0](https://github.com/Xenoah/androidapp-bokashi-tracker/tree/v0.9.0) | 48メガピクセル写真の保存 | 冒頭の未検出による配布保留 |
| [v0.10.0](https://github.com/Xenoah/androidapp-bokashi-tracker/tree/v0.10.0) | 重なる顔枠と全身枠の個別編集 | 冒頭の未検出による配布保留 |
| [v0.11.0](https://github.com/Xenoah/androidapp-bokashi-tracker/tree/v0.11.0) | SDR色行列・フルレンジ・片方の顔の遮蔽を検証 | 冒頭の未検出による配布保留 |
| [v0.12.0](https://github.com/Xenoah/androidapp-bokashi-tracker/tree/v0.12.0) | 連続プレビューと保存モザイクの画素を一致させる処理 | 冒頭の未検出による配布保留 |
| [v0.12.1](https://github.com/Xenoah/androidapp-bokashi-tracker/tree/v0.12.1) | Android 11のAVC色信号と高速端末での中断試験 | 冒頭の未検出による配布保留 |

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
