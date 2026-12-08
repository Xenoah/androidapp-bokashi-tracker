# 端末内モデル

アプリにはモデルの重みとOpenCV Android 4.13.0を同梱する。顔の位置と人物の外接枠を推定する。顔照合・個人識別用の特徴量を保存する処理はない。

| 対象 | ファイル | SHA-256 | ライセンス |
|---|---|---|---|
| 顔 | face_detection_yunet_2023mar.onnx | `8f2383e4dd3cfbb4553ea8718107fc0423210dc964f9f4280604804ed2552fa4` | MIT |
| 全身 | object_detection_nanodet_2022nov.onnx | `4b82da9944b88577175ee23a459dce2e26e6e4be573def65b1055dc2d9720186` | Apache-2.0 |

取得元は [OpenCV Zoo 固定リビジョン](https://github.com/opencv/opencv_zoo/tree/48b10fa505aeb51fbd127fc60a5c660040e823b7/models)。Git LFSのオブジェクトIDと取得したバイナリのSHA-256を照合した。各ライセンスをAPKの `assets/licenses/` に収録している。人物検出の前処理・アンカー位置・距離分布の復号は、同リビジョンのNanoDetサンプルを参考にKotlinで実装した。

YuNetは顔の小ささ、横顔、遮蔽に影響される。顔の上側にも余白を取る。NanoDet-Plus m-1.5xの416入力でCOCOのpersonクラスを検出し、四辺に余白を足す。上流の報告ではWIDER FaceのEasy/Medium/Hard APが0.834/0.824/0.708、COCO personのAP50が67.5。このアプリでの実測とは試験条件が異なる。[YuNet](https://github.com/opencv/opencv_zoo/tree/48b10fa505aeb51fbd127fc60a5c660040e823b7/models/face_detection_yunet)・[NanoDet](https://github.com/opencv/opencv_zoo/tree/48b10fa505aeb51fbd127fc60a5c660040e823b7/models/object_detection_nanodet)

端末試験用のastronaut.pngはNASAが撮影したパブリックドメイン画像。テストAPKだけに同梱する。[出典と利用条件](https://scikit-image.org/docs/stable/api/skimage.data.html#skimage.data.astronaut)

人物サンプル `sample/studio.jpg` はこのアプリの評価用に生成した架空の人物2人の画像。2人の顔と全身を別々に検出できるかテストする。1枚の結果を一般画像での精度に換算しない。カメラの静止画と動画サンプルは図形から描いたオリジナル素材。
