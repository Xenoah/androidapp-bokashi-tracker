# ぼかし手帖

端末内のAIで写真の顔・全身を見つけ、モザイクを焼き付けたPNGを保存するKotlin製Androidアプリです。Android 10（API 29）以降で使用できます。

| 素材選択 | 複数の範囲を編集 |
|---|---|
| ![素材選択](docs/screenshots/home.png) | ![カメラを囲んだプレビュー](docs/screenshots/edit.png) |

「写真を選ぶ」で端末内の画像を開くか、「サンプルで試す」を選びます。「顔」と「全身」は個別・同時に選べます。「自動検出」の後、検出漏れや余白を確認し、必要に応じてタップまたはドラッグで枠を足します。枠の内側をドラッグすると移動し、右下の点で大きさを調整できます。「加工した写真を保存」で、写真本体の画素にモザイクを焼き付けて `Pictures/Bokashi` にPNGを書き出します。原本はそのまま残ります。

## ビルドと試験

JDK 17、Android SDK 35、Build Tools 35.0.0を使用します。

```sh
./gradlew testDebugUnitTest assembleDebug
./gradlew connectedDebugAndroidTest
```

出力APKは `app/build/outputs/apk/debug/app-debug.apk` です。配布用には環境変数 `BOKASHI_KEYSTORE` と `BOKASHI_KEY_PASSWORD` を設定して `./gradlew assembleRelease` を実行します。鍵のエイリアスは `bokashi` です。更新時は同じ鍵を使用してください。

v0.2.0ではJVMの座標テスト4件、機内モードのAndroid 15（API 35・x86_64 AOSP ATD）で端末試験3件が合格しました。実際の重みで既知画像の顔・人物を検出し、一様な画像の誤検出ゼロ、保存したPNGの画素・公開状態を検査しました。実機とGitHub Actionsの実行は未確認です。[端末試験ログ](docs/tests/android-15.txt)・[モデルの出典・ライセンス](docs/MODELS.md)

スクリーンショットは署名済みv0.2.0の同梱サンプルをAndroid 11エミュレータで操作して撮影しました。`adb` をPATHに設定し、同じ版を入れた端末で `python3 tools/capture_sample.py docs/screenshots` を実行すると再撮影できます。
