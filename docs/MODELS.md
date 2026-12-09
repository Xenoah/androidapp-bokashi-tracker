# 端末内モデル

アプリにはモデルの重みとOpenCV Android 4.13.0を同梱する。顔の位置と人物の外接枠を推定する。顔照合・個人識別用の特徴量を保存する処理はない。

| 対象 | ファイル | SHA-256 | ライセンス |
|---|---|---|---|
| 顔 | face_detection_yunet_2023mar.onnx | `8f2383e4dd3cfbb4553ea8718107fc0423210dc964f9f4280604804ed2552fa4` | MIT |
| 任意枠の追跡 | object_tracking_vittrack_2023sep.onnx | `2990f0b7cd44d92afa48cd97db6de7be113fc1d9594fddb74e2725c10478e91d` | Apache-2.0 |
| 全身 | object_detection_nanodet_2022nov.onnx | `4b82da9944b88577175ee23a459dce2e26e6e4be573def65b1055dc2d9720186` | Apache-2.0 |

取得元は [OpenCV Zoo 固定リビジョン](https://github.com/opencv/opencv_zoo/tree/48b10fa505aeb51fbd127fc60a5c660040e823b7/models)。Git LFSのオブジェクトIDと取得したバイナリのSHA-256を照合した。各ライセンスをAPKの `assets/licenses/` に収録している。人物検出の前処理・アンカー位置・距離分布の復号は、同リビジョンのNanoDetサンプルを参考にKotlinで実装した。

YuNetは顔の小ささ、横顔、遮蔽に影響される。顔の上側にも余白を取る。NanoDet-Plus m-1.5xの416入力でCOCOのpersonクラスを検出し、四辺に余白を足す。上流の報告ではWIDER FaceのEasy/Medium/Hard APが0.834/0.824/0.708、COCO personのAP50が67.5。このアプリでの実測とは試験条件が異なる。[YuNet](https://github.com/opencv/opencv_zoo/tree/48b10fa505aeb51fbd127fc60a5c660040e823b7/models/face_detection_yunet)・[NanoDet](https://github.com/opencv/opencv_zoo/tree/48b10fa505aeb51fbd127fc60a5c660040e823b7/models/object_detection_nanodet)

端末試験用のastronaut.pngはNASAが撮影したパブリックドメイン画像。テストAPKだけに同梱する。[出典と利用条件](https://scikit-image.org/docs/stable/api/skimage.data.html#skimage.data.astronaut)

人物サンプル `sample/studio.jpg` はこのアプリの評価用に生成した架空の人物2人の画像。2人の顔と全身を別々に検出できるかテストする。1枚の結果を一般画像での精度に換算しない。カメラの静止画と動画サンプルは図形から描いたオリジナル素材。


手動枠には[ViTTrack](https://github.com/opencv/opencv_zoo/tree/48b10fa505aeb51fbd127fc60a5c660040e823b7/models/object_tracking_vittrack)を使用できる。枠ごとに独立したテンプレートを持ち、モデルの位置・確信度を局所的な模様の一致と色分布で確認する。候補が食い違う場合は追跡を停止し、次の修正点まで「要確認」にする。軽量追跡ではAIのチェックを外して局所テンプレート照合を使う。

OpenCV Android は Maven Central の `org.opencv:opencv:4.13.0` をビルド時に取り込む。
AARのSHA-256は `a8c9b0929d8d6367bb476320a1f36587db2b57ea18d8f7521ce509514903ca04`。
アプリ起動時のモデル取得は不要で、初回からCPUで推論する。

MP4のコンテナ書き出しにはAndroidX Media3 muxer・container 1.9.4（Apache-2.0）を使用する。コンテナへの書き込みは端末内で完結する。位置情報などの入力メタデータをコピーせず、表示用の回転と音声・映像の時刻を引き継ぐ。muxer AARのSHA-256は `ba5a69b754adad29fe1ef26aa0d200b3fe9d11c16e5910dc1988bd97048f8586`。[AndroidX Media3](https://github.com/androidx/media)

追加の試験専用入力 `platform-holdout.jpg` は、屋外の駅に立つ・歩く・座る架空の4人を描いた生成画像です。検出前に、人と顔の目視基準枠を `platform-reference.json` へ記録しました。後ろ向きの人物には顔の基準枠を設定せず、顔に手を重ねた人物は遮蔽例として計数します。追跡用の `platform-bag.mp4` は同じ画像をパンし、2コマだけ手提げを隠した12コマの合成動画で、音声には合成音を使います。`tools/make_platform_fixture.py` で再生成できます。これらは試験用APKのみの素材です。

1分の可変フレームレート試験用 `long-camera.mp4` は、同梱サンプルのカメラを往復させた生成映像です。960×640、720コマ、合成音60秒。フレーム間隔は約42・83・125ミリ秒です。試験用APKにのみ収録します。生成スクリプトは `tools/make_long_camera.py`、SHA-256は `75ecf9830bf17bcbd6904d82c662227088e7c9fa014e1b505bc07e614496c22e` です。

## 色と遮蔽の試験素材

8色の色票はRGB値から生成しました。BT.601・BT.709のそれぞれについてフルレンジとリミテッドレンジでエンコードし、FFmpegで復号した8点の値を基準にしています。鏡像版は同じBT.709フルレンジ映像のトラックに水平反転を設定します。生成手順は [make_color_charts.py](../tools/make_color_charts.py) にあります。Androidの復号出力と元映像の色標準・レンジを参照して、厳密なコマ指定のプレビューをRGBに変換します。[Android MediaFormat](https://developer.android.com/reference/android/media/MediaFormat#KEY_COLOR_STANDARD)・[libyuvのYUV変換係数](https://chromium.googlesource.com/libyuv/libyuv/+/refs/heads/main/source/row_common.cc)

顔の遮蔽試験では、同梱の架空の2人の写真から6コマを生成し、中央の2コマだけ左側の顔を覆いました。音は合成した正弦波です。[生成手順](../tools/make_face_dropout.py)

| 試験APKの素材 | SHA-256 |
| --- | --- |
| `chart-601-full.mp4` | `e9bba59b15961b56785ae162f5941ecbe72e6a1d468d335c2499547a3537bd7b` |
| `chart-601-limited.mp4` | `b1086f2e94f3b352bf794da4529d5dfd9c6744450ebc8536ca4063f7eda944a5` |
| `chart-709-full.mp4` | `5bcdd4d43fe0d7aacd61391c9af31678ddf729ce3b61f4d27fa0b29bb7ae1009` |
| `chart-709-limited.mp4` | `67e14a28b98adff6c55d444d1da034c95f9f22322e690bbd94927894095af369` |
| `face-dropout.mp4` | `bdc86873e5c2ad32f2ee1bff96fc3ce6ec9d7fcc033a05def6345e7fb299ac66` |

Android 10では、AVCの原色・伝達関数が未指定で行列だけが指定された場合や、エンコーダーの出力情報から色が省かれた場合がありました。AVCのSPSに記録された行列とレンジを確認し、該当する値をMP4の映像トラックに渡します。[H.264のVUI仕様（Annex E）](https://www.itu.int/rec/T-REC-H.264)・[AndroidXのNAL単位のビット読み取り](https://developer.android.com/reference/androidx/media3/container/ParsableNalUnitBitArray)

画面外への退出・再登場試験の `edge-reentry.mp4` は、同梱の合成カメラ動画から作成した37コマのテスト専用素材です。音声は生成した正弦波です。SHA-256 は `f2d578a45006a24c9ac72d790dd9b77c3caf33fce5bee8b428730cc99eb82b16`、座標の `edge-reentry.json` は `772a07d1e6262db52bdd3409daa70d441ea55b555dbea7e4a80324217b0d30f6` です。[生成スクリプト](../tools/make_reentry_fixture.py)
