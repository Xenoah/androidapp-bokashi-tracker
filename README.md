# ぼかし手帖

写真の隠したい場所をタップまたはドラッグしてモザイクをかけ、新しいPNGに保存するKotlin製Androidアプリです。Android 10（API 29）以降で使用できます。

| 素材選択 | 複数の範囲を編集 |
|---|---|
| ![素材選択](docs/screenshots/home.png) | ![カメラを囲んだプレビュー](docs/screenshots/edit.png) |

「写真を選ぶ」で端末内の画像を開くか、「サンプルで試す」を選びます。枠の内側をドラッグすると移動し、右下の点で大きさを調整できます。「加工した写真を保存」で、写真本体の画素にモザイクを焼き付けて `Pictures/Bokashi` にPNGを書き出します。原本はそのまま残ります。

## ビルドと試験

JDK 17、Android SDK 35、Build Tools 35.0.0を使用します。

```sh
./gradlew testDebugUnitTest assembleDebug
./gradlew connectedDebugAndroidTest
```

出力APKは `app/build/outputs/apk/debug/app-debug.apk` です。配布用には環境変数 `BOKASHI_KEYSTORE` と `BOKASHI_KEY_PASSWORD` を設定して `./gradlew assembleRelease` を実行します。鍵のエイリアスは `bokashi` です。更新時は同じ鍵を使用してください。

v0.1.0ではJVMの座標テスト4件と、機内モードにしたAndroid 11（API 30・x86_64）エミュレータで端末試験1件が合格しました。端末試験では保存後のPNGを読み直し、枠外の画素一致・枠内の色数減少・MediaStoreでの公開状態を検査しました。実機とGitHub Actionsの実行は未確認です。[端末試験ログ](docs/tests/android-11.txt)

スクリーンショットは署名済みv0.1.0の同梱サンプルをエミュレータで操作して撮影しました。`adb` をPATHに設定し、同じ版を入れた端末で `python3 tools/capture_sample.py docs/screenshots` を実行すると再撮影できます。
