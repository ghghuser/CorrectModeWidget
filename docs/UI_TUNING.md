# UI調整ガイド(サイズ・文字・余白・ボタン間隔をどこで変えるか)

パッケージ: `app/src/main/java/io/github/ghghuser/correctmode/`(以下 `kt/`)、リソース: `app/src/main/res/`(以下 `res/`)。
dp 値は `dp(n)` / `Ui.dp(ctx, n)`、文字サイズは sp。ここに無いものは、Claude に「画面+要素+どうしたいか(大きく/狭く/○dp)」を伝えれば特定できる。

## 1. 全画面共通
| 変えたいもの | 場所 |
|---|---|
| ボタンの見た目(角丸12dp・上下の余白3dp) | `res/drawable/btn_bg.xml`(`inset` の top/bottom が「ボタン同士の上下の隙間」、`radius` が角丸) |
| ボタンの最小の高さ(44dp)・文字 | `res/values/themes.xml` の `AppButton`(`minHeight`)。`Ui.button()`(`kt/Ui.kt`)で個別指定 |
| ダイアログの背景(角丸20dp・外側の余白4dp) | `res/drawable/dialog_bg.xml`、色は `res/values(-night)/colors.xml` |
| ダイアログの幅 | `Ui.fitDialogWidth(a, d, maxDp = 280)`(`kt/Ui.kt`)。幅=「maxDp」と「画面の85%」の小さい方。全ポップアップを一括で変えるならこの既定値 280 を変更。個別なら呼び出し側で `maxDp` を渡す |
| ダイアログのタイトル(20sp太字・余白24/20/24/8dp) | `Ui.centeredTitle`(`kt/Ui.kt`) |
| 一覧ポップアップ(ボタンの縦並び) | `Ui.pickList`(`kt/Ui.kt`) |
| 本文テキストの既定サイズ | `Ui.text(ctx, s, sp = 14f, ...)` の第3引数。呼び出し側ごとに指定 |
| 文字色・背景色・ダーク | `res/values/colors.xml` / `res/values-night/colors.xml` / `themes.xml` |
| 文言 | `res/values/strings.xml` と `res/values-ja/strings.xml`(キーは完全一致) |

## 2. 画面別
- **ウィザード**(`kt/WizardActivity.kt`): `GAP_DP`=12(要素間の縦の隙間。上下の間隔を詰める/広げるのはまずここ)、`SIDE_DP`=18(左右の余白)、`title()`=20sp太字(設問)、`label()`=15sp太字、`small()`=12sp、`stepText`=17sp(「n/8」)、`choice()`=選択肢ボタン(15sp・minHeight 56dp・padding 16/14dp・角丸32dp)、`rowOf`(1個だけのボタンは幅70%)、`nav()`(戻る/次へ)。
- **メイン画面**(`kt/MainActivity.kt` + `Ui.kt`): `Ui.card()`(カードの内側12dp・角丸14dp・外側6dp)、`Ui.tabBar`(15sp・最小44dp)、`Ui.chipsView`(絵文字の行)。
- **時間ポップアップ**(`kt/TimeChooser.kt`): `show()`(テーマ `AppDialogCompact`、サブタイトル15sp、`Ui.fitDialogWidth`)。履歴の長押し削除の確認も同ファイル。
- **プロファイル編集**(`kt/ProfileEditActivity.kt`): 各セクションの `Ui.text(..., sp)` と `Ui.card`。
- **設定**(`kt/SettingsActivity.kt`): `addHelp` / `addVersion` / `addBackup` など `add*` 関数ごと。
- **ウィジェット**(`kt/Widgets.kt`, `res/layout/widget_*.xml`): `FADE_PERCENT`=35(非アクティブの薄さ)、`Margins`(OWN/LIST/NONE)。
- **「今後、尋ねない」警告**(`Ui.warnExactAlarm`)/ **自動解除の確認**(`Flow.ask`)は `kt/Ui.kt`。

## 3. おすすめ運用
- 指摘は「画面名+要素+方向(例: ウィザードのボタンの上下を狭く / 時間ポップアップの幅を260dpに)」で十分。
- 調整が頻繁なら、上の定数を `UiMetrics.kt` に集約して1ファイルで触れるようにできる(要望があれば実施)。
