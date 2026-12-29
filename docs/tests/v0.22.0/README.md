# v0.22.0 振り向き追跡の検証

動画を開き、「顔を検出」の下の「後ろ向きの頭も追跡」をオンにして「動画を解析する」を押します。顔が見えるコマを基準に、体の位置と服の色が続く前後のコマで頭にモザイクをかけます。

人物が重なる、場面が切り替わるなど、追跡が曖昧になった区間は要確認に残ります。全編で一度も顔を検出できない人や、同じ服の別人が同じ位置に入る場合は見落とすことがあります。保存前に連続プレビューで確認してください。

| 追跡の設定 | 最後の後ろ姿 |
| --- | --- |
| <img src="android10/turnaround-setting.png" width="230" alt="後ろ向きの頭も追跡を選んだ編集画面"> | <img src="android10/turnaround-rear-preview.png" width="230" alt="後ろ姿の頭にモザイクをかけた保存前のプレビュー"> |

Android 10のエミュレーターに正式署名の汎用版を入れ、ネットワークを切って、システムのファイル選択から解析・確認・保存・再生まで操作しました。上は生成素材を表示する実際の編集画面です。保存した動画では全13コマで頭にモザイクがかかり、選択していない服の細部が保たれました。全コマの表示時刻とAAC 123パケットの中身・時刻が元動画と一致しています。[保存動画](android10/turnaround-saved.mp4)・[コマ別の枠](android10/turnaround-frames.json)・[保存画素と音声](android10/decoded.json)

同じ位置で服の色が変わる対照動画では、差し替えた7コマすべてで枠を引き継がず、要確認のまま書き出しを止めました。[対照試験](android10/turn-replacement.json)・[配布版の2試験](android10/tests.json)

配布用の汎用版で、写真・動画の共有からの自動解析と、従来の区間修正の回帰試験も3件合格しました。[回帰試験](android10/regression.json)

Android 11のARM64変換環境では、正式署名のv0.21.0から更新し、端末に入ったv0.22.0の全体ハッシュを照合しました。Androidのシステムサービスと共有ストレージが安定せず、この環境での配布用ARM64 APKの保存・再生までの試験は完了していません。[端末上の更新結果](android11-arm64/upgrade.json)・[ローカル環境の試行](android11-arm64/local-emulator.json)

Android 15のARM64変換環境（16 KiBページ）でも、タグから一時鍵で再ビルドして配布用ARM64 APKの全32エントリと照合しました。端末試験81件が合格し、振り向き動画の13コマとAAC 123パケットを照合できました。服の色が変わる7コマも要確認に残りました。[ARM64のCI](https://github.com/Xenoah/androidapp-bokashi-tracker/actions/runs/48566649793)・[内容照合と試験の内訳](ci/48566649793-release-arm64.json)

JVMの33件が合格しました。900コマの連続・重なる人物・低信頼の全身検出を含みます。デバッグAPKではAPI 30のx86_64で80件、API 35のx86_64で81件、API 35のARM64変換環境で5件が合格しています。[JVM](jvm.json)・[ソースのCI](https://github.com/Xenoah/androidapp-bokashi-tracker/actions/runs/48555777460)・[API別の試験](ci/48555777460.json)・[タグのCI](https://github.com/Xenoah/androidapp-bokashi-tracker/actions/runs/48564353491)

試験動画は架空の人物の正面・横・後ろ姿の3枚を切り替えて横に動かした2.6秒の生成素材です。物理端末、実写での長時間の精度や処理速度は未検証です。

再試験は専用エミュレーターで、リポジトリのルートから `ANDROID_SERIAL=<serial> bash tools/test_emulator.sh build/device-evidence` を実行します。保存動画・枠・対照試験のJSONがあるディレクトリは `python3 tools/audit_turnaround.py <directory>` で画素と音声を再照合できます。

公開当初（2026-12-10）はGitHubへのAPK添付がHTTP 401となり、正式署名のARM64版・汎用版をLibraryに保存して再取得・全バイト照合しました。2026-12-29に添付を修復し、公開URLから再取得した両APKのSHA-256が元の配布物と一致することを確認しました。[配布ページとSHA-256](https://github.com/Xenoah/androidapp-bokashi-tracker/releases/tag/v0.22.0)・[署名・モデル・権限](packaging/packages.json)・[再取得の照合](packaging/readback-apks.json)
