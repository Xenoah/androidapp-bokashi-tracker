# 共有からの自動解析と追跡の検証

専用のエミュレータにアプリと同じ署名のテストAPKをインストールして実行します。テストAPKには、アプリとは別のUIDで動く共有元と、生成素材だけを渡すコンテンツプロバイダが入っています。

```sh
ANDROID_SERIAL=emulator-5554 bash tools/test_emulator.sh build/device-evidence
ANDROID_SERIAL=emulator-5554 python3 tools/test_shared_start.py build/shared-start
```

- `ShareFlowTest` はシステムの共有先一覧で「ぼかし手帖」を選びます。写真の顔・全身、動画の解析結果と要確認区間、取り込み中の画面再生成とホーム切り替え、出力ファイルが自動で増えていないことを確認します。複数件、未対応形式、読み取り不可、キャンセルでは、直前の編集を照合します。
- `test_shared_start.py` はアプリを強制停止して写真を共有し、検出結果を確認したあと、同一プロセスを起動したまま動画を共有します。通常のAndroid共有先一覧を操作し、インストール済みAPKのSHA-256を記録します。
- `EdgeReentryTest` ではカメラが画面右から消え、似たカメラが現れた後、元のカメラが左から戻る37コマの合成映像を扱います。再登場後の28番目（0始まり）のコマに修正点を置き、要確認区間に全面モザイクを適用して保存します。`tools/audit_edge_reentry.py` はFFmpegで保存結果を復号し、対象の画素、モザイクのセル、表示時刻、音声を確認します。
- 共有先一覧はシステム画面から撮影します。編集画面には画面キャプチャの保護があるため、テストAPKで生成素材を開いたときだけ表示中の実画面を同じ描画ツリーから取得します。

## Android 10での配布APKの試験

オフラインのAndroid 10エミュレータに署名済み汎用APKを入れ、インストール先のSHA-256を照合しました。共有4件と画面外からの再登場1件が成功しました。起動側の標準出力ログが空になったため、同一プロセスのAndroidJUnitRunner端末ログで5件の開始・終了と失敗0件を確認しています。[環境](sharing/environment.json)・[端末の実行記録](sharing/test-runner-selected.txt)・[JVM試験24件](packaging/jvm-tests.json)

写真では顔2件・全身2件、動画では6コマ中の先頭3コマを要確認として表示しました。どちらも共有操作だけでは保存されませんでした。[写真](sharing/shared-photo.json)・[動画](sharing/shared-video.json)・[実画面](sharing/)

画面外から戻る被写体を含む合成動画では、AI追跡と軽量追跡で各37コマを検査しました。全面モザイクを選択した要確認コマを含め、元のカメラの正解領域の画素で、焼き付け範囲から外れたものはありませんでした。[コマごとの測定・音声照合](reentry/reentry-audit.json)・[保存した両方の動画](reentry/)
