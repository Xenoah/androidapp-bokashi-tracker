# 開発と配布の引き継ぎ

作業開始は2026年12月8日15時25分UTC。依頼された配布先は `Xenoah/androidapp-bokashi-tracker` のprivateリポジトリ。

## 配布状況

- ローカルに写真の初版 `v0.1.0`、顔・全身の検出版 `v0.2.0`、透過PNGを修正した `v0.2.1` のタグがある。写真版を使用する場合は `v0.2.1` を選ぶ。旧2版で半透明画素を含むPNGにモザイクを重ねると、元の模様が重なる場合があった。
- 写真版 `v0.2.1` のコミットは `b26c456`。Android 10で同じ鍵の `v0.2.0` から上書きし、オフラインで端末試験4件とJVM試験4件が合格した。本人用の保存済みファイルにAPKと画面3枚・試験結果のZIPを登録した。
- 動画の開発版ではAndroid 11で生成素材全36コマのモザイク画素・時刻、AAC全142パケットの時刻・内容をFFmpegで照合。Android 15では720p HEVC、写真EXIF・透過、未完の出力の回収、FGSの時間上限から再実行を確認した。Android 10の端末標準MP4書き込みで見つかったAAC先頭時刻のずれをMedia3で修正した。
- 17時37分UTCの時点で `v0.6.1` 候補のソースは `e732365`。Android 10では異なるサンプリング周波数のAAC2本の142＋125パケットと時刻が保持できた。編集済み動画の非表示部分まで返す端末があるため、映像のトリミング対応を追加した `v0.6.2` が現在の配布候補。2版の署名済みAPKとログは `/workspace/artifacts/v0.6.1/` と `/workspace/artifacts/v0.6.2/` にある。
- GitHub認証の所有者名は一致した。リポジトリ照会は404、private作成操作は `Resource not accessible by integration (createRepository)` で拒否された。17時31分UTCの再照会でもリポジトリにアクセスできなかった。GitHubへのpush、Release、Actionsの実行結果URLは未取得。

## この作業環境での再開

```sh
cd /workspace/androidapp-bokashi-tracker
source /workspace/toolchain/env.sh
git status --short
git log -3 --oneline
adb devices -l
./gradlew -PtargetAbi=x86_64 testDebugUnitTest assembleDebugAndroidTest
```

同じ更新用署名鍵はGit管理外。現在の環境では次の方法で配布APKを再生成し、配布バイナリ自体を検査できる。試験は専用エミュレータで実行する。機器1台では一度に1つのinstrumentationを動かす。

```sh
source /workspace/toolchain/sign.sh
bash tools/package_release.sh build/distribution
BOKASHI_TEST_RELEASE_APK="$PWD/build/distribution/bokashi-0.6.2.apk" \
  ANDROID_SERIAL=emulator-5562 bash tools/test_emulator.sh build/device-evidence
```

Android 10は `emulator-5562`、Android 15の16 KiBページ・ARM64変換実行環境は `emulator-5564`。Android 11フルシステムとAndroid 15 AOSP ATDのAVDもツールチェーンの `avd/` にある。ホストはソフトウェアCPU。ARM実機の処理速度は未計測。

GitHubへのアクセスが付与されたら、`gh repo view Xenoah/androidapp-bokashi-tracker --json isPrivate,viewerPermission` と `git ls-remote origin` で公開範囲・既存履歴を確認する。対応するタグのビルド、署名、チェックサム、試験・実画面を照合してからpushし、版ごとにReleaseに添付する。鍵・資格情報・同じ鍵で署名した試験用APKは配布物に含めない。CI設定は `.github/workflows/android.yml`。
