# Find Bridge — 開発者向けREADME

利用・インストール方法は[利用者向けREADME](../README.md)に記載しています。

## 構成

アプリ・テスト・ビルド定義はKotlin / Kotlin DSLです。画面はAndroidのネイティブViewとMapLibre Nativeで構成しています。Apple認証の `AuthActivity` はWebViewを使用します。`GoogleAuthActivity` はGMSのAccountPicker / AuthorizationClientを使用し、WebViewを作成しません。Googleの追加確認とFind Hubデータの読み取りは、独立したGoogleWebSessionActivity / GoogleSessionで行います。通常の地図・一覧・詳細はすべてネイティブです。

`apple-session.js` は公式ページの読み取り用応答をKotlinへ渡す小さなアダプターです。AndroidXのorigin制限付きメッセージリスナーを使用し、パスワードや確認コードにはアクセスしません。

Apple接続の責務は次のファイルへ分けています。KotlinはktfmtのKotlinスタイルで整形し、コメントには処理の目的・境界・例外の理由を記載します。

| ファイル | 責務 |
| --- | --- |
| `AppleConnectionController.kt` | 既存接続の再利用、認証画面を開く条件、画面復帰 |
| `AppleTransport.kt` | ネイティブHTTP、操作別URL検証、応答サイズ制限、認証失効の判定 |
| `AppleSessionCookies.kt` | CookieManagerの完了イベントによるCookie更新、アカウント世代の照合 |
| `AppleSessionObserver.kt` | iCloudの親ページと送信元を検証し、埋め込みFind画面の読み取り応答を受信 |
| `AuthLoadingDeadline.kt` | リダイレクトやJavaScriptに依存しない、フォアグラウンド待機の失敗期限 |
| `AppleRepository.kt` | 端末・家族情報と接続状態の保持、暗号化保存、UIへの通知 |
| `LoginActivity.kt` / `AuthActivity.kt` | ネイティブ入力／Apple公式の追加確認 |

保存済みの同じアカウントを利用する際にCookieとWebStorageを全消去しません。明示的なログアウト・アカウントやパスワードの変更は従来どおり分離します。HTTPのSet-CookieをWebViewの同じプロファイルへ反映し、欠損していないCookieヘッダーだけをネイティブの暗号化セッションへ引き継ぎます。HTTP 403だけを認証切れとは判定しません。Appleからのサインイン通知メールを隠す処理や、通知設定の変更はありません。

2026-12-13に公式レジストリで安定版を確認し、バージョンを固定しています。[依存関係・API・セキュリティ点検](MAINTENANCE.md)も参照してください。

| 項目 | バージョン |
| --- | --- |
| compileSdk / targetSdk | Android 17 / API 37 |
| minSdk / 配布ABI | API 28 / arm64-v8a |
| Kotlin | 2.5.0 |
| Android Gradle Plugin | 9.5.3 |
| Gradle | 9.9.4 |
| Android Build Tools | 37.0.0 |
| Material Components（Material 3 Expressive） | 1.14.0 |
| MapLibre Native Android | 13.8.0 |
| AndroidX WebKit | 1.18.0 |
| AndroidX DynamicAnimation | 1.1.0 |
| AndroidX WindowManager / window-java | 1.5.1 |
| AndroidX Test Runner / Core | 1.7.0 |
| AndroidX Test JUnit | 1.3.0 |

## ビルド

JDK 21とAndroid SDKを用意してください。

```bash
export JAVA_HOME='/Applications/Android Studio.app/Contents/jbr/Contents/Home'
export ANDROID_HOME="$HOME/Library/Android/sdk"
sdkmanager 'platforms;android-37.0' 'build-tools;37.0.0'
./gradlew :app:assembleDebug :app:lintDebug :app:testDebugUnitTest
```

デバッグAPKは `app/build/outputs/apk/debug/app-debug.apk` です。

Gradle配布ZIPのSHA-256と、`gradle/verification-metadata.xml` に記録した依存ファイルのSHA-256を検証します。通常のビルドで検証を無効にしないでください。依存を更新する場合は、公式配布元を確認したうえで `--write-verification-metadata sha256` を付けたビルドを実行し、追加・変更されたハッシュをレビューします。aapt2はmacOS・Linux・Windowsの配布物を記録しています。

`androidResources.localeFilters` は英語・日本語・中国語・韓国語・スペイン語・フランス語・ドイツ語を保持します。中国語の簡体字・繁体字と地域別リソースを含み、アプリの8言語を維持します。新しい翻訳を追加する際はこのフィルターも更新してください。

Apple・Google本人情報・更新メタデータ・端末画像のネイティブ応答は `BoundedInput` で読み取り、既存のサイズ上限を共有の処理で強制します。サイズが不明な応答でも上限を1バイト超えた段階で停止します。Appleのアカウント世代変更や更新確認のキャンセル後は、次のチャンクを読む前に中断します。`UrlPolicy` は読み取りと各操作のパスを別々に許可し、エンコードされた別表現やフラグメント付きのサービスURLを拒否します。

### リリース署名

署名鍵とパスワードはGit管理の外に置きます。継続した更新には同じ鍵が必要です。署名プロパティの書式:

```properties
storeFile=/absolute/path/to/private-release.jks
storePassword=YOUR_STORE_PASSWORD
keyAlias=YOUR_KEY_ALIAS
keyPassword=YOUR_KEY_PASSWORD
```

```bash
export FINDBRIDGE_SIGNING_PROPERTIES='/absolute/path/to/signing.properties'
./gradlew :app:assembleRelease :app:lintRelease
apksigner verify --verbose --print-certs app/build/outputs/apk/release/app-release.apk
```

署名プロパティ未設定ではunsigned APKになります。debug署名をreleaseへ流用しません。R8最適化・リソース縮小・arm64限定・JNIライブラリの圧縮を有効にしています。JNIはインストール時に展開されるため、APKのサイズと端末上の使用量は異なります。Google Play向けApp Bundleの配布は行っていません。

## データ取得

- `AppleRepository`: origin/URLを制限した認証応答から、セッションとデバイス情報を受け取ります。以後はKotlinのHTTPクライアントで `refreshClient` を呼びます。30秒更新はフォアグラウンド中のみです。
- `UrlPolicy`: 読み取り通信はAppleのHTTPSホストと `initClient` / `refreshClient` だけを許可。認証WebViewでも他のfmip操作を拒否します。サウンドとApple紛失モードはそれぞれ独立した明示操作の経路だけに限定します。消去のAPIはありません。
- `SecureSessionStore`: Android KeystoreのAES-256-GCM。セッション、ログイン情報、追加連携設定は別の鍵・領域です。世代番号と直列化した保存で、サインアウト／切断後の応答復活を防ぎます。
- `FamilyMember` / `AppleDevice`: `userInfo.membersInfo` の所有者IDと各デバイスの `prsId` を照合します。`fmlyShare` 単独では所有者を判定しません。欠損位置、未知の電池、位置情報オフを区別します。
- `LocationSyncRepository`: 所有者が選択したJSON、または証明書を固定したHTTPSのsnapshotを読み取る追加データ経路です。[形式と制約](LOCATION-SOURCES.md)を参照してください。

人・持ち物・Pencil ProのAppleサービスからの自動取得は未実装です。現在のデバイス用Webセッションからは必要な情報・鍵が得られません。家族のデバイスの位置から人の位置を推測する処理はありません。

## 認証情報と再接続

`LoginActivity` はネイティブの入力画面です。`LoginVault` はメールアドレスとパスワードを暗号化し、保存・自動接続・一時停止・再試行時刻だけを平文の方針設定に置きます。暗号化はワーカー上で行います。鍵はエクスポート不可で、ハードウェア保護の有無はAndroid端末に依存します。

`AppleAuthFlow` が公式ページの認証・読み取り応答・失敗期限を管理します。通常の接続は `InlineAppleAuthentication` がMainActivityの不透明な地図・一覧の背後に実サイズでホストし、`InlineSignInView` へ状態変更イベントだけを通知します。地図・タブは操作可能で、確認コードなどの本人確認が必要な場合だけ公式画面を前面へ移します。進捗率はサービスから取得できないため、一覧の横バーは不定進捗です。ページのロード率を認証の完了率として表示しません。キャンセル・失敗・成功で待機表示を終了し、裏側のページへタッチやアクセシビリティ操作が届かないようにします。

`LoginActivity` は通常の接続では一時ログイン情報の準備完了だけをMainActivityへ返します。診断用の明示的な `AuthActivity` も同じ `AppleAuthFlow` を使います。ウィンドウの機密保護は `SecureWindowLease` が共有し、紛失モードの入力と接続が重なっても一方を閉じただけでは解除しません。

接続中の一時受け渡しはプロセス内の一度だけ取得できるオブジェクトです。Intent、ログ、savedInstanceStateへパスワードを入れません。入力欄と認証WebViewは状態保存を無効にし、認証WebViewの履歴・フォームをBundleへ保存しません。FLAG_SECUREを設定します。保存パスワードは再表示しません。

単なるネットワーク障害では再認証しません。自動ログインは失敗やキャンセルで停止し、所有者の再接続操作で再開します。バックグラウンド認証・確認コードの自動取得はありません。

`apple-autologin.js` は保存を許可された情報をメモリ内で挿入し、HTTPSの `idmsa.apple.com` / `account.apple.com` の認証パスだけへ投入します。`apple-login-landing.js` はiCloudの接続入口、`apple-login-relay.js` はApple認証iframeの実際の親子Windowと完全一致するoriginを各段で検証します。ボタンは従来のIDに加えて、8言語のサインイン／続けるに対応します。ブリッジに資格情報を流しません。新しい確認コードは本人が入力します。

自動接続はネイティブの状態表示で公式ページを覆い、追加確認のときだけ表示を切り替えます。WebViewのautofillは自動接続中に無効とし、親の入力フォームのautofillセッションも接続時に閉じます。DOMの変化、描画フレーム、フォーカスとIMEのイベントで入力と送信を進めます。HTML到着を待つ固定時間や周期ポーリングはありません。120秒のタイマーは停止時のエラー通知用で、通常処理の開始を遅らせるものではありません。フォーカス中断は送信済みと扱わず、復帰イベントで再開します。入力画面へ戻った場合は暗号化領域から保存情報を読み直します。

## Google接続

単一端末の再取得では、応答から省かれた他の端末を保持します。同じ番号に別の端末が来た場合は以前の位置を引き継ぎません。全件取得と明示的な空一覧で削除を反映します。選択中のアカウントと異なる最終応答を受け取った場合はデータを破棄し、進捗表示を終了して再接続を案内します。

`GoogleAuthActivity` は `play-services-auth:22.0.0` のAccountPicker / AuthorizationClientで、公開の `openid` と `userinfo.email` だけを要求します。トークンをメモリ内のHTTPS UserInfo要求に使い、確認済みメールとsubjectを検証します。本人識別情報は専用Keystore領域へ暗号化し、トークン・Googleパスワードは保存しません。GMSだけの認証成功を、Find Hub接続成功とは扱いません。

`android_device_manager` はGoogleのinvalid_scopeで拒否されたため、製品のOAuth要求から削除しました。`GoogleWebSessionActivity` は既存のプライベートWebセッションを優先します。未接続ならGMSの旧 `weblogin:` ハンドオフを試み、正規のMergeSession URLを同じプロセスのWebViewへメモリ内で渡します。実機ではURLの発行後にもGoogleがWeb側の本人操作を要求しました。URLの発行だけではWeb接続成功に数えません。2段階認証・PIN・パスワード・同意は本人が操作します。Google公式アプリのpackage/signatureへのなりすましや、他アプリのCookie・マスタートークン・鍵の取得はありません。

GMSのPendingIntentは復帰とフォーカスのイベントで開き、固定HTML待機・周期ポーリングはありません。読み取り済みの実カタログと、選択したGMSアカウントと一致する公式ページ上のアカウント情報が返った時点で、認証画面を閉じます。正規化データを受け取るメインプロセス側でもアカウントを照合します。正規のGoogle SSOのSetSID / CheckCookie遷移は、Googleの指定ホストとパスだけ通します。詳しい検証範囲は[Google調査](GOOGLE.md)を参照してください。

`GoogleLocationService` / `GoogleSession` は非公開の `:google` プロセスで動きます。最初のWebView作成前に `WebView.setDataDirectorySuffix("googleFindHub")` を指定し、AppleのCookie削除と分離します。アカウント識別子と接続フラグだけを別のKeystore名前空間で暗号化し、GoogleのCookieはこのWebViewのアプリ専用領域に保持します。CookieデータベースをKeystore暗号化したとは扱いません。

`google-devices.js` はGoogleの公式ページがDOMに公開する端末名と `data-slot-id` / `data-location-lat` / `data-location-lng` を読みます。地図カメラの中心から端末位置を推測せず、マーカーのslotをカタログのindexに照合します。端末を選ぶ／一覧へ戻る操作だけを使い、サウンド・紛失・消去の操作は呼びません。通常のFind Hub操作画面はネイティブの読み込みパネルで覆います。本人確認や同意のダイアログが現れた場合は自動操作を止め、Google公式の確認を所有者に表示します。確認ダイアログ以外へのクリック・ポインター・キー入力はキャプチャ段階で遮断し、同意を自動承認しません。Googleの秘密鍵、Cookie、入力パスワードをKotlin側に取り出す処理はありません。UA偽装やGoogleの安全性チェックの回避もしません。

`GoogleProtocol` は正規化した端末情報を検証し、`GoogleRepository` へMessengerで渡します。最大500件・240,000文字、座標は有限かつ緯度経度の対が有効な場合だけ受け付けます。相対的な最終検知ラベルを現在時刻に書き換えません。GoogleとAppleの同名端末は別IDです。

Googleはフォアグラウンドで2分以上経過したときと明示的な更新時に読み込みます。DOMアダプターはMutationObserverとmicrotaskで進み、画面のないbound serviceでも描画フレーム待ちで止まりません。端末ごとの固定待機はありません。9秒／90秒の失敗期限で無応答時だけ打ち切ります。認証画面は実カタログ取得時点で閉じ、位置の取得はネイティブ画面から続けます。取得完了時はWebViewを破棄し、画面を離れるとbound serviceも解放します。非公開APIのOAuthトークンやAndroidのマスタートークンは使用しません。

## サウンドとUWB

`SoundConfirmation` の肯定ボタンからだけ `AppleRepository.playSound` を呼びます。現在のAppleセッション内に存在する対応デバイスだけを受け付け、`playSound` だけを許可するURL検証を通します。自動更新・自動ログイン・バックグラウンド・再試行キューからは呼びません。送信を自動再試行せず、応答成功と実機の発音成功を区別します。Googleと追加連携のIDは送信不可です。サウンドのテストはローカルのカウンターだけを呼び、実機への送信はしていません。

UWBは未実装です。Android単体で標準の「探す」の対象と直接接続するための未解決点と一次資料を[UWB調査](UWB.md)に記載しています。iPhone側の連携アプリを前提とする実装は含めません。

トークン生成・bucket境界・探索広告の解析は、無線を使わない内部クラスとして分割しています。[所有者鍵・対応方式の記録](UWB-OWNER-FLOW.md)に検証範囲を記載しています。これらのクラスをUIへ接続する前に、実際の対象用の鍵配送、両側の認証済み開始、距離コールバックを確認してください。

ブラウザ上では実アカウントの端末一覧・位置を確認しています。アプリではGMSの公開スコープによる本人認証を実機で確認しました。HTML fixtureでDOM変換・slot照合・音操作なしを検証しています。Galaxyで実アカウントの接続、4台の一覧・3台の位置、製品プロセスの再起動後の読み取りを確認しています。オフライン位置のPIN確認と長時間運用は未確認です。fixtureの成功は実アカウントの成功と分けて記録します。

## 描画

`MapStyles` が標準／航空写真／ハイブリッドと明暗を生成します。3.3.0-rc6からAndroid 13以降ではMapLibreをTextureViewへ描画し、`LiveGlassBackdrop` が既存のGPUテクスチャを共有RenderNodeへ記録します。ぼかしは共有ノードのRenderEffectで処理します。`GpuGlassBuffer` がGPU内のHardwareBufferへ一度描き、`GlassShader` はその同じ画像を全パネルからサンプルして屈折・彩度・縁のハイライトを描画します。一覧・ボタンなど、地図の上へ重ねたUIは取り込みません。CPUへの画像コピー、CPUぼかしの完了待ち、移動中の320px化は通常の描画経路にありません。Apple固有のレンダラー・SF Symbolsは同梱していません。Android 9〜12の互換経路はSurfaceViewのPixelCopyと固定640px上限のワーカー処理を使用します。

更新は画面の描画周期に従い、120Hzならフレーム間隔は約8.3msです。`MapFrameRate` が同じ解像度で使える高リフレッシュレートを要求します。MapLibreの固定FPS指定による追加sleepは使用せず、描画面の同期へ委ねます。ぼかしだけに低い更新上限を設けません。OSの省電力・温度制御による制限は尊重します。GPU経路には固定タイマー、CPU画像処理待ち、移動中だけの解像度低下はありません。GPUの処理完了を同期し、消費側ウィンドウの描画完了まで旧バッファを保持してから再利用します。

GPU経路は地図のカメラ・描画イベントで更新を要求し、描画直前にそのフレームのテクスチャを共有します。固定周期やフレーム数による間引きは行いません。静止中は地図と共有ノードの再記録を止め、高リフレッシュ要求を解除します。ぼかしの広がりは従来のradius 6 / 640pxの3回box処理に合わせ、ガラスの色・透明感・屈折の式は維持しています。互換経路は保存画像の4点の投影変換で追従させます。Vsyncの目標と、実機の完成フレーム数・GPU使用率は区別してください。

地図スタイルの変更ではカメラの中心・倍率・回転・傾きを再設定せず、端末への再フィットを行いません。近接した複数端末へのフィットは、保存済みの一覧用ズーム（初期値14）を上限にします。手動の地図ジェスチャーが終了した時点で倍率だけ保存し、次回の一覧へ使用します。位置座標はこの設定へ保存しません。

## 端末の画像

`DeviceImages` は公式CDNの端末画像を2本のワーカーで取得し、上限4 MiBのメモリキャッシュへ保持します。画像の取得・デコードはUIスレッドを止めません。Cookie・認証トークンを送らず、HTTPSホストを限定し、リダイレクト先も検証します。応答は512 KiB、復号前の辺長は2048pxまで、最終画像は最大256pxへ縮小します。画像をAPKへ同梱しません。

GoogleはFind Hubの端末カード内の `img.currentSrc / src` を読み、正規化したカタログへ画像URLを渡します。実機で使われた `lh3.googleusercontent.com` / `lh3.ggpht.com` など、Googleの指定画像CDNだけを受け付けます。Appleは取得済みの公式Web版の `makeDeviceImageSource` と同じ、`serverContext.imageBaseUrl`・`deviceClass`・`rawDeviceModel`・`deviceColor` に基づくdeviceImages-9.0のURLです。端末の名前から機種を推測しません。高解像度画像が無い場合は、同じ機種・色の2x／1x画像だけへフォールバックします。

`DeviceGlyph` は取得した画像を一覧・詳細・マーカーへ描きます。読込完了時は画像とマーカーだけを差し替え、タブ・シートの遷移や選択ピンの登場アニメーションを再実行しません。Google画像がまだ無い間は中立のプレースホルダーを使い、iPhoneのシルエットを表示しません。追加連携の人物・タグなどは従来の独自描画を使います。

## 密集した端末の表示

デバイスタブでは `MarkerGroups` が画面上で64dp以内の端末をまとめ、実画像の重なりと台数を持つマーカーへ置き換えます。地図の移動・ズームが止まったイベントとデータ変更時に再計算し、移動中のVsync処理へ全端末のグループ計算を加えません。マーカーを押すとネイティブの端末一覧を開き、選んだ1台の詳細へ進めます。元の緯度・経度は変更しません。グループ画像のキャッシュも4 MiBに制限します。

画像のメモリキャッシュから元画像が退避されても、完成済みのマーカー画像は再利用します。同じ画像を繰り返し取得したり、完成済みのマーカーをプレースホルダーへ戻したりしません。リストの端末画像は描画時に読み込み、画面外の行のための一括取得を避けます。

更新中は `RefreshButton` がボタン内部に12本のインジケーターを描画します。ガラス背景・Viewの回転・タップ領域を動かさず、位相が変わったときだけ再描画します。インジケーターはdetach・非表示で停止し、動きを減らす設定を尊重します。地図左上のタイトルは更新状態に連動させず「探す」のまま維持します。

## 画面・言語

表示設定は `DisplaySettings` へ分割しています。`MapModePicker` は実地図・航空写真のWebP見本とチェック付きの選択カード、`SettingsRow` は値や選択状態を持つ設定行、`SettingsAccessory` はフォントに依存しない矢印・チェックを担当します。選択カードはRadioButtonとして選択状態を読み上げ、行内の装飾は重複して読み上げません。

`DisplayChoices` は設定行を基準にしたネイティブの選択メニューです。閉じても親パネルを消しません。`MainActivity` は表示設定の開閉状態を保存し、テーマ・言語のActivity再生成後にレイアウトイベントでパネルを復元します。

`GlassPanel` は見出しと「完了」を固定し、その下だけをスクロールします。利用できる高さを初回計測から制限し、小さい画面でも閉じる操作を保ちます。地図のぼかし画像がまだ無い間は不透明な素材を使い、背面の一覧や文字がパネルへ透けるのを防ぎます。

`NativeMotion` はAndroidX SpringAnimationを再ターゲットしてタッチの速度を継承します。シートは `SheetGestureLayout` と `SheetDetents`、タブは `NativeTabBar`、ページは `PageMotion`、設定パネルは `GlassPanel` が担当します。モーダルは子のカードだけでなくホスト全体を既存オーバーレイより高いZへ置き、背面の一覧・タブへのタッチを遮ります。退場中のページは描画専用overlayへ移し、二重タップやアクセシビリティの重複を避けます。アプリの「動きを減らす」とOSのアニメーション無効設定を尊重します。

`AdaptiveLayout` は幅・高さ・Insets・ヒンジから配置とカメラ余白を計算します。`PostureObserver` はWindowManagerのFoldingFeatureを監視し、開閉時はActivityと選択を維持します。認証と設定パネルは物理ペイン内に収めます。iPadとiPhone Duoの配置原則を参考にした独自のネイティブ実装です。Appleの描画エンジンそのものではありません。

`AppLanguage` はAndroid 13以降ではLocaleManager、以前はConfiguration contextを使います。8言語の全キーと数量表現を同梱し、言語分割でAPKから削除されない設定です。UI文言を追加した場合は全リソースとテストを更新してください。地図の名前は存在する訳を優先します。

## テスト

```bash
./gradlew :app:testDebugUnitTest :app:connectedDebugAndroidTest
```

複数のエミュレータがあるときは対象を明示してください。

```bash
export ANDROID_SERIAL=emulator-5556
./gradlew :app:connectedDebugAndroidTest
```

実アカウントのテストは、所有者が接続済みのテスト端末に限って明示的に実行します。

```bash
adb -s emulator-5556 shell am instrument -w \
  -e live true \
  -e class dev.findbridge.android.NativeSessionLiveTest,dev.findbridge.android.FamilyMetadataLiveTest \
  dev.findbridge.android.test/androidx.test.runner.AndroidJUnitRunner
```

保存済み認証情報の自動接続は別の明示的なオプトインです。所有者が保存した認証情報を使い、ローカルセッションを消して公式のサインインから復元します。通常のCIでは実行しません。

```bash
adb -s emulator-5556 shell am instrument -w \
  -e autologin true -e class dev.findbridge.android.AutomaticLoginLiveTest \
  dev.findbridge.android.test/androidx.test.runner.AndroidJUnitRunner
```

`NativeFeaturesTest` の位置データは明示的なテストfixtureです。実アカウントの人・持ち物の取得確認には数えません。位置・所有者名・認証情報をログやコミットへ含めないでください。

### 実際のR8リリースAPKの認証検証

`verification` はAndroid 11以降で使う独立したオプトインのテストドライバーです。製品APKのKotlin/AndroidXがR8で削除・改名されても、テスト自身の依存関係で動作します。配布APKには含めません。`FINDBRIDGE_SIGNING_PROPERTIES` を設定し、対象のリリースAPKと同じ鍵で署名してください。

```bash
./gradlew :app:assembleRelease :verification:assembleDebug :verification:lintDebug
adb -s DEVICE install -r app/build/outputs/apk/release/app-release.apk
adb -s DEVICE install -r verification/build/outputs/apk/debug/verification-debug.apk
adb -s DEVICE shell am instrument -w \
  -e releaseauth true -e keyboard true -e interrupt true -e retry true \
  -e class dev.findbridge.verification.ReleaseLoginLiveTest \
  dev.findbridge.verification/androidx.test.runner.AndroidJUnitRunner
adb -s DEVICE uninstall dev.findbridge.verification
```

所有者が保存済みの暗号化ログイン情報を持つ端末だけで実行します。パスワードをテスト引数へ渡しません。実際のネイティブタッチ、ソフトキーボード、キャンセル後の再接続、10秒間のフォーカス中断を検証します。`-e completedField FIELD` には、同じAPKのR8 mappingにある `LoginActivity.completed` の改名先を指定でき、終了だけでなく成功状態も確認できます。実際の接続操作でローカルの旧セッションを破棄して再認証します。端末をアンインストールして保存情報を失わせないでください。確認コードが必要なら所有者の操作を待ちます。

GitHub Actionsはdebug/releaseのビルド、Lint、単体テストを実行します。CIには署名鍵とAppleの認証情報を置きません。署名済みAPKは公開GitHub Releasesで配布します。エミュレータ・認証・地図の実表示はローカルの[検証記録](../VERIFICATION.md)を参照してください。

`MapIdleRenderingTest` は標準／航空写真の静止時のスナップショット数と地図描画数、取り込み解像度と実画素を確認します。`GoogleNativeCatalogLiveTest` は `-e googleread true` の明示指定で、本人が接続済みのGoogleセッションだけを読み取り、実カタログ・位置・読み込み終了・ネイティブ表示を確認します。Googleの認証画面を開いたり操作したりしません。`GoogleDataTest` は合成の公開座標を使い、異なる端末のマーカー混同や遠隔操作を検出します。`SavedLoginFormLiveTest` の `-e keyboard true` はソフトキーボードを表示した接続経路です。


## Googleログインと一般配布

[配布とGoogle OAuthの設定](DISTRIBUTION.md)に、リリース署名の照合、Android OAuthクライアント、基本スコープとTestingの例外、独自ビルドの注意点を記載しています。アカウントの許可リストは実装していません。UserInfoの確認済みアカウントとFind Hubのページのアカウントを照合し、不一致のカタログを受け入れません。切り替えでは旧端末一覧と接続状態を破棄します。旧Webアカウントが残っている場合は、GMSで選んだアカウントへの引き継ぎを1回試みます。

## 端末情報と紛失モード

`DeviceMetadata` はサービスが返した値だけを保持し、空値・JSON null・制御文字を除外します。Googleの設定パネルを読み取り専用で開き、機種名・IMEIまたはMEID・初回登録日を取得します。Wi-Fi / cellularの表示からネットワーク名・キャリア、batteryの表示から充電状態を取り込みます。メーカーやOSなども返る場合だけ表示します。モデル名からIMEIやメーカーを推測しません。詳細値はログに出しません。

`LostModeForm` の入力→プレビュー→最終確認からだけ `AppleRepository.markLost` を呼びます。`/lostDevice` と `/lostDeviceWithFamilyAuth` は読み取り・サウンドとは別のURLポリシーで制限します。送信前に現在の対象・対応機能・状態を再確認し、二重送信と自動再試行をしません。HTTP成功は端末での有効化と同一視せず、読み取り応答から保留／有効を表示します。入力は保存・autofill対象外で、表示中はFLAG_SECUREを有効にし、閉じると値を消します。Googleの紛失設定は3.3.0-rc1から公式ページへの確認付き操作を試験実装しています。紛失モード解除・消去は未実装です。

紛失モードのテストは架空端末と模擬応答だけを使用します。通常CIや実機の検証からリモートロックを送信しないでください。UWBは[Galaxyと暗号処理の検証](UWB-GALAXY.md)に記載した段階で、製品の測距機能には接続していません。


独立したR8検証用の `verification` は、通常ビルドではGMSライブラリを同梱しません。重複したGMSのmanifest公開クラスがinstrumentationのクラスローダーで製品側のクラスを置き換え、R8後の親クラスと不整合になるためです。読み取りテストは、表示中のMainActivityを終了させて単一クライアントでサービスを検証します。GMS SDK自体の診断が必要な場合だけ `-PincludeGmsProbe=true :verification:assembleDebug` を使います。このGMS用診断APKと、通常起動のR8製品UIの検証は分けてください。


標準の操作部品はMaterial Components 1.14.0のMaterial 3 Expressiveテーマを使います。`MaterialControls` に `MaterialSwitch`、`Slider`、`LinearProgressIndicator`、`CircularProgressIndicator` をまとめ、確認ダイアログは `MaterialAlertDialogBuilder` に統一します。M2のSwitchMaterialや、旧プラットフォームのAlertDialog・SeekBarを新しい画面へ混在させません。

ガラスの選択メニュー・タブ・地図操作・独自ボタンなど、Apple風に描画する部品は独自デザインを維持します。選択メニューは更新頻度／チャンネル・外観・言語で同じ `DisplayChoices` / `GlassPopup` / `SettingsRow` を共有します。アクセシビリティのButton／RadioButtonという役割名は旧部品の描画を意味しません。Materialのスイッチなどを独自Apple風に見せかける変更も行いません。

通常の配布は3.3.0から安定版のバージョンを使用し、修正はパッチ番号、機能追加は必要に応じてマイナー番号を上げます。既存rc版から更新できるよう、プレリリースの比較は更新クライアントに維持します。

Googleの読み取りだけを単独プロセスで確認する場合は、`-PverificationTargetProcess=dev.findbridge.android:google :verification:assembleDebug` でドライバーをビルドします。同じ署名の製品APKをインストールし、`-e googleread true -e class dev.findbridge.verification.GoogleReadLiveTest` を指定します。MainActivityの表示中の更新とテストクライアントを競合させません。


## リリースノートの方針

利用者向けの変更点・使い方・対応端末・利用上の制限だけを記載します。SDK・ライブラリ・R8・通信の内部構造・テスト件数・CI・開発作業の経緯はリリースノートへ含めず、このREADMEやVERIFICATION.mdへ記録します。未対応の機能を対応済みと表現せず、プレビューの制限は利用者が判断できる言葉で説明します。


## 発見通知と操作の検証

Appleの発見通知は `saveLocFoundPref` へ独立したPOSTを送り、対象IDと `locFoundEnabled` のBooleanが一致する場合だけ保存済みと扱います。NWF / LKLの対応フラグを要件にし、既存のセッション文脈だけをコピーします。サービスの通知なのでAndroidのバックグラウンド監視は追加しません。Googleの操作経路と現在の未対応機能は[対応状況](FEATURES.md)に記載しています。

## 3.3.0-rc4以降の認証・表示設定・見本画像

Appleの受信は、正規iCloud originの埋め込み画面も対象とし、最上位ページも正規iCloudか検証します。文字列・URL・Requestのfetch入力を扱い、元のfetchの呼び出しとPromiseを遅らせません。読み取り用URLの失効・サービス障害・ネットワーク失敗を区別します。通常の認証を待たせるタイマーはありません。JavaScriptが起動しない場合も、フォアグラウンドで45秒を超えた待機をネイティブで終了します。追加確認・成功・失敗・破棄では期限を解除し、バックグラウンド中は停止します。

手動の公式画面へ切り替える際は、既存・将来の自動入力スクリプトと、ネイティブへ送られた未実行入力を停止します。信頼Cookieや保存済みログイン情報を全消去しません。実アカウントの認証確認は本人の操作で行い、fixtureには公開ダミー値だけを使います。

GoogleではGMSの本人情報確認後、ネイティブ画面の「Find Hubへ接続」から専用プロファイルへ進めます。保存済み本人情報がある場合はGMSのアカウント選択を省略します。GMSだけでFind Hubの接続済みとは判定せず、実際の一覧・対象アカウントの一致が必要です。詳細は[Google連携](GOOGLE.md)に記載しています。

3.3.0-rc5では、設定名の「背景のぼかし」を残し、rc3までのガラス描画へ戻しました。固定のぼかしに対し、スライダーは `GlassScene.intensity` を通じてAGSLの色の重ね方・縁の屈折・ハイライトへ反映します。rc6のGPU経路でもスライダーはガラスの材質だけへ反映し、ぼかし半径を変更しません。保存キー `glass` と既定値0.65は維持します。

[見本画像の出典・再生成](MAP-PREVIEWS.md)も参照してください。通常の設定表示では同梱画像を使用し、3つの地図を並列に描画しません。


## GPUのガラス追従と共通メニュー

`LiveGlassRenderingTest` は地図の背景色を変え、コピー処理のpendingを固定しても実ウィンドウのガラス部分へ新しい色が届くことをPixelCopyで確認します。PixelCopyはこの出力検証にだけ使用し、製品のGPU描画には使いません。`MapIdleRenderingTest` は標準・航空写真の移動中の実描画、ガラス更新回数、静止時の地図フレーム・共有ノード更新の停止を測定します。

`GlassPopup` は表示設定とアカウントの三点メニューで共通のガラス・角丸・ばねの動き・外側タップ／戻る操作を管理します。アカウントのメニューは一覧と同じ物理ペイン内へ配置します。切断は従来どおり確認ダイアログを経由します。`AccountMenuUiTest` の接続済み表示は明示的なfixtureで、実際の認証・切断は呼びません。


## 重なったウィンドウの暗転

`OverlayDimming` はライト40%・ダーク45%（rc8以降）の暗転量を共通化します。`GlassPanel` は前面のガラスより下にあるscrimへ適用し、既存の180msの表示・150msの解除を維持します。`GlassPopup` は表示後の自身のウィンドウへ [FLAG_DIM_BEHINDとdimAmount](https://developer.android.com/reference/android/view/WindowManager.LayoutParams#FLAG_DIM_BEHIND) を設定し、親パネルを含む背後の画面を暗くします。ポップアップを破棄すると、その暗転もOSが解除します。ガラスの材質・ぼかし・画像の取得経路は変更しません。

## アプリ内更新

更新画面の復帰時に、システムに残っているインストールセッションと内部 APK の有無・サイズを確認します。セッションが消えた場合は ID と自動インストールのフラグを一緒に破棄し、保持している APK に応じて再インストールまたは再ダウンロードを案内します。自動ダウンロードのフラグは取得完了時に破棄します。自動更新をオフにしても、取得済みの APK から手動更新できます。

`update/` に更新処理をまとめています。追加SDKは使わず、JobScheduler、DownloadManager、PackageInstallerを使用します。`UpdateRepository` はアプリのApplicationコンテキストを保持し、ファイル・ネットワーク処理を直列ワーカーで行います。完了放送とライフサイクルで状態を復元し、ダウンロードの進捗をループで問い合わせません。

- JobSchedulerの定期ジョブは6・12・24時間と1時間のflexで、再起動後も維持します。起動時のみでは定期ジョブを削除し、プロセス内の初回起動で確認します。定期実行時刻はOSの制約に従います。設定変更で既存ジョブの間隔を更新します。
- プレビューを含むチャンネルは公開リリース一覧、安定版のみは `/releases/latest` を取得します。チャンネルごとにETagと本文をキャッシュし、未公開・欠損digest・異なる配布先・想定外のAPK名・50MiB超のファイルを除外します。バージョンは数値で比較し、rc9→rc10やプレビュー→安定版を扱います。
- DownloadManagerは自動ダウンロードをWi-Fi／非従量課金に制限します。手動ダウンロードではモバイル回線も使用できます。完了後は共有ファイルを内部領域へコピーし、GitHubのSHA-256・長さ・package・versionName・増加したversionCode・minSdk・インストール済み署名の一致を確認します。インストール直前にも検証します。外部へ資格情報や端末の位置を送信しません。
- Android 12以降の自分自身の更新には `UPDATE_PACKAGES_WITHOUT_USER_ACTION` と `USER_ACTION_NOT_REQUIRED` を使います。すべての同一UIDプロセスが画面に表示されていないことを確認し、Android 14以降で自分がinstaller of recordの場合はAppNotForeground／AppNotInteractingの制約付きでコミットします。ChromeやADBから入れた初回版では制約APIの利用権限がないため、同一UIDの画面表示をコミット直前にも確認して自己更新をコミットします。OSが `STATUS_PENDING_USER_ACTION` を返した場合は非公開Activityまたは通知のPendingIntentへ渡します。Android 9〜11と本人の「今すぐ更新」は確認が必要なコミットです。
- インストール結果のReceiverは非公開で、永続化したsessionIdと照合します。公開のダウンロード完了Receiverは永続化した自分のdownloadIdだけを問い合わせ、放送のファイル名やURLを採用しません。キャンセルしたインストールは同じdigestについて自動で繰り返しません。新しい版または自動更新の再有効化で再開できます。
- MY_PACKAGE_REPLACEDで古いAPKと更新状態を片付け、既存の認証・アプリ設定には触れません。正規署名を変える場合は、この厳密な署名照合にも変更が必要です。

GitHubリリースには `FindBridge-VERSION-arm64-release.apk` をアップロードし、タグ `vVERSION` とAPKのversionNameを揃えてください。GitHubのasset digestが公開されてからクライアントが取得します。APK内のversionCodeも増加させます。開発用には `-PfindbridgeVersionCode=... -PfindbridgeVersionName=...` で上書きできます。

参照: [PackageInstallerのユーザー確認条件](https://developer.android.com/reference/android/content/pm/PackageInstaller.SessionParams#setRequireUserAction(int))、[JobSchedulerの永続化](https://developer.android.com/reference/android/app/job/JobInfo.Builder#setPersisted(boolean))、[GitHubのリリースasset digest](https://docs.github.com/en/rest/releases/assets)。
