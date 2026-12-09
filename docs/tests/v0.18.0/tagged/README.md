# v0.18.0 配布用APKの試験

Android 10のネットワークを切り、インストールした汎用APKのSHA-256を配布ファイルと照合しました。写真サンプルで顔と全身を同時に検出し、手動枠を追加して、900×600のPNGとして保存しました。生成した4人の写真では、通常・EXIF左右反転ともに顔3枠・全身4枠が収まっています。[実画面](screenshots/)・[通常の保存画素](profile-audit.json)・[反転した保存画素](mirror-profile-audit.json)・[端末上のAPK照合](environment.txt)

タグ固定のGitHub ActionsではAndroid 11のx86_64で65件、Android 15のx86_64で66件、Android 15のARM命令変換で5件を実行しました。別ジョブで16 KiBページ・4 GiBメモリのAndroid 15でもARM命令変換の5件が合格しました。いずれもデバッグビルドです。物理端末は未試験です。[3ジョブの結果](github-actions.json)・[16 KiBの結果](github-actions-arm64-16k.json)

署名済み汎用APKとARM64専用APKは28個の共通エントリがすべて一致します。両者はAPK自体のSHA-256が異なります。[共有する実行コードとモデル](common-arm64-payload.json)・[配布APKのSHA-256](SHA256SUMS)
