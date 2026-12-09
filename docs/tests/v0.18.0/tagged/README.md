# v0.18.0 配布用APKの試験

Android 10のネットワークを切り、インストールした汎用APKのSHA-256を配布ファイルと照合しました。写真サンプルで顔と全身を同時に検出し、手動枠を追加して、900×600のPNGとして保存しました。生成した4人の写真では、通常・EXIF左右反転ともに顔3枠・全身4枠が収まっています。[実画面](screenshots/)・[通常の保存画素](profile-audit.json)・[反転した保存画素](mirror-profile-audit.json)・[端末上のAPK照合](environment.txt)

タグ固定のGitHub ActionsではAndroid 11のx86_64で65件、Android 15のx86_64で66件、Android 15のARM命令変換で5件を実行しました。別ジョブで16 KiBページ・4 GiBメモリのAndroid 15でもARM命令変換の5件が合格しました。いずれもデバッグビルドです。物理端末は未試験です。[3ジョブの結果](github-actions.json)・[16 KiBの結果](github-actions-arm64-16k.json)

署名済み汎用APKとARM64専用APKは28個の共通エントリがすべて一致します。両者はAPK自体のSHA-256が異なります。[共有する実行コードとモデル](common-arm64-payload.json)・[配布APKのSHA-256](SHA256SUMS)

動画サンプルでカメラの枠を追跡し、処理中にホームへ戻りました。アプリを再び開いて範囲を確認し、書き出したMP4を結果画面で再生しました。FFmpegで3秒・36コマを復号し、音声142パケットが入力と一致、映像の最大時刻差は0秒でした。[実画面](screenshots/)・[生成素材を加工したMP4](camera-export.mp4)・[画素と時刻の検査](editor-audit.json)

Android 15のCIでv0.17.0をインストールし、顔と全身を有効にして動画に手動枠を追加してからv0.18.0に更新しました。インストール日時・編集ID・手動枠を維持し、旧全身プランを破棄して再解析する手順が通りました。両APKには同じCI用デバッグ鍵を使いました。[上書き更新の試験](github-actions-upgrade.json)

似たカメラが交差する生成動画で追跡が中断し、編集画面で再指定して保存できました。AI追跡・軽量追跡・修正点の再指定を各21コマで検査し、対象輪郭に設定した許容範囲を外れたコマは0でした。別の6コマの動画では、最低人数2人を指定し、1人しか検出できない全6コマが要確認になりました。[追跡ロスト](screenshots/crossing-lost.png)・[再指定](screenshots/crossing-anchor.png)・[編集後の動画](crossing-editor.mp4)・[輪郭の照合](crossing-audit.json)・[未検出コマの照合](minimum-audit.json)

Android 10の署名済み汎用APKで重点11件を実行しました。1080pの生成動画を書き出してから画面を消し、46.1秒間の消灯を継続しました。全72コマの処理が終わった時点でも画面は消えており、CPUを起こしておくロックは解放されました。保存したAAC音声283パケットと時刻が入力と一致しました。[11件の内訳](focused/summary.json)・[画面とロックの状態](focused/screen/screen-off.json)・[保存動画の照合](focused/screen-audit.json)

同じ汎用APKで生成写真（900×600）の2人を検出すると、顔2枠と全身2枠が出ました。正解の全身枠との重なり（IoU）は0.778と0.848でした。別の1人の写真では顔1枠・全身候補4枠が出ており、余分な枠は編集画面で削除できます。x86_64のソフトウェアエミュレータでの処理時間は前者73.1秒、後者58.4秒でした。同じホストで別のエミュレータも実行中でした。実機の処理時間と、一般の写真に対する検出率は未測定です。[汎用APKの実測ログ](metrics-emulator-5562.txt)・[JVMユニットテスト23件](jvm-tests.json)

書き出しが4%まで進み、未公開の出力行ができたところで、ホストから実際にアプリを強制終了しました。アプリを開き直すと途中の出力は消え、レビュー済み72コマの編集が残っていました。同じ編集から新しいMP4に保存し直し、1080p全72コマとAAC283パケットを検査しました。[中断時の記録](focused/process-loss/before-stop.txt)・[復旧結果](focused/process-loss/process-loss.json)・[保存した動画の照合](focused/process-loss/frame-audit.json)

GitHub Actionsで公開タグからARM64のreleaseビルドを独立に作成し、CI専用の一時鍵で署名しました。APKを展開した28エントリは、配布用APKとすべてSHA-256が一致しました。この再ビルドを16 KiBページのAndroid 15にオフラインでインストールし、検出、複数対象の追跡、遅れて現れた顔の保護を含む5件が合格しました。[比較結果とジョブ](github-actions-production.json)・[再ビルドのCI](https://github.com/Xenoah/androidapp-bokashi-tracker/actions/runs/48209581621)

同じタグの独立ビルドで、Android 15が実際に通知するメディア処理時間の上限を発生させ、編集の保持と再実行を確かめました。消灯中の書き出しと処理途中の強制終了後の保存も、各72コマとAAC283パケットを照合しました。[Android 15の7件と強制終了後の検査](https://github.com/Xenoah/androidapp-bokashi-tracker/actions/runs/48209884124)

Android 10で配布鍵のv0.17.0からv0.18.0に上書き更新しました。初回インストール日時・編集ID・手動修正点を保持し、古い全身解析を破棄して再解析しました。冒頭3コマは再解析後に要確認になりました。[端末の更新結果](signed-upgrade/result.json)

配布用の署名済み汎用APKを新規インストールしたAndroid 10で、通し試験65件がすべて合格しました。端末の試験時間は71分5秒でした。実行中の収集スクリプトに変更が入ったため最初の集計に失敗しました。保存済みの完全な端末出力を使って65件を再集計しました。[65件の実行ログ](full/android-test.txt)・[個別の結果](full/test-summary.json)

ARM64専用APKはGitHub上で独立に署名したreleaseビルドの28ファイルが配布用APKとすべて一致しました。Android 15・16 KiBの命令変換環境で、写真・動画の選択から再生までの66件と、実際の強制終了からの再保存を検査しました。クラウドの配布鍵APKでは別に4件が合格し、共有ストレージをマウントできないゲストで1件の保存に失敗しました。[ARM64の通し試験](github-actions-full-production.json)・[配布鍵APKの初回記録](arm64-first-attempt.json)

通し試験後、端末に残した同じ実行のファイルを取り出し、復号したフレームと音声を再検査しました。1分の可変フレームレート動画は720コマ・AAC 2,814パケット、強制終了後に再保存した1080p動画は72コマ・AAC 283パケットが一致しました。保存完了の通知では「Movies/Bokashi」に保存したことを確認できます。[長尺動画の照合](full/long-audit.json)・[強制終了後の照合](full/process-loss/frame-audit.json)・[署名済みAPKの保存完了通知](screenshots/saved-notification.png)

通知パネルを開いて解析の文言を画面から読み取る追加試験では、System UIから該当の表示を取得できませんでした。OSの通知記録では「動画を解析中　53 / 720フレーム」を確認しました。上の保存完了通知の画像は、書き出し完了後の実画面です。

別のAndroid 11（4 KiB、ARM命令変換）にも配布鍵のARM64専用APKをオフラインで入れ、インストール先のSHA-256が配布物と一致しました。この環境での写真・動画の保存までの通し試験は期限内に確認できませんでした。[Android 11の配布APK記録](arm64-android11.json)

Android 10でホーム画面に戻った後、署名済み汎用APKの進捗通知をOSから読み取りました。進捗通知に登録されたキャンセル操作を試験から呼び出し、ジョブが中断され、同じ編集IDが残り、出力が公開されないことを確認しました。[通知と中断結果](notification/notification-result.json)

共有ストレージが使える別のAndroid 11で、配布鍵のARM64専用APKによる動画選択、手動指定、軽量追跡、保存、再生までを確認しました。[ARM64配布APKの実画面・保存動画・限界](arm64-picked/)
