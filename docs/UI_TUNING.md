# UI調整ガイド

サイズ・文字・余白・ボタン間隔は **`app/src/main/res/values/ui_metrics.xml` の1ファイル** で変更。各行に日本語の説明あり。

- `dp` = 大きさ・余白、`sp` = 文字、`integer` = 割合(%)など
- 色: `res/values/colors.xml` / `res/values-night/colors.xml`
- 文言: `res/values/strings.xml` と `res/values-ja/strings.xml`(キーは完全一致)
- 上のファイルに無い箇所(プロファイル編集・設定画面の個別の文字など)は「画面+要素+どうしたいか」を伝えて依頼
