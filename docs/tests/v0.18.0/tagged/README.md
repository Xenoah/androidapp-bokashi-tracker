# v0.18.0 配布用APKの試験

Android 10のネットワークを切り、インストールした汎用APKのSHA-256を配布ファイルと照合しました。写真サンプルで顔と全身を同時に検出し、手動枠を追加して、900×600のPNGとして保存しました。生成した4人の写真では、通常・EXIF左右反転ともに顔3枠・全身4枠が収まっています。[実画面](screenshots/)・[通常の保存画素](profile-audit.json)・[反転した保存画素](mirror-profile-audit.json)・[端末上のAPK照合](environment.txt)

タグ固定のGitHub ActionsではAndroid 11のx86_64で65件、Android 15のx86_64で66件、Android 15のARM命令変換で5件を実行しました。別ジョブで16 KiBページ・4 GiBメモリのAndroid 15でもARM命令変換の5件が合格しました。いずれもデバッグビルドです。物理端末は未試験です。[3ジョブの結果](github-actions.json)・[16 KiBの結果](github-actions-arm64-16k.json)

署名済み汎用APKとARM64専用APKは28個の共通エントリがすべて一致します。両者はAPK自体のSHA-256が異なります。[共有する実行コードとモデル](common-arm64-payload.json)・[配布APKのSHA-256](SHA256SUMS)

動画サンプルでカメラの枠を追跡し、処理中にホームへ戻りました。アプリを再び開いて範囲を確認し、書き出したMP4を結果画面で再生しました。FFmpegで3秒・36コマを復号し、音声142パケットが入力と一致、映像の最大時刻差は0秒でした。[実画面](screenshots/)・[生成素材を加工したMP4](camera-export.mp4)・[画素と時刻の検査](editor-audit.json)

Android 15のCIでv0.17.0をインストールし、顔と全身を有効にして動画に手動枠を追加してからv0.18.0に更新しました。インストール日時・編集ID・手動枠を維持し、旧全身プランを破棄して再解析する手順が通りました。両APKには同じCI用デバッグ鍵を使いました。[上書き更新の試験](github-actions-upgrade.json)

似たカメラが交差する生成動画で追跡が中断し、編集画面で再指定して保存できました。AI追跡・軽量追跡・修正点の再指定を各21コマで検査し、対象輪郭に設定した許容範囲を外れたコマは0でした。別の6コマの動画では、最低人数2人を指定し、1人しか検出できない全6コマが要確認になりました。[追跡ロスト](screenshots/crossing-lost.png)・[再指定](screenshots/crossing-anchor.png)・[編集後の動画](crossing-editor.mp4)・[輪郭の照合](crossing-audit.json)・[未検出コマの照合](minimum-audit.json)
