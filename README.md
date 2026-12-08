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

v0.2.1では半透明PNGの色と透明度を一緒に置き換えます。Android 10の機内モードでv0.2.0から同じ署名のまま上書きし、初回インストール日時を維持できることを確認しました。JVM 4件と署名済みAPKの端末試験4件が合格しました。試験には透過PNGを保存してモザイク内の画素を読み直す検査、既知の顔と人物の端末内検出を含みます。[端末試験ログ](docs/tests/v0.2.1-android10.txt)・[モデルと利用条件](docs/MODELS.md)

画面例は署名済みv0.2.1の同梱サンプルをAndroid 10エミュレータで操作して撮影しました。[保存後の画面](docs/screenshots/saved.png)。同じ版を入れた専用エミュレータで `ANDROID_SERIAL=emulator-5554 python3 tools/capture_sample.py docs/screenshots` とすると再撮影できます。GitHub Actionsと実機での動作は未検証です。
