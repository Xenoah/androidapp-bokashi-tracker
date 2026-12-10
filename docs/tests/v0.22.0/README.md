# v0.22.0 振り向き追跡の検証

動画編集で「顔を検出」と「後ろ向きの頭も追跡」を選び、「動画を解析する」を押します。顔が見えているコマを基準に、体の動きと服の色を使って前後の頭を隠します。

| 動画の設定 | 最後の後ろ姿のプレビュー |
| --- | --- |
| <img src="android10/turnaround-setting.png" width="230" alt="後ろ向きの頭も追跡を選んだ編集画面"> | <img src="android10/turnaround-rear-preview.png" width="230" alt="最後の後ろ姿にモザイクをかけた連続プレビュー"> |

Android 10エミュレーターに正式署名の汎用版を入れ、ネットワークを切って、ファイル選択から解析・確認・保存・再生まで操作しました。上は生成素材を表示中のアプリの実画面です。保存した動画では全13コマで頭にモザイクがかかり、選択していない服の細部が保たれました。表示時刻とAAC 123パケットの中身・時刻も元動画と一致しています。[保存動画](android10/turnaround-saved.mp4)・[コマ別の枠](android10/turnaround-frames.json)・[保存画素と音声](android10/positive-audit.json)・[汎用APKの再取得照合](packaging/readback-universal.json)

試験素材は同じ架空の人物の正面・横・後ろ姿を切り替えて横に動かした2.6秒の動画です。GitHub ActionsのデバッグAPKではAPI 30・35でこの保存試験と、同じ位置で服の色が変わる7コマを要確認に残す試験が合格しました。JVMは33件合格です。物理端末、実写での長時間の精度・処理速度は未検証です。[CI](https://github.com/Xenoah/androidapp-bokashi-tracker/actions/runs/48555777460)・[CIで保存した画素と音声の照合](ci/48555777460-decoded.json)・[JVM](jvm.json)・[署名・同梱モデル・権限](packaging/packages.json)
